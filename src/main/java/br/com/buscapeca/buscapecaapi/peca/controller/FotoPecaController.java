package br.com.buscapeca.buscapecaapi.peca.controller;

import br.com.buscapeca.buscapecaapi.peca.dto.FotoResponse;
import br.com.buscapeca.buscapecaapi.peca.dto.OrdemFotosRequest;
import br.com.buscapeca.buscapecaapi.peca.service.FotoPecaService;
import br.com.buscapeca.buscapecaapi.seguranca.UsuarioLogado;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Fotos do anuncio (BP1-47, 142; Documentacao do Back-end, secao 5.5). So a loja dona. */
@RestController
@RequestMapping("/pecas/{id:\\d+}/fotos")
public class FotoPecaController {

    private final FotoPecaService fotoPecaService;
    private final UsuarioLogado usuarioLogado;

    public FotoPecaController(FotoPecaService fotoPecaService, UsuarioLogado usuarioLogado) {
        this.fotoPecaService = fotoPecaService;
        this.usuarioLogado = usuarioLogado;
    }

    /**
     * Envia fotos novas (multipart, campo "fotos", um ou mais arquivos), como o
     * salvarAnuncio do pecas.js. 201 com as fotos gravadas, na ordem do envio.
     * 400 DADOS_INVALIDOS sem foto ou com arquivo que nao e JPG/PNG de ate 5 MB;
     * 422 LIMITE_FOTOS se passar de 5 fotos no anuncio.
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<FotoResponse>> enviar(@PathVariable Long id,
                                                     @RequestParam(name = "fotos", required = false)
                                                     List<MultipartFile> fotos) {
        List<FotoResponse> gravadas = fotoPecaService.adicionar(usuarioLogado.id(), id, fotos);
        return ResponseEntity.status(HttpStatus.CREATED).body(gravadas);
    }

    /**
     * Remove a foto. 204 sem corpo; 404 se a foto nao e deste anuncio. Se era a capa,
     * a proxima da galeria assume.
     */
    @DeleteMapping("/{idFoto:\\d+}")
    public ResponseEntity<Void> remover(@PathVariable Long id, @PathVariable Long idFoto) {
        fotoPecaService.remover(usuarioLogado.id(), id, idFoto);
        return ResponseEntity.noContent().build();
    }

    /**
     * Define a ordem da galeria: { "ordem": [idFoto, ...] }, da capa para a ultima.
     * Devolve as fotos na nova ordem. 422 ORDEM_FOTOS_INVALIDA se a lista nao tiver
     * cada foto do anuncio uma unica vez.
     */
    @PatchMapping("/ordem")
    public List<FotoResponse> reordenar(@PathVariable Long id, @Valid @RequestBody OrdemFotosRequest req) {
        return fotoPecaService.reordenar(usuarioLogado.id(), id, req.ordem());
    }
}