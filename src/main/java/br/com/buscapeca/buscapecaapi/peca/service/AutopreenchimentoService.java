package br.com.buscapeca.buscapecaapi.peca.service;

import br.com.buscapeca.buscapecaapi.catalogo.dto.CategoriaResponse;
import br.com.buscapeca.buscapecaapi.catalogo.service.CatalogoService;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.DadosInvalidosException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.RecursoNaoEncontradoException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.ServicoExternoException;
import br.com.buscapeca.buscapecaapi.integracao.codigopeca.CodigoPecaService;
import br.com.buscapeca.buscapecaapi.integracao.codigopeca.ReferenciaPeca;
import br.com.buscapeca.buscapecaapi.integracao.codigopeca.TipoCodigo;
import br.com.buscapeca.buscapecaapi.loja.service.LojaService;
import br.com.buscapeca.buscapecaapi.peca.dto.AplicacaoResponse;
import br.com.buscapeca.buscapecaapi.peca.dto.PecaResponse;
import br.com.buscapeca.buscapecaapi.peca.dto.ReferenciaPecaResponse;
import br.com.buscapeca.buscapecaapi.peca.entity.Peca;
import br.com.buscapeca.buscapecaapi.peca.enums.CondicaoPeca;
import br.com.buscapeca.buscapecaapi.peca.enums.OrigemPeca;
import br.com.buscapeca.buscapecaapi.peca.enums.StatusPeca;
import br.com.buscapeca.buscapecaapi.peca.repository.PecaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/**
 * Autopreenchimento do cadastro de peca pelo codigo OEM, EAN ou SKU (BP1-9, 63).
 *
 * 1. Consulta a base de codigos (CodigoPecaService) com tempo limite de 3 s (ADR-002, ADR-012).
 * 2. Se a base nao conhece o codigo, ou falha, procura um anuncio ativo da plataforma com o
 *    mesmo codigo e usa os dados dele: a base cresce com as pecas que as lojas cadastram.
 * 3. Sem nenhum dos dois: 404 (nao encontrado), 504 (tempo esgotado) ou 503 (base fora do ar).
 *    A tela libera o preenchimento manual nos tres casos e mantem o codigo digitado.
 *
 * Campos essenciais que vierem vazios saem em camposFaltantes (dados incompletos, BP1-9
 * fluxo alternativo 3), para a tela destacar e exigir.
 */
@Service
public class AutopreenchimentoService {

    private static final Logger log = LoggerFactory.getLogger(AutopreenchimentoService.class);

    /** Tempo maximo de espera pela base de codigos (ADR-012). */
    static final Duration TEMPO_LIMITE = Duration.ofSeconds(3);

    public static final String FONTE_BASE_DE_CODIGOS = "BASE_DE_CODIGOS";
    public static final String FONTE_ANUNCIOS = "ANUNCIOS_DA_PLATAFORMA";

    private static final Pattern OEM = Pattern.compile("^[A-Z0-9/]{3,50}$");
    private static final Pattern SKU = Pattern.compile("^[A-Z0-9][A-Z0-9._\\-/]{1,49}$");
    private static final Pattern SEPARADORES_OEM = Pattern.compile("[\\s.\\-]");
    private static final Pattern ACENTOS = Pattern.compile("\\p{M}");

    private final CodigoPecaService baseDeCodigos;
    private final LojaService lojaService;
    private final CatalogoService catalogoService;
    private final PecaRepository pecaRepository;
    private final PecaService pecaService;
    private final Duration tempoLimite;
    /** Uma thread virtual por consulta: esperar a base nao prende uma thread do Tomcat a toa. */
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Autowired
    public AutopreenchimentoService(CodigoPecaService baseDeCodigos, LojaService lojaService,
                                    CatalogoService catalogoService, PecaRepository pecaRepository,
                                    PecaService pecaService) {
        this(baseDeCodigos, lojaService, catalogoService, pecaRepository, pecaService, TEMPO_LIMITE);
    }

    /** Usado nos testes, com um tempo limite curto. */
    AutopreenchimentoService(CodigoPecaService baseDeCodigos, LojaService lojaService,
                             CatalogoService catalogoService, PecaRepository pecaRepository,
                             PecaService pecaService, Duration tempoLimite) {
        this.baseDeCodigos = baseDeCodigos;
        this.lojaService = lojaService;
        this.catalogoService = catalogoService;
        this.pecaRepository = pecaRepository;
        this.pecaService = pecaService;
        this.tempoLimite = tempoLimite;
    }

    /** Sem @Transactional: a espera pela base nao pode segurar uma conexao do banco. */
    public ReferenciaPecaResponse consultar(Long idUsuario, String tipoTexto, String codigoTexto) {
        lojaService.idDaLojaParaAnunciar(idUsuario); // 403 para quem ainda nao tem loja

        TipoCodigo tipo = lerTipo(tipoTexto);
        String codigo = tipo == null ? null : normalizar(tipo, codigoTexto);
        validar(tipo, codigo);

        try {
            Optional<ReferenciaPeca> referencia = consultarBase(tipo, codigo);
            if (referencia.isPresent()) {
                return daBase(referencia.get(), tipo, codigo);
            }
        } catch (ServicoExternoException falha) {
            // A base demorou ou caiu: um anuncio da plataforma com o mesmo codigo ainda serve
            return dosAnuncios(tipo, codigo).orElseThrow(() -> falha);
        }
        return dosAnuncios(tipo, codigo).orElseThrow(() -> new RecursoNaoEncontradoException(
                "Não encontramos este código. Preencha os dados manualmente."));
    }

    private Optional<ReferenciaPeca> consultarBase(TipoCodigo tipo, String codigo) {
        Future<Optional<ReferenciaPeca>> consulta = executor.submit(() -> baseDeCodigos.consultar(tipo, codigo));
        try {
            Optional<ReferenciaPeca> resposta = consulta.get(tempoLimite.toMillis(), TimeUnit.MILLISECONDS);
            return resposta == null ? Optional.empty() : resposta;
        } catch (TimeoutException e) {
            consulta.cancel(true);
            log.warn("Base de codigos passou de {} ms ({} {})", tempoLimite.toMillis(), tipo, codigo);
            throw ServicoExternoException.tempoEsgotado(
                    "A consulta do código demorou demais. Preencha os dados manualmente.");
        } catch (ExecutionException e) {
            Throwable causa = e.getCause() == null ? e : e.getCause();
            log.warn("Base de codigos falhou ({} {}): {}", tipo, codigo, causa.getMessage());
            throw ServicoExternoException.indisponivel(
                    "A consulta de códigos está indisponível no momento. Preencha os dados manualmente.");
        } catch (InterruptedException e) {
            consulta.cancel(true);
            Thread.currentThread().interrupt();
            throw ServicoExternoException.indisponivel(
                    "A consulta de códigos foi interrompida. Preencha os dados manualmente.");
        }
    }

    private ReferenciaPecaResponse daBase(ReferenciaPeca r, TipoCodigo tipo, String codigo) {
        List<AplicacaoResponse> aplicacoes = r.aplicacoes() == null ? List.of() : r.aplicacoes().stream()
                .filter(a -> a != null && temTexto(a.marca()) && temTexto(a.modelo()) && a.anoInicial() != null)
                .map(a -> new AplicacaoResponse(a.marca().trim(), a.modelo().trim(), a.anoInicial(),
                        a.anoFinal() == null ? a.anoInicial() : a.anoFinal(),
                        a.versao() == null ? "" : a.versao().trim()))
                .toList();
        return montar(texto(r.titulo()), texto(r.descricao()), idDaCategoria(r.categoria()), texto(r.marcaPeca()),
                codigoDaResposta(TipoCodigo.OEM, r.codigoOem(), tipo, codigo),
                codigoDaResposta(TipoCodigo.EAN, r.codigoEan(), tipo, codigo),
                codigoDaResposta(TipoCodigo.SKU, r.codigoSku(), tipo, codigo),
                texto(r.caracteristicas()), lerEnum(CondicaoPeca.class, r.condicao()),
                lerEnum(OrigemPeca.class, r.origem()), r.pesoKg(), texto(r.dimensoes()),
                aplicacoes, FONTE_BASE_DE_CODIGOS);
    }

    /** O anuncio mais novo, ativo, de qualquer loja, com o mesmo codigo. */
    private Optional<ReferenciaPecaResponse> dosAnuncios(TipoCodigo tipo, String codigo) {
        Optional<Peca> peca = switch (tipo) {
            case OEM -> pecaRepository.findFirstByCodigoOemAndStatusOrderByIdDesc(codigo, StatusPeca.ATIVO);
            case EAN -> pecaRepository.findFirstByCodigoEanAndStatusOrderByIdDesc(codigo, StatusPeca.ATIVO);
            case SKU -> pecaRepository.findFirstByCodigoSkuAndStatusOrderByIdDesc(codigo, StatusPeca.ATIVO);
        };
        return peca.map(p -> pecaService.obter(p.getId(), Optional.empty()))
                .map(p -> montar(texto(p.titulo()), texto(p.descricao()), p.idCategoria(), texto(p.marcaPeca()),
                        texto(p.codigoOem()), texto(p.codigoEan()),
                        // O SKU e o codigo interno de cada loja: so volta se foi o codigo consultado
                        tipo == TipoCodigo.SKU ? codigo : null,
                        texto(p.caracteristicas()), p.condicao(), p.origem(), null, null,
                        p.aplicacoes() == null ? List.of() : p.aplicacoes(), FONTE_ANUNCIOS));
    }

    private static ReferenciaPecaResponse montar(String titulo, String descricao, Integer idCategoria,
                                                 String marcaPeca, String codigoOem, String codigoEan,
                                                 String codigoSku, String caracteristicas,
                                                 CondicaoPeca condicao, OrigemPeca origem, BigDecimal pesoKg,
                                                 String dimensoes, List<AplicacaoResponse> aplicacoes,
                                                 String fonte) {
        // Mesma lista e ordem do CAMPOS_ESSENCIAIS do form-peca.js
        List<String> faltantes = new ArrayList<>();
        if (titulo == null) {
            faltantes.add("titulo");
        }
        if (idCategoria == null) {
            faltantes.add("idCategoria");
        }
        if (descricao == null) {
            faltantes.add("descricao");
        }
        if (caracteristicas == null) {
            faltantes.add("caracteristicas");
        }
        if (aplicacoes.isEmpty()) {
            faltantes.add("aplicacoes");
        }
        return new ReferenciaPecaResponse(titulo, descricao, idCategoria, marcaPeca, codigoOem, codigoEan,
                codigoSku, caracteristicas, condicao, origem, pesoKg, dimensoes, aplicacoes,
                List.copyOf(faltantes), fonte);
    }

    /** O codigo consultado sempre volta no campo dele, mesmo que a base nao repita. */
    private static String codigoDaResposta(TipoCodigo campo, String daBase, TipoCodigo consultado, String codigo) {
        if (campo == consultado) {
            return codigo;
        }
        String normalizado = normalizar(campo, daBase);
        return normalizado.isEmpty() ? null : normalizado;
    }

    /** Converte o nome da categoria da base (ex.: "Alternadores") no id do catalogo. */
    private Integer idDaCategoria(String nome) {
        if (!temTexto(nome)) {
            return null;
        }
        String procurado = semAcento(nome);
        List<CategoriaResponse> pendentes = new ArrayList<>(catalogoService.arvoreDeCategorias());
        while (!pendentes.isEmpty()) {
            CategoriaResponse c = pendentes.removeFirst();
            if (semAcento(c.nome()).equals(procurado)) {
                return c.idCategoria();
            }
            if (c.subcategorias() != null) {
                pendentes.addAll(c.subcategorias());
            }
        }
        log.warn("Categoria '{}' da base de codigos nao existe no catalogo", nome);
        return null;
    }

    private static void validar(TipoCodigo tipo, String codigo) {
        Map<String, String> erros = new LinkedHashMap<>();
        if (tipo == null) {
            erros.put("tipo", "Escolha o tipo de código: OEM, EAN ou SKU.");
        } else if (codigo == null || codigo.isEmpty()) {
            erros.put("codigo", "Digite o código para buscar.");
        } else {
            String erro = switch (tipo) {
                case OEM -> OEM.matcher(codigo).matches() ? null
                        : "OEM aceita só letras, números e barra, com 3 a 50 caracteres.";
                case EAN -> PecaService.eanValido(codigo) ? null
                        : "EAN inválido: confira os números e o último dígito.";
                case SKU -> SKU.matcher(codigo).matches() ? null
                        : "SKU aceita letras, números, ponto, hífen, sublinhado e barra.";
            };
            if (erro != null) {
                erros.put("codigo", erro);
            }
        }
        if (!erros.isEmpty()) {
            throw new DadosInvalidosException(erros);
        }
    }

    private static TipoCodigo lerTipo(String valor) {
        if (!temTexto(valor)) {
            return null;
        }
        try {
            return TipoCodigo.valueOf(valor.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Mesma normalizacao do form-peca.js e do PecaService. */
    private static String normalizar(TipoCodigo tipo, String codigo) {
        if (codigo == null) {
            return "";
        }
        return switch (tipo) {
            case OEM -> SEPARADORES_OEM.matcher(codigo.toUpperCase(Locale.ROOT)).replaceAll("");
            case EAN -> codigo.replaceAll("\\D", "");
            case SKU -> codigo.trim().toUpperCase(Locale.ROOT);
        };
    }

    private static <E extends Enum<E>> E lerEnum(Class<E> tipo, String valor) {
        if (!temTexto(valor)) {
            return null;
        }
        try {
            return Enum.valueOf(tipo, valor.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String semAcento(String texto) {
        return ACENTOS.matcher(Normalizer.normalize(texto.trim(), Normalizer.Form.NFD))
                .replaceAll("").toLowerCase(Locale.ROOT);
    }

    private static String texto(String valor) {
        return temTexto(valor) ? valor.trim() : null;
    }

    private static boolean temTexto(String valor) {
        return valor != null && !valor.isBlank();
    }
}
