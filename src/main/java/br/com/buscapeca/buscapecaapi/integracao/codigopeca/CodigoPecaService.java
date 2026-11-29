package br.com.buscapeca.buscapecaapi.integracao.codigopeca;

import java.util.Optional;

/**
 * Consulta opcional a base de codigos de pecas para o autopreenchimento (ADR-002),
 * isolada atras de uma interface (ADR-012). O modulo de pecas conhece so esta interface;
 * trocar de fornecedor muda so a implementacao.
 *
 * O tempo limite de 3 s fica com quem chama (AutopreenchimentoService), igual para
 * qualquer implementacao.
 */
public interface CodigoPecaService {

    /**
     * Procura a peca pelo codigo.
     *
     * @param tipo   OEM, EAN ou SKU
     * @param codigo ja normalizado (maiusculas; OEM sem espacos, pontos e hifens; EAN so digitos)
     * @return os dados da peca, ou vazio quando a base nao conhece o codigo
     * @throws CodigoPecaIndisponivelException quando a base responde com erro ou esta fora do ar
     */
    Optional<ReferenciaPeca> consultar(TipoCodigo tipo, String codigo);
}
