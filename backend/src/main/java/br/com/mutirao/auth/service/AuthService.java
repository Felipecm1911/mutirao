package br.com.mutirao.auth.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import br.com.mutirao.auth.api.AuthDtos.SignupRequest;
import br.com.mutirao.auth.domain.LoginAttempt;
import br.com.mutirao.auth.repository.LoginAttemptRepository;
import br.com.mutirao.shared.RateLimiter;
import br.com.mutirao.shared.error.BusinessException;
import br.com.mutirao.shared.security.CurrentUser;
import br.com.mutirao.users.domain.AppUser;
import br.com.mutirao.users.repository.UserRepository;

@Service
public class AuthService {

    static final int MAX_FAILURES = 5;
    static final int MAX_ACCOUNT_FAILURES = 20;
    static final Duration WINDOW = Duration.ofMinutes(15);
    /** Por quanto tempo um IP que já entrou na conta continua "conhecido" (e escapa do bloqueio por conta). */
    static final Duration KNOWN_IP = Duration.ofDays(30);

    private final UserRepository users;
    private final LoginAttemptRepository attempts;
    private final PasswordEncoder passwordEncoder;
    // compara contra um hash qualquer quando o e-mail não existe: o tempo de resposta não denuncia o cadastro
    private final String dummyHash;
    private final RateLimiter rateLimiter;
    private final TransactionTemplate tx;
    private final int signupsPerHour;

    AuthService(UserRepository users, LoginAttemptRepository attempts, PasswordEncoder passwordEncoder,
            RateLimiter rateLimiter, TransactionTemplate tx, @Value("${app.rate.signups-per-hour:20}") int signupsPerHour) {
        this.users = users;
        this.attempts = attempts;
        this.passwordEncoder = passwordEncoder;
        this.dummyHash = passwordEncoder.encode("senha-que-nao-existe");
        this.rateLimiter = rateLimiter;
        this.tx = tx;
        this.signupsPerHour = signupsPerHour;
    }

    /**
     * Cadastro público, limitado por IP. O limite é contado antes da transação: assim cada pedido usa uma conexão
     * do banco por vez (contar dentro dela pediria uma segunda e esgotaria o pool com muitos cadastros juntos).
     */
    public CurrentUser signup(SignupRequest req, String ip) {
        rateLimiter.hit("signup:" + ip, signupsPerHour, Duration.ofHours(1),
                "Muitos cadastros a partir desta rede. Tente de novo em uma hora.");
        String email = AppUser.normalizeEmail(req.email());
        String hash = passwordEncoder.encode(req.password());
        return tx.execute(s -> {
            if (users.existsByEmail(email)) {
                throw BusinessException.conflict("Este e-mail já está cadastrado.");
            }
            return users.save(new AppUser(req.name(), email, hash)).toCurrentUser();
        });
    }

    @Transactional
    public CurrentUser rename(UUID id, String name) {
        AppUser u = users.findById(id).orElseThrow(() -> BusinessException.notFound("Usuário não encontrado."));
        u.setName(name); // o JPA grava no fim da transação
        return u.toCurrentUser();
    }

    /** noRollbackFor mantém a falha gravada mesmo com o 401/429. */
    @Transactional(noRollbackFor = BusinessException.class)
    public CurrentUser login(String rawEmail, String password, String ip) {
        String email = AppUser.normalizeEmail(rawEmail);
        // a trava impede que pedidos paralelos testem várias senhas antes de a contagem subir
        if (!attempts.tryLockEmail(email)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS,
                    "Já existe um login desta conta em andamento. Tente de novo em instantes.");
        }
        Instant now = Instant.now();
        Instant since = now.minus(WINDOW);
        // por e-mail+IP (quem errou a própria senha) e por conta, de qualquer IP (tentativas espalhadas em vários IPs).
        // O bloqueio por conta poupa o IP de onde a pessoa já entrou: errar 20 vezes de fora não tranca o dono da conta.
        boolean byIp = attempts.countFailuresSince(email, ip, since) >= MAX_FAILURES;
        boolean byAccount = attempts.countAccountFailuresSince(email, since) >= MAX_ACCOUNT_FAILURES
                && !attempts.knownIp(email, ip, now.minus(KNOWN_IP));
        if (byIp || byAccount) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS,
                    "Muitas tentativas. Aguarde 15 minutos e tente de novo.");
        }
        Optional<AppUser> user = users.findByEmail(email);
        // compara sempre (mesmo sem conta) e só depois olha se a conta existe: tempo igual e nada de get() em vazio
        boolean matches = passwordEncoder.matches(password, user.map(AppUser::getPasswordHash).orElse(dummyHash));
        boolean ok = matches && user.isPresent() && user.get().isActive();
        attempts.save(new LoginAttempt(email, ip, ok));
        if (!ok) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "E-mail ou senha incorretos.");
        }
        return user.get().toCurrentUser();
    }

    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.HOURS)
    @Transactional
    public int purgeOldAttempts() {
        Instant now = Instant.now();
        return attempts.purge(now.minus(WINDOW), now.minus(KNOWN_IP));
    }
}
