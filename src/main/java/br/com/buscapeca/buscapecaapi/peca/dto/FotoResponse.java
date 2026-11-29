package br.com.buscapeca.buscapecaapi.peca.dto;

/**
 * Foto do anuncio (BP1-142). O form-peca.js usa idFoto e url; ordem 1 e a capa,
 * e principal diz qual foto a busca mostra.
 */
public record FotoResponse(
        Long idFoto,
        String url,
        int ordem,
        boolean principal
) {
}