package br.com.mutirao.tasks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import br.com.mutirao.IntegrationTest;

class TaskIT extends IntegrationTest {

    private record Board(User manager, String org, String project, List<String> columns) {}

    private Board board() throws Exception {
        User g = user();
        String org = org(g);
        String p = project(g, org);
        return new Board(g, org, p, columnIds(p));
    }

    private String task(Board b, String title, String column) throws Exception {
        return read(send(post("/api/projects/" + b.project() + "/tasks"), b.manager().session(),
                "{\"title\":\"%s\",\"priority\":\"MEDIUM\",\"columnId\":%s}".formatted(title, column == null ? "null" : "\"" + column + "\""))
                .andExpect(status().isCreated()), "$.id");
    }

    private int version(String task) {
        return jdbc.queryForObject("select version from task where id = ?::uuid", Integer.class, task);
    }

    private ResultActions move(Board b, User u, String task, String column, String after) throws Exception {
        return send(post("/api/tasks/" + task + "/move"), u.session(), "{\"columnId\":\"%s\",\"afterTaskId\":%s,\"version\":%d}"
                .formatted(column, after == null ? "null" : "\"" + after + "\"", version(task)));
    }

    /** Títulos da coluna na ordem do quadro. */
    private List<String> titles(String column) {
        return jdbc.queryForList("select title from task where column_id = ?::uuid order by position", String.class, column);
    }

    @Test
    void criaComNumeroSequencialNaPrimeiraColunaAFazer() throws Exception {
        Board b = board();
        String key = jdbc.queryForObject("select key from project where id = ?::uuid", String.class, b.project());
        send(post("/api/projects/" + b.project() + "/tasks"), b.manager().session(),
                "{\"title\":\" Montar landing \",\"description\":\"detalhes\",\"priority\":\"HIGH\",\"dueDate\":\"2030-01-10\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ref").value(key + "-1"))
                .andExpect(jsonPath("$.title").value("Montar landing"))
                .andExpect(jsonPath("$.columnId").value(b.columns().get(0)))
                .andExpect(jsonPath("$.completedAt").doesNotExist());
        send(post("/api/projects/" + b.project() + "/tasks"), b.manager().session(), "{\"title\":\"Outra\",\"priority\":\"LOW\"}")
                .andExpect(jsonPath("$.ref").value(key + "-2"));
        // criada direto na coluna de concluído já nasce concluída
        String done = task(b, "Pronta", b.columns().get(3));
        mvc.perform(get("/api/tasks/" + done).cookie(b.manager().session())).andExpect(jsonPath("$.completedAt").exists());
    }

    @Test
    void validacoes() throws Exception {
        Board b = board();
        String url = "/api/projects/" + b.project() + "/tasks";
        send(post(url), b.manager().session(), "{\"title\":\"\",\"priority\":null}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));
        send(post(url), b.manager().session(), "{\"title\":\"x\",\"priority\":\"LOW\",\"startDate\":\"2030-02-01\",\"dueDate\":\"2030-01-01\"}")
                .andExpect(status().isBadRequest());
        // responsável de fora do projeto e etiqueta de outro projeto
        send(post(url), b.manager().session(), "{\"title\":\"x\",\"priority\":\"LOW\",\"assigneeIds\":[\"%s\"]}".formatted(user().id()))
                .andExpect(status().isBadRequest());
        Board outro = board();
        String label = read(send(post("/api/projects/" + outro.project() + "/labels"), outro.manager().session(),
                "{\"name\":\"bug\",\"color\":\"#ff0000\"}"), "$.id");
        send(post(url), b.manager().session(), "{\"title\":\"x\",\"priority\":\"LOW\",\"labelIds\":[\"%s\"]}".formatted(label))
                .andExpect(status().isBadRequest());
        // coluna de outro projeto
        send(post(url), b.manager().session(), "{\"title\":\"x\",\"priority\":\"LOW\",\"columnId\":\"%s\"}".formatted(outro.columns().get(0)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void permissoesDasTarefas() throws Exception {
        Board b = board();
        User membro = user();
        User leitor = user();
        addToProject(b.manager(), b.org(), b.project(), membro, "MEMBER");
        addToProject(b.manager(), b.org(), b.project(), leitor, "VIEWER");
        String t = task(b, "T", null);
        String body = "{\"title\":\"Novo\",\"priority\":\"LOW\",\"version\":%d}";

        send(post("/api/projects/" + b.project() + "/tasks"), leitor.session(), "{\"title\":\"x\",\"priority\":\"LOW\"}")
                .andExpect(status().isForbidden());
        send(put("/api/tasks/" + t), leitor.session(), body.formatted(version(t))).andExpect(status().isForbidden());
        move(b, leitor, t, b.columns().get(1), null).andExpect(status().isForbidden());
        mvc.perform(get("/api/tasks/" + t).cookie(leitor.session())).andExpect(status().isOk());

        send(put("/api/tasks/" + t), membro.session(), body.formatted(version(t))).andExpect(status().isOk());
        move(b, membro, t, b.columns().get(1), null).andExpect(status().isOk());
        send(delete("/api/tasks/" + t), membro.session(), "").andExpect(status().isForbidden());

        User estranho = user();
        mvc.perform(get("/api/tasks/" + t).cookie(estranho.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/tasks/" + t + "/history").cookie(estranho.session())).andExpect(status().isNotFound());
        move(b, estranho, t, b.columns().get(0), null).andExpect(status().isNotFound());

        send(delete("/api/tasks/" + t), b.manager().session(), "").andExpect(status().isNoContent());
        mvc.perform(get("/api/tasks/" + t).cookie(b.manager().session())).andExpect(status().isNotFound());
    }

    @Test
    void edicaoComVersaoVelhaDaConflitoEHistoricoGuardaODe() throws Exception {
        Board b = board();
        User ana = user();
        addToProject(b.manager(), b.org(), b.project(), ana, "MEMBER");
        String t = task(b, "Original", null);
        int v = version(t);
        send(put("/api/tasks/" + t), b.manager().session(),
                "{\"title\":\"Primeira\",\"priority\":\"URGENT\",\"assigneeIds\":[\"%s\"],\"version\":%d}".formatted(ana.id(), v))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(v + 1));
        // quem editou em cima da versão antiga perde, com 409
        send(put("/api/tasks/" + t), b.manager().session(), "{\"title\":\"Segunda\",\"priority\":\"LOW\",\"version\":%d}".formatted(v))
                .andExpect(status().isConflict());
        send(put("/api/tasks/" + t), b.manager().session(), "{\"title\":\"x\",\"priority\":\"LOW\"}").andExpect(status().isBadRequest());

        mvc.perform(get("/api/tasks/" + t + "/history").cookie(b.manager().session()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].type").value("CREATED"))
                .andExpect(jsonPath("$[1].type").value("UPDATED"))
                .andExpect(jsonPath("$[1].changes[?(@.field=='title')].from").value("Original"))
                .andExpect(jsonPath("$[1].changes[?(@.field=='title')].to").value("Primeira"))
                .andExpect(jsonPath("$[1].changes[?(@.field=='assignees')].to").value("Pessoa Teste"));

        // quem foi atribuído recebe notificação; quem atribuiu, não
        mvc.perform(get("/api/notifications").cookie(ana.session()))
                .andExpect(jsonPath("$[0].type").value("ASSIGNED"))
                .andExpect(jsonPath("$[0].taskId").value(t));
        mvc.perform(get("/api/notifications/unread").cookie(b.manager().session())).andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void moverOrdenaEMarcaConclusao() throws Exception {
        Board b = board();
        String todo = b.columns().get(0);
        String doing = b.columns().get(1);
        String done = b.columns().get(3);
        String a = task(b, "A", todo);
        String bb = task(b, "B", todo);
        String c = task(b, "C", todo);
        assertThat(titles(todo)).containsExactly("A", "B", "C");

        move(b, b.manager(), c, todo, null).andExpect(status().isOk());
        assertThat(titles(todo)).containsExactly("C", "A", "B");
        move(b, b.manager(), c, todo, a).andExpect(status().isOk());
        assertThat(titles(todo)).containsExactly("A", "C", "B");

        move(b, b.manager(), a, doing, null).andExpect(status().isOk()).andExpect(jsonPath("$.completedAt").doesNotExist());
        move(b, b.manager(), a, done, null).andExpect(jsonPath("$.completedAt").exists());
        move(b, b.manager(), a, doing, null).andExpect(jsonPath("$.completedAt").doesNotExist());

        // referência que não está na coluna de destino = quadro desatualizado
        move(b, b.manager(), bb, doing, c).andExpect(status().isConflict());
        // coluna de outro projeto
        move(b, b.manager(), bb, board().columns().get(0), null).andExpect(status().isBadRequest());
        // versão velha
        send(post("/api/tasks/" + bb + "/move"), b.manager().session(), "{\"columnId\":\"%s\",\"afterTaskId\":null,\"version\":%d}"
                .formatted(doing, version(bb) - 1)).andExpect(status().isConflict());

        mvc.perform(get("/api/tasks/" + a + "/history").cookie(b.manager().session()))
                .andExpect(jsonPath("$[?(@.type=='MOVED')].changes[0].to").value(org.hamcrest.Matchers.contains("Em andamento",
                        "Concluído", "Em andamento")));
    }

    @Test
    void semEspacoEntreVizinhosRenumeraAColuna() throws Exception {
        Board b = board();
        String col = b.columns().get(0);
        String a = task(b, "A", col);
        String c = task(b, "C", col);
        String x = task(b, "X", b.columns().get(1));
        jdbc.update("update task set position = 1 where id = ?::uuid", a);
        jdbc.update("update task set position = 1.0000001 where id = ?::uuid", c);
        move(b, b.manager(), x, col, a).andExpect(status().isOk());
        assertThat(titles(col)).containsExactly("A", "X", "C");
        assertThat(jdbc.queryForObject("select count(distinct position) from task where column_id = ?::uuid", Integer.class, col))
                .isEqualTo(3);
    }

    @Test
    void movimentosSimultaneosNaMesmaColunaNaoPerdemNemEmpatamCartoes() throws Exception {
        Board b = board();
        String target = b.columns().get(1);
        String anchor = task(b, "âncora", target);
        List<String> tasks = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            tasks.add(task(b, "T" + i, b.columns().get(0)));
        }
        // todos para logo abaixo do mesmo cartão, ao mesmo tempo
        List<Callable<Integer>> calls = new ArrayList<>();
        for (String t : tasks) {
            calls.add(() -> move(b, b.manager(), t, target, anchor).andReturn().getResponse().getStatus());
        }
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (Future<Integer> f : pool.invokeAll(calls)) {
                assertThat(f.get()).isEqualTo(200);
            }
        }
        assertThat(titles(target)).hasSize(17).first().isEqualTo("âncora");
        assertThat(jdbc.queryForObject("select count(distinct position) from task where column_id = ?::uuid", Integer.class, target))
                .isEqualTo(17);
        assertThat(titles(b.columns().get(0))).isEmpty();
    }

    @Test
    void mesmoCartaoMovidoPorDuasPessoasAoMesmoTempoSoUmaVence() throws Exception {
        Board b = board();
        String t = task(b, "Disputado", null);
        int v = version(t);
        String body = "{\"columnId\":\"%s\",\"afterTaskId\":null,\"version\":" + v + "}";
        List<Callable<Integer>> calls = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            String col = b.columns().get(1 + i % 3);
            calls.add(() -> send(post("/api/tasks/" + t + "/move"), b.manager().session(), body.formatted(col))
                    .andReturn().getResponse().getStatus());
        }
        List<Integer> statuses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(6)) {
            for (Future<Integer> f : pool.invokeAll(calls)) statuses.add(f.get());
        }
        assertThat(Collections.frequency(statuses, 200)).isEqualTo(1);
        assertThat(Collections.frequency(statuses, 409)).isEqualTo(5);
        assertThat(version(t)).isEqualTo(v + 1);
    }

    @Test
    void historicoSobreviveAExclusaoENaoPodeSerAlterado() throws Exception {
        Board b = board();
        String t = task(b, "Some", null);
        send(delete("/api/tasks/" + t), b.manager().session(), "").andExpect(status().isNoContent());
        assertThat(jdbc.queryForList("select type from task_event where task_id = ?::uuid order by id", String.class, t))
                .containsExactly("CREATED", "DELETED");
        assertThatThrownBy(() -> jdbc.update("update task_event set type = 'X' where task_id = ?::uuid", t))
                .hasMessageContaining("somente inserção");
        assertThatThrownBy(() -> jdbc.update("delete from task_event where task_id = ?::uuid", t))
                .hasMessageContaining("somente inserção");
    }

    @Test
    void filtros() throws Exception {
        Board b = board();
        User ana = user();
        addToProject(b.manager(), b.org(), b.project(), ana, "MEMBER");
        String label = read(send(post("/api/projects/" + b.project() + "/labels"), b.manager().session(),
                "{\"name\":\"bug\",\"color\":\"#ff0000\"}"), "$.id");
        String url = "/api/projects/" + b.project() + "/tasks";
        send(post(url), b.manager().session(), "{\"title\":\"Atrasada\",\"priority\":\"HIGH\",\"dueDate\":\"2020-01-01\",\"assigneeIds\":[\"%s\"]}"
                .formatted(ana.id()));
        send(post(url), b.manager().session(), "{\"title\":\"Com bug_100%%\",\"priority\":\"LOW\",\"labelIds\":[\"%s\"]}".formatted(label));
        send(post(url), b.manager().session(), "{\"title\":\"Sem nada\",\"priority\":\"LOW\"}");

        mvc.perform(get(url).cookie(b.manager().session())).andExpect(jsonPath("$.length()").value(3));
        mvc.perform(get(url).param("due", "overdue").cookie(b.manager().session())).andExpect(jsonPath("$[0].title").value("Atrasada"));
        mvc.perform(get(url).param("assignee", ana.id()).cookie(b.manager().session())).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get(url).param("label", label).cookie(b.manager().session()))
                .andExpect(jsonPath("$[0].labelIds[0]").value(label));
        mvc.perform(get(url).param("priority", "LOW").cookie(b.manager().session())).andExpect(jsonPath("$.length()").value(2));
        // % e _ na busca são literais
        mvc.perform(get(url).param("q", "_100%").cookie(b.manager().session())).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get(url).param("q", "%").cookie(b.manager().session())).andExpect(jsonPath("$.length()").value(1));
        // quadro: concluídas há mais de 14 dias ficam de fora (só a lista mostra)
        String velha = read(send(post(url), b.manager().session(),
                "{\"title\":\"Concluída faz tempo\",\"priority\":\"LOW\",\"columnId\":\"%s\"}".formatted(b.columns().get(3))), "$.id");
        String recente = read(send(post(url), b.manager().session(),
                "{\"title\":\"Concluída ontem\",\"priority\":\"LOW\",\"columnId\":\"%s\"}".formatted(b.columns().get(3))), "$.id");
        jdbc.update("update task set completed_at = now() - interval '15 days' where id = ?::uuid", velha);
        jdbc.update("update task set completed_at = now() - interval '1 day' where id = ?::uuid", recente);
        List<String> board = readList(mvc.perform(get(url).param("status", "board").cookie(b.manager().session())), "$[*].id");
        assertThat(board).contains(recente).doesNotContain(velha).hasSize(4);
        mvc.perform(get(url).param("status", "done").cookie(b.manager().session())).andExpect(jsonPath("$.length()").value(2));
        // painel: minhas tarefas abertas
        mvc.perform(get("/api/orgs/" + b.org() + "/my-tasks").cookie(ana.session())).andExpect(jsonPath("$.length()").value(1));
    }
}
