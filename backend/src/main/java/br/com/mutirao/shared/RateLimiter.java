package br.com.mutirao.shared;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import br.com.mutirao.shared.error.BusinessException;

/**
 * Limite de tentativas guardado no banco: vale para todas as instâncias do backend. A trava por chave
 * (advisory lock) impede que pedidos simultâneos passem todos antes de a contagem subir.
 */
@Component
public class RateLimiter {

    private final JdbcTemplate jdbc;

    RateLimiter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Conta esta tentativa e barra com 429 quando já houve `max` na janela. Transação própria: a tentativa conta
     * mesmo que a operação depois falhe (ex.: convite recusado).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, noRollbackFor = BusinessException.class)
    public void hit(String key, int max, Duration window, String message) {
        jdbc.queryForObject("select pg_advisory_xact_lock(hashtext(?))::text", String.class, key);
        long recent = jdbc.queryForObject("select count(*) from rate_event where key = ? and at > ?", Long.class, key,
                Timestamp.from(Instant.now().minus(window)));
        if (recent >= max) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, message);
        }
        jdbc.update("insert into rate_event (key) values (?)", key);
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    @Transactional
    public int purge() {
        return jdbc.update("delete from rate_event where at < now() - interval '1 day'");
    }
}
