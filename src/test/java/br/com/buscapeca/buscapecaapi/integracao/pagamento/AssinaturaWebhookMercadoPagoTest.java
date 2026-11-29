package br.com.buscapeca.buscapecaapi.integracao.pagamento;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** x-signature do Webhook do Mercado Pago (ADR-016). */
class AssinaturaWebhookMercadoPagoTest {

    private static final String SEGREDO = "segredo-de-teste";
    private static final String REQUEST_ID = "2066ca19-c6f1-498a-be75-1923005edd06";
    private static final String TS = "1742505638683";

    private final AssinaturaWebhookMercadoPago assinatura = new AssinaturaWebhookMercadoPago(SEGREDO);

    @Test
    @DisplayName("Manifesto da documentacao: data.id em minusculas, request-id e ts, cada par com ;")
    void manifesto() {
        assertThat(AssinaturaWebhookMercadoPago.manifesto("ORD01JQ4S4KY8HWQ6NA5PXB65B3D3", REQUEST_ID, TS))
                .isEqualTo("id:ord01jq4s4ky8hwq6na5pxb65b3d3;request-id:" + REQUEST_ID + ";ts:" + TS + ";");
        assertThat(AssinaturaWebhookMercadoPago.manifesto(null, null, TS)).isEqualTo("ts:" + TS + ";");
    }

    @Test
    @DisplayName("Assinatura certa passa; outra order ou outro segredo, nao")
    void conferencia() {
        String v1 = assinatura.hmac(AssinaturaWebhookMercadoPago.manifesto("ORDTST01ABC", REQUEST_ID, TS));
        String cabecalho = "ts=" + TS + ",v1=" + v1;

        assertThat(assinatura.valida(cabecalho, REQUEST_ID, "ORDTST01ABC")).isTrue();
        assertThat(assinatura.valida(cabecalho, REQUEST_ID, "ORDTST09OUTRA")).isFalse();
        assertThat(new AssinaturaWebhookMercadoPago("outro").valida(cabecalho, REQUEST_ID, "ORDTST01ABC")).isFalse();
        assertThat(assinatura.valida(null, REQUEST_ID, "ORDTST01ABC")).isFalse();
        assertThat(assinatura.valida("v1=" + v1, REQUEST_ID, "ORDTST01ABC")).isFalse();
    }

    @Test
    @DisplayName("Sem segredo configurado, nao confere (a API le a order de qualquer forma)")
    void semSegredo() {
        AssinaturaWebhookMercadoPago semSegredo = new AssinaturaWebhookMercadoPago(" ");

        assertThat(semSegredo.conferirAtivo()).isFalse();
        assertThat(semSegredo.valida(null, null, "ORDTST01ABC")).isTrue();
    }

    @Test
    @DisplayName("Aceita manifesto com o id no formato original ou sem o id, sempre com o segredo")
    void variacoesDoManifesto() {
        String original = "id:ORDTST01ABC;request-id:" + REQUEST_ID + ";ts:" + TS + ";";
        String semId = "request-id:" + REQUEST_ID + ";ts:" + TS + ";";

        assertThat(assinatura.valida("ts=" + TS + ",v1=" + assinatura.hmac(original), REQUEST_ID, "ORDTST01ABC")).isTrue();
        assertThat(assinatura.valida("ts=" + TS + ",v1=" + assinatura.hmac(semId), REQUEST_ID, "ORDTST01ABC")).isTrue();
        assertThat(new AssinaturaWebhookMercadoPago("outro")
                .valida("ts=" + TS + ",v1=" + assinatura.hmac(original), REQUEST_ID, "ORDTST01ABC")).isFalse();
    }

    @Test
    @DisplayName("Segredo colado com aspas ou espacos e limpo")
    void segredoComAspas() {
        String v1 = assinatura.hmac(AssinaturaWebhookMercadoPago.manifesto("ORDTST01ABC", REQUEST_ID, TS));
        String cabecalho = "ts=" + TS + ",v1=" + v1;

        assertThat(new AssinaturaWebhookMercadoPago(" \"" + SEGREDO + "\" ").valida(cabecalho, REQUEST_ID, "ORDTST01ABC")).isTrue();
        assertThat(new AssinaturaWebhookMercadoPago("'" + SEGREDO + "'").valida(cabecalho, REQUEST_ID, "ORDTST01ABC")).isTrue();
    }
}
