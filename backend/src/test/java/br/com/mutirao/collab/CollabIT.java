package br.com.mutirao.collab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import br.com.mutirao.IntegrationTest;

class CollabIT extends IntegrationTest {

    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0 };

    private record Ctx(User manager, User member, User viewer, String project, String task) {}

    private Ctx setup() throws Exception {
        User g = user();
        User m = user();
        User v = user();
        String org = org(g);
        String p = project(g, org);
        addToProject(g, org, p, m, "MEMBER");
        addToProject(g, org, p, v, "VIEWER");
        jdbc.update("update app_user set name = 'Bruno Lima' where id = ?::uuid", m.id());
        jdbc.update("update app_user set name = 'Vera' where id = ?::uuid", v.id());
        String t = read(send(post("/api/projects/" + p + "/tasks"), g.session(), "{\"title\":\"Revisar contrato\",\"priority\":\"LOW\"}")
                .andExpect(status().isCreated()), "$.id");
        return new Ctx(g, m, v, p, t);
    }

    private ResultActions upload(User u, String task, String name, byte[] data) throws Exception {
        return mvc.perform(multipart("/api/tasks/" + task + "/attachments").file(new MockMultipartFile("file", name, "image/png", data))
                .with(csrf()).cookie(u.session()));
    }

    @Test
    void leitorComentaMencoesNotificamEAutorDaTarefaAcompanha() throws Exception {
        Ctx c = setup();
        send(post("/api/tasks/" + c.task() + "/comments"), c.viewer().session(), "{\"body\":\"@bruno lima pode olhar? \"}")
                .andExpect(status().isCreated());
        mvc.perform(get("/api/tasks/" + c.task() + "/comments").cookie(c.member().session()))
                .andExpect(jsonPath("$[0].authorName").value("Vera"))
                .andExpect(jsonPath("$[0].body").value("@bruno lima pode olhar?"));

        mvc.perform(get("/api/notifications").cookie(c.member().session()))
                .andExpect(jsonPath("$[0].type").value("MENTIONED"))
                .andExpect(jsonPath("$[0].actorName").value("Vera"));
        // quem criou a tarefa recebe "comentou"
        mvc.perform(get("/api/notifications").cookie(c.manager().session())).andExpect(jsonPath("$[0].type").value("COMMENTED"));
        // quem comentou não recebe nada
        mvc.perform(get("/api/notifications/unread").cookie(c.viewer().session())).andExpect(jsonPath("$.count").value(0));

        mvc.perform(get("/api/tasks/" + c.task() + "/history").cookie(c.manager().session()))
                .andExpect(jsonPath("$[1].type").value("COMMENTED"));
        mvc.perform(get("/api/tasks/" + c.task()).cookie(c.manager().session())).andExpect(status().isOk());
    }

    @Test
    void soOAutorEditaEAutorOuGerenteApaga() throws Exception {
        Ctx c = setup();
        String id = read(send(post("/api/tasks/" + c.task() + "/comments"), c.member().session(), "{\"body\":\"primeiro\"}"), "$.id");
        send(patch("/api/comments/" + id), c.manager().session(), "{\"body\":\"x\"}").andExpect(status().isForbidden());
        send(patch("/api/comments/" + id), c.member().session(), "{\"body\":\"editado\"}").andExpect(status().isNoContent());
        mvc.perform(get("/api/tasks/" + c.task() + "/comments").cookie(c.member().session()))
                .andExpect(jsonPath("$[0].body").value("editado")).andExpect(jsonPath("$[0].editedAt").exists());

        send(delete("/api/comments/" + id), c.viewer().session(), "").andExpect(status().isForbidden());
        send(delete("/api/comments/" + id), c.manager().session(), "").andExpect(status().isNoContent());
        send(post("/api/tasks/" + c.task() + "/comments"), c.member().session(), "{\"body\":\"   \"}").andExpect(status().isBadRequest());
        // de fora: 404
        send(post("/api/tasks/" + c.task() + "/comments"), user().session(), "{\"body\":\"oi\"}").andExpect(status().isNotFound());
    }

    @Test
    void anexoVaiEVoltaComoDownloadSeguro() throws Exception {
        Ctx c = setup();
        String id = read(upload(c.member(), c.task(), "../../tela final.png", PNG).andExpect(status().isCreated()), "$.id");
        mvc.perform(get("/api/tasks/" + c.task() + "/attachments").cookie(c.viewer().session()))
                .andExpect(jsonPath("$[0].filename").value("tela final.png"))
                .andExpect(jsonPath("$[0].contentType").value("image/png"))
                .andExpect(jsonPath("$[0].size").value(PNG.length));
        mvc.perform(get("/api/attachments/" + id).cookie(c.viewer().session()))
                .andExpect(status().isOk())
                .andExpect(content().bytes(PNG))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")));
        mvc.perform(get("/api/attachments/" + id).cookie(user().session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/tasks/" + c.task() + "/history").cookie(c.manager().session()))
                .andExpect(jsonPath("$[1].type").value("ATTACHED"))
                .andExpect(jsonPath("$[1].changes[0].to").value("tela final.png"));
    }

    @Test
    void tipoFalsoVazioEGrandeDemaisSaoRecusados() throws Exception {
        Ctx c = setup();
        upload(c.member(), c.task(), "foto.png", "<html><script>alert(1)</script>".getBytes(StandardCharsets.UTF_8))
                .andExpect(status().isBadRequest());
        upload(c.member(), c.task(), "vazio.txt", new byte[0]).andExpect(status().isBadRequest());
        byte[] big = new byte[10 * 1024 * 1024 + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        upload(c.member(), c.task(), "grande.png", big).andExpect(status().isPayloadTooLarge());
        assertThat(jdbc.queryForObject("select count(*) from attachment where task_id = ?::uuid", Long.class, c.task())).isZero();
    }

    @Test
    void permissoesDosAnexos() throws Exception {
        Ctx c = setup();
        upload(c.viewer(), c.task(), "a.png", PNG).andExpect(status().isForbidden());
        String id = read(upload(c.manager(), c.task(), "a.png", PNG).andExpect(status().isCreated()), "$.id");
        // membro não apaga anexo de outro; gerente apaga qualquer um
        send(delete("/api/attachments/" + id), c.member().session(), "").andExpect(status().isForbidden());
        String meu = read(upload(c.member(), c.task(), "b.png", PNG), "$.id");
        send(delete("/api/attachments/" + meu), c.member().session(), "").andExpect(status().isNoContent());
        send(delete("/api/attachments/" + id), c.manager().session(), "").andExpect(status().isNoContent());
    }

    @org.springframework.beans.factory.annotation.Autowired
    AttachmentService attachments;

    @Test
    void comAsVagasDeTransferenciaOcupadasODownloadRecebe503ELiberaDepois() throws Exception {
        Ctx c = setup();
        String id = read(upload(c.member(), c.task(), "a.png", PNG).andExpect(status().isCreated()), "$.id");
        var hold = new java.util.concurrent.CountDownLatch(1);
        var busy = new java.util.concurrent.CountDownLatch(AttachmentService.MAX_TRANSFERS);
        // o bean é um proxy (@Transactional): o campo de verdade está no objeto por trás dele
        AttachmentService real = org.springframework.test.util.AopTestUtils.getTargetObject(attachments);
        long before = real.waitMillis;
        real.waitMillis = 200;
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(AttachmentService.MAX_TRANSFERS)) {
            // ocupa todas as vagas com transferências "lentas"
            for (int i = 0; i < AttachmentService.MAX_TRANSFERS; i++) {
                pool.submit(() -> attachments.transfer(() -> {
                    busy.countDown();
                    hold.await();
                    return null;
                }));
            }
            busy.await();
            mvc.perform(get("/api/attachments/" + id).cookie(c.member().session())).andExpect(status().isServiceUnavailable());
            hold.countDown();
        } finally {
            real.waitMillis = before;
        }
        // vagas devolvidas: volta a funcionar
        mvc.perform(get("/api/attachments/" + id).cookie(c.member().session())).andExpect(status().isOk());
    }

    @Test
    void limiteDeAnexosPorTarefa() throws Exception {
        Ctx c = setup();
        for (int i = 0; i < AttachmentService.MAX_PER_TASK; i++) {
            jdbc.update("""
                    insert into attachment (id, task_id, uploader_id, filename, content_type, size_bytes, sha256, data)
                    values (gen_random_uuid(), ?::uuid, ?::uuid, 'x.png', 'image/png', 1, 'x', '\\x00')
                    """, c.task(), c.manager().id());
        }
        upload(c.member(), c.task(), "demais.png", PNG).andExpect(status().isConflict());
    }

    @Test
    void apagarTarefaLevaComentariosEAnexos() throws Exception {
        Ctx c = setup();
        send(post("/api/tasks/" + c.task() + "/comments"), c.member().session(), "{\"body\":\"oi\"}");
        upload(c.member(), c.task(), "a.png", PNG);
        send(delete("/api/tasks/" + c.task()), c.manager().session(), "").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select count(*) from comment where task_id = ?::uuid", Long.class, c.task())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from attachment where task_id = ?::uuid", Long.class, c.task())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from notification where task_id = ?::uuid", Long.class, c.task())).isZero();
    }

    @Test
    void atividadeDoProjetoPaginada() throws Exception {
        Ctx c = setup();
        for (int i = 0; i < 3; i++) {
            send(post("/api/tasks/" + c.task() + "/comments"), c.member().session(), "{\"body\":\"c%d\"}".formatted(i));
        }
        ResultActions page = mvc.perform(get("/api/projects/" + c.project() + "/activity").cookie(c.viewer().session()))
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].changes[0].to").value("c2"));
        String oldest = read(page, "$[1].id");
        mvc.perform(get("/api/projects/" + c.project() + "/activity").param("before", oldest).cookie(c.viewer().session()))
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/projects/" + c.project() + "/activity").cookie(user().session())).andExpect(status().isNotFound());
    }
}
