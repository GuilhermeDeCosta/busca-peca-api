package br.com.buscapeca.buscapecaapi.pedido.controller;

import br.com.buscapeca.buscapecaapi.integracao.pagamento.AssinaturaWebhookMercadoPago;
import br.com.buscapeca.buscapecaapi.pedido.service.PagamentoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Webhook do Mercado Pago (ADR-016), evento "Order". Rota publica e sem CSRF (quem chama e o
 * Mercado Pago). Confere o x-signature e responde 200 logo; o status so muda depois de ler a
 * order no Mercado Pago.
 *
 * URL para o painel do Mercado Pago: https://<api>/api/pagamentos/webhook/mercado-pago
 */
@RestController
@RequestMapping("/pagamentos/webhook")
public class WebhookPagamentoController {

    private static final Logger log = LoggerFactory.getLogger(WebhookPagamentoController.class);

    private final PagamentoService pagamentoService;
    private final AssinaturaWebhookMercadoPago assinatura;

    public WebhookPagamentoController(PagamentoService pagamentoService, AssinaturaWebhookMercadoPago assinatura) {
        this.pagamentoService = pagamentoService;
        this.assinatura = assinatura;
    }

    @PostMapping("/mercado-pago")
    public ResponseEntity<Void> mercadoPago(
            @RequestParam(name = "data.id", required = false) String dataId,
            @RequestParam(name = "type", required = false) String tipo,
            @RequestHeader(name = "x-signature", required = false) String xSignature,
            @RequestHeader(name = "x-request-id", required = false) String xRequestId,
            @RequestBody(required = false) Map<String, Object> corpo) {
        String id = dataId != null ? dataId : idDoCorpo(corpo);
        if (!assinatura.valida(xSignature, xRequestId, id)) {
            log.warn("Webhook do Mercado Pago com assinatura inválida (data.id={}, data.id na URL={}, "
                            + "x-request-id={}, x-signature={}).",
                    id, dataId != null, xRequestId != null, xSignature == null ? "ausente" : "presente");
            return ResponseEntity.status(401).build();
        }
        Object tipoDoCorpo = corpo == null ? null : corpo.get("type");
        String tipoFinal = tipo != null ? tipo : tipoDoCorpo == null ? null : tipoDoCorpo.toString();
        if (tipoFinal == null || "order".equalsIgnoreCase(tipoFinal)) {
            pagamentoService.receberNotificacao(id);
        }
        return ResponseEntity.ok().build();
    }

    private static String idDoCorpo(Map<String, Object> corpo) {
        if (corpo != null && corpo.get("data") instanceof Map<?, ?> data && data.get("id") != null) {
            return String.valueOf(data.get("id"));
        }
        return null;
    }
}
