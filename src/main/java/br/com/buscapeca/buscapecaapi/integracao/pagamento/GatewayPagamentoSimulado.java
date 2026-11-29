package br.com.buscapeca.buscapecaapi.integracao.pagamento;

import br.com.buscapeca.buscapecaapi.pedido.enums.MetodoPagamentoOnline;
import br.com.buscapeca.buscapecaapi.pedido.enums.ProvedorPagamento;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPagamento;

import java.util.UUID;

/**
 * Gateway simulado (ADR-016), usado quando a API roda sem MP_ACCESS_TOKEN, como no
 * desenvolvimento local. Nada e cobrado: a "pagina de pagamento" e a propria pagina do
 * pedido, e a consulta responde aprovado (PIX).
 *
 * A referencia vai dentro do id ("SIM-pedido-12-1a2b3c4d") para a consulta devolve-la sem
 * guardar nada em memoria.
 */
public class GatewayPagamentoSimulado implements GatewayPagamento {

    private static final String PREFIXO = "SIM-";

    @Override
    public ProvedorPagamento provedor() {
        return ProvedorPagamento.SIMULADO;
    }

    @Override
    public CobrancaCriada criar(NovaCobranca cobranca) {
        String id = PREFIXO + cobranca.referencia() + "-" + UUID.randomUUID().toString().substring(0, 8);
        String separador = cobranca.urlRetorno().contains("?") ? "&" : "?";
        return new CobrancaCriada(id, cobranca.urlRetorno() + separador + "pagamento=simulado");
    }

    @Override
    public SituacaoCobranca consultar(String idTransacao) {
        String referencia = null;
        if (idTransacao != null && idTransacao.startsWith(PREFIXO) && idTransacao.lastIndexOf('-') > PREFIXO.length()) {
            referencia = idTransacao.substring(PREFIXO.length(), idTransacao.lastIndexOf('-'));
        }
        return new SituacaoCobranca(idTransacao, referencia, StatusPagamento.APROVADO, MetodoPagamentoOnline.PIX);
    }
}
