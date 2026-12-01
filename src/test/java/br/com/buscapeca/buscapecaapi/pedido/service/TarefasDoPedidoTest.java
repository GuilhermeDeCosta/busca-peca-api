package br.com.buscapeca.buscapecaapi.pedido.service;

import br.com.buscapeca.buscapecaapi.compartilhado.excecao.ServicoExternoException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Tarefa periodica do prazo de aceite (ADR-016 revisado). */
@ExtendWith(MockitoExtension.class)
class TarefasDoPedidoTest {

    @Mock
    private PedidoService pedidoService;

    @Mock
    private PagamentoService pagamentoService;

    @InjectMocks
    private TarefasDoPedido tarefas;

    @Test
    @DisplayName("Cancela cada pedido vencido; um com erro nao impede os outros")
    void cancelaCadaPedidoVencido() {
        LocalDateTime agora = LocalDateTime.of(2026, 12, 1, 10, 0);
        when(pedidoService.pedidosComPrazoDeAceiteVencido(agora)).thenReturn(List.of(1L, 2L, 3L));
        when(pedidoService.cancelarPorPrazo(1L, agora)).thenReturn(true);
        when(pedidoService.cancelarPorPrazo(2L, agora)).thenThrow(ServicoExternoException.indisponivel("fora"));
        when(pedidoService.cancelarPorPrazo(3L, agora)).thenReturn(true);

        int cancelados = tarefas.cancelarPedidosSemAceite(agora);

        assertThat(cancelados).isEqualTo(2);
        verify(pedidoService).cancelarPorPrazo(3L, agora);
    }

    @Test
    @DisplayName("Depois dos cancelamentos, tenta os estornos que ficaram para tras")
    void executarTentaEstornos() {
        when(pedidoService.pedidosComPrazoDeAceiteVencido(org.mockito.ArgumentMatchers.any())).thenReturn(List.of());

        tarefas.executar();

        verify(pagamentoService).estornarPendentes();
    }
}
