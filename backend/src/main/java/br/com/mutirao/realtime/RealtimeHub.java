package br.com.mutirao.realtime;

import java.io.IOException;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;

import br.com.mutirao.shared.security.CurrentUser;

/**
 * Conexões WebSocket abertas, por usuário. O servidor só empurra avisos ("o projeto X mudou"); o navegador busca
 * os dados pela API, que confere as permissões. Nada que chega do cliente é processado. Conexão cuja sessão HTTP
 * acabou (saiu, trocou a senha, expirou) é fechada na checagem periódica.
 * shortcut: conexões na memória de uma instância; com várias instâncias, repassar os avisos por LISTEN/NOTIFY.
 */
@Component
public class RealtimeHub extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(RealtimeHub.class);
    private static final int SEND_TIMEOUT_MS = 5_000;
    private static final int BUFFER_BYTES = 64 * 1024;

    private final Map<UUID, Set<WebSocketSession>> byUser = new ConcurrentHashMap<>();
    private final FindByIndexNameSessionRepository<? extends Session> httpSessions;

    RealtimeHub(FindByIndexNameSessionRepository<? extends Session> httpSessions) {
        this.httpSessions = httpSessions;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        if (!(session.getPrincipal() instanceof Authentication auth && auth.getPrincipal() instanceof CurrentUser user)) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        // envio thread-safe e com limite: um navegador lento não trava os outros
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, SEND_TIMEOUT_MS, BUFFER_BYTES);
        session.getAttributes().put("safe", safe);
        session.getAttributes().put("user", user.id());
        byUser.computeIfAbsent(user.id(), k -> ConcurrentHashMap.newKeySet()).add(safe);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        UUID user = (UUID) session.getAttributes().get("user");
        Object safe = session.getAttributes().get("safe");
        if (user != null) {
            byUser.computeIfPresent(user, (k, set) -> {
                set.remove(safe);
                return set.isEmpty() ? null : set;
            });
        }
    }

    /** Nunca lança: um navegador travado ou lento perde o aviso, os outros recebem normalmente. */
    public void send(Collection<UUID> users, String json) {
        TextMessage msg = new TextMessage(json);
        for (UUID u : users) {
            for (WebSocketSession s : byUser.getOrDefault(u, Set.of())) {
                try {
                    s.sendMessage(msg);
                } catch (IOException | RuntimeException e) {
                    // inclui o SessionLimitExceededException do decorador (buffer cheio): ele mesmo fecha a conexão
                    log.debug("Aviso em tempo real não entregue; a conexão será descartada", e);
                }
            }
        }
    }

    public int connections(UUID user) {
        return byUser.getOrDefault(user, Set.of()).size();
    }

    @Scheduled(fixedDelay = 30, timeUnit = TimeUnit.SECONDS)
    void closeExpired() {
        byUser.values().forEach(set -> set.forEach(s -> {
            Object id = s.getAttributes().get(HttpSessionHandshakeInterceptor.HTTP_SESSION_ID_ATTR_NAME);
            if (id == null || httpSessions.findById(id.toString()) == null) {
                try {
                    s.close(CloseStatus.POLICY_VIOLATION.withReason("sessão encerrada"));
                } catch (IOException | RuntimeException e) {
                    log.debug("Falha ao fechar conexão de sessão encerrada", e);
                }
            }
        }));
    }
}
