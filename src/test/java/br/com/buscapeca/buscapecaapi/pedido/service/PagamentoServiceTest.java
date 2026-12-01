package br.com.buscapeca.buscapecaapi.pedido.service;

import br.com.buscapeca.buscapecaapi.compartilhado.excecao.AcessoNegadoException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.ConflitoException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.RecursoNaoEncontradoException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.ServicoExternoException;
import br.com.buscapeca.buscapecaapi.config.AppProperties;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento.CobrancaCriada;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento.NovaCobranca;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento.SituacaoCobranca;
import br.com.buscapeca.buscapecaapi.loja.dto.LojaResumoResponse;
import br.com.buscapeca.buscapecaapi.loja.service.LojaService;
import br.com.buscapeca.buscapecaapi.pedido.dto.PagamentoResponse;
import br.com.buscapeca.buscapecaapi.pedido.entity.Pagamento;
import br.com.buscapeca.buscapecaapi.pedido.enums.MetodoPagamentoOnline;
import br.com.buscapeca.buscapecaapi.pedido.enums.ProvedorPagamento;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPagamento;
import br.com.buscapeca.buscapecaapi.pedido.repository.PagamentoRepository;
import br.com.buscapeca.buscapecaapi.peca.dto.PecaParaCompra;
import br.com.buscapeca.buscapecaapi.peca.service.PecaCompraService;
import br.com.buscapeca.buscapecaapi.pedido.entity.Compra;
import br.com.buscapeca.buscapecaapi.pedido.entity.ItemPedido;
import br.com.buscapeca.buscapecaapi.pedido.entity.Pedido;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPedido;
import br.com.buscapeca.buscapecaapi.pedido.repository.CompraRepository;
import br.com.buscapeca.buscapecaapi.pedido.repository.ItemPedidoRepository;
import br.com.buscapeca.buscapecaapi.pedido.repository.PedidoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pagamento do pedido pelo gateway (ADR-016 revisado): pagar antes do aceite, prazo de 24 h e
 * estorno quando o pedido nao acontece. Sem banco e sem Mercado Pago: tudo simulado.
 */
@ExtendWith(MockitoExtension.class)
class PagamentoServiceTest {

    private static final Long COMPRADOR = 1L;
    private static final Long DONO_DA_LOJA = 2L;
    private static final Long OUTRA_PESSOA = 3L;
    private static final Long ID_PEDIDO = 12L;
    private static final Long ID_COMPRA = 50L;
    private static final Long ID_LOJA = 7L;

    @Mock
    private PagamentoRepository pagamentoRepository;
    @Mock
    private PedidoRepository pedidoRepository;
    @Mock
    private CompraRepository compraRepository;
    @Mock
    private ItemPedidoRepository itemRepository;
    @Mock
    private PecaCompraService pecaCompraService;
    @Mock
    private LojaService lojaService;
    @Mock
    private GatewayPagamento gateway;

    private PagamentoService service;

    @BeforeEach
    void preparar() {
        AppProperties props = new AppProperties("https://front.test/", true, null, null, null, null, null);
        service = new PagamentoService(pagamentoRepository, pedidoRepository, compraRepository, itemRepository,
                pecaCompraService, lojaService, gateway, props);
        lenient().when(gateway.provedor()).thenReturn(ProvedorPagamento.MERCADO_PAGO);
        lenient().when(lojaService.idDaLoja(DONO_DA_LOJA)).thenReturn(Optional.of(ID_LOJA));
        lenient().when(pagamentoRepository.save(any(Pagamento.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // ----- Iniciar -----

    @Test
    @DisplayName("Pedido aceito: cria a cobranca com os itens, a soma e a volta para o pedido")
    void iniciarCriaCobranca() {
        temPedido(StatusPedido.ACEITO);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.empty());
        when(itemRepository.findByIdPedidoOrderByIdAsc(ID_PEDIDO)).thenReturn(List.of(
                new ItemPedido(ID_PEDIDO, 10L, 2, new BigDecimal("100.00")),
                new ItemPedido(ID_PEDIDO, 11L, 1, new BigDecimal("50.50"))));
        when(pecaCompraService.buscarVarias(anyCollection())).thenReturn(Map.of(
                10L, peca(10L, "Alternador Bosch"), 11L, peca(11L, "Correia")));
        when(lojaService.resumos(anyCollection())).thenReturn(Map.of(ID_LOJA,
                new LojaResumoResponse(ID_LOJA, "MGA Peças", true, true, false, true)));
        when(gateway.criar(any())).thenReturn(new CobrancaCriada("ORDTST01ABC", "https://mp.test/checkout?order_id=ORDTST01ABC"));

        PagamentoResponse resposta = service.iniciar(COMPRADOR, ID_PEDIDO);

        ArgumentCaptor<NovaCobranca> cobranca = ArgumentCaptor.forClass(NovaCobranca.class);
        verify(gateway).criar(cobranca.capture());
        assertThat(cobranca.getValue().referencia()).isEqualTo("pedido-12");
        assertThat(cobranca.getValue().valor()).isEqualByComparingTo("250.50");
        assertThat(cobranca.getValue().itens()).extracting(GatewayPagamento.Item::titulo)
                .containsExactly("Alternador Bosch", "Correia");
        assertThat(cobranca.getValue().descricao()).isEqualTo("Pedido BP-12 • MGA Peças");
        assertThat(cobranca.getValue().urlRetorno())
                .isEqualTo("https://front.test/pages/compra/detalhe-pedido.html?id=12");

        assertThat(resposta.status()).isEqualTo(StatusPagamento.PENDENTE);
        assertThat(resposta.urlCheckout()).isEqualTo("https://mp.test/checkout?order_id=ORDTST01ABC");
        assertThat(resposta.valor()).isEqualByComparingTo("250.50");

        ArgumentCaptor<Pagamento> salvo = ArgumentCaptor.forClass(Pagamento.class);
        verify(pagamentoRepository).save(salvo.capture());
        assertThat(salvo.getValue().getIdTransacaoExterna()).isEqualTo("ORDTST01ABC");
        assertThat(salvo.getValue().getProvedor()).isEqualTo(ProvedorPagamento.MERCADO_PAGO);
        assertThat(salvo.getValue().getCriadoEm()).isNotNull();
    }

    @Test
    @DisplayName("Aguardando aceite: ja pode pagar, porque o estoque foi reservado na compra")
    void iniciarAntesDoAceite() {
        temPedido(StatusPedido.AGUARDANDO_ACEITE);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.empty());
        when(itemRepository.findByIdPedidoOrderByIdAsc(ID_PEDIDO))
                .thenReturn(List.of(new ItemPedido(ID_PEDIDO, 10L, 1, new BigDecimal("80.00"))));
        when(pecaCompraService.buscarVarias(anyCollection())).thenReturn(Map.of(10L, peca(10L, "Filtro")));
        when(lojaService.resumos(anyCollection())).thenReturn(Map.of());
        when(gateway.criar(any())).thenReturn(new CobrancaCriada("ORDTST01ABC", "https://mp.test/checkout"));

        PagamentoResponse resposta = service.iniciar(COMPRADOR, ID_PEDIDO);

        assertThat(resposta.status()).isEqualTo(StatusPagamento.PENDENTE);
        assertThat(resposta.urlCheckout()).isEqualTo("https://mp.test/checkout");
    }

    @Test
    @DisplayName("Passadas 24 h sem aceite: 409 PRAZO_ACEITE_VENCIDO e nada vai ao gateway")
    void iniciarComPrazoVencido() {
        Pedido pedido = pedido(StatusPedido.AGUARDANDO_ACEITE);
        pedido.setDataPedido(LocalDateTime.now().minusHours(25));
        when(pedidoRepository.travar(ID_PEDIDO)).thenReturn(Optional.of(pedido));
        when(compraRepository.findById(ID_COMPRA)).thenReturn(Optional.of(compra()));

        assertThatThrownBy(() -> service.iniciar(COMPRADOR, ID_PEDIDO))
                .isInstanceOf(ConflitoException.class)
                .extracting("codigo").isEqualTo("PRAZO_ACEITE_VENCIDO");
        verify(gateway, never()).criar(any());
    }

    @Test
    @DisplayName("Pedido cancelado ou concluido: 409 STATUS_INVALIDO")
    void iniciarPedidoEncerrado() {
        temPedido(StatusPedido.CANCELADO);

        assertThatThrownBy(() -> service.iniciar(COMPRADOR, ID_PEDIDO))
                .isInstanceOf(ConflitoException.class)
                .extracting("codigo").isEqualTo("STATUS_INVALIDO");
    }

    @Test
    @DisplayName("A loja nao paga o proprio pedido (403); outra pessoa nem ve o pedido (404)")
    void iniciarSoOComprador() {
        temPedido(StatusPedido.ACEITO);

        assertThatThrownBy(() -> service.iniciar(DONO_DA_LOJA, ID_PEDIDO))
                .isInstanceOf(AcessoNegadoException.class);
        assertThatThrownBy(() -> service.iniciar(OUTRA_PESSOA, ID_PEDIDO))
                .isInstanceOf(RecursoNaoEncontradoException.class);
        verify(gateway, never()).criar(any());
    }

    @Test
    @DisplayName("Cobranca pendente: devolve a mesma pagina, sem criar outra")
    void iniciarReaproveitaPendente() {
        temPedido(StatusPedido.EM_PREPARACAO);
        Pagamento pendente = pagamento(StatusPagamento.PENDENTE);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.of(pendente));
        when(gateway.consultar("ORDTST01ABC")).thenReturn(situacao("pedido-12", StatusPagamento.PENDENTE, null));

        PagamentoResponse resposta = service.iniciar(COMPRADOR, ID_PEDIDO);

        assertThat(resposta.urlCheckout()).isEqualTo("https://mp.test/checkout");
        verify(gateway, never()).criar(any());
    }

    @Test
    @DisplayName("Ja aprovado no Mercado Pago: grava o aprovado e responde 409 PEDIDO_JA_PAGO")
    void iniciarJaPago() {
        temPedido(StatusPedido.ACEITO);
        Pagamento pendente = pagamento(StatusPagamento.PENDENTE);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.of(pendente));
        when(gateway.consultar("ORDTST01ABC"))
                .thenReturn(situacao("pedido-12", StatusPagamento.APROVADO, MetodoPagamentoOnline.CARTAO_CREDITO));

        assertThatThrownBy(() -> service.iniciar(COMPRADOR, ID_PEDIDO))
                .isInstanceOf(ConflitoException.class)
                .extracting("codigo").isEqualTo("PEDIDO_JA_PAGO");
        assertThat(pendente.getStatus()).isEqualTo(StatusPagamento.APROVADO);
        assertThat(pendente.getMetodo()).isEqualTo(MetodoPagamentoOnline.CARTAO_CREDITO);
        assertThat(pendente.getDataPagamento()).isNotNull();
        verify(pagamentoRepository).save(pendente);
        verify(gateway, never()).criar(any());
    }

    @Test
    @DisplayName("Depois de recusado, nova tentativa usa a mesma linha com outra transacao")
    void iniciarDepoisDeRecusado() {
        temPedido(StatusPedido.ACEITO);
        Pagamento recusado = pagamento(StatusPagamento.RECUSADO);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.of(recusado));
        when(itemRepository.findByIdPedidoOrderByIdAsc(ID_PEDIDO))
                .thenReturn(List.of(new ItemPedido(ID_PEDIDO, 10L, 1, new BigDecimal("80.00"))));
        when(pecaCompraService.buscarVarias(anyCollection())).thenReturn(Map.of(10L, peca(10L, "Filtro")));
        when(lojaService.resumos(anyCollection())).thenReturn(Map.of());
        when(gateway.criar(any())).thenReturn(new CobrancaCriada("ORDTST02XYZ", "https://mp.test/nova"));

        PagamentoResponse resposta = service.iniciar(COMPRADOR, ID_PEDIDO);

        assertThat(resposta.status()).isEqualTo(StatusPagamento.PENDENTE);
        assertThat(recusado.getIdTransacaoExterna()).isEqualTo("ORDTST02XYZ");
        assertThat(recusado.getValor()).isEqualByComparingTo("80.00");
        verify(gateway, never()).consultar(any());
    }

    // ----- Consultar -----

    @Test
    @DisplayName("A loja ve o pagamento aprovado, sem o link de pagamento")
    void obterPelaLoja() {
        temPedidoSemTrava(StatusPedido.ACEITO);
        Pagamento pendente = pagamento(StatusPagamento.PENDENTE);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.of(pendente));
        when(gateway.consultar("ORDTST01ABC"))
                .thenReturn(situacao("pedido-12", StatusPagamento.APROVADO, MetodoPagamentoOnline.PIX));

        PagamentoResponse resposta = service.obter(DONO_DA_LOJA, ID_PEDIDO);

        assertThat(resposta.status()).isEqualTo(StatusPagamento.APROVADO);
        assertThat(resposta.metodo()).isEqualTo(MetodoPagamentoOnline.PIX);
        assertThat(resposta.urlCheckout()).isNull();
        assertThat(resposta.dataPagamento()).isNotNull();
    }

    @Test
    @DisplayName("Mercado Pago fora do ar: o pagamento continua como estava, sem erro")
    void obterComGatewayFora() {
        temPedidoSemTrava(StatusPedido.ACEITO);
        Pagamento pendente = pagamento(StatusPagamento.PENDENTE);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.of(pendente));
        when(gateway.consultar("ORDTST01ABC")).thenThrow(ServicoExternoException.indisponivel("fora"));

        PagamentoResponse resposta = service.obter(COMPRADOR, ID_PEDIDO);

        assertThat(resposta.status()).isEqualTo(StatusPagamento.PENDENTE);
        assertThat(resposta.urlCheckout()).isEqualTo("https://mp.test/checkout");
        verify(pagamentoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Pedido sem pagamento pela plataforma: 404")
    void obterSemPagamento() {
        temPedidoSemTrava(StatusPedido.ACEITO);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.obter(COMPRADOR, ID_PEDIDO))
                .isInstanceOf(RecursoNaoEncontradoException.class)
                .hasMessage("Este pedido ainda não foi pago pela plataforma.");
    }

    // ----- Webhook -----

    @Test
    @DisplayName("Notificacao: le a order no gateway e aprova o pagamento")
    void notificacaoAprova() {
        Pagamento pendente = pagamento(StatusPagamento.PENDENTE);
        when(pagamentoRepository.findByIdTransacaoExterna("ORDTST01ABC")).thenReturn(Optional.of(pendente));
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(pedido(StatusPedido.ACEITO)));
        when(gateway.consultar("ORDTST01ABC"))
                .thenReturn(situacao("pedido-12", StatusPagamento.APROVADO, MetodoPagamentoOnline.PIX));

        service.receberNotificacao("ORDTST01ABC");

        assertThat(pendente.getStatus()).isEqualTo(StatusPagamento.APROVADO);
        verify(pagamentoRepository).save(pendente);
    }

    @Test
    @DisplayName("Notificacao de order de outro pedido nao muda nada")
    void notificacaoComReferenciaErrada() {
        Pagamento pendente = pagamento(StatusPagamento.PENDENTE);
        when(pagamentoRepository.findByIdTransacaoExterna("ORDTST01ABC")).thenReturn(Optional.of(pendente));
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(pedido(StatusPedido.ACEITO)));
        when(gateway.consultar("ORDTST01ABC"))
                .thenReturn(situacao("pedido-99", StatusPagamento.APROVADO, MetodoPagamentoOnline.PIX));

        service.receberNotificacao("ORDTST01ABC");

        assertThat(pendente.getStatus()).isEqualTo(StatusPagamento.PENDENTE);
        verify(pagamentoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Notificacao de transacao desconhecida e ignorada")
    void notificacaoDesconhecida() {
        when(pagamentoRepository.findByIdTransacaoExterna("ORDXXX")).thenReturn(Optional.empty());

        service.receberNotificacao("ORDXXX");

        verify(gateway, never()).consultar(any());
    }

    // ----- Pedido sem venda: cancelar ou estornar -----

    @Test
    @DisplayName("Pedido pago recusado: estorna no gateway e grava ESTORNADO")
    void encerrarPagoEstorna() {
        Pagamento aprovado = pagamento(StatusPagamento.APROVADO);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.of(aprovado));
        when(gateway.consultar("ORDTST01ABC")).thenReturn(situacao("pedido-12", StatusPagamento.ESTORNADO, null));

        service.encerrarPedidoSemVenda(pedido(StatusPedido.RECUSADO));

        verify(gateway).estornar("ORDTST01ABC");
        verify(gateway, never()).cancelar(any());
        assertThat(aprovado.getStatus()).isEqualTo(StatusPagamento.ESTORNADO);
        verify(pagamentoRepository).save(aprovado);
    }

    @Test
    @DisplayName("Cobranca ainda pendente: cancela no gateway e nao estorna")
    void encerrarPendenteCancela() {
        Pagamento pendente = pagamento(StatusPagamento.PENDENTE);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.of(pendente));
        when(gateway.consultar("ORDTST01ABC")).thenReturn(situacao("pedido-12", StatusPagamento.CANCELADO, null));

        service.encerrarPedidoSemVenda(pedido(StatusPedido.CANCELADO));

        verify(gateway).cancelar("ORDTST01ABC");
        verify(gateway, never()).estornar(any());
        assertThat(pendente.getStatus()).isEqualTo(StatusPagamento.CANCELADO);
    }

    @Test
    @DisplayName("Pendente que foi pago no meio do caminho: a consulta mostra aprovado e estorna")
    void encerrarPendenteQueFoiPago() {
        Pagamento pendente = pagamento(StatusPagamento.PENDENTE);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.of(pendente));
        when(gateway.consultar("ORDTST01ABC"))
                .thenReturn(situacao("pedido-12", StatusPagamento.APROVADO, MetodoPagamentoOnline.PIX))
                .thenReturn(situacao("pedido-12", StatusPagamento.ESTORNADO, MetodoPagamentoOnline.PIX));

        service.encerrarPedidoSemVenda(pedido(StatusPedido.RECUSADO));

        verify(gateway).cancelar("ORDTST01ABC");
        verify(gateway).estornar("ORDTST01ABC");
        assertThat(pendente.getStatus()).isEqualTo(StatusPagamento.ESTORNADO);
    }

    @Test
    @DisplayName("Estorno falha: 503 e o pagamento continua aprovado (a recusa e desfeita)")
    void encerrarComEstornoFalhando() {
        Pagamento aprovado = pagamento(StatusPagamento.APROVADO);
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.of(aprovado));
        doThrow(ServicoExternoException.indisponivel("fora")).when(gateway).estornar("ORDTST01ABC");

        assertThatThrownBy(() -> service.encerrarPedidoSemVenda(pedido(StatusPedido.RECUSADO)))
                .isInstanceOf(ServicoExternoException.class)
                .hasMessageContaining("devolver o pagamento");
        assertThat(aprovado.getStatus()).isEqualTo(StatusPagamento.APROVADO);
    }

    @Test
    @DisplayName("Pedido sem pagamento pela plataforma: nada vai ao gateway")
    void encerrarSemPagamento() {
        when(pagamentoRepository.findByIdPedido(ID_PEDIDO)).thenReturn(Optional.empty());

        service.encerrarPedidoSemVenda(pedido(StatusPedido.CANCELADO));

        verify(gateway, never()).estornar(any());
        verify(gateway, never()).cancelar(any());
    }

    @Test
    @DisplayName("Aviso do Webhook de pagamento aprovado de pedido ja cancelado: estorna na hora")
    void notificacaoDePedidoCanceladoEstorna() {
        Pagamento pendente = pagamento(StatusPagamento.PENDENTE);
        when(pagamentoRepository.findByIdTransacaoExterna("ORDTST01ABC")).thenReturn(Optional.of(pendente));
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(pedido(StatusPedido.CANCELADO)));
        when(gateway.consultar("ORDTST01ABC"))
                .thenReturn(situacao("pedido-12", StatusPagamento.APROVADO, MetodoPagamentoOnline.PIX))
                .thenReturn(situacao("pedido-12", StatusPagamento.ESTORNADO, MetodoPagamentoOnline.PIX));

        service.receberNotificacao("ORDTST01ABC");

        verify(gateway).estornar("ORDTST01ABC");
        assertThat(pendente.getStatus()).isEqualTo(StatusPagamento.ESTORNADO);
    }

    @Test
    @DisplayName("Tarefa periodica estorna o aprovado que ficou para tras")
    void estornarPendentes() {
        Pagamento aprovado = pagamento(StatusPagamento.APROVADO);
        when(pagamentoRepository.findPorStatusEStatusDoPedido(any(), anyCollection())).thenReturn(List.of(aprovado));
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(pedido(StatusPedido.RECUSADO)));
        when(gateway.consultar("ORDTST01ABC")).thenThrow(ServicoExternoException.indisponivel("fora"));

        int estornados = service.estornarPendentes();

        assertThat(estornados).isEqualTo(1);
        verify(gateway).estornar("ORDTST01ABC");
        assertThat(aprovado.getStatus()).as("o estorno foi aceito; a consulta pode falhar").isEqualTo(StatusPagamento.ESTORNADO);
    }

    // ----- Apoio -----

    private void temPedido(StatusPedido status) {
        when(pedidoRepository.travar(ID_PEDIDO)).thenReturn(Optional.of(pedido(status)));
        when(compraRepository.findById(ID_COMPRA)).thenReturn(Optional.of(compra()));
    }

    private void temPedidoSemTrava(StatusPedido status) {
        when(pedidoRepository.findById(ID_PEDIDO)).thenReturn(Optional.of(pedido(status)));
        when(compraRepository.findById(ID_COMPRA)).thenReturn(Optional.of(compra()));
    }

    private static Pedido pedido(StatusPedido status) {
        Pedido p = new Pedido();
        p.setId(ID_PEDIDO);
        p.setIdCompra(ID_COMPRA);
        p.setIdLoja(ID_LOJA);
        p.setStatus(status);
        return p;
    }

    private static Compra compra() {
        Compra c = new Compra();
        c.setId(ID_COMPRA);
        c.setIdComprador(COMPRADOR);
        return c;
    }

    private static Pagamento pagamento(StatusPagamento status) {
        Pagamento p = new Pagamento();
        p.setIdPedido(ID_PEDIDO);
        p.setProvedor(ProvedorPagamento.MERCADO_PAGO);
        p.setStatus(status);
        p.setValor(new BigDecimal("250.50"));
        p.setIdTransacaoExterna("ORDTST01ABC");
        p.setUrlCheckout("https://mp.test/checkout");
        return p;
    }

    private static SituacaoCobranca situacao(String referencia, StatusPagamento status, MetodoPagamentoOnline metodo) {
        return new SituacaoCobranca("ORDTST01ABC", referencia, status, metodo);
    }

    private static PecaParaCompra peca(Long id, String titulo) {
        return new PecaParaCompra(id, ID_LOJA, titulo, "OEM" + id, "SKU" + id, "Marca", null,
                new BigDecimal("100.00"), 5, true, 0, true);
    }
}
