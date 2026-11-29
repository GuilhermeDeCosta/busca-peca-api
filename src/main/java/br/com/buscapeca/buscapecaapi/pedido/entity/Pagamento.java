package br.com.buscapeca.buscapecaapi.pedido.entity;

import br.com.buscapeca.buscapecaapi.pedido.enums.MetodoPagamentoOnline;
import br.com.buscapeca.buscapecaapi.pedido.enums.ProvedorPagamento;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPagamento;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Pagamento online de um pedido (V17, ADR-016). No maximo um por pedido: uma nova tentativa,
 * depois de recusa ou cancelamento, reaproveita a mesma linha com outra transacao externa.
 */
@Entity
@Table(name = "pagamento")
@Getter
@Setter
@NoArgsConstructor
public class Pagamento {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_pagamento")
    private Long id;

    @Column(name = "id_pedido", nullable = false, updatable = false)
    private Long idPedido;

    @Enumerated(EnumType.STRING)
    @Column(name = "provedor", nullable = false, length = 20)
    private ProvedorPagamento provedor;

    /** Preenchido quando o Mercado Pago informa como o comprador pagou. */
    @Enumerated(EnumType.STRING)
    @Column(name = "metodo", length = 30)
    private MetodoPagamentoOnline metodo;

    @Column(name = "valor", nullable = false, precision = 10, scale = 2)
    private BigDecimal valor;

    @Enumerated(EnumType.STRING)
    @Column(name = "status_pagamento", nullable = false, length = 20)
    private StatusPagamento status = StatusPagamento.PENDENTE;

    /** Id da order no Mercado Pago (ex.: ORDTST01...). */
    @Column(name = "id_transacao_externa", length = 64)
    private String idTransacaoExterna;

    /** Pagina do Mercado Pago onde o comprador paga. */
    @Column(name = "url_checkout", length = 500)
    private String urlCheckout;

    @Column(name = "data_pagamento")
    private LocalDateTime dataPagamento;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private LocalDateTime criadoEm;

    @Column(name = "atualizado_em", insertable = false, updatable = false)
    private LocalDateTime atualizadoEm;
}
