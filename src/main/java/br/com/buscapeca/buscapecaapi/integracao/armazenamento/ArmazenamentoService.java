package br.com.buscapeca.buscapecaapi.integracao.armazenamento;

import org.springframework.web.multipart.MultipartFile;

/**
 * Guarda as imagens enviadas fora do banco (ADR-010), isolado atras de uma interface
 * (ADR-012). O banco guarda so a URL devolvida por salvar(). Hoje serve as fotos das
 * pecas (BP1-142); logo, banner e foto de perfil podem usar o mesmo servico.
 */
public interface ArmazenamentoService {

    /** Tamanho maximo de cada imagem, o mesmo do front (form-peca.js) e do multipart. */
    long TAMANHO_MAXIMO = 5L * 1024 * 1024;

    /**
     * Confere e grava a imagem.
     *
     * @param arquivo imagem enviada; so JPEG ou PNG de ate 5 MB, conferidos pelo conteudo
     * @param pasta   subpasta dentro do diretorio de upload, ex.: "pecas/12"
     * @param campo   campo da tela que recebe a mensagem de erro, ex.: "fotos"
     * @return a URL publica da imagem, para gravar no banco
     * @throws br.com.buscapeca.buscapecaapi.compartilhado.excecao.DadosInvalidosException
     *         se o arquivo estiver vazio, passar de 5 MB ou nao for JPEG nem PNG
     */
    String salvar(MultipartFile arquivo, String pasta, String campo);

    /**
     * Apaga a imagem de uma URL devolvida por salvar(). URL de fora do armazenamento
     * ou arquivo que ja nao existe sao ignorados: o registro no banco e o que vale.
     */
    void remover(String url);
}