package br.com.buscapeca.buscapecaapi.integracao.armazenamento;

import br.com.buscapeca.buscapecaapi.compartilhado.excecao.DadosInvalidosException;
import br.com.buscapeca.buscapecaapi.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

/**
 * Imagens em disco, no diretorio app.upload-diretorio, servidas em app.upload-url-base
 * (BP1-142). Vale para dev e prod: no Railway o diretorio precisa ser um volume, senao
 * as imagens somem a cada deploy.
 *
 * O tipo e conferido pelos primeiros bytes do arquivo, e nao pelo nome ou pelo
 * Content-Type, que o navegador deixa o usuario mudar. O nome gravado e sempre um UUID.
 */
@Service
public class ArmazenamentoServiceDisco implements ArmazenamentoService {

    private static final Logger log = LoggerFactory.getLogger(ArmazenamentoServiceDisco.class);

    private static final byte[] ASSINATURA_JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] ASSINATURA_PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    private final Path raiz;
    private final String urlBase;

    public ArmazenamentoServiceDisco(AppProperties props) {
        this.raiz = Path.of(props.uploadDiretorio()).toAbsolutePath().normalize();
        this.urlBase = semBarraNoFim(props.uploadUrlBase());
    }

    @Override
    public String salvar(MultipartFile arquivo, String pasta, String campo) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new DadosInvalidosException(campo, "O arquivo está vazio.");
        }
        if (arquivo.getSize() > TAMANHO_MAXIMO) {
            throw new DadosInvalidosException(campo, "Cada imagem pode ter até 5 MB.");
        }
        String extensao = extensaoPeloConteudo(arquivo);
        if (extensao == null) {
            throw new DadosInvalidosException(campo, "Envie imagens em JPG ou PNG.");
        }

        Path diretorio = dentroDaRaiz(raiz.resolve(pasta));
        String nome = UUID.randomUUID() + extensao;
        try (InputStream entrada = arquivo.getInputStream()) {
            Files.createDirectories(diretorio);
            Files.copy(entrada, diretorio.resolve(nome));
        } catch (IOException e) {
            throw new UncheckedIOException("Nao foi possivel gravar a imagem em " + diretorio, e);
        }
        return urlBase + "/" + raiz.relativize(diretorio).toString().replace('\\', '/') + "/" + nome;
    }

    @Override
    public void remover(String url) {
        if (url == null || !url.startsWith(urlBase + "/")) {
            log.warn("Imagem fora do armazenamento, nao apagada: {}", url);
            return;
        }
        try {
            Path arquivo = dentroDaRaiz(raiz.resolve(url.substring(urlBase.length() + 1)));
            Files.deleteIfExists(arquivo);
        } catch (IOException | IllegalArgumentException e) {
            // O registro ja saiu do banco; um arquivo que sobrou nao deve derrubar a requisicao
            log.warn("Nao foi possivel apagar a imagem {}: {}", url, e.getMessage());
        }
    }

    /** ".jpg" ou ".png" pelos primeiros bytes, ou null se nao for nenhum dos dois. */
    private static String extensaoPeloConteudo(MultipartFile arquivo) {
        byte[] inicio;
        try (InputStream entrada = arquivo.getInputStream()) {
            inicio = entrada.readNBytes(ASSINATURA_PNG.length);
        } catch (IOException e) {
            throw new UncheckedIOException("Nao foi possivel ler a imagem enviada", e);
        }
        if (comecaCom(inicio, ASSINATURA_JPEG)) {
            return ".jpg";
        }
        if (comecaCom(inicio, ASSINATURA_PNG)) {
            return ".png";
        }
        return null;
    }

    private static boolean comecaCom(byte[] dados, byte[] assinatura) {
        return dados.length >= assinatura.length
                && Arrays.equals(dados, 0, assinatura.length, assinatura, 0, assinatura.length);
    }

    /** Barra caminhos como "../" que sairiam do diretorio de upload. */
    private Path dentroDaRaiz(Path caminho) {
        Path normalizado = caminho.toAbsolutePath().normalize();
        if (!normalizado.startsWith(raiz)) {
            throw new IllegalArgumentException("Caminho fora do diretorio de upload: " + caminho);
        }
        return normalizado;
    }

    private static String semBarraNoFim(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}