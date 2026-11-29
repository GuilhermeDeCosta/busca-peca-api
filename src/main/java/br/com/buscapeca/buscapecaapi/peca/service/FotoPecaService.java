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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Fotos do anuncio (BP1-47, 142): envio, remocao e ordem. O arquivo vai para o
 * ArmazenamentoService e o banco guarda a URL em foto_peca. So a loja dona mexe nas fotos.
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

    /**
     * Galeria da peca, da capa para a ultima, para o GET /pecas/{id} (BP1-142).
     * Quem chama ja conferiu se a peca pode ser vista.
     */
    @Transactional(readOnly = true)
    public List<FotoResponse> listar(Long idPeca) {
        return fotoRepository.findByIdPecaOrderByOrdem(idPeca).stream()
                .map(FotoPecaService::paraResposta)
                .toList();
    }

    /**
     * Remove a foto do anuncio. Se era a capa, a de menor ordem que sobrou assume.
     * O arquivo so e apagado depois do commit, para nao sumir se o banco voltar atras.
     */
    @Transactional
    public void remover(Long idUsuario, Long idPeca, Long idFoto) {
        daMinhaLoja(idUsuario, idPeca);
        FotoPeca foto = fotoRepository.findByIdAndIdPeca(idFoto, idPeca)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Foto não encontrada."));

        fotoRepository.delete(foto);
        // O Hibernate faz os DELETE depois dos UPDATE no flush; sem este flush, a nova capa
        // seria gravada com a antiga ainda no banco e o uk_foto_peca_principal (V16) barraria
        fotoRepository.flush();
        if (foto.isPrincipal()) {
            fotoRepository.findByIdPecaOrderByOrdem(idPeca).stream()
                    .findFirst()
                    .ifPresent(proxima -> proxima.setPrincipal(true));
        }
        apagarArquivoDepoisDoCommit(foto.getUrlImagem());
    }

    /**
     * Define a ordem da galeria com a lista de ids, como o salvarAnuncio do pecas.js manda
     * no fim do salvamento. A primeira vira a capa. A lista precisa ter cada foto do anuncio
     * uma unica vez; senao 422 ORDEM_FOTOS_INVALIDA.
     */
    @Transactional
    public List<FotoResponse> reordenar(Long idUsuario, Long idPeca, List<Long> ordem) {
        daMinhaLoja(idUsuario, idPeca);
        List<FotoPeca> atuais = fotoRepository.findByIdPecaOrderByOrdem(idPeca);
        Set<Long> idsAtuais = atuais.stream().map(FotoPeca::getId).collect(Collectors.toSet());
        Set<Long> idsPedidos = new HashSet<>(ordem);
        if (idsPedidos.size() != ordem.size() || !idsPedidos.equals(idsAtuais)) {
            throw new NaoProcessavelException("ORDEM_FOTOS_INVALIDA",
                    "A ordem precisa ter cada foto do anúncio uma única vez.");
        }
        if (atuais.isEmpty()) {
            return List.of();
        }

        // Duas passadas por causa do uk_foto_peca_ordem: primeiro todas vao para ordem + 100
        // (e perdem a capa), depois cada uma ganha a posicao final. O update em massa limpa
        // a sessao do Hibernate, entao as fotos sao lidas de novo antes da segunda passada.
        fotoRepository.moverParaPosicoesProvisorias(idPeca);
        Map<Long, FotoPeca> porId = fotoRepository.findByIdPecaOrderByOrdem(idPeca).stream()
                .collect(Collectors.toMap(FotoPeca::getId, Function.identity()));
        List<FotoResponse> resposta = new ArrayList<>();
        for (int i = 0; i < ordem.size(); i++) {
            FotoPeca foto = porId.get(ordem.get(i));
            foto.setOrdem(i + 1);
            foto.setPrincipal(i == 0);
            resposta.add(paraResposta(foto));
        }
        fotoRepository.flush();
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

    /** Apaga o arquivo so se a remocao no banco for confirmada. */
    private void apagarArquivoDepoisDoCommit(String url) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                armazenamento.remover(url);
            }
        });
    }

    private static FotoResponse paraResposta(FotoPeca foto) {
        return new FotoResponse(foto.getId(), foto.getUrlImagem(), foto.getOrdem(), foto.isPrincipal());
    }
}