package br.com.buscapeca.buscapecaapi.integracao.pagamento;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Confere o cabecalho x-signature dos Webhooks do Mercado Pago (ADR-016).
 *
 * Modelo da documentacao: "id:[data.id];request-id:[x-request-id];ts:[ts];", com o data.id
 * em minusculas e sem os pares que nao vierem na notificacao. HMAC-SHA256 com a assinatura
 * secreta da aplicacao, em hexadecimal, comparado com o v1 do cabecalho.
 *
 * Sem segredo configurado, aceita tudo: a API sempre le a order no Mercado Pago antes de
 * mudar o pagamento, entao uma notificacao falsa nao aprova nada.
 *
 * Tolerancias (todas ainda exigem o HMAC com o segredo): o data.id pode vir da URL ou do corpo,
 * e o manifesto e conferido com o id em minusculas (documentacao), no formato original e sem
 * o id. O segredo e lido sem espacos e sem aspas em volta, caso tenham sido coladas junto.
 */
public class AssinaturaWebhookMercadoPago {

    private final String segredo;

    public AssinaturaWebhookMercadoPago(String segredo) {
        this.segredo = limpar(segredo);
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
        byte[] recebido = v1.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        for (String manifesto : manifestosCandidatos(dataId, xRequestId, ts)) {
            if (MessageDigest.isEqual(hmac(manifesto).getBytes(StandardCharsets.UTF_8), recebido)) {
                return true;
            }
        }
        return false;
    }

    static List<String> manifestosCandidatos(String dataId, String xRequestId, String ts) {
        Set<String> candidatos = new LinkedHashSet<>();
        candidatos.add(manifesto(dataId, xRequestId, ts));
        if (dataId != null && !dataId.isBlank()) {
            candidatos.add(manifestoSemMinusculas(dataId, xRequestId, ts));
            candidatos.add(manifesto(null, xRequestId, ts));
        }
        return List.copyOf(candidatos);
    }

    private static String manifestoSemMinusculas(String dataId, String xRequestId, String ts) {
        StringBuilder m = new StringBuilder("id:").append(dataId.trim()).append(';');
        if (xRequestId != null && !xRequestId.isBlank()) {
            m.append("request-id:").append(xRequestId.trim()).append(';');
        }
        return m.append("ts:").append(ts).append(';').toString();
    }

    private static String limpar(String segredo) {
        if (segredo == null) {
            return null;
        }
        String s = segredo.trim();
        if (s.length() >= 2 && (s.startsWith("\"") && s.endsWith("\"") || s.startsWith("'") && s.endsWith("'"))) {
            s = s.substring(1, s.length() - 1).trim();
        }
        return s.isEmpty() ? null : s;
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
