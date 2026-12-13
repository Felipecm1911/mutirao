package br.com.mutirao.auth;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import br.com.mutirao.IntegrationTest;

class AuthIT extends IntegrationTest {

    @Test
    void cadastroEntraLogado() throws Exception {
        String email = uniqueEmail();
        Cookie s = signup(email);
        mvc.perform(get("/api/auth/me").cookie(s)).andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void emailDuplicadoMesmoComMaiusculas() throws Exception {
        String email = uniqueEmail();
        signup(email);
        mvc.perform(post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"X\",\"email\":\"%s\",\"password\":\"%s\"}".formatted(email.toUpperCase(), PASSWORD)))
                .andExpect(status().isConflict());
    }

    @Test
    void cadastroInvalidoDevolveCampos() throws Exception {
        mvc.perform(post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"email\":\"nao-e-email\",\"password\":\"123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(3));
    }

    @Test
    void loginESenhaErrada() throws Exception {
        String email = uniqueEmail();
        signup(email);
        mvc.perform(get("/api/auth/me").cookie(login(email, PASSWORD))).andExpect(status().isOk());
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"errada\"}".formatted(email)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void limitaTentativas() throws Exception {
        String email = uniqueEmail();
        signup(email);
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"%s\",\"password\":\"errada\"}".formatted(i % 2 == 0 ? email : email.toUpperCase())))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void contaInexistenteComASenhaDoHashFicticioDa401() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"senha-que-nao-existe\"}".formatted(uniqueEmail())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tentativasEspalhadasEmVariosIpsTambemSaoBarradas() throws Exception {
        String email = uniqueEmail();
        signup(email);
        for (int i = 0; i < 20; i++) {
            String ip = "10.0.0." + i; // 1 erro por IP: nunca bate o limite por IP
            mvc.perform(post("/api/auth/login").with(csrf()).with(r -> {
                        r.setRemoteAddr(ip);
                        return r;
                    }).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"%s\",\"password\":\"errada\"}".formatted(email)))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").with(csrf()).with(r -> {
                    r.setRemoteAddr("10.0.1.1");
                    return r;
                }).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void ataqueDeForaNaoTrancaODonoNoComputadorDeSempre() throws Exception {
        String email = uniqueEmail();
        signup(email);
        // a dona já entrou antes deste IP
        mvc.perform(post("/api/auth/login").with(csrf()).with(r -> {
                    r.setRemoteAddr("192.168.0.10");
                    return r;
                }).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk());
        for (int i = 0; i < 20; i++) {
            String ip = "10.9.0." + i;
            mvc.perform(post("/api/auth/login").with(csrf()).with(r -> {
                        r.setRemoteAddr(ip);
                        return r;
                    }).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"%s\",\"password\":\"errada\"}".formatted(email)))
                    .andExpect(status().isUnauthorized());
        }
        // de um IP novo, bloqueado; do IP de sempre, entra
        mvc.perform(post("/api/auth/login").with(csrf()).with(r -> {
                    r.setRemoteAddr("10.9.1.1");
                    return r;
                }).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isTooManyRequests());
        mvc.perform(post("/api/auth/login").with(csrf()).with(r -> {
                    r.setRemoteAddr("192.168.0.10");
                    return r;
                }).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk());
    }

    @Test
    void rotasExigemSessaoECsrf() throws Exception {
        mvc.perform(get("/api/orgs")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void logoutEncerraSessao() throws Exception {
        Cookie s = user().session();
        mvc.perform(post("/api/auth/logout").with(csrf()).cookie(s)).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").cookie(s)).andExpect(status().isUnauthorized());
    }

    @Test
    void contasDemoEntramEVeemAOrganizacao() throws Exception {
        Cookie ana = login("ana@mutirao.test", "demo1234");
        mvc.perform(get("/api/orgs").cookie(ana))
                .andExpect(jsonPath("$[?(@.name=='Estúdio Aurora')].role").value(org.hamcrest.Matchers.contains("OWNER")));
        // a Elisa só vê os projetos em que está (SITE como leitora, MKT como membro)
        Cookie elisa = login("elisa@mutirao.test", "demo1234");
        String org = jdbc.queryForObject("select id::text from organization where name = 'Estúdio Aurora'", String.class);
        mvc.perform(get("/api/orgs/" + org + "/projects").cookie(elisa)).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/orgs/" + org + "/projects").cookie(ana)).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void trocaONomeEASessaoAcompanha() throws Exception {
        Cookie s = user().session();
        send(patch("/api/auth/me"), s, "{\"name\":\"  Nome Novo \"}").andExpect(jsonPath("$.name").value("Nome Novo"));
        mvc.perform(get("/api/auth/me").cookie(s)).andExpect(jsonPath("$.name").value("Nome Novo"));
        send(patch("/api/auth/me"), s, "{\"name\":\"\"}").andExpect(status().isBadRequest());
    }
}
