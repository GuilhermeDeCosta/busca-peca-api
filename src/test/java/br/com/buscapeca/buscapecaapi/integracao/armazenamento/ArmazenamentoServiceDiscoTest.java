package br.com.buscapeca.buscapecaapi.integracao.armazenamento;

import br.com.buscapeca.buscapecaapi.compartilhado.excecao.DadosInvalidosException;
import br.com.buscapeca.buscapecaapi.config.AppProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Armazenamento em disco: grava numa pasta temporaria de verdade, sem Spring. */
class ArmazenamentoServiceDiscoTest {

    private static final String URL_BASE = "http://localhost:8080/api/uploads";
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F'};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 0x0D};

    @TempDir
    Path pasta;

    private ArmazenamentoServiceDisco armazenamento;

    @BeforeEach
    void preparar() {
        AppProperties props = new AppProperties(null, false, null, pasta.toString(), URL_BASE + "/", null, null);
        armazenamento = new ArmazenamentoServiceDisco(props);
    }

    @Test
    @DisplayName("Grava o JPEG com nome novo e devolve a URL publica")
    void gravaJpeg() {
        String url = armazenamento.salvar(arquivo("foto.jpeg", JPEG), "pecas/12", "fotos");

        assertThat(url).startsWith(URL_BASE + "/pecas/12/").endsWith(".jpg");
        Path gravado = pasta.resolve(url.substring(URL_BASE.length() + 1));
        assertThat(gravado).exists().hasBinaryContent(JPEG);
    }

    @Test
    @DisplayName("Reconhece o PNG pelo conteudo, mesmo com o nome errado")
    void reconhecePngPeloConteudo() {
        String url = armazenamento.salvar(arquivo("foto.jpg", PNG), "pecas/12", "fotos");

        assertThat(url).endsWith(".png");
    }

    @Test
    @DisplayName("Recusa texto renomeado para .jpg, indicando o campo")
    void recusaQueNaoEImagem() {
        MockMultipartFile falso = arquivo("foto.jpg", "nao sou uma imagem".getBytes());

        assertThatThrownBy(() -> armazenamento.salvar(falso, "pecas/12", "fotos"))
                .isInstanceOf(DadosInvalidosException.class)
                .satisfies(e -> assertThat(((DadosInvalidosException) e).getCampo()).isEqualTo("fotos"));
    }

    @Test
    @DisplayName("Recusa arquivo vazio e arquivo acima de 5 MB")
    void recusaVazioEGrande() {
        byte[] grande = new byte[(int) ArmazenamentoService.TAMANHO_MAXIMO + 1];
        System.arraycopy(JPEG, 0, grande, 0, JPEG.length);

        assertThatThrownBy(() -> armazenamento.salvar(arquivo("vazio.jpg", new byte[0]), "pecas/12", "fotos"))
                .isInstanceOf(DadosInvalidosException.class);
        assertThatThrownBy(() -> armazenamento.salvar(arquivo("grande.jpg", grande), "pecas/12", "fotos"))
                .isInstanceOf(DadosInvalidosException.class);
    }

    @Test
    @DisplayName("Nao grava fora do diretorio de upload")
    void naoSaiDaPasta() {
        assertThatThrownBy(() -> armazenamento.salvar(arquivo("foto.jpg", JPEG), "../fora", "fotos"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Remove o arquivo pela URL e ignora URL de fora")
    void remove() {
        String url = armazenamento.salvar(arquivo("foto.jpg", JPEG), "pecas/12", "fotos");
        Path gravado = pasta.resolve(url.substring(URL_BASE.length() + 1));

        armazenamento.remover(url);

        assertThat(Files.exists(gravado)).isFalse();
        assertThatCode(() -> armazenamento.remover(url)).doesNotThrowAnyException();
        assertThatCode(() -> armazenamento.remover("https://outro.site/foto.jpg")).doesNotThrowAnyException();
        assertThatCode(() -> armazenamento.remover(URL_BASE + "/../../segredo.txt")).doesNotThrowAnyException();
    }

    private static MockMultipartFile arquivo(String nome, byte[] conteudo) {
        return new MockMultipartFile("fotos", nome, "image/jpeg", conteudo);
    }
}