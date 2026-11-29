package br.com.buscapeca.buscapecaapi.peca.service;

import br.com.buscapeca.buscapecaapi.compartilhado.excecao.AcessoNegadoException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.DadosInvalidosException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.NaoProcessavelException;
import br.com.buscapeca.buscapecaapi.compartilhado.excecao.RecursoNaoEncontradoException;
import br.com.buscapeca.buscapecaapi.integracao.armazenamento.ArmazenamentoService;
import br.com.buscapeca.buscapecaapi.loja.service.LojaService;
import br.com.buscapeca.buscapecaapi.peca.dto.FotoResponse;
import br.com.buscapeca.buscapecaapi.peca.entity.FotoPeca;
import br.com.buscapeca.buscapecaapi.peca.entity.Peca;
import br.com.buscapeca.buscapecaapi.peca.enums.StatusPeca;
import br.com.buscapeca.buscapecaapi.peca.repository.FotoPecaRepository;
import br.com.buscapeca.buscapecaapi.peca.repository.PecaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;

/**
 * Fotos do anuncio (BP1-47, 142). O arquivo vai para o ArmazenamentoService e o banco
 * guarda a URL em foto_peca. So a loja dona mexe nas fotos.
 *
 * O limite e de 5 fotos por anuncio. O minimo de 5 fica no front (form-peca.js): a peca
 * e salva antes das fotos, entao a API nao tem como exigir as 5 na publicacao.
 */
@Service
public class FotoPecaService {

    /** Limite de fotos por anuncio, o mesmo FOTOS_MAXIMAS do form-peca.js. */
    public static final int FOTOS_MAXIMAS = 5;
    /** Campo da tela que recebe as mensagens de erro. */
    static final String CAMPO = "fotos";

    private final FotoPecaRepository fotoRepository;
    private final PecaRepository pecaRepository;
    private final LojaService lojaService;
    private final ArmazenamentoService armazenamento;

    public FotoPecaService(FotoPecaRepository fotoRepository, PecaRepository pecaRepository,
                           LojaService lojaService, ArmazenamentoService armazenamento) {
        this.fotoRepository = fotoRepository;
        this.pecaRepository = pecaRepository;
        this.lojaService = lojaService;
        this.armazenamento = armazenamento;
    }

    /**
     * Grava as fotos novas depois das que a peca ja tem, na ordem em que chegaram.
     * A primeira foto da peca vira a capa. A ordem final vem depois, no PATCH de ordem.
     *
     * Se algo falhar, nada fica gravado: o banco volta atras e os arquivos ja gravados
     * sao apagados quando a transacao termina sem commit.
     */
    @Transactional
    public List<FotoResponse> adicionar(Long idUsuario, Long idPeca, List<MultipartFile> arquivos) {
        daMinhaLoja(idUsuario, idPeca);
        List<MultipartFile> novas = arquivos == null ? List.of()
                : arquivos.stream().filter(a -> a != null && !a.isEmpty()).toList();
        if (novas.isEmpty()) {
            throw new DadosInvalidosException(CAMPO, "Envie pelo menos uma foto.");
        }
        long existentes = fotoRepository.countByIdPeca(idPeca);
        if (existentes + novas.size() > FOTOS_MAXIMAS) {
            throw new NaoProcessavelException("LIMITE_FOTOS", "O anúncio pode ter até " + FOTOS_MAXIMAS
                    + " fotos. Ele já tem " + existentes + ".");
        }

        List<String> gravadas = new ArrayList<>();
        apagarArquivosSeNaoConfirmar(gravadas);

        int ordem = fotoRepository.maiorOrdem(idPeca);
        boolean semCapa = existentes == 0;
        List<FotoResponse> resposta = new ArrayList<>();
        for (MultipartFile arquivo : novas) {
            String url = armazenamento.salvar(arquivo, "pecas/" + idPeca, CAMPO);
            gravadas.add(url);
            FotoPeca foto = fotoRepository.save(new FotoPeca(idPeca, url, ++ordem, semCapa));
            semCapa = false;
            resposta.add(paraResposta(foto));
        }
        return resposta;
    }

    // ----- Regras internas -----

    /** Peca que ainda existe e e da loja de quem esta logado: 404 ou 403, como no PecaService. */
    private Peca daMinhaLoja(Long idUsuario, Long idPeca) {
        Peca peca = pecaRepository.findByIdAndStatusNot(idPeca, StatusPeca.EXCLUIDO)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Anúncio não encontrado."));
        Long idLoja = lojaService.idDaLojaParaAnunciar(idUsuario);
        if (!peca.getIdLoja().equals(idLoja)) {
            throw new AcessoNegadoException("Este anúncio é de outra loja.");
        }
        return peca;
    }

    /**
     * O banco desfaz o insert num rollback, mas o arquivo no disco nao. Esta sincronizacao
     * apaga os arquivos da lista se a transacao terminar sem commit (erro aqui ou no commit).
     */
    private void apagarArquivosSeNaoConfirmar(List<String> urls) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    urls.forEach(armazenamento::remover);
                }
            }
        });
    }

    private static FotoResponse paraResposta(FotoPeca foto) {
        return new FotoResponse(foto.getId(), foto.getUrlImagem(), foto.getOrdem(), foto.isPrincipal());
    }
}