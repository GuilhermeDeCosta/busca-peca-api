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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Envio de fotos: limite, capa, dono da peca e limpeza dos arquivos num rollback. Sem banco.
 * A sincronizacao de transacao e ligada a mao, como o @Transactional faria.
 */
@ExtendWith(MockitoExtension.class)
class FotoPecaServiceTest {

    private static final Long USUARIO = 1L;
    private static final Long LOJA = 10L;
    private static final Long PECA = 100L;
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};

    @Mock
    private FotoPecaRepository fotoRepository;
    @Mock
    private PecaRepository pecaRepository;
    @Mock
    private LojaService lojaService;
    @Mock
    private ArmazenamentoService armazenamento;

    private FotoPecaService service;

    @BeforeEach
    void preparar() {
        service = new FotoPecaService(fotoRepository, pecaRepository, lojaService, armazenamento);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void limpar() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    @DisplayName("Peca sem fotos: grava na ordem do envio e a primeira vira a capa")
    void primeiroEnvio() {
        pecaDaMinhaLoja();
        when(fotoRepository.countByIdPeca(PECA)).thenReturn(0L);
        when(fotoRepository.maiorOrdem(PECA)).thenReturn(0);
        urlsDoArmazenamento();
        idsDoBanco();

        List<FotoResponse> r = service.adicionar(USUARIO, PECA, List.of(foto("a"), foto("b"), foto("c")));

        assertThat(r).extracting(FotoResponse::ordem).containsExactly(1, 2, 3);
        assertThat(r).extracting(FotoResponse::principal).containsExactly(true, false, false);
        assertThat(r).extracting(FotoResponse::idFoto).doesNotContainNull();
        assertThat(r.get(0).url()).isEqualTo("/api/uploads/pecas/100/1.jpg");
    }

    @Test
    @DisplayName("Peca que ja tem fotos: as novas entram depois da maior ordem e sem trocar a capa")
    void envioSeguinte() {
        pecaDaMinhaLoja();
        when(fotoRepository.countByIdPeca(PECA)).thenReturn(3L);
        when(fotoRepository.maiorOrdem(PECA)).thenReturn(4); // uma foto foi removida antes
        urlsDoArmazenamento();
        idsDoBanco();

        List<FotoResponse> r = service.adicionar(USUARIO, PECA, List.of(foto("d"), foto("e")));

        assertThat(r).extracting(FotoResponse::ordem).containsExactly(5, 6);
        assertThat(r).extracting(FotoResponse::principal).containsOnly(false);
    }

    @Test
    @DisplayName("Passar de 5 fotos no anuncio da 422 LIMITE_FOTOS e nao grava nada")
    void limite() {
        pecaDaMinhaLoja();
        when(fotoRepository.countByIdPeca(PECA)).thenReturn(4L);

        assertThatThrownBy(() -> service.adicionar(USUARIO, PECA, List.of(foto("a"), foto("b"))))
                .isInstanceOf(NaoProcessavelException.class)
                .satisfies(e -> assertThat(((NaoProcessavelException) e).getCodigo()).isEqualTo("LIMITE_FOTOS"));
        verify(armazenamento, never()).salvar(any(), any(), any());
    }

    @Test
    @DisplayName("Sem arquivo (ou so arquivos vazios) da 400 no campo fotos")
    void semFoto() {
        pecaDaMinhaLoja();
        MockMultipartFile vazio = new MockMultipartFile("fotos", "vazio.jpg", "image/jpeg", new byte[0]);

        assertThatThrownBy(() -> service.adicionar(USUARIO, PECA, null))
                .isInstanceOf(DadosInvalidosException.class);
        assertThatThrownBy(() -> service.adicionar(USUARIO, PECA, List.of(vazio)))
                .isInstanceOf(DadosInvalidosException.class)
                .satisfies(e -> assertThat(((DadosInvalidosException) e).getCampo()).isEqualTo("fotos"));
    }

    @Test
    @DisplayName("Peca de outra loja da 403; peca excluida ou inexistente da 404")
    void dono() {
        Peca deOutra = peca(99L);
        when(pecaRepository.findByIdAndStatusNot(PECA, StatusPeca.EXCLUIDO)).thenReturn(Optional.of(deOutra));
        when(lojaService.idDaLojaParaAnunciar(USUARIO)).thenReturn(LOJA);

        assertThatThrownBy(() -> service.adicionar(USUARIO, PECA, List.of(foto("a"))))
                .isInstanceOf(AcessoNegadoException.class);

        when(pecaRepository.findByIdAndStatusNot(PECA, StatusPeca.EXCLUIDO)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.adicionar(USUARIO, PECA, List.of(foto("a"))))
                .isInstanceOf(RecursoNaoEncontradoException.class);
    }

    @Test
    @DisplayName("Se a transacao nao confirmar, apaga os arquivos que ja tinham sido gravados")
    void rollbackApagaArquivos() {
        pecaDaMinhaLoja();
        when(fotoRepository.countByIdPeca(PECA)).thenReturn(0L);
        when(fotoRepository.maiorOrdem(PECA)).thenReturn(0);
        urlsDoArmazenamento();
        idsDoBanco();

        service.adicionar(USUARIO, PECA, List.of(foto("a"), foto("b")));
        terminarTransacao(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(armazenamento).remover("/api/uploads/pecas/100/1.jpg");
        verify(armazenamento).remover("/api/uploads/pecas/100/2.jpg");
    }

    @Test
    @DisplayName("Com commit, os arquivos ficam")
    void commitMantemArquivos() {
        pecaDaMinhaLoja();
        when(fotoRepository.countByIdPeca(PECA)).thenReturn(0L);
        when(fotoRepository.maiorOrdem(PECA)).thenReturn(0);
        urlsDoArmazenamento();
        idsDoBanco();

        service.adicionar(USUARIO, PECA, List.of(foto("a")));
        terminarTransacao(TransactionSynchronization.STATUS_COMMITTED);

        verify(armazenamento, never()).remover(any());
    }

    // ----- Apoio -----

    private void pecaDaMinhaLoja() {
        when(pecaRepository.findByIdAndStatusNot(PECA, StatusPeca.EXCLUIDO)).thenReturn(Optional.of(peca(LOJA)));
        when(lojaService.idDaLojaParaAnunciar(USUARIO)).thenReturn(LOJA);
    }

    private static Peca peca(Long idLoja) {
        Peca peca = new Peca();
        peca.setId(PECA);
        peca.setIdLoja(idLoja);
        return peca;
    }

    /** O armazenamento devolve /api/uploads/pecas/100/1.jpg, 2.jpg... na ordem das chamadas. */
    private void urlsDoArmazenamento() {
        AtomicLong contador = new AtomicLong();
        when(armazenamento.salvar(any(MultipartFile.class), eq("pecas/" + PECA), eq("fotos")))
                .thenAnswer(inv -> "/api/uploads/pecas/" + PECA + "/" + contador.incrementAndGet() + ".jpg");
    }

    /** O banco devolve a foto com id, como o IDENTITY faria. */
    private void idsDoBanco() {
        AtomicLong contador = new AtomicLong(500);
        when(fotoRepository.save(any(FotoPeca.class))).thenAnswer(inv -> {
            FotoPeca foto = inv.getArgument(0);
            ReflectionTestUtils.setField(foto, "id", contador.incrementAndGet());
            return foto;
        });
    }

    private static void terminarTransacao(int status) {
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCompletion(status));
    }

    private static MockMultipartFile foto(String nome) {
        return new MockMultipartFile("fotos", nome + ".jpg", "image/jpeg", JPEG);
    }
}