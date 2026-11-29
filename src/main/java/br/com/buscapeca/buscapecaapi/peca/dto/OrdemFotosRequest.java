package br.com.buscapeca.buscapecaapi.peca.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Corpo do PATCH /pecas/{id}/fotos/ordem (BP1-142): os ids de todas as fotos do anuncio,
 * da capa para a ultima, como o salvarAnuncio do pecas.js manda.
 */
public record OrdemFotosRequest(
        @NotNull(message = "Informe a ordem das fotos.")
        @Size(max = 5, message = "O anúncio tem no máximo 5 fotos.")
        List<@NotNull(message = "Informe o id de cada foto.") Long> ordem
) {
}