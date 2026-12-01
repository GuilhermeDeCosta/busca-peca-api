package br.com.buscapeca.buscapecaapi.integracao.pagamento;

import br.com.buscapeca.buscapecaapi.pedido.enums.MetodoPagamentoOnline;
import br.com.buscapeca.buscapecaapi.pedido.enums.ProvedorPagamento;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPagamento;

import java.math.BigDecimal;
import java.util.List;

/**
 * Gateway de pagamento atras de uma interface (ADR-012, ADR-016 revisado). Hoje: Mercado Pago
 * (Checkout Pro, API de Orders) ou o simulado, quando a API roda sem credenciais.
 * Trocar de provedor e escrever outra implementacao.
 *
 * Falhas viram ServicoExternoException (504 ou 503): a tela oferece a alternativa manual,
 * combinar o pagamento com a loja, como antes do ADR-016.
 */
public interface GatewayPagamento {

    ProvedorPagamento provedor();

    /** Cria a cobranca e devolve a pagina onde o comprador paga. */
    CobrancaCriada criar(NovaCobranca cobranca);

    /** Situacao atual da cobranca, sempre lida do provedor (fonte da verdade). */
    SituacaoCobranca consultar(String idTransacao);

    /**
     * Cancela uma cobranca que ainda nao foi paga (pedido recusado ou cancelado antes do
     * pagamento). Se ela ja foi paga ou encerrada, nao faz nada: a consulta seguinte diz o
     * que aconteceu e, se foi paga, o pagamento e estornado.
     */
    void cancelar(String idTransacao);

    /**
     * Devolve todo o valor de uma cobranca paga (pedido pago que a loja recusou, que o
     * comprador cancelou ou que passou do prazo de aceite). Repetir nao estorna duas vezes.
     */
    void estornar(String idTransacao);

    /**
     * @param referencia   identifica o pedido no provedor ("pedido-12"); volta na consulta
     * @param valor        soma dos itens; frete continua combinado com a loja
     * @param urlRetorno   pagina do pedido no front, para onde o comprador volta
     * @param chaveIdempotencia evita duas cobrancas se a mesma tentativa for repetida
     */
    record NovaCobranca(String referencia, String descricao, BigDecimal valor, List<Item> itens,
                        String urlRetorno, String chaveIdempotencia) {
    }

    record Item(String titulo, int quantidade, BigDecimal precoUnitario) {
    }

    record CobrancaCriada(String idTransacao, String urlCheckout) {
    }

    record SituacaoCobranca(String idTransacao, String referencia, StatusPagamento status,
                            MetodoPagamentoOnline metodo) {
    }
}
