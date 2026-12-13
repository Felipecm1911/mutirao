package br.com.mutirao.orgs;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import br.com.mutirao.orgs.domain.Access.OrgRole;
import br.com.mutirao.shared.AfterCommit;
import br.com.mutirao.shared.RateLimiter;
import br.com.mutirao.shared.Tokens;
import br.com.mutirao.shared.error.BusinessException;
import br.com.mutirao.shared.security.CurrentUser;
import br.com.mutirao.users.domain.AppUser;

/**
 * Convite por e-mail com link de uso único (7 dias). Só quem entrou com o mesmo e-mail aceita: um link
 * encaminhado não serve para outra conta.
 */
@Service
public class InviteService {

    static final Duration VALIDITY = Duration.ofDays(7);
    private static final Logger log = LoggerFactory.getLogger(InviteService.class);

    public record Invite(UUID id, String email, OrgRole role, String invitedBy, Instant expiresAt) {}

    public record Preview(String orgName, String email, String invitedBy) {}

    private final JdbcTemplate jdbc;
    private final OrgAccess access;
    private final RateLimiter rateLimiter;
    private final JavaMailSender mail;
    private final String publicUrl;
    private final String from;
    private final TransactionTemplate tx;

    InviteService(JdbcTemplate jdbc, OrgAccess access, RateLimiter rateLimiter, JavaMailSender mail, TransactionTemplate tx,
            @Value("${app.public-url}") String publicUrl, @Value("${app.mail-from}") String from) {
        this.tx = tx;
        this.jdbc = jdbc;
        this.access = access;
        this.rateLimiter = rateLimiter;
        this.mail = mail;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
        this.from = from;
    }

    /** Checagens e limite antes da transação (uma conexão do banco por vez, ver AuthService.signup). */
    public Invite create(UUID orgId, String rawEmail, OrgRole role) {
        access.require(orgId, OrgRole.ADMIN);
        if (role == OrgRole.OWNER) {
            throw BusinessException.badRequest("Convide como membro ou administrador; depois o dono pode promover.");
        }
        String email = AppUser.normalizeEmail(rawEmail);
        Boolean member = jdbc.queryForObject("""
                select exists (select 1 from org_member m join app_user u on u.id = m.user_id where m.org_id = ? and u.email = ?)
                """, Boolean.class, orgId, email);
        if (Boolean.TRUE.equals(member)) {
            throw BusinessException.conflict("Esta pessoa já faz parte da organização.");
        }
        rateLimiter.hit("invite:" + orgId, 50, Duration.ofHours(1), "Limite de 50 convites por hora atingido.");
        return tx.execute(s -> store(orgId, email, role));
    }

    private Invite store(UUID orgId, String email, OrgRole role) {
        // um convite pendente por e-mail: reenviar substitui o anterior (o link velho para de valer)
        jdbc.update("delete from invite where org_id = ? and email = ? and accepted_at is null", orgId, email);

        String token = Tokens.random();
        UUID id = UUID.randomUUID();
        Instant expires = Instant.now().plus(VALIDITY);
        CurrentUser me = CurrentUser.get();
        jdbc.update("""
                insert into invite (id, org_id, email, role, token_hash, invited_by, expires_at) values (?, ?, ?, ?, ?, ?, ?)
                """, id, orgId, email, role.name(), Tokens.sha256(token), me.id(), Timestamp.from(expires));
        String orgName = jdbc.queryForObject("select name from organization where id = ?", String.class, orgId);
        AfterCommit.run(() -> send(email, me.name(), orgName, token));
        return new Invite(id, email, role, me.name(), expires);
    }

    private void send(String email, String inviter, String orgName, String token) {
        SimpleMailMessage msg = new SimpleMailMessage();
        msg.setFrom(from);
        msg.setTo(email);
        msg.setSubject("Mutirão: convite para " + orgName);
        msg.setText("""
                Olá!

                %s convidou você para a organização "%s" no Mutirão. Para entrar, abra:

                %s/convite?token=%s

                O convite vale por 7 dias. Se você ainda não tem conta, crie uma com este mesmo e-mail.
                """.formatted(inviter, orgName, publicUrl, token));
        try {
            mail.send(msg);
        } catch (MailException e) {
            // o convite fica pendente e pode ser reenviado; não desfaz o cadastro do convite
            log.error("Falha ao enviar convite para a organização {}", orgName, e);
        }
    }

    @Transactional(readOnly = true)
    public List<Invite> pending(UUID orgId) {
        access.require(orgId, OrgRole.ADMIN);
        return jdbc.query("""
                select i.id, i.email, i.role, u.name, i.expires_at from invite i join app_user u on u.id = i.invited_by
                where i.org_id = ? and i.accepted_at is null and i.expires_at > now() order by i.created_at desc
                """, (rs, n) -> new Invite(rs.getObject(1, UUID.class), rs.getString(2), OrgRole.valueOf(rs.getString(3)),
                rs.getString(4), rs.getTimestamp(5).toInstant()), orgId);
    }

    @Transactional
    public void revoke(UUID inviteId) {
        UUID orgId = jdbc.query("select org_id from invite where id = ?", rs -> rs.next() ? rs.getObject(1, UUID.class) : null,
                inviteId);
        if (orgId == null) {
            throw BusinessException.notFound("Convite não encontrado.");
        }
        access.require(orgId, OrgRole.ADMIN);
        jdbc.update("delete from invite where id = ? and accepted_at is null", inviteId);
    }

    @Transactional(readOnly = true)
    public Preview preview(String token) {
        Preview p = jdbc.query("""
                select o.name, i.email, u.name from invite i join organization o on o.id = i.org_id
                join app_user u on u.id = i.invited_by
                where i.token_hash = ? and i.accepted_at is null and i.expires_at > now()
                """, rs -> rs.next() ? new Preview(rs.getString(1), rs.getString(2), rs.getString(3)) : null,
                Tokens.sha256(token));
        if (p == null) {
            throw BusinessException.notFound("Convite inválido, vencido ou já usado.");
        }
        return p;
    }

    /** Aceita o convite com a conta logada; devolve a organização. */
    @Transactional
    public UUID accept(String token) {
        CurrentUser me = CurrentUser.get();
        record Row(UUID id, UUID orgId, String email, String role) {}
        Row row = jdbc.query("""
                select id, org_id, email, role from invite
                where token_hash = ? and accepted_at is null and expires_at > now() for update
                """, rs -> rs.next() ? new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(4)) : null, Tokens.sha256(token));
        if (row == null) {
            throw BusinessException.notFound("Convite inválido, vencido ou já usado.");
        }
        if (!row.email().equals(me.email())) {
            throw BusinessException.forbidden("Este convite foi enviado para " + row.email() + ". Entre com essa conta.");
        }
        jdbc.update("update invite set accepted_at = now() where id = ?", row.id());
        jdbc.update("insert into org_member (org_id, user_id, role) values (?, ?, ?) on conflict do nothing", row.orgId(),
                me.id(), row.role());
        return row.orgId();
    }
}
