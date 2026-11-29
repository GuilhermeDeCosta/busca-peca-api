package br.com.buscapeca.buscapecaapi.pedido.enums;

/**
 * Situacao do pagamento do pedido (V17, ADR-016). PENDENTE ate o comprador pagar na pagina
 * do Mercado Pago; RECUSADO e CANCELADO deixam tentar de novo.
 */
public enum StatusPagamento {
    PENDENTE,
    EM_ANALISE,
    APROVADO,
    RECUSADO,
    CANCELADO,
    ESTORNADO
}
