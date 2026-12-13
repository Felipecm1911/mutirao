package br.com.mutirao.history;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Histórico auditável das tarefas. Só insere: o banco recusa UPDATE e DELETE em task_event (trigger),
 * então nem um bug no código consegue reescrever o passado.
 */
@Component
public class History {

    public enum Type { CREATED, UPDATED, MOVED, COMMENTED, COMMENT_DELETED, ATTACHED, ATTACHMENT_DELETED, DELETED }

    /** Um campo que mudou, já em texto legível (nome da coluna, da pessoa, da etiqueta…). */
    public record Change(String field, String from, String to) {}

    public record Event(long id, UUID taskId, String taskRef, UUID actorId, String actorName, Type type, List<Change> changes,
            Instant at) {}

    private static final TypeReference<List<Change>> CHANGES = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    History(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public void record(UUID projectId, UUID taskId, String taskRef, UUID actorId, Type type, List<Change> changes) {
        jdbc.update("insert into task_event (project_id, task_id, task_ref, actor_id, type, changes) values (?, ?, ?, ?, ?, ?::jsonb)",
                projectId, taskId, taskRef, actorId, type.name(), json.writeValueAsString(changes));
    }

    public List<Event> forTask(UUID taskId) {
        return query("where e.task_id = ? order by e.id", taskId);
    }

    /** Atividade recente do projeto, do mais novo para o mais antigo; `beforeId` pagina. */
    public List<Event> forProject(UUID projectId, Long beforeId, int limit) {
        return query("where e.project_id = ? and e.id < ? order by e.id desc limit ?", projectId,
                beforeId == null ? Long.MAX_VALUE : beforeId, limit);
    }

    /** Atividade recente de vários projetos (painel inicial). */
    public List<Event> forProjects(List<UUID> projectIds, int limit) {
        if (projectIds.isEmpty()) return List.of();
        return query("where e.project_id = any(?) order by e.id desc limit ?", projectIds.toArray(UUID[]::new), limit);
    }

    private List<Event> query(String where, Object... args) {
        return jdbc.query("""
                select e.id, e.task_id, e.task_ref, e.actor_id, u.name, e.type, e.changes::text, e.created_at
                from task_event e join app_user u on u.id = e.actor_id
                """ + where, (rs, i) -> new Event(rs.getLong(1), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getObject(4, UUID.class), rs.getString(5), Type.valueOf(rs.getString(6)),
                json.readValue(rs.getString(7), CHANGES), rs.getTimestamp(8).toInstant()), args);
    }
}
