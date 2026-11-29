package br.com.buscapeca.buscapecaapi.peca.service;

import br.com.buscapeca.buscapecaapi.catalogo.dto.CategoriaResponse;
import br.com.buscapeca.buscapecaapi.catalogo.service.CatalogoService;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.AcessoNegadoException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.DadosInvalidosException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.RecursoNaoEncontradoException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.ServicoExternoException;
import br.com.buscapeca.buscapecaapi.integracao.codigopeca.CodigoPecaIndisponivelException;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Autopreenchimento: os quatro cenarios do ADR-002, o uso dos anuncios e a validacao. Sem banco. */
@ExtendWith(MockitoExtension.class)
class AutopreenchimentoServiceTest {

    private static final Long USUARIO = 1L;

    @Mock
    private CodigoPecaService baseDeCodigos;

    @Mock
    private LojaService lojaService;

    @Mock
    private CatalogoService catalogoService;

    @Mock
    private PecaRepository pecaRepository;

    @Mock
    private PecaService pecaService;

    private AutopreenchimentoService service;

    @BeforeEach
    void preparar() {
        service = new AutopreenchimentoService(baseDeCodigos, lojaService, catalogoService, pecaRepository,
                pecaService, Duration.ofMillis(200));
    }

    @Test
    @DisplayName("Encontrado: normaliza o OEM, converte a categoria pelo nome e nao aponta campos faltantes")
    void encontrado() {
        when(baseDeCodigos.consultar(TipoCodigo.OEM, "0124325163")).thenReturn(Optional.of(alternador()));
        when(catalogoService.arvoreDeCategorias()).thenReturn(arvore());

        ReferenciaPecaResponse r = service.consultar(USUARIO, "oem", "0124.325-163");

        assertThat(r.titulo()).isEqualTo("Alternador Bosch 90A");
        assertThat(r.idCategoria()).isEqualTo(14);
        assertThat(r.codigoOem()).isEqualTo("0124325163");
        assertThat(r.condicao()).isEqualTo(CondicaoPeca.NOVA);
        assertThat(r.origem()).isEqualTo(OrigemPeca.NACIONAL);
        assertThat(r.pesoKg()).isEqualByComparingTo("5.2");
        assertThat(r.aplicacoes()).containsExactly(new AplicacaoResponse("Chevrolet", "Corsa", 2002, 2012, "1.0"));
        assertThat(r.camposFaltantes()).isEmpty();
        assertThat(r.fonte()).isEqualTo(AutopreenchimentoService.FONTE_BASE_DE_CODIGOS);
    }

    @Test
    @DisplayName("Dados incompletos: o que a base nao trouxe sai em camposFaltantes e o EAN consultado volta")
    void incompleto() {
        ReferenciaPeca pastilha = new ReferenciaPeca("Pastilha Cobreq N-1185", null, null, "Cobreq", "N-1185",
                null, null, "Jogo com 4 pastilhas", "NOVA", "NACIONAL", null, null, List.of());
        when(baseDeCodigos.consultar(TipoCodigo.EAN, "7891234567895")).thenReturn(Optional.of(pastilha));

        ReferenciaPecaResponse r = service.consultar(USUARIO, "EAN", "789 1234 567895");

        assertThat(r.camposFaltantes()).containsExactly("idCategoria", "descricao", "aplicacoes");
        assertThat(r.codigoEan()).isEqualTo("7891234567895");
        assertThat(r.codigoOem()).isEqualTo("N1185");
        verifyNoInteractions(catalogoService);
    }

    @Test
    @DisplayName("Nao encontrado na base nem nos anuncios: 404")
    void naoEncontrado() {
        when(baseDeCodigos.consultar(TipoCodigo.OEM, "ABC123")).thenReturn(Optional.empty());
        when(pecaRepository.findFirstByCodigoOemAndStatusOrderByIdDesc("ABC123", StatusPeca.ATIVO))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.consultar(USUARIO, "OEM", "ABC123"))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    @DisplayName("Base passa do tempo limite: 504 TEMPO_ESGOTADO")
    void tempoEsgotado() {
        when(baseDeCodigos.consultar(TipoCodigo.OEM, "ABC123")).thenAnswer(chamada -> {
            Thread.sleep(2000);
            return Optional.of(alternador());
        });
        when(pecaRepository.findFirstByCodigoOemAndStatusOrderByIdDesc("ABC123", StatusPeca.ATIVO))
                .thenReturn(Optional.empty());

        long inicio = System.nanoTime();
        assertThatThrownBy(() -> service.consultar(USUARIO, "OEM", "ABC123"))
                .isInstanceOfSatisfying(ServicoExternoException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT);
                    assertThat(e.getCodigo()).isEqualTo("TEMPO_ESGOTADO");
                });
        // Desistiu no limite (200 ms), sem esperar os 2 s da base
        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofMillis(1500));
    }

    @Test
    @DisplayName("Base fora do ar: 503 BASE_INDISPONIVEL")
    void indisponivel() {
        when(baseDeCodigos.consultar(TipoCodigo.OEM, "ABC123"))
                .thenThrow(new CodigoPecaIndisponivelException("fora do ar"));
        when(pecaRepository.findFirstByCodigoOemAndStatusOrderByIdDesc("ABC123", StatusPeca.ATIVO))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.consultar(USUARIO, "OEM", "ABC123"))
                .isInstanceOfSatisfying(ServicoExternoException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCodigo()).isEqualTo("BASE_INDISPONIVEL");
                });
    }

    @Test
    @DisplayName("A base nao conhece o codigo, mas outra loja anuncia: usa o anuncio, sem o SKU da outra loja")
    void dosAnuncios() {
        when(baseDeCodigos.consultar(TipoCodigo.OEM, "BKR6E")).thenReturn(Optional.empty());
        when(pecaRepository.findFirstByCodigoOemAndStatusOrderByIdDesc("BKR6E", StatusPeca.ATIVO))
                .thenReturn(Optional.of(peca(30L)));
        when(pecaService.obter(30L, Optional.empty())).thenReturn(anuncio(30L));

        ReferenciaPecaResponse r = service.consultar(USUARIO, "OEM", "BKR6E");

        assertThat(r.fonte()).isEqualTo(AutopreenchimentoService.FONTE_ANUNCIOS);
        assertThat(r.titulo()).isEqualTo("Vela de ignição NGK");
        assertThat(r.idCategoria()).isEqualTo(11);
        assertThat(r.codigoSku()).isNull();
        assertThat(r.descricao()).isNull();
        assertThat(r.aplicacoes()).hasSize(1);
        assertThat(r.camposFaltantes()).containsExactly("descricao");
    }

    @Test
    @DisplayName("Base fora do ar, mas outra loja anuncia o codigo: responde com o anuncio")
    void falhaComAnuncio() {
        when(baseDeCodigos.consultar(TipoCodigo.OEM, "BKR6E"))
                .thenThrow(new CodigoPecaIndisponivelException("fora do ar"));
        when(pecaRepository.findFirstByCodigoOemAndStatusOrderByIdDesc("BKR6E", StatusPeca.ATIVO))
                .thenReturn(Optional.of(peca(30L)));
        when(pecaService.obter(30L, Optional.empty())).thenReturn(anuncio(30L));

        ReferenciaPecaResponse r = service.consultar(USUARIO, "OEM", "BKR6E");

        assertThat(r.fonte()).isEqualTo(AutopreenchimentoService.FONTE_ANUNCIOS);
    }

    @Test
    @DisplayName("Tipo invalido ou EAN com digito errado: 400 no campo certo, sem consultar a base")
    void validacao() {
        assertThatThrownBy(() -> service.consultar(USUARIO, "XYZ", "123"))
                .isInstanceOfSatisfying(DadosInvalidosException.class,
                        e -> assertThat(e.getCampos()).containsOnlyKeys("tipo"));
        assertThatThrownBy(() -> service.consultar(USUARIO, "EAN", "7891234567890"))
                .isInstanceOfSatisfying(DadosInvalidosException.class,
                        e -> assertThat(e.getCampos()).containsOnlyKeys("codigo"));
        assertThatThrownBy(() -> service.consultar(USUARIO, "OEM", "  "))
                .isInstanceOfSatisfying(DadosInvalidosException.class,
                        e -> assertThat(e.getCampo()).isEqualTo("codigo"));
        verifyNoInteractions(baseDeCodigos);
    }

    @Test
    @DisplayName("Quem nao tem loja recebe 403 antes de qualquer consulta")
    void semLoja() {
        when(lojaService.idDaLojaParaAnunciar(USUARIO))
                .thenThrow(new AcessoNegadoException("Crie sua loja antes de anunciar peças."));

        assertThatThrownBy(() -> service.consultar(USUARIO, "OEM", "0124325163"))
                .isInstanceOf(AcessoNegadoException.class);
        verifyNoInteractions(baseDeCodigos, pecaRepository);
    }

    @Test
    @DisplayName("Categoria da base que nao existe no catalogo vira faltante, sem erro")
    void categoriaDesconhecida() {
        ReferenciaPeca semCategoria = new ReferenciaPeca("Alternador", "Descrição", "Categoria inexistente",
                "Bosch", "0124325163", null, null, "12 V", "NOVA", "NACIONAL", null, null,
                List.of(new ReferenciaPeca.Aplicacao("Chevrolet", "Corsa", 2005, null, null)));
        when(baseDeCodigos.consultar(TipoCodigo.OEM, "0124325163")).thenReturn(Optional.of(semCategoria));
        when(catalogoService.arvoreDeCategorias()).thenReturn(arvore());

        ReferenciaPecaResponse r = service.consultar(USUARIO, "OEM", "0124325163");

        assertThat(r.idCategoria()).isNull();
        assertThat(r.camposFaltantes()).containsExactly("idCategoria");
        // Ano final vazio vira o proprio ano inicial; versao vazia vira ""
        assertThat(r.aplicacoes()).containsExactly(new AplicacaoResponse("Chevrolet", "Corsa", 2005, 2005, ""));
        verify(catalogoService).arvoreDeCategorias();
    }

    private static ReferenciaPeca alternador() {
        return new ReferenciaPeca("Alternador Bosch 90A", "Alternador novo, 12 V.", "Alternadores", "Bosch",
                "0124325163", null, null, "12 V • 90 A", "NOVA", "NACIONAL", new BigDecimal("5.2"),
                "18 × 15 × 14 cm", List.of(new ReferenciaPeca.Aplicacao("Chevrolet", "Corsa", 2002, 2012, "1.0")));
    }

    /** Eletrica (4) com a subcategoria Alternadores (14), com acento e maiusculas diferentes do nome da base. */
    private static List<CategoriaResponse> arvore() {
        return List.of(
                new CategoriaResponse(2, "Freios", null, List.of(new CategoriaResponse(13, "Pastilhas", 2, List.of()))),
                new CategoriaResponse(4, "Elétrica", null, List.of(new CategoriaResponse(14, "ALTERNADORES", 4, List.of()))));
    }

    private static Peca peca(Long id) {
        Peca peca = new Peca();
        peca.setId(id);
        return peca;
    }

    private static PecaResponse anuncio(Long id) {
        return new PecaResponse(id, 7L, "Vela de ignição NGK", "", 11, "NGK", "BKR6E", "", "LOJA7-VELA",
                "Jogo com 4 velas", CondicaoPeca.NOVA, OrigemPeca.IMPORTADA, new BigDecimal("120.00"), 10, true, 1,
                StatusPeca.ATIVO, LocalDateTime.now(), LocalDateTime.now(),
                List.of(new AplicacaoResponse("Volkswagen", "Gol", 2010, 2015, "")), List.of());
    }
}