package br.com.buscapeca.buscapecaapi.pedido.repository;

import br.com.buscapeca.buscapecaapi.pedido.entity.Pedido;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPedido;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PedidoRepository extends JpaRepository<Pedido, Long> {

    /** Pedidos da compra, na ordem em que foram criados. */
    List<Pedido> findByIdCompraOrderByIdAsc(Long idCompra);

    /** Para gerar um codigo de retirada que ainda nao existe. */
    boolean existsByCodigoRetirada(String codigoRetirada);

    /**
     * O pedido com a linha bloqueada ate o fim da transacao: aceite e cancelamento ao mesmo
     * tempo nao passam os dois.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Pedido p WHERE p.id = :id")
    Optional<Pedido> travar(@Param("id") Long id);

    /**
     * Pedidos num status criados ate um momento: os que aguardam aceite ha mais de 24 horas
     * (PrazoAceite). So os ids, porque cada um e cancelado na sua propria transacao.
     */
    @Query("SELECT p.id FROM Pedido p WHERE p.status = :status AND p.dataPedido <= :ate ORDER BY p.id")
    List<Long> idsPorStatusCriadosAte(@Param("status") StatusPedido status, @Param("ate") LocalDateTime ate);

    /** Pedidos recebidos pela loja (BP1-26). */
    Page<Pedido> findByIdLoja(Long idLoja, Pageable pagina);

    Page<Pedido> findByIdLojaAndStatus(Long idLoja, StatusPedido status, Pageable pagina);

    /** Pedidos de varias compras de uma vez (historico do comprador). */
    List<Pedido> findByIdCompraInOrderByIdAsc(Collection<Long> idsCompra);

    /**
     * Quantos pedidos o comprador tem em cada status (cartoes de Meus pedidos). Cada linha:
     * [StatusPedido, Long].
     */
    @Query("""
            SELECT p.status, COUNT(p) FROM Pedido p, Compra c
             WHERE c.id = p.idCompra AND c.idComprador = :idComprador
             GROUP BY p.status
            """)
    List<Object[]> contarPorStatusDoComprador(@Param("idComprador") Long idComprador);
}
