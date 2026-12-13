package br.com.mutirao.tasks;

import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.mutirao.history.History;
import br.com.mutirao.history.History.Change;
import br.com.mutirao.notifications.Notifier;
import br.com.mutirao.orgs.domain.Access.ProjectRole;
import br.com.mutirao.projects.ProjectAccess;
import br.com.mutirao.projects.ProjectAccess.Ctx;
import br.com.mutirao.shared.error.BusinessException;
import br.com.mutirao.shared.events.ProjectChanged;
import br.com.mutirao.shared.security.CurrentUser;
import br.com.mutirao.tasks.domain.Positions;

@Service
public class TaskService {

    public enum Priority { LOW, MEDIUM, HIGH, URGENT }

    public static final int BOARD_DONE_DAYS = 14;

    /** O que o cliente pode editar numa tarefa (a coluna muda só pelo move). */
    public record Fields(String title, String description, Priority priority, LocalDate startDate, LocalDate dueDate,
            Set<UUID> assigneeIds, Set<UUID> labelIds) {}

    public record Filter(String q, UUID assignee, UUID label, Priority priority, String due, String status) {}

    public record Summary(UUID id, UUID projectId, String ref, int number, String title, UUID columnId, BigDecimal position, Priority priority,
            LocalDate startDate, LocalDate dueDate, Instant completedAt, List<UUID> assigneeIds, List<UUID> labelIds,
            int commentCount, int attachmentCount, int version) {}

    public record Detail(UUID id, UUID projectId, String ref, int number, String title, String description, UUID columnId,
            Priority priority, LocalDate startDate, LocalDate dueDate, Instant completedAt, List<UUID> assigneeIds,
            List<UUID> labelIds, String createdBy, Instant createdAt, Instant updatedAt, int version) {}

    private static final String SUMMARY_COLUMNS = """
            t.id, t.number, t.title, t.column_id, t.position, t.priority, t.start_date, t.due_date, t.completed_at,
            array(select a.user_id from task_assignee a where a.task_id = t.id order by a.user_id),
            array(select l.label_id from task_label l where l.task_id = t.id order by l.label_id),
            (select count(*) from comment c where c.task_id = t.id),
            (select count(*) from attachment f where f.task_id = t.id),
            t.version, p.key, t.project_id
            """;

    private final JdbcTemplate jdbc;
    private final ProjectAccess access;
    private final History history;
    private final Notifier notifier;
    private final ApplicationEventPublisher events;

    TaskService(JdbcTemplate jdbc, ProjectAccess access, History history, Notifier notifier, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.access = access;
        this.history = history;
        this.notifier = notifier;
        this.events = events;
    }

    // ===== leitura =====

    @Transactional(readOnly = true)
    public List<Summary> list(UUID projectId, Filter f) {
        access.read(projectId);
        StringBuilder where = new StringBuilder("where t.project_id = ?");
        List<Object> args = new ArrayList<>(List.of(projectId));
        if (f.q() != null && !f.q().isBlank()) {
            // busca pelo título ou pela referência (SITE-12)
            where.append(" and (t.title ilike ? or (p.key || '-' || t.number) ilike ?)");
            String like = "%" + f.q().trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            args.add(like);
            args.add(like);
        }
        if (f.assignee() != null) {
            where.append(" and exists (select 1 from task_assignee a where a.task_id = t.id and a.user_id = ?)");
            args.add(f.assignee());
        }
        if (f.label() != null) {
            where.append(" and exists (select 1 from task_label l where l.task_id = t.id and l.label_id = ?)");
            args.add(f.label());
        }
        if (f.priority() != null) {
            where.append(" and t.priority = ?");
            args.add(f.priority().name());
        }
        if ("overdue".equals(f.due())) {
            where.append(" and t.completed_at is null and t.due_date < current_date");
        } else if ("week".equals(f.due())) {
            // hoje + 6 = 7 dias, igual ao "vencem em 7 dias" dos relatórios
            where.append(" and t.completed_at is null and t.due_date between current_date and current_date + 6");
        } else if ("none".equals(f.due())) {
            where.append(" and t.due_date is null");
        }
        if ("board".equals(f.status())) {
            // o quadro não carrega o passado inteiro: abertas + concluídas nos últimos BOARD_DONE_DAYS (a lista mostra todas)
            where.append(" and (t.completed_at is null or t.completed_at > now() - make_interval(days => ?))");
            args.add(BOARD_DONE_DAYS);
        } else if ("open".equals(f.status())) {
            where.append(" and t.completed_at is null");
        } else if ("done".equals(f.status())) {
            where.append(" and t.completed_at is not null");
        }
        return jdbc.query("select " + SUMMARY_COLUMNS + " from task t join project p on p.id = t.project_id " + where
                + " order by t.position, t.number", (rs, i) -> summary(rs), args.toArray());
    }

    /** Tarefas abertas atribuídas a mim em todos os projetos que ainda vejo (painel inicial). */
    @Transactional(readOnly = true)
    public List<Summary> assignedToMe(UUID orgId) {
        UUID me = CurrentUser.get().id();
        return jdbc.query("select " + SUMMARY_COLUMNS + """
                from task t join project p on p.id = t.project_id
                join task_assignee a on a.task_id = t.id and a.user_id = ?
                where p.org_id = ? and t.completed_at is null and p.archived_at is null
                order by t.due_date nulls last, t.priority desc limit 50
                """, (rs, i) -> summary(rs), me, orgId);
    }

    @Transactional(readOnly = true)
    public Detail get(UUID taskId) {
        access.read(projectOf(taskId));
        return detail(taskId);
    }

    private Detail detail(UUID taskId) {
        return jdbc.queryForObject("""
                select t.id, t.project_id, p.key || '-' || t.number, t.number, t.title, t.description, t.column_id, t.priority,
                  t.start_date, t.due_date, t.completed_at,
                  array(select a.user_id from task_assignee a where a.task_id = t.id order by a.user_id),
                  array(select l.label_id from task_label l where l.task_id = t.id order by l.label_id),
                  u.name, t.created_at, t.updated_at, t.version
                from task t join project p on p.id = t.project_id join app_user u on u.id = t.created_by where t.id = ?
                """, (rs, i) -> new Detail(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getInt(4),
                rs.getString(5), rs.getString(6), rs.getObject(7, UUID.class), Priority.valueOf(rs.getString(8)),
                rs.getObject(9, LocalDate.class), rs.getObject(10, LocalDate.class), instant(rs, 11), uuids(rs.getArray(12)),
                uuids(rs.getArray(13)), rs.getString(14), instant(rs, 15), instant(rs, 16), rs.getInt(17)), taskId);
    }

    public List<History.Event> history(UUID taskId) {
        access.read(projectOf(taskId));
        return history.forTask(taskId);
    }

    public List<History.Event> activity(UUID projectId, Long beforeId) {
        access.read(projectId);
        return history.forProject(projectId, beforeId, 30);
    }

    // ===== escrita =====

    @Transactional
    public UUID create(UUID projectId, UUID columnId, Fields f) {
        Ctx ctx = access.write(projectId, ProjectRole.MEMBER);
        validate(projectId, f);
        UUID column = columnId != null ? columnId : jdbc.queryForObject(
                "select id from board_column where project_id = ? order by category <> 'TODO', position limit 1", UUID.class, projectId);
        boolean done = lockColumn(projectId, column);
        BigDecimal max = jdbc.queryForObject("select max(position) from task where column_id = ?", BigDecimal.class, column);
        BigDecimal position = Positions.between(max, null);
        Integer number = jdbc.queryForObject("update project set next_number = next_number + 1 where id = ? returning next_number - 1",
                Integer.class, projectId);
        UUID id = UUID.randomUUID();
        UUID me = CurrentUser.get().id();
        jdbc.update("""
                insert into task (id, project_id, number, column_id, position, title, description, priority, start_date, due_date,
                  completed_at, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, case when ? then now() end, ?)
                """, id, projectId, number, column, position, f.title().trim(), nz(f.description()), f.priority().name(),
                f.startDate(), f.dueDate(), done, me);
        setLinks(id, projectId, f);
        String ref = ctx.key() + "-" + number;
        history.record(projectId, id, ref, me, History.Type.CREATED, List.of(new Change("title", null, f.title().trim())));
        notifier.notify(f.assigneeIds(), Notifier.Type.ASSIGNED, projectId, id,
                CurrentUser.get().name() + " atribuiu a você " + ref + ": " + f.title().trim());
        changed(projectId, id);
        return id;
    }

    /** Grava o estado editado se ninguém mudou a tarefa desde a `version` que o cliente viu (senão 409). */
    @Transactional
    public void update(UUID taskId, int version, Fields f) {
        UUID projectId = projectOf(taskId);
        Ctx ctx = access.write(projectId, ProjectRole.MEMBER);
        validate(projectId, f);
        Detail before = detail(taskId);
        int n = jdbc.update("""
                update task set title = ?, description = ?, priority = ?, start_date = ?, due_date = ?, version = version + 1,
                  updated_at = now() where id = ? and version = ?
                """, f.title().trim(), nz(f.description()), f.priority().name(), f.startDate(), f.dueDate(), taskId, version);
        if (n == 0) {
            throw conflict();
        }
        jdbc.update("delete from task_assignee where task_id = ?", taskId);
        jdbc.update("delete from task_label where task_id = ?", taskId);
        setLinks(taskId, projectId, f);

        List<Change> changes = new ArrayList<>();
        diff(changes, "title", before.title(), f.title().trim());
        if (!before.description().equals(nz(f.description()))) changes.add(new Change("description", null, null));
        diff(changes, "priority", before.priority().name(), f.priority().name());
        diff(changes, "startDate", str(before.startDate()), str(f.startDate()));
        diff(changes, "dueDate", str(before.dueDate()), str(f.dueDate()));
        // nomes só quando a lista mudou (editar o título não precisa de mais consultas)
        if (!Set.copyOf(before.assigneeIds()).equals(f.assigneeIds())) {
            diff(changes, "assignees", names("app_user", before.assigneeIds()), names("app_user", f.assigneeIds()));
        }
        if (!Set.copyOf(before.labelIds()).equals(f.labelIds())) {
            diff(changes, "labels", names("label", before.labelIds()), names("label", f.labelIds()));
        }
        if (!changes.isEmpty()) {
            history.record(projectId, taskId, before.ref(), CurrentUser.get().id(), History.Type.UPDATED, changes);
        }
        Set<UUID> added = new LinkedHashSet<>(f.assigneeIds());
        before.assigneeIds().forEach(added::remove);
        notifier.notify(added, Notifier.Type.ASSIGNED, projectId, taskId,
                CurrentUser.get().name() + " atribuiu a você " + before.ref() + ": " + f.title().trim());
        changed(ctx.projectId(), taskId);
    }

    /**
     * Move o cartão para a coluna `columnId`, logo abaixo de `afterTaskId` (null = topo). A trava na coluna de destino
     * serializa movimentos simultâneos nela; a posição sai do estado atual do banco, não do cliente.
     */
    @Transactional
    public void move(UUID taskId, UUID columnId, UUID afterTaskId, int version) {
        UUID projectId = projectOf(taskId);
        access.write(projectId, ProjectRole.MEMBER);
        boolean done = lockColumn(projectId, columnId);
        BigDecimal before = null;
        if (afterTaskId != null) {
            if (afterTaskId.equals(taskId)) {
                throw BusinessException.badRequest("Um cartão não fica abaixo dele mesmo.");
            }
            before = jdbc.query("select position from task where id = ? and column_id = ?",
                    rs -> rs.next() ? rs.getBigDecimal(1) : null, afterTaskId, columnId);
            if (before == null) {
                throw BusinessException.conflict("O quadro mudou enquanto você arrastava. Ele foi atualizado; tente de novo.");
            }
        }
        BigDecimal position = Positions.between(before, next(columnId, taskId, before));
        if (position == null) {
            renumber(columnId, taskId);
            if (afterTaskId != null) {
                before = jdbc.queryForObject("select position from task where id = ?", BigDecimal.class, afterTaskId);
            }
            position = Positions.between(before, next(columnId, taskId, before));
        }
        Detail old = detail(taskId);
        int n = jdbc.update("""
                update task set column_id = ?, position = ?, version = version + 1, updated_at = now(),
                  completed_at = case when ? then coalesce(completed_at, now()) end
                where id = ? and version = ?
                """, columnId, position, done, taskId, version);
        if (n == 0) {
            throw conflict();
        }
        if (!old.columnId().equals(columnId)) {
            Map<UUID, String> names = jdbc.query("select id, name from board_column where id in (?, ?)",
                    rs -> {
                        Map<UUID, String> m = new java.util.HashMap<>();
                        while (rs.next()) m.put(rs.getObject(1, UUID.class), rs.getString(2));
                        return m;
                    }, old.columnId(), columnId);
            history.record(projectId, taskId, old.ref(), CurrentUser.get().id(), History.Type.MOVED,
                    List.of(new Change("column", names.get(old.columnId()), names.get(columnId))));
            if (done && old.completedAt() == null) {
                Set<UUID> people = new LinkedHashSet<>(old.assigneeIds());
                people.add(jdbc.queryForObject("select created_by from task where id = ?", UUID.class, taskId));
                notifier.notify(people, Notifier.Type.COMPLETED, projectId, taskId,
                        CurrentUser.get().name() + " concluiu " + old.ref() + ": " + old.title());
            }
        }
        changed(projectId, taskId);
    }

    /** Só gerentes apagam. O histórico fica (sem a tarefa), com o registro da exclusão. */
    @Transactional
    public void delete(UUID taskId) {
        UUID projectId = projectOf(taskId);
        access.write(projectId, ProjectRole.MANAGER);
        Detail d = detail(taskId);
        jdbc.update("delete from task where id = ?", taskId);
        history.record(projectId, taskId, d.ref(), CurrentUser.get().id(), History.Type.DELETED,
                List.of(new Change("title", d.title(), null)));
        changed(projectId, taskId);
    }

    // ===== apoio =====

    /** Projeto da tarefa; tarefa inexistente responde 404 igual a uma sem acesso. */
    public UUID projectOf(UUID taskId) {
        UUID projectId = jdbc.query("select project_id from task where id = ?", rs -> rs.next() ? rs.getObject(1, UUID.class) : null,
                taskId);
        if (projectId == null) {
            throw BusinessException.notFound("Tarefa não encontrada.");
        }
        return projectId;
    }

    /** Trava a coluna (do projeto certo) até o fim da transação; devolve se ela é de "concluído". */
    private boolean lockColumn(UUID projectId, UUID columnId) {
        String category = jdbc.query("select category from board_column where id = ? and project_id = ? for update",
                rs -> rs.next() ? rs.getString(1) : null, columnId, projectId);
        if (category == null) {
            throw BusinessException.badRequest("Coluna inválida para este projeto.");
        }
        return "DONE".equals(category);
    }

    private BigDecimal next(UUID columnId, UUID taskId, BigDecimal before) {
        return before == null
                ? jdbc.queryForObject("select min(position) from task where column_id = ? and id <> ?", BigDecimal.class, columnId, taskId)
                : jdbc.queryForObject("select min(position) from task where column_id = ? and id <> ? and position > ?",
                        BigDecimal.class, columnId, taskId, before);
    }

    private void renumber(UUID columnId, UUID exceptTaskId) {
        jdbc.update("""
                update task t set position = s.rn * ? from (
                  select id, row_number() over (order by position, number) rn from task where column_id = ? and id <> ?
                ) s where t.id = s.id
                """, Positions.STEP, columnId, exceptTaskId);
    }

    private void validate(UUID projectId, Fields f) {
        if (f.startDate() != null && f.dueDate() != null && f.startDate().isAfter(f.dueDate())) {
            throw BusinessException.badRequest("A data de início precisa ser antes do prazo.");
        }
        count(f.assigneeIds(), "select count(*) from project_member where project_id = ? and user_id = any(?)", projectId,
                "Responsáveis precisam ser membros do projeto.");
        count(f.labelIds(), "select count(*) from label where project_id = ? and id = any(?)", projectId,
                "Etiqueta inválida para este projeto.");
    }

    private void count(Set<UUID> ids, String sql, UUID projectId, String message) {
        if (ids.isEmpty()) return;
        Integer n = jdbc.queryForObject(sql, Integer.class, projectId, ids.toArray(UUID[]::new));
        if (n == null || n != ids.size()) {
            throw BusinessException.badRequest(message);
        }
    }

    private void setLinks(UUID taskId, UUID projectId, Fields f) {
        for (UUID u : f.assigneeIds()) {
            jdbc.update("insert into task_assignee (task_id, project_id, user_id) values (?, ?, ?)", taskId, projectId, u);
        }
        for (UUID l : f.labelIds()) {
            jdbc.update("insert into task_label (task_id, project_id, label_id) values (?, ?, ?)", taskId, projectId, l);
        }
    }

    /** Nomes em ordem alfabética, separados por vírgula: o histórico mostra gente e etiquetas, não ids. */
    private String names(String table, java.util.Collection<UUID> ids) {
        if (ids.isEmpty()) return null;
        List<String> names = jdbc.queryForList("select name from " + table + " where id = any(?) order by name", String.class,
                (Object) ids.toArray(UUID[]::new));
        return String.join(", ", names);
    }

    private static void diff(List<Change> changes, String field, String from, String to) {
        if (!Objects.equals(from, to)) changes.add(new Change(field, from, to));
    }

    private static String str(LocalDate d) {
        return d == null ? null : d.toString();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static BusinessException conflict() {
        return BusinessException.conflict("Outra pessoa alterou esta tarefa enquanto você editava. Ela foi recarregada; "
                + "confira e tente de novo.");
    }

    private void changed(UUID projectId, UUID taskId) {
        events.publishEvent(new ProjectChanged(projectId, ProjectChanged.TASK, taskId, CurrentUser.get().id()));
    }

    private static Summary summary(ResultSet rs) throws SQLException {
        return new Summary(rs.getObject(1, UUID.class), rs.getObject(16, UUID.class), rs.getString(15) + "-" + rs.getInt(2), rs.getInt(2), rs.getString(3),
                rs.getObject(4, UUID.class), rs.getBigDecimal(5), Priority.valueOf(rs.getString(6)), rs.getObject(7, LocalDate.class),
                rs.getObject(8, LocalDate.class), instant(rs, 9), uuids(rs.getArray(10)), uuids(rs.getArray(11)), rs.getInt(12),
                rs.getInt(13), rs.getInt(14));
    }

    private static Instant instant(ResultSet rs, int col) throws SQLException {
        java.sql.Timestamp t = rs.getTimestamp(col);
        return t == null ? null : t.toInstant();
    }

    static List<UUID> uuids(Array array) throws SQLException {
        if (array == null) return List.of();
        return java.util.Arrays.stream((Object[]) array.getArray()).map(o -> (UUID) o).collect(Collectors.toList());
    }
}
