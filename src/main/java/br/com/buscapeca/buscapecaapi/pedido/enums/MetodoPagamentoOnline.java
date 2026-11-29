package br.com.buscapeca.buscapecaapi.pedido.enums;

/** Meio que o comprador escolheu na pagina do Mercado Pago (V17). So se sabe depois do pagamento. */
public enum MetodoPagamentoOnline {
    PIX,
    CARTAO_CREDITO,
    CARTAO_DEBITO,
    BOLETO,
    SALDO_MERCADO_PAGO,
    OUTRO
}
