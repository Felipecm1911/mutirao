package br.com.mutirao.notifications;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import br.com.mutirao.shared.events.NotificationCreated;
import br.com.mutirao.shared.security.CurrentUser;

/** Notificações no app. Quem fez a ação nunca é notificado da própria ação. */
@Component
public class Notifier {

    public enum Type { ASSIGNED, MENTIONED, COMMENTED, COMPLETED, DUE_SOON, JOINED }

    public record Notification(long id, Type type, UUID projectId, UUID taskId, String actorName, String text, boolean read,
            Instant at) {}

    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    Notifier(JdbcTemplate jdbc, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.events = events;
    }

    /** Notifica cada pessoa uma vez, ignorando quem fez a ação. */
    public void notify(Collection<UUID> users, Type type, UUID projectId, UUID taskId, String text) {
        UUID actor = CurrentUser.get().id();
        users.stream().distinct().filter(u -> !u.equals(actor)).forEach(u -> insert(u, type, projectId, taskId, actor, text, null));
    }

    /** Versão sem autor e idempotente (rotinas agendadas): a mesma `dedupKey` nunca gera duas notificações. */
    public void notifyOnce(UUID user, Type type, UUID projectId, UUID taskId, String text, String dedupKey) {
        insert(user, type, projectId, taskId, null, text, dedupKey);
    }

    private void insert(UUID user, Type type, UUID projectId, UUID taskId, UUID actor, String text, String dedupKey) {
        int n = jdbc.update("""
                insert into notification (user_id, type, project_id, task_id, actor_id, text, dedup_key)
                values (?, ?, ?, ?, ?, ?, ?) on conflict (dedup_key) do nothing
                """, user, type.name(), projectId, taskId, actor, shorten(text, 300), dedupKey);
        if (n > 0) {
            events.publishEvent(new NotificationCreated(user));
        }
    }

    /** Corta em `max` caracteres com "…", sem partir um emoji (par de caracteres) ao meio. */
    static String shorten(String text, int max) {
        if (text.length() <= max) return text;
        int end = max - 1;
        if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        return text.substring(0, end) + "…";
    }

    @Transactional(readOnly = true)
    public List<Notification> mine(int limit) {
        return jdbc.query("""
                select n.id, n.type, n.project_id, n.task_id, a.name, n.text, n.read_at is not null, n.created_at
                from notification n left join app_user a on a.id = n.actor_id
                where n.user_id = ? order by n.id desc limit ?
                """, (rs, i) -> new Notification(rs.getLong(1), Type.valueOf(rs.getString(2)), rs.getObject(3, UUID.class),
                rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), rs.getBoolean(7), rs.getTimestamp(8).toInstant()),
                CurrentUser.get().id(), limit);
    }

    @Transactional(readOnly = true)
    public int unread() {
        Integer n = jdbc.queryForObject("select count(*) from notification where user_id = ? and read_at is null", Integer.class,
                CurrentUser.get().id());
        return n == null ? 0 : n;
    }

    /** Marca como lidas (todas, ou só as do id pedido); só as da própria pessoa. */
    @Transactional
    public void markRead(Long id) {
        jdbc.update("update notification set read_at = now() where user_id = ? and read_at is null and (?::bigint is null or id = ?)",
                CurrentUser.get().id(), id, id);
    }
}
