package br.com.buscapeca.buscapecaapi.integracao.pagamento;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Escolhe o gateway de pagamento (ADR-016): com MP_ACCESS_TOKEN, o Mercado Pago; sem ele,
 * o simulado. Assim o projeto roda localmente sem conta no Mercado Pago.
 */
@Configuration
@EnableConfigurationProperties(PagamentoProperties.class)
public class ConfiguracaoPagamento {

    private static final Logger log = LoggerFactory.getLogger(ConfiguracaoPagamento.class);

    @Bean
    public GatewayPagamento gatewayPagamento(PagamentoProperties props) {
        String token = props.accessToken();
        if (token != null && !token.isBlank()) {
            log.info("Pagamento online: Mercado Pago (Checkout Pro, API de Orders).");
            return new GatewayPagamentoMercadoPago(token.trim(), props.emailPagadorTeste());
        }
        log.warn("Pagamento online SIMULADO: defina MP_ACCESS_TOKEN para usar o Mercado Pago.");
        return new GatewayPagamentoSimulado();
    }

    @Bean
    public AssinaturaWebhookMercadoPago assinaturaWebhookMercadoPago(PagamentoProperties props) {
        AssinaturaWebhookMercadoPago assinatura = new AssinaturaWebhookMercadoPago(props.segredoWebhook());
        if (!assinatura.conferirAtivo()) {
            log.warn("Webhook do Mercado Pago sem conferência de assinatura: defina MP_SEGREDO_WEBHOOK.");
        }
        return assinatura;
    }
}
