package br.com.mutirao.orgs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;

import br.com.mutirao.IntegrationTest;

class OrgIT extends IntegrationTest {

    @Test
    void quemCriaEhDonoEOutrosNaoVeem() throws Exception {
        User ana = user();
        String org = org(ana);
        mvc.perform(get("/api/orgs").cookie(ana.session()))
                .andExpect(jsonPath("$[0].role").value("OWNER")).andExpect(jsonPath("$[0].memberCount").value(1));
        User estranho = user();
        mvc.perform(get("/api/orgs/" + org).cookie(estranho.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/orgs").cookie(estranho.session())).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void papeisDaOrganizacao() throws Exception {
        User dono = user();
        User admin = user();
        User membro = user();
        String org = org(dono);
        join(org, admin, "ADMIN");
        join(org, membro, "MEMBER");

        // membro não renomeia nem convida; admin sim
        send(patch("/api/orgs/" + org), membro.session(), "{\"name\":\"X\"}").andExpect(status().isForbidden());
        send(patch("/api/orgs/" + org), admin.session(), "{\"name\":\"Nova\"}").andExpect(jsonPath("$.name").value("Nova"));
        send(post("/api/orgs/" + org + "/invites"), membro.session(), "{\"email\":\"a@b.com\",\"role\":\"MEMBER\"}")
                .andExpect(status().isForbidden());

        // só o dono muda papéis
        send(patch("/api/orgs/" + org + "/members/" + membro.id()), admin.session(), "{\"role\":\"ADMIN\"}")
                .andExpect(status().isForbidden());
        send(patch("/api/orgs/" + org + "/members/" + membro.id()), dono.session(), "{\"role\":\"ADMIN\"}")
                .andExpect(status().isNoContent());

        // admin não remove o dono
        send(delete("/api/orgs/" + org + "/members/" + dono.id()), admin.session(), "").andExpect(status().isForbidden());
    }

    @Test
    void organizacaoNuncaFicaSemDono() throws Exception {
        User dono = user();
        String org = org(dono);
        send(patch("/api/orgs/" + org + "/members/" + dono.id()), dono.session(), "{\"role\":\"MEMBER\"}")
                .andExpect(status().isConflict());
        send(delete("/api/orgs/" + org + "/members/" + dono.id()), dono.session(), "").andExpect(status().isConflict());

        User outro = user();
        join(org, outro, "MEMBER");
        send(patch("/api/orgs/" + org + "/members/" + outro.id()), dono.session(), "{\"role\":\"OWNER\"}")
                .andExpect(status().isNoContent());
        // agora há outro dono: pode sair
        send(delete("/api/orgs/" + org + "/members/" + dono.id()), dono.session(), "").andExpect(status().isNoContent());
        mvc.perform(get("/api/orgs/" + org).cookie(dono.session())).andExpect(status().isNotFound());
    }

    @Test
    void sairDaOrganizacaoTiraDasEquipesEProjetos() throws Exception {
        User dono = user();
        User membro = user();
        String org = org(dono);
        String projeto = project(dono, org);
        addToProject(dono, org, projeto, membro, "MEMBER");
        String team = read(send(post("/api/orgs/" + org + "/teams"), dono.session(), "{\"name\":\"Design\"}")
                .andExpect(status().isCreated()), "$.id");
        send(put("/api/teams/" + team + "/members"), dono.session(), "{\"userIds\":[\"%s\"]}".formatted(membro.id()))
                .andExpect(status().isNoContent());

        send(delete("/api/orgs/" + org + "/members/" + membro.id()), membro.session(), "").andExpect(status().isNoContent());
        mvc.perform(get("/api/projects/" + projeto).cookie(membro.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/orgs/" + org + "/teams").cookie(dono.session()))
                .andExpect(jsonPath("$[0].members.length()").value(0));
    }

    @Test
    void equipes() throws Exception {
        User dono = user();
        User membro = user();
        User estranho = user();
        String org = org(dono);
        join(org, membro, "MEMBER");

        String team = read(send(post("/api/orgs/" + org + "/teams"), dono.session(),
                "{\"name\":\"Front\",\"description\":\"Interface\"}").andExpect(status().isCreated()), "$.id");
        send(post("/api/orgs/" + org + "/teams"), dono.session(), "{\"name\":\"Front\"}").andExpect(status().isConflict());
        send(post("/api/orgs/" + org + "/teams"), membro.session(), "{\"name\":\"Back\"}").andExpect(status().isForbidden());

        // só gente da organização entra na equipe
        send(put("/api/teams/" + team + "/members"), dono.session(), "{\"userIds\":[\"%s\"]}".formatted(estranho.id()))
                .andExpect(status().isBadRequest());
        send(put("/api/teams/" + team + "/members"), dono.session(),
                "{\"userIds\":[\"%s\",\"%s\"]}".formatted(dono.id(), membro.id())).andExpect(status().isNoContent());
        mvc.perform(get("/api/orgs/" + org + "/teams").cookie(membro.session()))
                .andExpect(jsonPath("$[0].name").value("Front")).andExpect(jsonPath("$[0].members.length()").value(2));

        // de fora: 404 em tudo
        send(patch("/api/teams/" + team), estranho.session(), "{\"name\":\"X\"}").andExpect(status().isNotFound());
        mvc.perform(get("/api/orgs/" + org + "/teams").cookie(estranho.session())).andExpect(status().isNotFound());
        send(delete("/api/teams/" + team), dono.session(), "").andExpect(status().isNoContent());
    }

    private String inviteToken(String org, User admin, String email) throws Exception {
        clearInvocations(mail);
        send(post("/api/orgs/" + org + "/invites"), admin.session(), "{\"email\":\"%s\",\"role\":\"MEMBER\"}".formatted(email))
                .andExpect(status().isCreated());
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(sent.capture());
        assertThat(sent.getValue().getTo()).containsExactly(email.toLowerCase());
        Matcher m = Pattern.compile("convite\\?token=([A-Za-z0-9_-]+)").matcher(sent.getValue().getText());
        assertThat(m.find()).isTrue();
        return m.group(1);
    }

    @Test
    void conviteDeUsoUnicoSoParaOEmailConvidado() throws Exception {
        User dono = user();
        String org = org(dono);
        String email = uniqueEmail();
        String token = inviteToken(org, dono, email.toUpperCase());

        // o banco guarda só o hash
        assertThat(jdbc.queryForObject("select count(*) from invite where token_hash = ?", Long.class, token)).isZero();
        mvc.perform(get("/api/invites/preview").param("token", token))
                .andExpect(jsonPath("$.orgName").value("Org Teste")).andExpect(jsonPath("$.email").value(email));

        // outra conta não aceita
        send(post("/api/invites/accept"), user().session(), "{\"token\":\"%s\"}".formatted(token)).andExpect(status().isForbidden());

        User convidado = new User(signup(email), null, email);
        send(post("/api/invites/accept"), convidado.session(), "{\"token\":\"%s\"}".formatted(token))
                .andExpect(jsonPath("$.orgId").value(org));
        mvc.perform(get("/api/orgs/" + org).cookie(convidado.session())).andExpect(jsonPath("$.role").value("MEMBER"));

        // uso único
        send(post("/api/invites/accept"), convidado.session(), "{\"token\":\"%s\"}".formatted(token))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/invites/preview").param("token", token)).andExpect(status().isNotFound());
        // já é membro: novo convite é recusado
        send(post("/api/orgs/" + org + "/invites"), dono.session(), "{\"email\":\"%s\",\"role\":\"MEMBER\"}".formatted(email))
                .andExpect(status().isConflict());
    }

    @Test
    void reenviarSubstituiORevogarInvalida() throws Exception {
        User dono = user();
        String org = org(dono);
        String email = uniqueEmail();
        String primeiro = inviteToken(org, dono, email);
        String segundo = inviteToken(org, dono, email);
        mvc.perform(get("/api/invites/preview").param("token", primeiro)).andExpect(status().isNotFound());
        mvc.perform(get("/api/orgs/" + org + "/invites").cookie(dono.session())).andExpect(jsonPath("$.length()").value(1));

        String id = read(mvc.perform(get("/api/orgs/" + org + "/invites").cookie(dono.session())), "$[0].id");
        send(delete("/api/invites/" + id), dono.session(), "").andExpect(status().isNoContent());
        mvc.perform(get("/api/invites/preview").param("token", segundo)).andExpect(status().isNotFound());
    }

    @Test
    void conviteVencidoNaoFuncionaEDonoNaoEhConvidavel() throws Exception {
        User dono = user();
        String org = org(dono);
        String email = uniqueEmail();
        String token = inviteToken(org, dono, email);
        jdbc.update("update invite set expires_at = now() - interval '1 minute' where email = ?", email);
        send(post("/api/invites/accept"), new User(signup(email), null, email).session(), "{\"token\":\"%s\"}".formatted(token))
                .andExpect(status().isNotFound());
        send(post("/api/orgs/" + org + "/invites"), dono.session(), "{\"email\":\"x@y.com\",\"role\":\"OWNER\"}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void falhaNoEmailNaoPerdeOConvite() throws Exception {
        User dono = user();
        String org = org(dono);
        doThrow(new MailSendException("fora do ar")).when(mail).send(any(SimpleMailMessage.class));
        try {
            send(post("/api/orgs/" + org + "/invites"), dono.session(), "{\"email\":\"z@y.com\",\"role\":\"MEMBER\"}")
                    .andExpect(status().isCreated());
        } finally {
            reset(mail);
        }
        mvc.perform(get("/api/orgs/" + org + "/invites").cookie(dono.session())).andExpect(jsonPath("$.length()").value(1));
    }
}
