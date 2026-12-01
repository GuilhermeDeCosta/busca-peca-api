package br.com.buscapeca.buscapecaapi.integracao.pagamento;

import br.com.buscapeca.buscapecaapi.compartilhado.excecao.ServicoExternoException;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento.CobrancaCriada;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento.Item;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento.NovaCobranca;
import br.com.buscapeca.buscapecaapi.integracao.pagamento.GatewayPagamento.SituacaoCobranca;
import br.com.buscapeca.buscapecaapi.pedido.enums.MetodoPagamentoOnline;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPagamento;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Mercado Pago, API de Orders (ADR-016), contra um servidor falso: nada sai para a internet. */
class GatewayPagamentoMercadoPagoTest {

    private MockRestServiceServer servidor;
    private GatewayPagamentoMercadoPago gateway;

    @BeforeEach
    void preparar() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.mercadopago.com");
        servidor = MockRestServiceServer.bindTo(builder).build();
        gateway = new GatewayPagamentoMercadoPago(builder, "comprador_teste@testuser.com");
    }

    @Test
    @DisplayName("Cria a order online com itens, total, referencia e idempotencia; devolve o checkout_url")
    void criaOrder() {
        servidor.expect(requestTo("https://api.mercadopago.com/v1/orders"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Idempotency-Key", "chave-1"))
                .andExpect(jsonPath("$.type").value("online"))
                .andExpect(jsonPath("$.processing_mode").value("manual"))
                .andExpect(jsonPath("$.total_amount").value("250.50"))
                .andExpect(jsonPath("$.external_reference").value("pedido-12"))
                .andExpect(jsonPath("$.items[0].unit_price").value("100.00"))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.payer.email").value("comprador_teste@testuser.com"))
                .andExpect(jsonPath("$.config.online.success_url").value("https://front.test/pedido?id=12"))
                .andRespond(withSuccess("""
                        {"id":"ORDTST01ABC","type":"online","status":"created","status_detail":"created",
                         "external_reference":"pedido-12",
                         "checkout_url":"https://www.mercadopago.com.br/checkout/v1/redirect?order_id=ORDTST01ABC"}
                        """, MediaType.APPLICATION_JSON));

        CobrancaCriada criada = gateway.criar(cobranca("https://front.test/pedido?id=12"));

        assertThat(criada.idTransacao()).isEqualTo("ORDTST01ABC");
        assertThat(criada.urlCheckout()).endsWith("order_id=ORDTST01ABC");
        servidor.verify();
    }

    @Test
    @DisplayName("Order processada com PIX: aprovado, metodo PIX e a referencia do pedido")
    void consultaAprovadaComPix() {
        servidor.expect(requestTo("https://api.mercadopago.com/v1/orders/ORDTST01ABC"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":"ORDTST01ABC","status":"processed","status_detail":"accredited",
                         "external_reference":"pedido-12",
                         "transactions":{"payments":[{"id":"PAY01","status":"processed",
                           "payment_method":{"id":"pix","type":"bank_transfer"}}]}}
                        """, MediaType.APPLICATION_JSON));

        SituacaoCobranca situacao = gateway.consultar("ORDTST01ABC");

        assertThat(situacao.status()).isEqualTo(StatusPagamento.APROVADO);
        assertThat(situacao.metodo()).isEqualTo(MetodoPagamentoOnline.PIX);
        assertThat(situacao.referencia()).isEqualTo("pedido-12");
    }

    @Test
    @DisplayName("Erro do Mercado Pago vira 503 BASE_INDISPONIVEL (alternativa: combinar com a loja)")
    void erroDoMercadoPago() {
        servidor.expect(requestTo("https://api.mercadopago.com/v1/orders"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"message\":\"invalid token\"}"));

        assertThatThrownBy(() -> gateway.criar(cobranca("https://front.test/pedido?id=12")))
                .isInstanceOf(ServicoExternoException.class)
                .extracting("codigo").isEqualTo("BASE_INDISPONIVEL");
    }

    @Test
    @DisplayName("Volta em http (local) nao vai para o Mercado Pago, que so aceita https")
    void semVoltaHttp() {
        Map<String, Object> corpo = GatewayPagamentoMercadoPago.corpoDaOrder(
                cobranca("http://localhost:5500/pedido?id=12"), null);

        assertThat(corpo).doesNotContainKeys("config", "payer");
        assertThat(corpo.get("total_amount")).isEqualTo("250.50");
    }

    @Test
    @DisplayName("Status da order viram os status do Busca Peca")
    void traducaoDeStatus() {
        assertThat(GatewayPagamentoMercadoPago.traduzirStatus("created", "created")).isEqualTo(StatusPagamento.PENDENTE);
        assertThat(GatewayPagamentoMercadoPago.traduzirStatus("action_required", "waiting_payment"))
                .isEqualTo(StatusPagamento.PENDENTE);
        assertThat(GatewayPagamentoMercadoPago.traduzirStatus("processing", "in_process"))
                .isEqualTo(StatusPagamento.EM_ANALISE);
        assertThat(GatewayPagamentoMercadoPago.traduzirStatus("processed", "accredited"))
                .isEqualTo(StatusPagamento.APROVADO);
        assertThat(GatewayPagamentoMercadoPago.traduzirStatus("processed", "refunded"))
                .isEqualTo(StatusPagamento.ESTORNADO);
        assertThat(GatewayPagamentoMercadoPago.traduzirStatus("failed", "rejected_by_issuer"))
                .isEqualTo(StatusPagamento.RECUSADO);
        assertThat(GatewayPagamentoMercadoPago.traduzirStatus("expired", "expired"))
                .isEqualTo(StatusPagamento.CANCELADO);
    }

    @Test
    @DisplayName("Estorno total: POST /refund sem corpo, com idempotencia fixa por order")
    void estornaOrder() {
        servidor.expect(requestTo("https://api.mercadopago.com/v1/orders/ORDTST01ABC/refund"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Idempotency-Key", "estornar-ORDTST01ABC"))
                .andRespond(withSuccess("""
                        {"id":"ORDTST01ABC","status":"refunded","status_detail":"refunded"}
                        """, MediaType.APPLICATION_JSON));

        gateway.estornar("ORDTST01ABC");

        servidor.verify();
    }

    @Test
    @DisplayName("Estorno repetido (409 do Mercado Pago) nao e erro")
    void estornoRepetido() {
        servidor.expect(requestTo("https://api.mercadopago.com/v1/orders/ORDTST01ABC/refund"))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"errors\":[{\"code\":\"cannot_refund_order\"}]}"));

        gateway.estornar("ORDTST01ABC");

        servidor.verify();
    }

    @Test
    @DisplayName("Estorno com o Mercado Pago fora do ar: 503")
    void estornoComErro() {
        servidor.expect(requestTo("https://api.mercadopago.com/v1/orders/ORDTST01ABC/refund"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> gateway.estornar("ORDTST01ABC")).isInstanceOf(ServicoExternoException.class);
    }

    @Test
    @DisplayName("Cancela a order ainda nao paga; ja paga (409) nao e erro")
    void cancelaOrder() {
        servidor.expect(requestTo("https://api.mercadopago.com/v1/orders/ORDTST01ABC/cancel"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Idempotency-Key", "cancelar-ORDTST01ABC"))
                .andRespond(withSuccess("""
                        {"id":"ORDTST01ABC","status":"canceled","status_detail":"canceled"}
                        """, MediaType.APPLICATION_JSON));
        servidor.expect(requestTo("https://api.mercadopago.com/v1/orders/ORDTST02XYZ/cancel"))
                .andRespond(withStatus(HttpStatus.CONFLICT));

        gateway.cancelar("ORDTST01ABC");
        gateway.cancelar("ORDTST02XYZ");

        servidor.verify();
    }

    private static NovaCobranca cobranca(String urlRetorno) {
        return new NovaCobranca("pedido-12", "Pedido BP-12 • MGA Peças", new BigDecimal("250.50"),
                List.of(new Item("Alternador", 2, new BigDecimal("100")), new Item("Correia", 1, new BigDecimal("50.5"))),
                urlRetorno, "chave-1");
    }
}
