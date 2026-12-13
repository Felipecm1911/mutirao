package br.com.mutirao;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.Cookie;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

/**
 * Base dos testes de integração: Postgres real (Testcontainers), contexto compartilhado, dados isolados por teste
 * (cada teste cria os próprios usuários, organizações e projetos).
 */
// todos os cadastros dos testes vêm do mesmo IP: o limite por IP fica alto aqui (é testado direto no RateLimiterIT)
@SpringBootTest(properties = { "app.rate.signups-per-hour=100000" })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTest {

    protected static final String PASSWORD = "senha-forte-123";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    /** Nenhum teste manda e-mail de verdade; quem precisa do conteúdo captura pelo mock. */
    @MockitoBean
    protected JavaMailSender mail;

    /** Usuário logado: cookie da sessão + id + e-mail. */
    public record User(Cookie session, String id, String email) {}

    protected User user() throws Exception {
        String email = uniqueEmail();
        Cookie s = signup(email);
        return new User(s, jdbc.queryForObject("select id::text from app_user where email = ?", String.class, email), email);
    }

    protected Cookie signup(String email) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/signup").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Pessoa Teste\",\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isCreated()).andReturn();
        return sessionCookie(r);
    }

    protected Cookie login(String email, String password) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .andExpect(status().isOk()).andReturn();
        return sessionCookie(r);
    }

    protected ResultActions send(MockHttpServletRequestBuilder req, Cookie session, String json) throws Exception {
        return mvc.perform(req.with(csrf()).cookie(session).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    protected static String read(ResultActions r, String path) throws Exception {
        Object v = JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
        return String.valueOf(v);
    }

    protected static <T> List<T> readList(ResultActions r, String path) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path);
    }

    /** Organização nova cujo dono é `owner`. */
    protected String org(User owner) throws Exception {
        return read(send(post("/api/orgs"), owner.session(), "{\"name\":\"Org Teste\"}").andExpect(status().isCreated()), "$.id");
    }

    /** Põe alguém na organização direto no banco (o fluxo de convite tem teste próprio). */
    protected void join(String orgId, User u, String role) {
        jdbc.update("insert into org_member (org_id, user_id, role) values (?::uuid, ?::uuid, ?)", orgId, u.id(), role);
    }

    /** Projeto completo: organização do gerente + quadro padrão. Devolve o id. */
    protected String project(User manager, String orgId) throws Exception {
        String key = "P" + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        return read(send(post("/api/orgs/" + orgId + "/projects"), manager.session(),
                "{\"key\":\"%s\",\"name\":\"Projeto Teste\",\"description\":\"\"}".formatted(key))
                .andExpect(status().isCreated()), "$.id");
    }

    /** Inclui `u` na organização (MEMBER) e no projeto com o papel pedido. */
    protected void addToProject(User manager, String orgId, String projectId, User u, String role) throws Exception {
        join(orgId, u, "MEMBER");
        send(put("/api/projects/" + projectId + "/members/" + u.id()), manager.session(), "{\"role\":\"%s\"}".formatted(role))
                .andExpect(status().isNoContent());
    }

    protected List<String> columnIds(String projectId) {
        return jdbc.queryForList("select id::text from board_column where project_id = ?::uuid order by position", String.class,
                projectId);
    }

    protected static Cookie sessionCookie(MvcResult r) {
        Cookie c = r.getResponse().getCookie("SESSION");
        if (c == null) throw new AssertionError("Resposta sem cookie SESSION");
        return c;
    }

    protected static String uniqueEmail() {
        return "u" + UUID.randomUUID().toString().substring(0, 8) + "@teste.com";
    }
}
