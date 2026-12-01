package br.com.buscapeca.buscapecaapi.pedido.service;

import br.com.buscapeca.buscapecaapi.pedido.entity.Pedido;
import br.com.buscapeca.buscapecaapi.pedido.enums.StatusPedido;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Prazo de aceite (ADR-016 revisado): a loja tem 24 horas, contadas da criacao do pedido,
 * para aceitar ou recusar. Depois disso o pedido e cancelado sozinho pela TarefasDoPedido,
 * o estoque volta e, se o comprador ja pagou, o valor e estornado.
 */
public final class PrazoAceite {

    public static final Duration PRAZO = Duration.ofHours(24);

    public static final String MOTIVO_CANCELAMENTO =
            "Cancelado automaticamente: a loja não confirmou o pedido em 24 horas.";

    private PrazoAceite() {
    }

    /** Ate quando a loja pode aceitar. Null se o pedido nao esta aguardando aceite. */
    public static LocalDateTime limite(Pedido pedido) {
        if (pedido.getStatus() != StatusPedido.AGUARDANDO_ACEITE || pedido.getDataPedido() == null) {
            return null;
        }
        return pedido.getDataPedido().plus(PRAZO);
    }

    /** Aguardando aceite e com o prazo terminado em "agora". */
    public static boolean vencido(Pedido pedido, LocalDateTime agora) {
        LocalDateTime limite = limite(pedido);
        return limite != null && !agora.isBefore(limite);
    }
}
