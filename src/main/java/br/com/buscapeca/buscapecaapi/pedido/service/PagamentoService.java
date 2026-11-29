package br.com.buscapeca.buscapecaapi.pedido.service;

import br.com.buscapeca.buscapecaapi.compartilhado.excecao.AcessoNegadoException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.ConflitoException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.RecursoNaoEncontradoException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.ServicoExternoException;
import br.com.buscapeca.buscapecaapi.config.AppProperties;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento.CobrancaCriada;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento.Item;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento.NovaCobranca;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento.SituacaoCobranca;
import br.com.buscapeca.buscapecaapi.loja.dto.LojaResumoResponse;
import br.com.buscapeca.buscapecaapi.loja.service.LojaService;
import br.com.buscapeca.buscapecaapi.pedido.dto.PagamentoResponse;
import br.com.buscapeca.buscapecaapi.pedido.entity.Pagamento;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Pagamento online do pedido (ADR-016, revisa o ADR-008; DER: PEDIDO 0..1 PAGAMENTO).
 *
 * O comprador paga depois que a loja aceita: recusa e cancelamento acontecem antes, entao a
 * plataforma nao precisa estornar nada. Pagar pela plataforma e opcional; sem pagamento, o
 * pedido segue combinado com a loja, como antes.
 *
 * O status so muda depois de ler a cobranca no gateway (fonte da verdade): na notificacao do
 * Webhook e quando alguem abre o pagamento ainda pendente (caso o aviso nao tenha chegado).
 */
@Service
public class PagamentoService {

    private static final Logger log = LoggerFactory.getLogger(PagamentoService.class);

    /** Depois do aceite e antes de concluir (ADR-009). */
    static final Set<StatusPedido> PODE_PAGAR = EnumSet.of(StatusPedido.ACEITO, StatusPedido.EM_PREPARACAO,
            StatusPedido.PRONTO_RETIRADA, StatusPedido.EM_ENTREGA);

    private static final Set<StatusPagamento> AINDA_ABERTO = EnumSet.of(StatusPagamento.PENDENTE,
            StatusPagamento.EM_ANALISE);

    private final PagamentoRepository pagamentoRepository;
    private final PedidoRepository pedidoRepository;
    private final CompraRepository compraRepository;
    private final ItemPedidoRepository itemRepository;
    private final PecaCompraService pecaCompraService;
    private final LojaService lojaService;
    private final GatewayPagamento gateway;
    private final AppProperties props;

    public PagamentoService(PagamentoRepository pagamentoRepository, PedidoRepository pedidoRepository,
                            CompraRepository compraRepository, ItemPedidoRepository itemRepository,
                            PecaCompraService pecaCompraService, LojaService lojaService,
                            GatewayPagamento gateway, AppProperties props) {
        this.pagamentoRepository = pagamentoRepository;
        this.pedidoRepository = pedidoRepository;
        this.compraRepository = compraRepository;
        this.itemRepository = itemRepository;
        this.pecaCompraService = pecaCompraService;
        this.lojaService = lojaService;
        this.gateway = gateway;
        this.props = props;
    }

    /**
     * Comprador pede para pagar: cria a cobranca no gateway e devolve a pagina de pagamento.
     * Se ja existe uma cobranca pendente, devolve a mesma (clicar duas vezes nao cobra duas).
     * noRollbackFor: se a consulta descobrir que ja foi pago, o 409 nao desfaz essa atualizacao.
     */
    @Transactional(noRollbackFor = ConflitoException.class)
    public PagamentoResponse iniciar(Long idUsuario, Long idPedido) {
        Pedido pedido = pedidoRepository.travar(idPedido).orElseThrow(PagamentoService::pedidoNaoEncontrado);
        Compra compra = compraDo(pedido);
        if (!ehComprador(idUsuario, compra)) {
            if (ehLoja(idUsuario, pedido)) {
                throw new AcessoNegadoException("Só quem fez o pedido pode pagá-lo.");
            }
            throw pedidoNaoEncontrado();
        }
        if (!PODE_PAGAR.contains(pedido.getStatus())) {
            if (pedido.getStatus() == StatusPedido.AGUARDANDO_ACEITE) {
                throw new ConflitoException("AGUARDANDO_ACEITE",
                        "O pagamento fica disponível depois que a loja aceitar o pedido.");
            }
            throw new ConflitoException("STATUS_INVALIDO", "Este pedido não pode mais ser pago pela plataforma.");
        }

        Optional<Pagamento> existente = pagamentoRepository.findByIdPedido(idPedido);
        if (existente.isPresent()) {
            Pagamento atual = existente.get();
            atualizarPeloGateway(atual, pedido);
            switch (atual.getStatus()) {
                case APROVADO -> throw new ConflitoException("PEDIDO_JA_PAGO", "Este pedido já foi pago.");
                case EM_ANALISE -> throw new ConflitoException("PAGAMENTO_EM_ANALISE",
                        "O pagamento deste pedido está em análise no Mercado Pago. Aguarde a confirmação.");
                case PENDENTE -> {
                    if (atual.getUrlCheckout() != null && atual.getProvedor() == gateway.provedor()) {
                        return resposta(atual, true);
                    }
                }
                default -> {
                    // RECUSADO, CANCELADO ou ESTORNADO: nova tentativa na mesma linha
                }
            }
        }

        NovaCobranca nova = montarCobranca(pedido);
        CobrancaCriada criada = gateway.criar(nova);

        Pagamento pagamento = existente.orElseGet(() -> {
            Pagamento p = new Pagamento();
            p.setIdPedido(pedido.getId());
            p.setCriadoEm(LocalDateTime.now());
            return p;
        });
        pagamento.setProvedor(gateway.provedor());
        pagamento.setValor(nova.valor());
        pagamento.setStatus(StatusPagamento.PENDENTE);
        pagamento.setMetodo(null);
        pagamento.setDataPagamento(null);
        pagamento.setIdTransacaoExterna(criada.idTransacao());
        pagamento.setUrlCheckout(criada.urlCheckout());
        return resposta(pagamentoRepository.save(pagamento), true);
    }

    /** Comprador ou loja do pedido veem o pagamento. Pendente: confere no gateway antes. */
    @Transactional
    public PagamentoResponse obter(Long idUsuario, Long idPedido) {
        Pedido pedido = pedidoRepository.findById(idPedido).orElseThrow(PagamentoService::pedidoNaoEncontrado);
        Compra compra = compraDo(pedido);
        boolean comprador = ehComprador(idUsuario, compra);
        if (!comprador && !ehLoja(idUsuario, pedido)) {
            throw pedidoNaoEncontrado();
        }
        Pagamento pagamento = pagamentoRepository.findByIdPedido(idPedido)
                .orElseThrow(() -> new RecursoNaoEncontradoException(
                        "Este pedido ainda não foi pago pela plataforma."));
        atualizarPeloGateway(pagamento, pedido);
        return resposta(pagamento, comprador);
    }

    /** Aviso do Webhook: le a cobranca no gateway e atualiza. Id desconhecido: ignora. */
    @Transactional
    public void receberNotificacao(String idTransacao) {
        if (idTransacao == null || idTransacao.isBlank()) {
            return;
        }
        Optional<Pagamento> pagamento = pagamentoRepository.findByIdTransacaoExterna(idTransacao.trim());
        if (pagamento.isEmpty()) {
            log.info("Notificação de pagamento para transação desconhecida: {}", idTransacao);
            return;
        }
        Pagamento p = pagamento.get();
        pedidoRepository.findById(p.getIdPedido()).ifPresent(pedido -> atualizarPeloGateway(p, pedido));
    }

    // ----- Apoio -----

    /**
     * Le a cobranca no gateway e grava o novo status. So vale se a cobranca for deste pedido
     * (referencia "pedido-{id}"). Se o gateway estiver fora, mantem o status atual.
     */
    private void atualizarPeloGateway(Pagamento pagamento, Pedido pedido) {
        if (!AINDA_ABERTO.contains(pagamento.getStatus()) || pagamento.getIdTransacaoExterna() == null
                || pagamento.getProvedor() != gateway.provedor()) {
            return;
        }
        SituacaoCobranca situacao;
        try {
            situacao = gateway.consultar(pagamento.getIdTransacaoExterna());
        } catch (ServicoExternoException e) {
            log.warn("Pagamento do pedido {} sem atualização agora: {}", pedido.getId(), e.getMessage());
            return;
        }
        if (situacao.referencia() != null && !referencia(pedido).equals(situacao.referencia())) {
            log.warn("Transação {} com referência {} não pertence ao pedido {}.",
                    pagamento.getIdTransacaoExterna(), situacao.referencia(), pedido.getId());
            return;
        }
        if (situacao.status() == pagamento.getStatus() && situacao.metodo() == pagamento.getMetodo()) {
            return;
        }
        pagamento.setStatus(situacao.status());
        if (situacao.metodo() != null) {
            pagamento.setMetodo(situacao.metodo());
        }
        if (situacao.status() == StatusPagamento.APROVADO && pagamento.getDataPagamento() == null) {
            pagamento.setDataPagamento(LocalDateTime.now());
        }
        pagamentoRepository.save(pagamento);
    }

    /** Um item por linha do pedido; o valor e a soma dos itens (frete combinado com a loja). */
    private NovaCobranca montarCobranca(Pedido pedido) {
        List<ItemPedido> linhas = itemRepository.findByIdPedidoOrderByIdAsc(pedido.getId());
        Set<Long> idsPeca = new LinkedHashSet<>();
        linhas.forEach(l -> idsPeca.add(l.getIdPeca()));
        Map<Long, PecaParaCompra> pecas = pecaCompraService.buscarVarias(idsPeca);

        List<Item> itens = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (ItemPedido linha : linhas) {
            PecaParaCompra peca = pecas.get(linha.getIdPeca());
            String titulo = peca == null ? "Peça " + linha.getIdPeca() : peca.titulo();
            itens.add(new Item(titulo, linha.getQuantidade(), linha.getPrecoUnitario()));
            total = total.add(linha.getPrecoUnitario().multiply(BigDecimal.valueOf(linha.getQuantidade())));
        }
        LojaResumoResponse loja = lojaService.resumos(Set.of(pedido.getIdLoja())).get(pedido.getIdLoja());
        String descricao = "Pedido BP-" + pedido.getId() + (loja == null ? "" : " • " + loja.nomeLoja());
        String urlRetorno = baseDoFront() + "/pages/compra/detalhe-pedido.html?id=" + pedido.getId();
        return new NovaCobranca(referencia(pedido), descricao, total, itens, urlRetorno, UUID.randomUUID().toString());
    }

    private String baseDoFront() {
        String origem = props.frontOrigem() == null ? "" : props.frontOrigem().trim();
        return origem.endsWith("/") ? origem.substring(0, origem.length() - 1) : origem;
    }

    static String referencia(Pedido pedido) {
        return "pedido-" + pedido.getId();
    }

    private boolean ehComprador(Long idUsuario, Compra compra) {
        return compra.getIdComprador().equals(idUsuario);
    }

    private boolean ehLoja(Long idUsuario, Pedido pedido) {
        return lojaService.idDaLoja(idUsuario).filter(id -> id.equals(pedido.getIdLoja())).isPresent();
    }

    private Compra compraDo(Pedido pedido) {
        return compraRepository.findById(pedido.getIdCompra()).orElseThrow(PagamentoService::pedidoNaoEncontrado);
    }

    private static PagamentoResponse resposta(Pagamento p, boolean paraComprador) {
        String url = paraComprador && p.getStatus() == StatusPagamento.PENDENTE ? p.getUrlCheckout() : null;
        return new PagamentoResponse(p.getIdPedido(), p.getProvedor(), p.getStatus(), p.getMetodo(), p.getValor(),
                url, p.getDataPagamento());
    }

    private static RecursoNaoEncontradoException pedidoNaoEncontrado() {
        return new RecursoNaoEncontradoException("Pedido não encontrado.");
    }
}
