package br.com.buscapeca.buscapecaapi.integracao.codigopeca;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Base de codigos do MVP: um arquivo de referencias dentro da propria API
 * (resources/codigopeca/referencias.json). Nenhuma base externa foi contratada ainda;
 * quando o time escolher uma, a nova implementacao entra no perfil prod e esta fica para
 * o dev, como no FreteServiceACombinar (ADR-012).
 *
 * Para demonstrar as falhas do ADR-002 sem depender de rede, dois codigos OEM de teste
 * imitam a simulacao do front (pecas.js): 888 demora mais que o limite de 3 s e 999
 * responde como base fora do ar.
 */
@Service
public class CodigoPecaServiceLocal implements CodigoPecaService {

    private static final Logger log = LoggerFactory.getLogger(CodigoPecaServiceLocal.class);

    static final String ARQUIVO = "codigopeca/referencias.json";
    static final String OEM_TESTE_DEMORA = "888";
    static final String OEM_TESTE_FORA_DO_AR = "999";
    private static final Duration DEMORA_TESTE = Duration.ofSeconds(10);
    private static final Pattern SEPARADORES_OEM = Pattern.compile("[\\s.\\-]");

    private final Map<TipoCodigo, Map<String, ReferenciaPeca>> indice = new EnumMap<>(TipoCodigo.class);

    public CodigoPecaServiceLocal(ObjectMapper objectMapper) {
        for (TipoCodigo tipo : TipoCodigo.values()) {
            indice.put(tipo, new HashMap<>());
        }
        for (ReferenciaPeca r : ler(objectMapper)) {
            indexar(TipoCodigo.OEM, r.codigoOem(), r);
            indexar(TipoCodigo.EAN, r.codigoEan(), r);
            indexar(TipoCodigo.SKU, r.codigoSku(), r);
        }
        log.info("Base local de codigos de pecas carregada: {} OEM, {} EAN, {} SKU",
                indice.get(TipoCodigo.OEM).size(), indice.get(TipoCodigo.EAN).size(), indice.get(TipoCodigo.SKU).size());
    }

    @Override
    public Optional<ReferenciaPeca> consultar(TipoCodigo tipo, String codigo) {
        String chave = normalizar(tipo, codigo);
        if (tipo == TipoCodigo.OEM && OEM_TESTE_FORA_DO_AR.equals(chave)) {
            throw new CodigoPecaIndisponivelException("Codigo de teste: base fora do ar.");
        }
        if (tipo == TipoCodigo.OEM && OEM_TESTE_DEMORA.equals(chave)) {
            esperarDemoraDeTeste();
        }
        return Optional.ofNullable(indice.get(tipo).get(chave));
    }

    /** Mesma normalizacao do PecaService e do form-peca.js. */
    static String normalizar(TipoCodigo tipo, String codigo) {
        if (codigo == null) {
            return "";
        }
        return switch (tipo) {
            case OEM -> SEPARADORES_OEM.matcher(codigo.toUpperCase(Locale.ROOT)).replaceAll("");
            case EAN -> codigo.replaceAll("\\D", "");
            case SKU -> codigo.trim().toUpperCase(Locale.ROOT);
        };
    }

    private void indexar(TipoCodigo tipo, String codigo, ReferenciaPeca referencia) {
        String chave = normalizar(tipo, codigo);
        if (!chave.isEmpty()) {
            indice.get(tipo).put(chave, referencia);
        }
    }

    private static void esperarDemoraDeTeste() {
        try {
            Thread.sleep(DEMORA_TESTE);
        } catch (InterruptedException e) {
            // Quem chamou desistiu (tempo limite): so devolve a interrupcao
            Thread.currentThread().interrupt();
            throw new CodigoPecaIndisponivelException("Consulta de teste cancelada.", e);
        }
    }

    private static List<ReferenciaPeca> ler(ObjectMapper objectMapper) {
        try (InputStream entrada = new ClassPathResource(ARQUIVO).getInputStream()) {
            Arquivo arquivo = objectMapper.readValue(entrada, Arquivo.class);
            return arquivo.referencias() == null ? List.of() : arquivo.referencias();
        } catch (IOException e) {
            throw new UncheckedIOException("Nao foi possivel ler " + ARQUIVO, e);
        }
    }

    /** Formato do referencias.json: um texto explicativo e a lista de pecas. */
    record Arquivo(String sobre, List<ReferenciaPeca> referencias) {
    }
}
