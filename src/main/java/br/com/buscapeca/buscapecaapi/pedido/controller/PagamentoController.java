package br.com.buscapeca.buscapecaapi.pedido.controller;

import br.com.buscapeca.buscapecaapi.pedido.dto.PagamentoResponse;
import br.com.buscapeca.buscapecaapi.pedido.service.PagamentoService;
import br.com.buscapeca.buscapecaapi.seguranca.UsuarioLogado;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pagamento online do pedido (ADR-016). Exige login. O comprador inicia; o comprador e a loja
 * do pedido consultam.
 */
@RestController
@RequestMapping("/pedidos/{id:\\d+}/pagamento")
public class PagamentoController {

    private final PagamentoService pagamentoService;
    private final UsuarioLogado usuarioLogado;

    public PagamentoController(PagamentoService pagamentoService, UsuarioLogado usuarioLogado) {
        this.pagamentoService = pagamentoService;
        this.usuarioLogado = usuarioLogado;
    }

    /**
     * Cria a cobranca no Mercado Pago e devolve urlCheckout, a pagina onde o comprador paga.
     * 409 AGUARDANDO_ACEITE antes do aceite da loja; 409 PEDIDO_JA_PAGO se ja foi pago;
     * 503/504 se o Mercado Pago estiver fora (o pagamento continua combinado com a loja).
     */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PagamentoResponse iniciar(@PathVariable Long id) {
        return pagamentoService.iniciar(usuarioLogado.id(), id);
    }

    /** Situacao do pagamento. 404 se o pedido ainda nao foi pago pela plataforma. */
    @GetMapping
    public PagamentoResponse obter(@PathVariable Long id) {
        return pagamentoService.obter(usuarioLogado.id(), id);
    }
}
