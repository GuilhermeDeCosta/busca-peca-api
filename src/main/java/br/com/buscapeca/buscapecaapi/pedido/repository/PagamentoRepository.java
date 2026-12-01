package br.com.buscapeca.buscapecaapi.pedido.repository;

import br.com.buscapeca.buscapecaapi.pedido.entity.Pagamento;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPagamento;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPedido;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PagamentoRepository extends JpaRepository<Pagamento, Long> {

    Optional<Pagamento> findByIdPedido(Long idPedido);

    Optional<Pagamento> findByIdTransacaoExterna(String idTransacaoExterna);

    /**
     * Pagamentos num status cujo pedido esta num dos status dados. Usado para achar o que
     * ainda precisa ser estornado: pagamento aprovado de pedido recusado ou cancelado.
     */
    @Query("""
            SELECT pg FROM Pagamento pg, Pedido p
             WHERE p.id = pg.idPedido AND pg.status = :statusPagamento AND p.status IN :statusPedido
            """)
    List<Pagamento> findPorStatusEStatusDoPedido(@Param("statusPagamento") StatusPagamento statusPagamento,
                                                 @Param("statusPedido") Collection<StatusPedido> statusPedido);
}
