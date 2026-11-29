package br.com.buscapeca.buscapecaapi.pedido.dto;

import br.com.buscapeca.buscapecaapi.pedido.enums.MetodoPagamentoOnline;
import br.com.buscapeca.buscapecaapi.pedido.enums.ProvedorPagamento;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPagamento;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Pagamento do pedido para a tela (ADR-016). urlCheckout so vai para o comprador e so
 * enquanto o pagamento esta PENDENTE: e o endereco da pagina do Mercado Pago.
 */
public record PagamentoResponse(
        Long idPedido,
        ProvedorPagamento provedor,
        StatusPagamento status,
        MetodoPagamentoOnline metodo,
        BigDecimal valor,
        String urlCheckout,
        LocalDateTime dataPagamento
) {
}
