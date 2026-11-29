package br.com.buscapeca.buscapecaapi.peca.repository;

import br.com.buscapeca.buscapecaapi.peca.entity.FotoPeca;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Fotos dos anuncios (BP1-142). A busca e a vitrine continuam lendo a foto principal
 * direto do banco (BuscaRepository e PecaVitrineRepository); este repositorio e do
 * envio, da remocao e da ordem das fotos.
 */
public interface FotoPecaRepository extends JpaRepository<FotoPeca, Long> {

    /** Galeria da peca, da capa (ordem 1) para a ultima. */
    List<FotoPeca> findByIdPecaOrderByOrdem(Long idPeca);

    /** Para conferir o limite de 5 fotos antes de gravar as novas. */
    long countByIdPeca(Long idPeca);

    /** A foto so e encontrada se for da peca informada na rota. */
    Optional<FotoPeca> findByIdAndIdPeca(Long id, Long idPeca);

    /** Maior ordem em uso, ou 0 se a peca nao tem fotos. As fotos novas entram depois dela. */
    @Query("select coalesce(max(f.ordem), 0) from FotoPeca f where f.idPeca = :idPeca")
    int maiorOrdem(@Param("idPeca") Long idPeca);

    /**
     * Primeira passada da reordenacao: leva todas as fotos para ordem + 100 e tira a capa.
     * Assim as posicoes finais (1 a 5) ficam livres e o uk_foto_peca_ordem e o
     * uk_foto_peca_principal (V16) nao barram a troca de lugar entre duas fotos.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update FotoPeca f set f.ordem = f.ordem + 100, f.principal = false where f.idPeca = :idPeca")
    void moverParaPosicoesProvisorias(@Param("idPeca") Long idPeca);
}