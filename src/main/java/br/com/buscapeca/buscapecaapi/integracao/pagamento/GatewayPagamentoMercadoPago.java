package br.com.buscapeca.buscapecaapi.integracao.pagamento;

import br.com.buscapeca.buscapecaapi.compartilhado.excecao.ServicoExternoException;
import br.com.buscapeca.buscapecaapi.pedido.enums.MetodoPagamentoOnline;
import br.com.buscapeca.buscapecaapi.pedido.enums.ProvedorPagamento;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPagamento;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mercado Pago, Checkout Pro pela API de Orders (ADR-016). O comprador paga na pagina do
 * Mercado Pago (checkout_url); nenhum dado de cartao passa pela API.
 *
 * POST /v1/orders cria a order; GET /v1/orders/{id} le o status; POST /v1/orders/{id}/cancel
 * cancela uma order ainda nao paga e POST /v1/orders/{id}/refund devolve o valor de uma order
 * paga (corpo vazio = estorno total). O aviso de pagamento chega
 * pelo Webhook (evento "Order"), configurado no painel do Mercado Pago, e a API sempre
 * confirma lendo a order aqui. Tempo limite de 10 s (ADR-012).
 */
public class GatewayPagamentoMercadoPago implements GatewayPagamento {

    private static final Logger log = LoggerFactory.getLogger(GatewayPagamentoMercadoPago.class);
    private static final Duration TEMPO_LIMITE = Duration.ofSeconds(10);
    private static final String MSG_FORA = "O Mercado Pago não respondeu agora. Tente de novo em instantes "
            + "ou combine o pagamento com a loja.";

    private final RestClient http;
    private final String emailPagadorTeste;

    public GatewayPagamentoMercadoPago(String accessToken, String emailPagadorTeste) {
        this(RestClient.builder()
                .baseUrl("https://api.mercadopago.com")
                .requestFactory(fabrica())
                .defaultHeader("Authorization", "Bearer " + accessToken), emailPagadorTeste);
    }

    /** Usado nos testes, com um RestClient.Builder ligado a um servidor falso. */
    GatewayPagamentoMercadoPago(RestClient.Builder builder, String emailPagadorTeste) {
        this.http = builder.build();
        this.emailPagadorTeste = emailPagadorTeste;
    }

    @Override
    public ProvedorPagamento provedor() {
        return ProvedorPagamento.MERCADO_PAGO;
    }

    @Override
    public CobrancaCriada criar(NovaCobranca c) {
        try {
            OrderResposta r = http.post().uri("/v1/orders")
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Idempotency-Key", c.chaveIdempotencia())
                    .body(corpoDaOrder(c, emailPagadorTeste))
                    .retrieve()
                    .body(OrderResposta.class);
            if (r == null || r.id() == null || r.checkoutUrl() == null) {
                throw ServicoExternoException.indisponivel(MSG_FORA);
            }
            return new CobrancaCriada(r.id(), r.checkoutUrl());
        } catch (RestClientException e) {
            throw traduzir("criar a order", e);
        }
    }

    @Override
    public SituacaoCobranca consultar(String idTransacao) {
        try {
            OrderResposta r = http.get().uri("/v1/orders/{id}", idTransacao).retrieve().body(OrderResposta.class);
            if (r == null) {
                throw ServicoExternoException.indisponivel(MSG_FORA);
            }
            return new SituacaoCobranca(r.id(), r.referencia(), traduzirStatus(r.status(), r.statusDetail()),
                    traduzirMetodo(r.primeiroPagamento()));
        } catch (RestClientException e) {
            throw traduzir("ler a order " + idTransacao, e);
        }
    }

    /**
     * So orders em created ou action_required podem ser canceladas. 409 quer dizer que ela ja
     * foi paga, cancelada ou expirou: nao e erro, a consulta seguinte mostra o status real.
     */
    @Override
    public void cancelar(String idTransacao) {
        try {
            http.post().uri("/v1/orders/{id}/cancel", idTransacao)
                    .header("X-Idempotency-Key", "cancelar-" + idTransacao)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 409) {
                log.info("Order {} não pôde ser cancelada (já paga ou encerrada).", idTransacao);
                return;
            }
            throw traduzir("cancelar a order " + idTransacao, e);
        } catch (RestClientException e) {
            throw traduzir("cancelar a order " + idTransacao, e);
        }
    }

    /**
     * Estorno total. A chave de idempotencia e fixa por order: repetir o pedido (outra tentativa
     * da tarefa ou do botao) nao devolve o dinheiro duas vezes. 409 (ja estornada ou estorno em
     * andamento) nao e erro.
     */
    @Override
    public void estornar(String idTransacao) {
        try {
            http.post().uri("/v1/orders/{id}/refund", idTransacao)
                    .header("X-Idempotency-Key", "estornar-" + idTransacao)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 409) {
                log.info("Order {} já estornada ou com estorno em andamento.", idTransacao);
                return;
            }
            throw traduzir("estornar a order " + idTransacao, e);
        } catch (RestClientException e) {
            throw traduzir("estornar a order " + idTransacao, e);
        }
    }

    // ----- Montagem e traducao (package-private para os testes) -----

    /**
     * Corpo do POST /v1/orders. total_amount precisa ser a soma de unit_price x quantity.
     * As URLs de volta so vao se forem https (o Mercado Pago descarta http).
     */
    static Map<String, Object> corpoDaOrder(NovaCobranca c, String emailPagadorTeste) {
        List<Map<String, Object>> itens = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Item i : c.itens()) {
            BigDecimal preco = i.precoUnitario().setScale(2, RoundingMode.HALF_UP);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("title", limitar(i.titulo(), 250));
            item.put("unit_price", preco.toPlainString());
            item.put("quantity", i.quantidade());
            itens.add(item);
            total = total.add(preco.multiply(BigDecimal.valueOf(i.quantidade())));
        }

        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("type", "online");
        corpo.put("processing_mode", "manual");
        corpo.put("total_amount", total.setScale(2, RoundingMode.HALF_UP).toPlainString());
        corpo.put("external_reference", c.referencia());
        corpo.put("description", limitar(c.descricao(), 250));
        corpo.put("expiration_time", "P3D");
        corpo.put("items", itens);
        if (emailPagadorTeste != null && !emailPagadorTeste.isBlank()) {
            corpo.put("payer", Map.of("email", emailPagadorTeste.trim()));
        }
        if (c.urlRetorno() != null && c.urlRetorno().startsWith("https://")) {
            Map<String, Object> online = new LinkedHashMap<>();
            online.put("success_url", c.urlRetorno());
            online.put("failure_url", c.urlRetorno());
            online.put("pending_url", c.urlRetorno());
            online.put("auto_return", "all");
            corpo.put("config", Map.of("online", online));
        }
        return corpo;
    }

    /** Status da order (doc. "Status da order") para o status do pagamento no Busca Peca. */
    static StatusPagamento traduzirStatus(String status, String detalhe) {
        if (status == null) {
            return StatusPagamento.PENDENTE;
        }
        return switch (status.toLowerCase(Locale.ROOT)) {
            case "processed" -> "refunded".equals(detalhe) || "partially_refunded".equals(detalhe)
                    ? StatusPagamento.ESTORNADO
                    : StatusPagamento.APROVADO;
            case "processing" -> StatusPagamento.EM_ANALISE;
            case "failed" -> StatusPagamento.RECUSADO;
            case "canceled", "expired" -> StatusPagamento.CANCELADO;
            case "refunded", "charged_back" -> StatusPagamento.ESTORNADO;
            default -> StatusPagamento.PENDENTE; // created, action_required
        };
    }

    static MetodoPagamentoOnline traduzirMetodo(PagamentoDaOrder pagamento) {
        if (pagamento == null || pagamento.metodo() == null) {
            return null;
        }
        String id = pagamento.metodo().id() == null ? "" : pagamento.metodo().id().toLowerCase(Locale.ROOT);
        String tipo = pagamento.metodo().tipo() == null ? "" : pagamento.metodo().tipo().toLowerCase(Locale.ROOT);
        if ("pix".equals(id)) {
            return MetodoPagamentoOnline.PIX;
        }
        return switch (tipo) {
            case "credit_card" -> MetodoPagamentoOnline.CARTAO_CREDITO;
            case "debit_card", "prepaid_card" -> MetodoPagamentoOnline.CARTAO_DEBITO;
            case "ticket" -> MetodoPagamentoOnline.BOLETO;
            case "account_money" -> MetodoPagamentoOnline.SALDO_MERCADO_PAGO;
            case "bank_transfer" -> MetodoPagamentoOnline.PIX;
            default -> MetodoPagamentoOnline.OUTRO;
        };
    }

    private static ServicoExternoException traduzir(String acao, RestClientException e) {
        if (e instanceof ResourceAccessException) {
            log.warn("Mercado Pago sem resposta ao {}: {}", acao, e.getMessage());
            return ServicoExternoException.tempoEsgotado(MSG_FORA);
        }
        if (e instanceof RestClientResponseException r) {
            log.warn("Mercado Pago respondeu {} ao {}: {}", r.getStatusCode().value(), acao,
                    limitar(r.getResponseBodyAsString(), 500));
        } else {
            log.warn("Falha ao {} no Mercado Pago: {}", acao, e.getMessage());
        }
        return ServicoExternoException.indisponivel(MSG_FORA);
    }

    private static String limitar(String texto, int tamanho) {
        if (texto == null) {
            return "";
        }
        return texto.length() <= tamanho ? texto : texto.substring(0, tamanho);
    }

    private static SimpleClientHttpRequestFactory fabrica() {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(TEMPO_LIMITE);
        f.setReadTimeout(TEMPO_LIMITE);
        return f;
    }

    // ----- Resposta da API de Orders (so os campos usados) -----

    @JsonIgnoreProperties(ignoreUnknown = true)
    record OrderResposta(
            String id,
            String status,
            @JsonProperty("status_detail") String statusDetail,
            @JsonProperty("external_reference") String referencia,
            @JsonProperty("checkout_url") String checkoutUrl,
            Transacoes transactions) {

        PagamentoDaOrder primeiroPagamento() {
            if (transactions == null || transactions.payments() == null || transactions.payments().isEmpty()) {
                return null;
            }
            return transactions.payments().get(0);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Transacoes(List<PagamentoDaOrder> payments) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PagamentoDaOrder(String id, String status,
                            @JsonProperty("payment_method") MeioDaOrder metodo) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MeioDaOrder(String id, @JsonProperty("type") String tipo) {
    }
}
