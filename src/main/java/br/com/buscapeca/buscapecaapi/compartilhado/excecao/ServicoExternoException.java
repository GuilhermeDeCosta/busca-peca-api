package br.com.buscapeca.buscapecaapi.compartilhado.excecao;

import org.springframework.http.HttpStatus;

/**
 * Falha de um servico externo que a tela trata com a alternativa manual (ADR-012).
 * 504 TEMPO_ESGOTADO quando passa do tempo limite; 503 BASE_INDISPONIVEL quando o
 * servico responde com erro ou esta fora do ar.
 */
public class ServicoExternoException extends NegocioException {

    private ServicoExternoException(HttpStatus status, String codigo, String mensagem) {
        super(status, codigo, mensagem);
    }

    public static ServicoExternoException tempoEsgotado(String mensagem) {
        return new ServicoExternoException(HttpStatus.GATEWAY_TIMEOUT, "TEMPO_ESGOTADO", mensagem);
    }

    public static ServicoExternoException indisponivel(String mensagem) {
        return new ServicoExternoException(HttpStatus.SERVICE_UNAVAILABLE, "BASE_INDISPONIVEL", mensagem);
    }
}
