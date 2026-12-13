package br.com.mutirao.shared.security;

import java.io.Serializable;
import java.security.Principal;
import java.util.List;
import java.util.UUID;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Usuário logado, guardado na sessão. getName() devolve o id: o Spring Session indexa as sessões por ele,
 * o que permite derrubar as sessões de quem trocou a senha. Papéis valem por organização e por projeto
 * (consultados no banco a cada pedido), nunca na sessão.
 */
public record CurrentUser(UUID id, String email, String name) implements Principal, Serializable {

    @Override
    public String getName() {
        return id.toString();
    }

    public Authentication toAuthentication() {
        return UsernamePasswordAuthenticationToken.authenticated(this, null, List.of());
    }

    /** Usuário da requisição atual; as rotas de negócio exigem login. */
    public static CurrentUser get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CurrentUser u) {
            return u;
        }
        throw new IllegalStateException("Sem usuário autenticado");
    }
}
