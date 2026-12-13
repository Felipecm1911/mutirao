package br.com.mutirao.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.web.servlet.ResultActions;

import br.com.mutirao.IntegrationTest;

class PasswordResetIT extends IntegrationTest {

    private ResultActions anonymous(String url, String json) throws Exception {
        return mvc.perform(post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    /** Pede o link e devolve o token lido do e-mail enviado. */
    private String requestToken(String email) throws Exception {
        clearInvocations(mail);
        anonymous("/api/auth/password/forgot", "{\"email\":\"" + email + "\"}").andExpect(status().isNoContent());
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly(email.toLowerCase());
        Matcher m = Pattern.compile("redefinir-senha\\?token=([A-Za-z0-9_-]+)").matcher(sent.getValue().getText());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    @Test
    void linkRedefineASenhaUmaVezEDerrubaAsSessoes() throws Exception {
        String email = uniqueEmail();
        Cookie old = signup(email);
        String token = requestToken(email.toUpperCase()); // e-mail sem diferenciar maiúsculas

        // o banco guarda só o hash
        assertThat(jdbc.queryForObject("select count(*) from password_reset where token_hash = ?", Long.class, token)).isZero();

        anonymous("/api/auth/password/reset", "{\"token\":\"%s\",\"password\":\"nova-senha-456\"}".formatted(token))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").cookie(old)).andExpect(status().isUnauthorized());
        anonymous("/api/auth/login", "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD))
                .andExpect(status().isUnauthorized());
        login(email, "nova-senha-456");

        // uso único
        anonymous("/api/auth/password/reset", "{\"token\":\"%s\",\"password\":\"outra-senha-789\"}".formatted(token))
                .andExpect(status().isBadRequest());
    }

    @Test
    void contaInexistenteRespondeIgualENaoEnviaNada() throws Exception {
        clearInvocations(mail);
        anonymous("/api/auth/password/forgot", "{\"email\":\"ninguem-" + System.nanoTime() + "@teste.com\"}")
                .andExpect(status().isNoContent());
        verify(mail, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void linkVencidoOuInventadoNaoFunciona() throws Exception {
        String email = uniqueEmail();
        signup(email);
        String token = requestToken(email);
        jdbc.update("update password_reset set expires_at = now() - interval '1 minute' where user_id = "
                + "(select id from app_user where email = ?)", email);
        anonymous("/api/auth/password/reset", "{\"token\":\"%s\",\"password\":\"nova-senha-456\"}".formatted(token))
                .andExpect(status().isBadRequest());
        anonymous("/api/auth/password/reset", "{\"token\":\"inventado\",\"password\":\"nova-senha-456\"}")
                .andExpect(status().isBadRequest());
        anonymous("/api/auth/password/reset", "{\"token\":\"x\",\"password\":\"curta\"}").andExpect(status().isBadRequest());
    }

    @Test
    void muitosPedidosParaOMesmoEmailSaoBarrados() throws Exception {
        String email = uniqueEmail();
        for (int i = 0; i < 3; i++) {
            anonymous("/api/auth/password/forgot", "{\"email\":\"" + email + "\"}").andExpect(status().isNoContent());
        }
        anonymous("/api/auth/password/forgot", "{\"email\":\"" + email + "\"}").andExpect(status().isTooManyRequests());
    }
}
