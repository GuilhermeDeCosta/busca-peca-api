package br.com.buscapeca.buscapecaapi.integracao.pagamento;

import br.com.buscapeca.buscapecaapi.pedido.enums.MetodoPagamentoOnline;
import br.com.buscapeca.buscapecaapi.pedido.enums.ProvedorPagamento;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPagamento;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gateway simulado (ADR-016), usado quando a API roda sem MP_ACCESS_TOKEN, como no
 * desenvolvimento local. Nada e cobrado: a "pagina de pagamento" e a propria pagina do
 * pedido, e a consulta responde aprovado (PIX).
 *
 * A referencia vai dentro do id ("SIM-pedido-12-1a2b3c4d") para a consulta devolve-la.
 * Cancelamentos e estornos ficam so em memoria: reiniciar a API volta tudo para aprovado,
 * o que basta para testar o fluxo localmente.
 */
public class GatewayPagamentoSimulado implements GatewayPagamento {

    private static final String PREFIXO = "SIM-";

    private final Map<String, StatusPagamento> encerradas = new ConcurrentHashMap<>();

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
        StatusPagamento status = idTransacao == null ? StatusPagamento.APROVADO
                : encerradas.getOrDefault(idTransacao, StatusPagamento.APROVADO);
        return new SituacaoCobranca(idTransacao, referencia, status, MetodoPagamentoOnline.PIX);
    }

    /** Cobranca que o comprador ainda nao "pagou" (nao voltou para o pedido): passa a cancelada. */
    @Override
    public void cancelar(String idTransacao) {
        if (idTransacao != null) {
            encerradas.putIfAbsent(idTransacao, StatusPagamento.CANCELADO);
        }
    }

    @Override
    public void estornar(String idTransacao) {
        if (idTransacao != null) {
            encerradas.put(idTransacao, StatusPagamento.ESTORNADO);
        }
    }
}
