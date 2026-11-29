package br.com.buscapeca.buscapecaapi.peca.dto;

import br.com.buscapeca.buscapecaapi.peca.enums.CondicaoPeca;
import br.com.buscapeca.buscapecaapi.peca.enums.OrigemPeca;

import java.math.BigDecimal;
import java.util.List;

/**
 * Resposta de GET /pecas/autopreenchimento, no formato que o consultarReferencia() do
 * pecas.js documenta. Campo que a base nao conhece vem nulo.
 *
 * @param pesoKg          o form-peca junta peso e dimensoes nas caracteristicas
 * @param camposFaltantes campos essenciais que vieram vazios (titulo, idCategoria,
 *                        descricao, caracteristicas, aplicacoes); a tela destaca e exige
 * @param fonte           BASE_DE_CODIGOS ou ANUNCIOS_DA_PLATAFORMA (outro anuncio ativo
 *                        com o mesmo codigo)
 */
public record ReferenciaPecaResponse(
        String titulo,
        String descricao,
        Integer idCategoria,
        String marcaPeca,
        String codigoOem,
        String codigoEan,
        String codigoSku,
        String caracteristicas,
        CondicaoPeca condicao,
        OrigemPeca origem,
        BigDecimal pesoKg,
        String dimensoes,
        List<AplicacaoResponse> aplicacoes,
        List<String> camposFaltantes,
        String fonte
) {
}
