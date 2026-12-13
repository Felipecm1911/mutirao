package br.com.mutirao.collab;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.mutirao.collab.domain.Mentions;
import br.com.mutirao.history.History;
import br.com.mutirao.history.History.Change;
import br.com.mutirao.notifications.Notifier;
import br.com.mutirao.orgs.domain.Access.ProjectRole;
import br.com.mutirao.projects.ProjectAccess;
import br.com.mutirao.projects.ProjectAccess.Ctx;
import br.com.mutirao.shared.error.BusinessException;
import br.com.mutirao.shared.events.ProjectChanged;
import br.com.mutirao.shared.security.CurrentUser;
import br.com.mutirao.tasks.TaskService;

/** Comentários: qualquer papel comenta (até quem só lê); editar só o autor; apagar o autor ou um gerente. */
@Service
public class CommentService {

    public record Comment(UUID id, UUID authorId, String authorName, String body, Instant createdAt, Instant editedAt) {}

    private final JdbcTemplate jdbc;
    private final ProjectAccess access;
    private final TaskService tasks;
    private final History history;
    private final Notifier notifier;
    private final ApplicationEventPublisher events;

    CommentService(JdbcTemplate jdbc, ProjectAccess access, TaskService tasks, History history, Notifier notifier,
            ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.access = access;
        this.tasks = tasks;
        this.history = history;
        this.notifier = notifier;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<Comment> list(UUID taskId) {
        access.read(tasks.projectOf(taskId));
        return jdbc.query("""
                select c.id, c.author_id, u.name, c.body, c.created_at, c.edited_at
                from comment c join app_user u on u.id = c.author_id where c.task_id = ? order by c.created_at, c.id
                """, (rs, i) -> new Comment(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(4), rs.getTimestamp(5).toInstant(),
                rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant()), taskId);
    }

    @Transactional
    public UUID create(UUID taskId, String body) {
        UUID projectId = tasks.projectOf(taskId);
        Ctx ctx = access.write(projectId, ProjectRole.VIEWER);
        CurrentUser me = CurrentUser.get();
        UUID id = UUID.randomUUID();
        String text = body.trim();
        jdbc.update("insert into comment (id, task_id, author_id, body) values (?, ?, ?, ?)", id, taskId, me.id(), text);

        record Info(int number, String title, UUID createdBy) {}
        Info t = jdbc.queryForObject("select number, title, created_by from task where id = ?",
                (rs, i) -> new Info(rs.getInt(1), rs.getString(2), rs.getObject(3, UUID.class)), taskId);
        String ref = ctx.key() + "-" + t.number();
        history.record(projectId, taskId, ref, me.id(), History.Type.COMMENTED, List.of(new Change("comment", null, excerpt(text))));

        List<Mentions.Person> members = jdbc.query("""
                select u.id, u.name from project_member pm join app_user u on u.id = pm.user_id where pm.project_id = ?
                """, (rs, i) -> new Mentions.Person(rs.getObject(1, UUID.class), rs.getString(2)), projectId);
        List<UUID> mentioned = Mentions.find(text, members);
        notifier.notify(mentioned, Notifier.Type.MENTIONED, projectId, taskId,
                me.name() + " mencionou você em " + ref + ": " + excerpt(text));

        // responsáveis e autor da tarefa ficam sabendo (quem já foi mencionado não recebe duas)
        Set<UUID> followers = new LinkedHashSet<>(jdbc.queryForList("select user_id from task_assignee where task_id = ?",
                UUID.class, taskId));
        followers.add(t.createdBy());
        mentioned.forEach(followers::remove);
        // quem saiu do projeto não recebe mais nada dele
        followers.retainAll(members.stream().map(Mentions.Person::id).toList());
        notifier.notify(followers, Notifier.Type.COMMENTED, projectId, taskId,
                me.name() + " comentou em " + ref + ": " + excerpt(text));
        changed(projectId, taskId);
        return id;
    }

    @Transactional
    public void edit(UUID commentId, String body) {
        Row c = row(commentId);
        access.write(c.projectId(), ProjectRole.VIEWER);
        if (!c.authorId().equals(CurrentUser.get().id())) {
            throw BusinessException.forbidden("Só quem escreveu pode editar o comentário.");
        }
        jdbc.update("update comment set body = ?, edited_at = now() where id = ?", body.trim(), commentId);
        changed(c.projectId(), c.taskId());
    }

    @Transactional
    public void delete(UUID commentId) {
        Row c = row(commentId);
        boolean own = c.authorId().equals(CurrentUser.get().id());
        Ctx ctx = access.write(c.projectId(), own ? ProjectRole.VIEWER : ProjectRole.MANAGER);
        jdbc.update("delete from comment where id = ?", commentId);
        Integer number = jdbc.queryForObject("select number from task where id = ?", Integer.class, c.taskId());
        history.record(c.projectId(), c.taskId(), ctx.key() + "-" + number, CurrentUser.get().id(), History.Type.COMMENT_DELETED,
                List.of(new Change("comment", excerpt(c.body()), null)));
        changed(c.projectId(), c.taskId());
    }

    private record Row(UUID taskId, UUID projectId, UUID authorId, String body) {}

    private Row row(UUID commentId) {
        Row r = jdbc.query("""
                select c.task_id, t.project_id, c.author_id, c.body from comment c join task t on t.id = c.task_id where c.id = ?
                """, rs -> rs.next() ? new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                rs.getString(4)) : null, commentId);
        if (r == null) {
            throw BusinessException.notFound("Comentário não encontrado.");
        }
        return r;
    }

    static String excerpt(String text) {
        String oneLine = text.replaceAll("\\s+", " ").trim();
        return oneLine.length() > 120 ? oneLine.substring(0, 119) + "…" : oneLine;
    }

    private void changed(UUID projectId, UUID taskId) {
        events.publishEvent(new ProjectChanged(projectId, ProjectChanged.COMMENT, taskId, CurrentUser.get().id()));
    }
}
