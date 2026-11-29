package br.com.buscapeca.buscapecaapi.integracao.pagamento;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuracao do pagamento online (prefixo "app.pagamento", ADR-016). Os segredos vem so de
 * variaveis de ambiente do back-end (ADR-015): MP_ACCESS_TOKEN e MP_SEGREDO_WEBHOOK.
 * Sem access token, a API usa o gateway simulado.
 */
@ConfigurationProperties(prefix = "app.pagamento")
public record PagamentoProperties(MercadoPago mercadoPago) {

    /**
     * @param accessToken       Access Token de teste da aplicacao no Mercado Pago (APP_USR-...)
     * @param segredoWebhook    assinatura secreta dos Webhooks; vazio = nao confere a assinatura
     * @param emailPagadorTeste e-mail da conta de teste compradora, exigido pelo ambiente de teste
     */
    public record MercadoPago(String accessToken, String segredoWebhook, String emailPagadorTeste) {
    }

    public String accessToken() {
        return mercadoPago == null ? null : mercadoPago.accessToken();
    }

    public String segredoWebhook() {
        return mercadoPago == null ? null : mercadoPago.segredoWebhook();
    }

    public String emailPagadorTeste() {
        return mercadoPago == null ? null : mercadoPago.emailPagadorTeste();
    }
}
