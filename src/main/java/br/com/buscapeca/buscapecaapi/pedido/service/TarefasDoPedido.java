package br.com.buscapeca.buscapecaapi.pedido.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Tarefa periodica do pedido (ADR-016 revisado), a cada 10 minutos por padrao:
 * 1. cancela os pedidos que aguardam aceite ha 24 horas ou mais (estoque de volta e, se pago,
 *    estorno), cada um na sua propria transacao;
 * 2. tenta de novo os estornos que falharam (pagamento aprovado de pedido recusado ou cancelado).
 *
 * Intervalo: app.pedido.tarefas-intervalo-ms (padrao 600000). A API roda numa instancia so no
 * Railway; com mais de uma, a linha travada do pedido evita cancelar duas vezes.
 */
@Component
public class TarefasDoPedido {

    private static final Logger log = LoggerFactory.getLogger(TarefasDoPedido.class);

    private final PedidoService pedidoService;
    private final PagamentoService pagamentoService;

    public TarefasDoPedido(PedidoService pedidoService, PagamentoService pagamentoService) {
        this.pedidoService = pedidoService;
        this.pagamentoService = pagamentoService;
    }

    @Scheduled(fixedDelayString = "${app.pedido.tarefas-intervalo-ms:600000}",
            initialDelayString = "${app.pedido.tarefas-inicio-ms:60000}")
    public void executar() {
        cancelarPedidosSemAceite(LocalDateTime.now());
        try {
            int estornados = pagamentoService.estornarPendentes();
            if (estornados > 0) {
                log.info("{} pagamento(s) estornado(s) na tarefa periódica.", estornados);
            }
        } catch (RuntimeException e) {
            log.warn("Estornos pendentes não verificados agora: {}", e.getMessage());
        }
    }

    /** Devolve quantos pedidos foram cancelados. Um pedido com erro nao impede os outros. */
    int cancelarPedidosSemAceite(LocalDateTime agora) {
        int cancelados = 0;
        for (Long idPedido : pedidoService.pedidosComPrazoDeAceiteVencido(agora)) {
            try {
                if (pedidoService.cancelarPorPrazo(idPedido, agora)) {
                    cancelados++;
                }
            } catch (RuntimeException e) {
                log.warn("Pedido {} não cancelado por prazo agora: {}", idPedido, e.getMessage());
            }
        }
        if (cancelados > 0) {
            log.info("{} pedido(s) cancelado(s): a loja não confirmou em 24 horas.", cancelados);
        }
        return cancelados;
    }
}
