package br.com.buscapeca.buscapecaapi.pedido.enums;

/**
 * Quem processou o pagamento (V17). SIMULADO e usado quando a API roda sem as credenciais
 * do Mercado Pago (desenvolvimento local): o pagamento e aprovado na volta, sem cobrar nada.
 */
public enum ProvedorPagamento {
    MERCADO_PAGO,
    SIMULADO
}
