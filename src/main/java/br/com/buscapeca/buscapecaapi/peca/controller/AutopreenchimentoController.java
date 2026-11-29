package br.com.buscapeca.buscapecaapi.peca.controller;

import br.com.buscapeca.buscapecaapi.peca.dto.ReferenciaPecaResponse;
import br.com.buscapeca.buscapecaapi.peca.service.AutopreenchimentoService;
import br.com.buscapeca.buscapecaapi.seguranca.UsuarioLogado;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Autopreenchimento do cadastro de peca pelo codigo (BP1-9, 63; ADR-002). */
@RestController
@RequestMapping("/pecas")
public class AutopreenchimentoController {

    private final AutopreenchimentoService service;
    private final UsuarioLogado usuarioLogado;

    public AutopreenchimentoController(AutopreenchimentoService service, UsuarioLogado usuarioLogado) {
        this.service = service;
        this.usuarioLogado = usuarioLogado;
    }

    /**
     * Consulta o codigo OEM, EAN ou SKU e devolve os dados para pre-preencher o formulario.
     * So quem tem loja. 404 quando ninguem conhece o codigo; 504 TEMPO_ESGOTADO quando a
     * base passa de 3 s; 503 BASE_INDISPONIVEL quando ela falha. Nos tres casos a tela
     * libera o preenchimento manual.
     */
    @GetMapping("/autopreenchimento")
    public ReferenciaPecaResponse consultar(@RequestParam(required = false) String tipo,
                                            @RequestParam(required = false) String codigo) {
        return service.consultar(usuarioLogado.id(), tipo, codigo);
    }
}
