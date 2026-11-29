package br.com.buscapeca.buscapecaapi.peca.controller;

import br.com.buscapeca.buscapecaapi.compartilhado.erro.TratadorGlobalErros;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.NaoProcessavelException;
import br.com.buscapeca.buscapecaapi.peca.dto.FotoResponse;
import br.com.buscapeca.buscapecaapi.peca.service.FotoPecaService;
import br.com.buscapeca.buscapecaapi.seguranca.UsuarioLogado;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrato HTTP das fotos com o front (salvarAnuncio do pecas.js): nomes dos campos,
 * status e formato de erro. Sem banco e sem a cadeia de seguranca: o MockMvc chama o
 * controller direto, com o TratadorGlobalErros de verdade. As regras ficam em FotoPecaServiceTest.
 */
@ExtendWith(MockitoExtension.class)
class FotoPecaControllerTest {

    private static final Long USUARIO = 1L;
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};

    @Mock
    private FotoPecaService fotoPecaService;
    @Mock
    private UsuarioLogado usuarioLogado;

    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.standaloneSetup(new FotoPecaController(fotoPecaService, usuarioLogado))
                .setControllerAdvice(new TratadorGlobalErros())
                .build();
        lenient().when(usuarioLogado.id()).thenReturn(USUARIO);
    }

    @Test
    @DisplayName("POST multipart com o campo fotos: 201 com idFoto e url de cada uma, na ordem do envio")
    @SuppressWarnings("unchecked")
    void enviar() throws Exception {
        when(fotoPecaService.adicionar(eq(USUARIO), eq(12L), anyList())).thenReturn(List.of(
                new FotoResponse(501L, "/api/uploads/pecas/12/a.jpg", 1, true),
                new FotoResponse(502L, "/api/uploads/pecas/12/b.jpg", 2, false)));

        mvc.perform(multipart("/pecas/{id}/fotos", 12)
                        .file(foto("a.jpg"))
                        .file(foto("b.jpg")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$[0].idFoto").value(501))
                .andExpect(jsonPath("$[0].url").value("/api/uploads/pecas/12/a.jpg"))
                .andExpect(jsonPath("$[0].principal").value(true))
                .andExpect(jsonPath("$[1].idFoto").value(502));

        ArgumentCaptor<List<MultipartFile>> arquivos = ArgumentCaptor.forClass(List.class);
        verify(fotoPecaService).adicionar(eq(USUARIO), eq(12L), arquivos.capture());
        assertThat(arquivos.getValue()).extracting(MultipartFile::getOriginalFilename)
                .containsExactly("a.jpg", "b.jpg");
    }

    @Test
    @DisplayName("Limite de fotos vira 422 LIMITE_FOTOS no formato de erro da API")
    void enviarAlemDoLimite() throws Exception {
        when(fotoPecaService.adicionar(eq(USUARIO), eq(12L), anyList()))
                .thenThrow(new NaoProcessavelException("LIMITE_FOTOS", "O anúncio pode ter até 5 fotos. Ele já tem 5."));

        mvc.perform(multipart("/pecas/{id}/fotos", 12).file(foto("a.jpg")))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.erro").value("LIMITE_FOTOS"))
                .andExpect(jsonPath("$.rota").value("/pecas/12/fotos"));
    }

    @Test
    @DisplayName("DELETE da foto: 204 sem corpo")
    void remover() throws Exception {
        mvc.perform(delete("/pecas/{id}/fotos/{idFoto}", 12, 501))
                .andExpect(status().isNoContent());

        verify(fotoPecaService).remover(USUARIO, 12L, 501L);
    }

    @Test
    @DisplayName("PATCH da ordem com { ordem: [ids] }: 200 com as fotos na nova ordem")
    void reordenar() throws Exception {
        when(fotoPecaService.reordenar(USUARIO, 12L, List.of(502L, 501L))).thenReturn(List.of(
                new FotoResponse(502L, "/api/uploads/pecas/12/b.jpg", 1, true),
                new FotoResponse(501L, "/api/uploads/pecas/12/a.jpg", 2, false)));

        mvc.perform(patch("/pecas/{id}/fotos/ordem", 12)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ordem\":[502,501]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].idFoto").value(502))
                .andExpect(jsonPath("$[0].ordem").value(1));
    }

    @Test
    @DisplayName("PATCH sem a lista, ou com id vazio, da 400 DADOS_INVALIDOS e nao chama o servico")
    void reordenarSemLista() throws Exception {
        mvc.perform(patch("/pecas/{id}/fotos/ordem", 12)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("DADOS_INVALIDOS"));

        mvc.perform(patch("/pecas/{id}/fotos/ordem", 12)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ordem\":[502,null]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.erro").value("DADOS_INVALIDOS"));

        verify(fotoPecaService, never()).reordenar(anyLong(), anyLong(), any());
    }

    private static MockMultipartFile foto(String nome) {
        return new MockMultipartFile("fotos", nome, "image/jpeg", JPEG);
    }
}