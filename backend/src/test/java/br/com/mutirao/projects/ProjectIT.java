package br.com.mutirao.projects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;

import br.com.mutirao.IntegrationTest;

class ProjectIT extends IntegrationTest {

    @Test
    void criaComQuadroPadraoEQuemCriaGerencia() throws Exception {
        User ana = user();
        String org = org(ana);
        send(post("/api/orgs/" + org + "/projects"), ana.session(), "{\"key\":\"site\",\"name\":\"Site novo\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.key").value("SITE"))
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.columns.length()").value(4))
                .andExpect(jsonPath("$.columns[3].category").value("DONE"));
        // sigla única na organização
        send(post("/api/orgs/" + org + "/projects"), ana.session(), "{\"key\":\"SITE\",\"name\":\"Outro\"}")
                .andExpect(status().isConflict());
        send(post("/api/orgs/" + org + "/projects"), ana.session(), "{\"key\":\"1X\",\"name\":\"Outro\"}")
                .andExpect(status().isBadRequest());
        // em outra organização a mesma sigla pode
        send(post("/api/orgs/" + org(ana) + "/projects"), ana.session(), "{\"key\":\"SITE\",\"name\":\"Site\"}")
                .andExpect(status().isCreated());
    }

    @Test
    void membroDaOrganizacaoSoVeProjetosEmQueEsta() throws Exception {
        User dono = user();
        User admin = user();
        User membro = user();
        String org = org(dono);
        join(org, admin, "ADMIN");
        join(org, membro, "MEMBER");
        String projeto = project(dono, org);

        mvc.perform(get("/api/projects/" + projeto).cookie(membro.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/orgs/" + org + "/projects").cookie(membro.session())).andExpect(jsonPath("$.length()").value(0));
        // admin da organização vê e gerencia todos
        mvc.perform(get("/api/projects/" + projeto).cookie(admin.session())).andExpect(jsonPath("$.role").value("MANAGER"));
        mvc.perform(get("/api/orgs/" + org + "/projects").cookie(admin.session())).andExpect(jsonPath("$.length()").value(1));
        // de fora da organização: 404, mesmo sabendo o id
        mvc.perform(get("/api/projects/" + projeto).cookie(user().session())).andExpect(status().isNotFound());
    }

    @Test
    void matrizDePermissoesDoProjeto() throws Exception {
        User gerente = user();
        User membro = user();
        User leitor = user();
        String org = org(gerente);
        String projeto = project(gerente, org);
        addToProject(gerente, org, projeto, membro, "MEMBER");
        addToProject(gerente, org, projeto, leitor, "VIEWER");
        String coluna = "{\"name\":\"Bloqueado\",\"category\":\"IN_PROGRESS\"}";
        String etiqueta = "{\"name\":\"bug\",\"color\":\"#ff0000\"}";

        for (User u : List.of(membro, leitor)) {
            mvc.perform(get("/api/projects/" + projeto).cookie(u.session())).andExpect(status().isOk());
            send(post("/api/projects/" + projeto + "/columns"), u.session(), coluna).andExpect(status().isForbidden());
            send(post("/api/projects/" + projeto + "/labels"), u.session(), etiqueta).andExpect(status().isForbidden());
            send(put("/api/projects/" + projeto + "/members/" + u.id()), u.session(), "{\"role\":\"MANAGER\"}")
                    .andExpect(status().isForbidden());
            send(delete("/api/projects/" + projeto), u.session(), "").andExpect(status().isForbidden());
        }
        send(post("/api/projects/" + projeto + "/columns"), gerente.session(), coluna).andExpect(status().isCreated());
        send(post("/api/projects/" + projeto + "/labels"), gerente.session(), etiqueta).andExpect(status().isCreated());
        send(post("/api/projects/" + projeto + "/labels"), gerente.session(), etiqueta).andExpect(status().isConflict());
    }

    @Test
    void soGenteDaOrganizacaoEntraNoProjeto() throws Exception {
        User gerente = user();
        String org = org(gerente);
        String projeto = project(gerente, org);
        send(put("/api/projects/" + projeto + "/members/" + user().id()), gerente.session(), "{\"role\":\"MEMBER\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void adicionarEquipeCopiaOsMembrosSemRebaixar() throws Exception {
        User gerente = user();
        User a = user();
        User b = user();
        String org = org(gerente);
        join(org, a, "MEMBER");
        join(org, b, "MEMBER");
        String projeto = project(gerente, org);
        String team = read(send(post("/api/orgs/" + org + "/teams"), gerente.session(), "{\"name\":\"Time\"}"), "$.id");
        send(put("/api/teams/" + team + "/members"), gerente.session(),
                "{\"userIds\":[\"%s\",\"%s\",\"%s\"]}".formatted(gerente.id(), a.id(), b.id()));

        send(post("/api/projects/" + projeto + "/teams/" + team), gerente.session(), "").andExpect(status().isNoContent());
        mvc.perform(get("/api/projects/" + projeto).cookie(a.session())).andExpect(jsonPath("$.role").value("MEMBER"));
        assertThat(jdbc.queryForObject("select role from project_member where project_id = ?::uuid and user_id = ?::uuid",
                String.class, projeto, gerente.id())).isEqualTo("MANAGER");

        // equipe de outra organização: 404
        User outro = user();
        String outraOrg = org(outro);
        join(outraOrg, gerente, "MEMBER");
        String outraEquipe = read(send(post("/api/orgs/" + outraOrg + "/teams"), outro.session(), "{\"name\":\"X\"}"), "$.id");
        send(post("/api/projects/" + projeto + "/teams/" + outraEquipe), gerente.session(), "").andExpect(status().isNotFound());
    }

    @Test
    void colunas() throws Exception {
        User g = user();
        String org = org(g);
        String projeto = project(g, org);
        List<String> cols = columnIds(projeto);

        // reordenar exige a lista completa
        send(put("/api/projects/" + projeto + "/columns/order"), g.session(), "{\"ids\":[\"%s\"]}".formatted(cols.get(0)))
                .andExpect(status().isConflict());
        send(put("/api/projects/" + projeto + "/columns/order"), g.session(),
                "{\"ids\":[\"%s\",\"%s\",\"%s\",\"%s\"]}".formatted(cols.get(3), cols.get(0), cols.get(1), cols.get(2)))
                .andExpect(status().isNoContent());
        assertThat(columnIds(projeto).get(0)).isEqualTo(cols.get(3));

        send(patch("/api/columns/" + cols.get(0)), g.session(), "{\"name\":\"Backlog\",\"category\":\"TODO\",\"wipLimit\":3}")
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/projects/" + projeto).cookie(g.session()))
                .andExpect(jsonPath("$.columns[1].name").value("Backlog"))
                .andExpect(jsonPath("$.columns[1].wipLimit").value(3));
        send(patch("/api/columns/" + cols.get(0)), g.session(), "{\"name\":\"B\",\"category\":\"TODO\",\"wipLimit\":0}")
                .andExpect(status().isBadRequest());

        // coluna com tarefa não sai; a última coluna também não
        send(post("/api/projects/" + projeto + "/tasks"), g.session(),
                "{\"title\":\"T\",\"priority\":\"LOW\",\"columnId\":\"%s\"}".formatted(cols.get(1))).andExpect(status().isCreated());
        send(delete("/api/columns/" + cols.get(1)), g.session(), "").andExpect(status().isConflict());
        send(delete("/api/columns/" + cols.get(2)), g.session(), "").andExpect(status().isNoContent());
        send(delete("/api/columns/" + cols.get(3)), g.session(), "").andExpect(status().isNoContent());
        send(delete("/api/columns/" + cols.get(0)), g.session(), "").andExpect(status().isNoContent());
        assertThat(columnIds(projeto)).containsExactly(cols.get(1));
    }

    @Test
    void colunaQueViraConcluidoMarcaAsTarefasEVoltarDesmarca() throws Exception {
        User g = user();
        String projeto = project(g, org(g));
        List<String> cols = columnIds(projeto);
        String na = read(send(post("/api/projects/" + projeto + "/tasks"), g.session(),
                "{\"title\":\"Na coluna\",\"priority\":\"LOW\",\"columnId\":\"%s\"}".formatted(cols.get(1))), "$.id");
        String fora = read(send(post("/api/projects/" + projeto + "/tasks"), g.session(),
                "{\"title\":\"Fora\",\"priority\":\"LOW\",\"columnId\":\"%s\"}".formatted(cols.get(0))), "$.id");
        String completed = "select completed_at is not null from task where id = ?::uuid";

        send(patch("/api/columns/" + cols.get(1)), g.session(), "{\"name\":\"Entregue\",\"category\":\"DONE\"}")
                .andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject(completed, Boolean.class, na)).isTrue();
        assertThat(jdbc.queryForObject(completed, Boolean.class, fora)).isFalse();
        // a coluna deixa de ser "concluído": a tarefa dela volta a ficar aberta e some dos relatórios
        send(patch("/api/columns/" + cols.get(1)), g.session(), "{\"name\":\"Em andamento\",\"category\":\"IN_PROGRESS\"}")
                .andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject(completed, Boolean.class, na)).isFalse();
        mvc.perform(get("/api/projects/" + projeto + "/report").cookie(g.session())).andExpect(jsonPath("$.totals.done").value(0));
    }

    @Test
    void projetoArquivadoEhSoLeitura() throws Exception {
        User g = user();
        String org = org(g);
        String projeto = project(g, org);
        send(post("/api/projects/" + projeto + "/archive"), g.session(), "{\"archived\":true}")
                .andExpect(jsonPath("$.archived").value(true));
        send(post("/api/projects/" + projeto + "/labels"), g.session(), "{\"name\":\"x\",\"color\":\"#000000\"}")
                .andExpect(status().isConflict());
        send(post("/api/projects/" + projeto + "/archive"), g.session(), "{\"archived\":false}")
                .andExpect(jsonPath("$.archived").value(false));
    }

    @Test
    void edicaoConcorrenteDoProjetoDaConflito() throws Exception {
        User g = user();
        String projeto = project(g, org(g));
        send(patch("/api/projects/" + projeto), g.session(), "{\"name\":\"A\",\"version\":0}").andExpect(status().isOk());
        send(patch("/api/projects/" + projeto), g.session(), "{\"name\":\"B\",\"version\":0}").andExpect(status().isConflict());
    }

    @Test
    void apagarProjetoLevaTudoJunto() throws Exception {
        User g = user();
        String projeto = project(g, org(g));
        send(post("/api/projects/" + projeto + "/tasks"), g.session(), "{\"title\":\"T\",\"priority\":\"LOW\"}")
                .andExpect(status().isCreated());
        send(delete("/api/projects/" + projeto), g.session(), "").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select count(*) from task_event where project_id = ?::uuid", Long.class, projeto)).isZero();
        mvc.perform(get("/api/projects/" + projeto).cookie(g.session())).andExpect(status().isNotFound());
    }
}
