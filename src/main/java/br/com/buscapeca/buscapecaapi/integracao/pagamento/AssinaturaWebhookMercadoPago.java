package br.com.buscapeca.buscapecaapi.integracao.pagamento;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Confere o cabecalho x-signature dos Webhooks do Mercado Pago (ADR-016).
 *
 * Modelo da documentacao: "id:[data.id];request-id:[x-request-id];ts:[ts];", com o data.id
 * em minusculas e sem os pares que nao vierem na notificacao. HMAC-SHA256 com a assinatura
 * secreta da aplicacao, em hexadecimal, comparado com o v1 do cabecalho.
 *
 * Sem segredo configurado, aceita tudo: a API sempre le a order no Mercado Pago antes de
 * mudar o pagamento, entao uma notificacao falsa nao aprova nada.
 */
public class AssinaturaWebhookMercadoPago {

    private final String segredo;

    public AssinaturaWebhookMercadoPago(String segredo) {
        this.segredo = segredo == null || segredo.isBlank() ? null : segredo.trim();
    }

    public boolean conferirAtivo() {
        return segredo != null;
    }

    public boolean valida(String xSignature, String xRequestId, String dataId) {
        if (segredo == null) {
            return true;
        }
        if (xSignature == null || xSignature.isBlank()) {
            return false;
        }
        String ts = null;
        String v1 = null;
        for (String parte : xSignature.split(",")) {
            String[] chaveValor = parte.split("=", 2);
            if (chaveValor.length != 2) {
                continue;
            }
            String chave = chaveValor[0].trim();
            if ("ts".equals(chave)) {
                ts = chaveValor[1].trim();
            } else if ("v1".equals(chave)) {
                v1 = chaveValor[1].trim();
            }
        }
        if (ts == null || v1 == null) {
            return false;
        }
        String esperado = hmac(manifesto(dataId, xRequestId, ts));
        return MessageDigest.isEqual(esperado.getBytes(StandardCharsets.UTF_8),
                v1.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }

    static String manifesto(String dataId, String xRequestId, String ts) {
        StringBuilder m = new StringBuilder();
        if (dataId != null && !dataId.isBlank()) {
            m.append("id:").append(dataId.trim().toLowerCase(Locale.ROOT)).append(';');
        }
        if (xRequestId != null && !xRequestId.isBlank()) {
            m.append("request-id:").append(xRequestId.trim()).append(';');
        }
        m.append("ts:").append(ts).append(';');
        return m.toString();
    }

    String hmac(String mensagem) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(segredo.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(mensagem.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 indisponível", e);
        }
    }
}
