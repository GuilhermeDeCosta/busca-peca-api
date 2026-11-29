package br.com.buscapeca.buscapecaapi.integracao.codigopeca;

import java.math.BigDecimal;
import java.util.List;

/**
 * Dados de uma peca como a base de codigos devolve (ADR-002). Qualquer campo pode vir
 * nulo: dado incompleto e normal, e o vendedor completa no formulario.
 *
 * @param categoria nome da categoria ou subcategoria (ex.: "Alternadores"); o modulo de
 *                  pecas converte para o id do catalogo
 * @param condicao  NOVA, USADA ou RECONDICIONADA
 * @param origem    NACIONAL ou IMPORTADA
 */
public record ReferenciaPeca(
        String titulo,
        String descricao,
        String categoria,
        String marcaPeca,
        String codigoOem,
        String codigoEan,
        String codigoSku,
        String caracteristicas,
        String condicao,
        String origem,
        BigDecimal pesoKg,
        String dimensoes,
        List<Aplicacao> aplicacoes
) {

    /** Veiculo em que a peca serve. anoFinal nulo = so o ano inicial. */
    public record Aplicacao(String marca, String modelo, Integer anoInicial, Integer anoFinal, String versao) {
    }
}
