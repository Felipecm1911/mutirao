package br.com.mutirao.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import br.com.mutirao.IntegrationTest;
import br.com.mutirao.shared.error.BusinessException;

class RateLimiterIT extends IntegrationTest {

    @Autowired
    RateLimiter limiter;

    @Test
    void barraDepoisDoMaximoNaJanela() {
        String key = "teste:" + UUID.randomUUID();
        limiter.hit(key, 2, Duration.ofMinutes(1), "x");
        limiter.hit(key, 2, Duration.ofMinutes(1), "x");
        assertThatThrownBy(() -> limiter.hit(key, 2, Duration.ofMinutes(1), "devagar"))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
    }

    @Test
    void pedidosSimultaneosNaoFuramOLimite() throws Exception {
        String key = "teste:" + UUID.randomUUID();
        Callable<Boolean> call = () -> {
            try {
                limiter.hit(key, 3, Duration.ofMinutes(1), "x");
                return true;
            } catch (BusinessException e) {
                return false;
            }
        };
        try (var pool = Executors.newFixedThreadPool(8)) {
            long passed = pool.invokeAll(java.util.Collections.nCopies(8, call)).stream().filter(f -> {
                try {
                    return f.get();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).count();
            assertThat(passed).isEqualTo(3);
        }
    }
}
