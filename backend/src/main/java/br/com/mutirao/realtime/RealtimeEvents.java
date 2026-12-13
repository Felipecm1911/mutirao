package br.com.mutirao.realtime;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import br.com.mutirao.shared.events.NotificationCreated;
import br.com.mutirao.shared.events.ProjectChanged;

/**
 * Repassa os eventos ao navegador só depois do commit: ninguém recarrega um dado que acabou desfeito.
 * Destinatários = quem enxerga o projeto (membros + admins e donos da organização).
 */
@Component
class RealtimeEvents {

    private final RealtimeHub hub;
    private final JdbcTemplate jdbc;

    RealtimeEvents(RealtimeHub hub, JdbcTemplate jdbc) {
        this.hub = hub;
        this.jdbc = jdbc;
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(ProjectChanged e) {
        try {
            broadcast(e);
        } catch (RuntimeException ex) {
            // a operação já foi gravada: falha no aviso não pode virar erro para quem fez a ação
            org.slf4j.LoggerFactory.getLogger(RealtimeEvents.class).warn("Aviso em tempo real não enviado", ex);
        }
    }

    private void broadcast(ProjectChanged e) {
        // shortcut: projeto apagado já não tem membros aqui; quem estava nele vê o 404 ao interagir
        List<UUID> users = jdbc.queryForList("""
                select user_id from project_member where project_id = ?
                union
                select om.user_id from org_member om join project p on p.org_id = om.org_id
                where p.id = ? and om.role in ('ADMIN', 'OWNER')
                """, UUID.class, e.projectId(), e.projectId());
        hub.send(users, """
                {"type":"%s","projectId":"%s","taskId":%s,"actorId":"%s"}""".formatted(e.kind(), e.projectId(),
                e.taskId() == null ? "null" : "\"" + e.taskId() + "\"", e.actorId()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(NotificationCreated e) {
        hub.send(List.of(e.userId()), "{\"type\":\"notification\"}");
    }
}
