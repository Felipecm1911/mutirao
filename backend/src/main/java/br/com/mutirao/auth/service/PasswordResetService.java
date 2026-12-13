package br.com.mutirao.auth.service;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import br.com.mutirao.shared.AfterCommit;
import br.com.mutirao.shared.RateLimiter;
import br.com.mutirao.shared.Tokens;
import br.com.mutirao.shared.error.BusinessException;
import br.com.mutirao.users.domain.AppUser;
import br.com.mutirao.users.repository.UserRepository;

/**
 * Recuperação de senha por link de uso único, válido por 30 minutos. A resposta é a mesma exista ou não a conta
 * (ninguém descobre quem tem conta pelo formulário), e só o hash do token fica no banco.
 */
@Service
public class PasswordResetService {

    static final Duration VALIDITY = Duration.ofMinutes(30);
    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private final UserRepository users;
    private final JdbcTemplate jdbc;
    private final JavaMailSender mail;
    private final PasswordEncoder encoder;
    private final RateLimiter rateLimiter;
    private final FindByIndexNameSessionRepository<? extends Session> sessions;
    private final String publicUrl;
    private final String from;
    private final TransactionTemplate tx;

    PasswordResetService(UserRepository users, JdbcTemplate jdbc, JavaMailSender mail, PasswordEncoder encoder,
            RateLimiter rateLimiter, FindByIndexNameSessionRepository<? extends Session> sessions, TransactionTemplate tx,
            @Value("${app.public-url}") String publicUrl, @Value("${app.mail-from}") String from) {
        this.tx = tx;
        this.users = users;
        this.jdbc = jdbc;
        this.mail = mail;
        this.encoder = encoder;
        this.rateLimiter = rateLimiter;
        this.sessions = sessions;
        this.publicUrl = publicUrl.replaceAll("/+$", "");
        this.from = from;
    }

    /** Os limites são contados antes da transação (uma conexão do banco por vez, ver AuthService.signup). */
    public void request(String rawEmail, String ip) {
        String email = AppUser.normalizeEmail(rawEmail);
        String tooMany = "Muitos pedidos de recuperação. Aguarde uma hora e tente de novo.";
        rateLimiter.hit("reset-ip:" + ip, 10, Duration.ofHours(1), tooMany);
        rateLimiter.hit("reset-email:" + email, 3, Duration.ofHours(1), tooMany);
        tx.executeWithoutResult(s -> createLink(email));
    }

    private void createLink(String email) {
        AppUser user = users.findByEmail(email).filter(AppUser::isActive).orElse(null);
        if (user == null) return; // mesma resposta: não revela se a conta existe

        String token = Tokens.random();
        jdbc.update("insert into password_reset (user_id, token_hash, expires_at) values (?, ?, ?)", user.getId(),
                Tokens.sha256(token), Timestamp.from(Instant.now().plus(VALIDITY)));

        SimpleMailMessage msg = new SimpleMailMessage();
        msg.setFrom(from);
        msg.setTo(user.getEmail());
        msg.setSubject("Mutirão: redefinir sua senha");
        msg.setText("""
                Olá, %s.

                Recebemos um pedido para redefinir a senha da sua conta no Mutirão. Para escolher uma nova senha, abra:

                %s/redefinir-senha?token=%s

                O link vale por 30 minutos e funciona uma vez só. Se não foi você, ignore este e-mail: sua senha continua a mesma.
                """.formatted(user.getName().split(" ")[0], publicUrl, token));
        AfterCommit.run(() -> send(msg, user.getId()));
    }

    private void send(SimpleMailMessage msg, UUID userId) {
        try {
            mail.send(msg);
        } catch (MailException e) {
            // não muda a resposta (não revela a conta); fica no log com o requestId para o suporte
            log.error("Falha ao enviar e-mail de recuperação para o usuário {}", userId, e);
        }
    }

    /** Troca a senha, invalida os outros links pendentes e derruba as sessões abertas da pessoa. */
    @Transactional
    public void reset(String token, String newPassword) {
        UUID userId = jdbc.query("""
                update password_reset set used_at = now()
                where token_hash = ? and used_at is null and expires_at > now()
                returning user_id
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, Tokens.sha256(token));
        if (userId == null) {
            throw BusinessException.badRequest("Este link expirou ou já foi usado. Peça um novo.");
        }
        AppUser user = users.findById(userId).filter(AppUser::isActive)
                .orElseThrow(() -> BusinessException.badRequest("Este link expirou ou já foi usado. Peça um novo."));
        user.setPasswordHash(encoder.encode(newPassword)); // o JPA grava no fim da transação
        jdbc.update("update password_reset set used_at = now() where user_id = ? and used_at is null", userId);
        sessions.findByPrincipalName(userId.toString()).keySet().forEach(sessions::deleteById);
    }

}
