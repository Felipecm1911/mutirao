package br.com.mutirao.auth.repository;

import java.time.Instant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import br.com.mutirao.auth.domain.LoginAttempt;

public interface LoginAttemptRepository extends JpaRepository<LoginAttempt, Long> {

    @Query("""
            select count(a) from LoginAttempt a
            where a.email = ?1 and a.ip = ?2 and a.success = false and a.attemptedAt > ?3
            """)
    long countFailuresSince(String email, String ip, Instant since);

    @Query("select count(a) from LoginAttempt a where a.email = ?1 and a.success = false and a.attemptedAt > ?2")
    long countAccountFailuresSince(String email, Instant since);

    /** Este IP já entrou com sucesso nesta conta desde `since`? (o "computador de sempre" da pessoa). */
    @Query("""
            select count(a) > 0 from LoginAttempt a
            where a.email = ?1 and a.ip = ?2 and a.success = true and a.attemptedAt > ?3
            """)
    boolean knownIp(String email, String ip, Instant since);

    /** Trava por e-mail até o fim da transação, sem esperar: false se outro login do mesmo e-mail está em curso. */
    @Query(value = "select pg_try_advisory_xact_lock(hashtext(?1))", nativeQuery = true)
    boolean tryLockEmail(String email);

    /** Falhas só importam na janela do limite; sucessos ficam mais tempo (reconhecem o IP de sempre). */
    @Modifying
    @Query("delete from LoginAttempt a where (a.success = false and a.attemptedAt < ?1) or a.attemptedAt < ?2")
    int purge(Instant failuresBefore, Instant successesBefore);
}
