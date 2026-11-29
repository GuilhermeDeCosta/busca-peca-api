package br.com.buscapeca.buscapecaapi.seguranca;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * Rotas abertas sem login (Documentacao do Back-end, secao 5, acesso "Publico").
 * Os caminhos nao incluem o /api, que e o context-path da aplicacao.
 * Ao criar uma rota publica nova, acrescente aqui.
 */
public final class RotasPublicas {

    private static final PathPatternRequestMatcher.Builder ROTA = PathPatternRequestMatcher.withDefaults();

    /**
     * Rotas sem login. As que mudam dados (POST) continuam exigindo CSRF,
     * exceto as listadas em SEM_CSRF. O logout fica aberto para sempre
     * conseguir apagar o cookie, mesmo com a sessao vencida.
     */
    public static final RequestMatcher TODAS = new OrRequestMatcher(
            ROTA.matcher(HttpMethod.POST, "/auth/login"),
            ROTA.matcher(HttpMethod.POST, "/auth/logout"),
            ROTA.matcher(HttpMethod.GET, "/auth/csrf"),
            ROTA.matcher(HttpMethod.POST, "/auth/recuperar-senha"),
            ROTA.matcher(HttpMethod.POST, "/auth/redefinir-senha"),
            ROTA.matcher(HttpMethod.POST, "/usuarios"),
            ROTA.matcher(HttpMethod.GET, "/termos/vigentes"),
            ROTA.matcher(HttpMethod.GET, "/categorias"),
            ROTA.matcher(HttpMethod.GET, "/categorias/**"),
            ROTA.matcher(HttpMethod.GET, "/veiculos"),
            ROTA.matcher(HttpMethod.GET, "/veiculos/**"),
            ROTA.matcher(HttpMethod.GET, "/tags"),
            // Busca de pecas: publica, so mostra anuncios ativos de lojas ativas (BP1-158)
            ROTA.matcher(HttpMethod.GET, "/busca"),
            // Loja publica: so o id numerico, para /lojas/minha continuar exigindo login
            ROTA.matcher(HttpMethod.GET, "/lojas/{id:\\d+}"),
            // Detalhe da peca: publico para anuncios ativos; o dono tambem ve rascunho e pausado
            ROTA.matcher(HttpMethod.GET, "/pecas/{id:\\d+}"),
            // Imagens enviadas (fotos das pecas, BP1-142): a busca e o detalhe sao publicos
            ROTA.matcher(HttpMethod.GET, "/uploads/**"),
            // Webhook do Mercado Pago (ADR-016): confere a assinatura e le a order no Mercado Pago
            ROTA.matcher(HttpMethod.POST, "/pagamentos/webhook/**"),
            ROTA.matcher(HttpMethod.GET, "/actuator/health"),
            ROTA.matcher(HttpMethod.GET, "/actuator/health/**"),
            ROTA.matcher("/swagger-ui.html"),
            ROTA.matcher("/swagger-ui/**"),
            ROTA.matcher("/v3/api-docs/**"),
            ROTA.matcher("/error"));

    /**
     * Rotas sem verificacao de CSRF. O cadastro: o cadastro.js do front nao envia o
     * token, e criar conta nao abre sessao nem altera dados de ninguem. E o Webhook de
     * pagamento, que vem do Mercado Pago e e conferido pela assinatura x-signature.
     */
    public static final RequestMatcher SEM_CSRF = new OrRequestMatcher(
            ROTA.matcher(HttpMethod.POST, "/usuarios"),
            // Quem chama e o Mercado Pago, sem cookie nem token CSRF (ADR-016)
            ROTA.matcher(HttpMethod.POST, "/pagamentos/webhook/**"));

    /**
     * Rotas publicas que leem a sessao quando ela existe: a resposta muda para quem
     * esta logado. Sessao vencida ou invalida aqui nao da 401, so segue sem login.
     */
    public static final RequestMatcher SESSAO_OPCIONAL = new OrRequestMatcher(
            ROTA.matcher(HttpMethod.GET, "/pecas/{id:\\d+}"));

    private RotasPublicas() {
    }
}
