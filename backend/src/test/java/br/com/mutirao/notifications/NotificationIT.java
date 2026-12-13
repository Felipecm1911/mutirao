package br.com.mutirao.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import br.com.mutirao.IntegrationTest;

class NotificationIT extends IntegrationTest {

    @Autowired
    DueSoonJob job;

    @Test
    void venceAmanhaAvisaUmaVezSoQuemEhResponsavel() throws Exception {
        User g = user();
        User ana = user();
        String org = org(g);
        String p = project(g, org);
        addToProject(g, org, p, ana, "MEMBER");
        LocalDate today = LocalDate.of(2031, 3, 10);
        String url = "/api/projects/" + p + "/tasks";
        send(post(url), g.session(), "{\"title\":\"Amanhã\",\"priority\":\"LOW\",\"dueDate\":\"2031-03-11\",\"assigneeIds\":[\"%s\"]}"
                .formatted(ana.id())).andExpect(status().isCreated());
        send(post(url), g.session(), "{\"title\":\"Depois\",\"priority\":\"LOW\",\"dueDate\":\"2031-03-12\",\"assigneeIds\":[\"%s\"]}"
                .formatted(ana.id()));
        send(post(url), g.session(), "{\"title\":\"Sem dono\",\"priority\":\"LOW\",\"dueDate\":\"2031-03-11\"}");
        send(post("/api/notifications/read"), ana.session(), "").andExpect(status().isNoContent());

        assertThat(job.run(today)).isGreaterThanOrEqualTo(1);
        job.run(today); // rodar de novo não duplica
        assertThat(jdbc.queryForObject("""
                select count(*) from notification where user_id = ?::uuid and type = 'DUE_SOON'
                """, Long.class, ana.id())).isEqualTo(1);
        mvc.perform(get("/api/notifications").cookie(ana.session()))
                .andExpect(jsonPath("$[0].type").value("DUE_SOON"))
                .andExpect(jsonPath("$[0].text").value(endsWith("vence amanhã: Amanhã")));
    }

    @Test
    void marcarComoLidaSoAfetaAsProprias() throws Exception {
        User g = user();
        User ana = user();
        String org = org(g);
        String p = project(g, org);
        addToProject(g, org, p, ana, "MEMBER");
        for (int i = 0; i < 2; i++) {
            send(post("/api/projects/" + p + "/tasks"), g.session(),
                    "{\"title\":\"T%d\",\"priority\":\"LOW\",\"assigneeIds\":[\"%s\"]}".formatted(i, ana.id()));
        }
        mvc.perform(get("/api/notifications/unread").cookie(ana.session())).andExpect(jsonPath("$.count").value(2));
        String id = read(mvc.perform(get("/api/notifications").cookie(ana.session())), "$[0].id");
        // outra pessoa tentando marcar a notificação da Ana não muda nada
        send(post("/api/notifications/" + id + "/read"), g.session(), "").andExpect(status().isNoContent());
        mvc.perform(get("/api/notifications/unread").cookie(ana.session())).andExpect(jsonPath("$.count").value(2));
        send(post("/api/notifications/" + id + "/read"), ana.session(), "");
        mvc.perform(get("/api/notifications/unread").cookie(ana.session())).andExpect(jsonPath("$.count").value(1));
        send(post("/api/notifications/read"), ana.session(), "");
        mvc.perform(get("/api/notifications/unread").cookie(ana.session())).andExpect(jsonPath("$.count").value(0));
    }
}
