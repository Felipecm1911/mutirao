package br.com.mutirao.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import br.com.mutirao.IntegrationTest;

class ReportIT extends IntegrationTest {

    private String task(User g, String project, String body) throws Exception {
        return read(send(post("/api/projects/" + project + "/tasks"), g.session(), body).andExpect(status().isCreated()), "$.id");
    }

    @Test
    void numerosDoProjeto() throws Exception {
        User g = user();
        User ana = user();
        String org = org(g);
        String p = project(g, org);
        addToProject(g, org, p, ana, "MEMBER");
        jdbc.update("update app_user set name = 'Ana' where id = ?::uuid", ana.id());
        List<String> cols = columnIds(p);
        String done = cols.get(3);

        task(g, p, "{\"title\":\"Atrasada\",\"priority\":\"URGENT\",\"dueDate\":\"2020-01-01\",\"assigneeIds\":[\"%s\"]}".formatted(ana.id()));
        task(g, p, "{\"title\":\"Feita\",\"priority\":\"LOW\",\"columnId\":\"%s\",\"assigneeIds\":[\"%s\"]}".formatted(done, ana.id()));
        task(g, p, "{\"title\":\"Feita sem dono\",\"priority\":\"LOW\",\"columnId\":\"%s\"}".formatted(done));
        task(g, p, "{\"title\":\"Aberta\",\"priority\":\"HIGH\"}");
        // uma tarefa criada e concluída há 20 dias (fora da semana atual)
        String old = task(g, p, "{\"title\":\"Antiga\",\"priority\":\"LOW\",\"columnId\":\"%s\"}".formatted(done));
        jdbc.update("update task set created_at = now() - interval '20 days', completed_at = now() - interval '20 days' where id = ?::uuid", old);

        ResultActions r = mvc.perform(get("/api/projects/" + p + "/report").cookie(ana.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.total").value(5))
                .andExpect(jsonPath("$.totals.open").value(2))
                .andExpect(jsonPath("$.totals.done").value(3))
                .andExpect(jsonPath("$.totals.overdue").value(1))
                .andExpect(jsonPath("$.totals.progress").value(60))
                .andExpect(jsonPath("$.weekly.length()").value(12))
                .andExpect(jsonPath("$.weekly[11].created").value(4))
                .andExpect(jsonPath("$.weekly[11].completed").value(2))
                .andExpect(jsonPath("$.burnup.length()").value(30))
                .andExpect(jsonPath("$.burnup[29].total").value(5))
                .andExpect(jsonPath("$.burnup[29].done").value(3))
                .andExpect(jsonPath("$.burnup[0].done").value(0))
                .andExpect(jsonPath("$.byColumn[0].count").value(2))
                .andExpect(jsonPath("$.byColumn[3].count").value(3))
                .andExpect(jsonPath("$.byPriority[0].key").value("URGENT"))
                .andExpect(jsonPath("$.byPriority[0].count").value(1))
                .andExpect(jsonPath("$.byPriority[3].count").value(0));
        // por responsável: Ana tem 1 aberta (atrasada) e 1 feita; sem responsável: 1 aberta e 2 feitas
        assertThat(readList(r, "$.byAssignee[?(@.name=='Ana')].open")).containsExactly(1);
        assertThat(readList(r, "$.byAssignee[?(@.name=='Ana')].overdue")).containsExactly(1);
        assertThat(readList(r, "$.byAssignee[?(@.name=='Ana')].done")).containsExactly(1);
        assertThat(readList(r, "$.byAssignee[?(@.userId==null)].done")).containsExactly(2);

        mvc.perform(get("/api/projects/" + p + "/report").cookie(user().session())).andExpect(status().isNotFound());
    }

    @Test
    void planilhaNeutralizaFormulas() throws Exception {
        User g = user();
        String p = project(g, org(g));
        task(g, p, "{\"title\":\"=HYPERLINK(\\\"http://x\\\")\",\"priority\":\"MEDIUM\",\"dueDate\":\"2030-05-04\"}");
        var res = mvc.perform(get("/api/projects/" + p + "/tasks.csv").cookie(g.session()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString(".csv")))
                .andReturn().getResponse();
        String csv = new String(res.getContentAsByteArray(), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("﻿Tarefa;Título;Coluna");
        assertThat(csv).contains("\"'=HYPERLINK(\"\"http://x\"\")\";A fazer;Média;;;;04/05/2030");
    }

    @Test
    void atividadeDaOrganizacaoSoDosProjetosVisiveis() throws Exception {
        User g = user();
        User membro = user();
        String org = org(g);
        String visivel = project(g, org);
        String oculto = project(g, org);
        addToProject(g, org, visivel, membro, "VIEWER");
        task(g, visivel, "{\"title\":\"Pode ver\",\"priority\":\"LOW\"}");
        task(g, oculto, "{\"title\":\"Segredo\",\"priority\":\"LOW\"}");
        mvc.perform(get("/api/orgs/" + org + "/activity").cookie(membro.session()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].changes[0].to").value("Pode ver"));
        mvc.perform(get("/api/orgs/" + org + "/activity").cookie(g.session())).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/orgs/" + org + "/activity").cookie(user().session())).andExpect(status().isNotFound());
    }
}
