package br.com.buscapeca.buscapecaapi.integracao.codigopeca;

/** A base de codigos respondeu com erro ou esta fora do ar. */
public class CodigoPecaIndisponivelException extends RuntimeException {

    public CodigoPecaIndisponivelException(String mensagem) {
        super(mensagem);
    }

    public CodigoPecaIndisponivelException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
