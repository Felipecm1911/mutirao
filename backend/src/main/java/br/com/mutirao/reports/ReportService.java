package br.com.mutirao.reports;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.mutirao.history.History;
import br.com.mutirao.projects.ProjectAccess;
import br.com.mutirao.projects.ProjectAccess.Ctx;
import br.com.mutirao.projects.ProjectService;

/**
 * Números dos relatórios, calculados no banco a cada pedido (o fuso da conexão é o de Brasília: "hoje" e as semanas
 * seguem o horário local). Semana começa na segunda.
 */
@Service
public class ReportService {

    public record Totals(int total, int open, int done, int overdue, int dueThisWeek, int progress) {}

    public record Week(LocalDate start, int created, int completed) {}

    public record ByAssignee(UUID userId, String name, int open, int overdue, int done) {}

    public record Day(LocalDate date, int total, int done) {}

    public record Count(String key, String label, int count) {}

    public record Report(Totals totals, List<Week> weekly, List<ByAssignee> byAssignee, List<Day> burnup, List<Count> byColumn,
            List<Count> byPriority) {}

    private final JdbcTemplate jdbc;
    private final ProjectAccess access;
    private final ProjectService projects;
    private final History history;

    ReportService(JdbcTemplate jdbc, ProjectAccess access, ProjectService projects, History history) {
        this.jdbc = jdbc;
        this.access = access;
        this.projects = projects;
        this.history = history;
    }

    @Transactional(readOnly = true)
    public Report project(UUID projectId) {
        access.read(projectId);
        Totals totals = jdbc.queryForObject("""
                select count(*),
                  count(*) filter (where completed_at is null),
                  count(*) filter (where completed_at is not null),
                  count(*) filter (where completed_at is null and due_date < current_date),
                  count(*) filter (where completed_at is null and due_date between current_date and current_date + 6)
                from task where project_id = ?
                """, (rs, i) -> {
            int total = rs.getInt(1);
            int done = rs.getInt(3);
            return new Totals(total, rs.getInt(2), done, rs.getInt(4), rs.getInt(5), total == 0 ? 0 : Math.round(100f * done / total));
        }, projectId);

        List<Week> weekly = jdbc.query("""
                with weeks as (
                  select generate_series(date_trunc('week', current_date) - interval '11 weeks', date_trunc('week', current_date),
                    interval '1 week')::date as w
                ),
                c as (select date_trunc('week', created_at)::date w, count(*) n from task
                      where project_id = ? and created_at >= (select min(w) from weeks) group by 1),
                f as (select date_trunc('week', completed_at)::date w, count(*) n from task
                      where project_id = ? and completed_at >= (select min(w) from weeks) group by 1)
                select weeks.w, coalesce(c.n, 0), coalesce(f.n, 0)
                from weeks left join c on c.w = weeks.w left join f on f.w = weeks.w
                order by weeks.w
                """, (rs, i) -> new Week(rs.getObject(1, LocalDate.class), rs.getInt(2), rs.getInt(3)), projectId, projectId);

        List<ByAssignee> byAssignee = jdbc.query("""
                select u.id, u.name,
                  count(t.id) filter (where t.completed_at is null),
                  count(t.id) filter (where t.completed_at is null and t.due_date < current_date),
                  count(t.id) filter (where t.completed_at is not null)
                from project_member pm join app_user u on u.id = pm.user_id
                left join task_assignee a on a.user_id = pm.user_id and a.project_id = pm.project_id
                left join task t on t.id = a.task_id
                where pm.project_id = ?
                group by u.id, u.name
                union all
                select null, null,
                  count(*) filter (where t.completed_at is null),
                  count(*) filter (where t.completed_at is null and t.due_date < current_date),
                  count(*) filter (where t.completed_at is not null)
                from task t where t.project_id = ? and not exists (select 1 from task_assignee a where a.task_id = t.id)
                order by 3 desc, 2 nulls last
                """, (rs, i) -> new ByAssignee(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)),
                projectId, projectId);

        List<Day> burnup = jdbc.query("""
                with days as (select generate_series(current_date - 29, current_date, interval '1 day')::date as d),
                -- uma passada só pelas tarefas: quantas foram criadas/concluídas em cada dia (antes da janela, num balde só)
                c as (select greatest(created_at::date, current_date - 29) d, count(*) n from task where project_id = ? group by 1),
                f as (select greatest(completed_at::date, current_date - 29) d, count(*) n from task
                      where project_id = ? and completed_at is not null group by 1)
                select days.d,
                  sum(coalesce(c.n, 0)) over (order by days.d),
                  sum(coalesce(f.n, 0)) over (order by days.d)
                from days left join c on c.d = days.d left join f on f.d = days.d
                order by days.d
                """, (rs, i) -> new Day(rs.getObject(1, LocalDate.class), rs.getInt(2), rs.getInt(3)), projectId, projectId);

        List<Count> byColumn = jdbc.query("""
                select c.id::text, c.name, count(t.id) from board_column c left join task t on t.column_id = c.id
                where c.project_id = ? group by c.id, c.name, c.position order by c.position
                """, (rs, i) -> new Count(rs.getString(1), rs.getString(2), rs.getInt(3)), projectId);

        List<Count> byPriority = jdbc.query("""
                select p, count(t.id) from unnest(array['URGENT', 'HIGH', 'MEDIUM', 'LOW']) with ordinality as x(p, o)
                left join task t on t.priority = x.p and t.project_id = ? and t.completed_at is null
                group by p, o order by o
                """, (rs, i) -> new Count(rs.getString(1), rs.getString(1), rs.getInt(2)), projectId);

        return new Report(totals, weekly, byAssignee, burnup, byColumn, byPriority);
    }

    /** Planilha com todas as tarefas do projeto (Excel em português). */
    @Transactional(readOnly = true)
    public Csv.File csv(UUID projectId) {
        Ctx ctx = access.read(projectId);
        StringBuilder sb = new StringBuilder("﻿");
        sb.append(Csv.row("Tarefa", "Título", "Coluna", "Prioridade", "Responsáveis", "Etiquetas", "Início", "Prazo", "Concluída em",
                "Criada em"));
        jdbc.query("""
                select p.key || '-' || t.number, t.title, c.name, t.priority,
                  (select string_agg(u.name, ', ' order by u.name) from task_assignee a join app_user u on u.id = a.user_id
                   where a.task_id = t.id),
                  (select string_agg(l.name, ', ' order by l.name) from task_label tl join label l on l.id = tl.label_id
                   where tl.task_id = t.id),
                  to_char(t.start_date, 'DD/MM/YYYY'), to_char(t.due_date, 'DD/MM/YYYY'),
                  to_char(t.completed_at, 'DD/MM/YYYY HH24:MI'), to_char(t.created_at, 'DD/MM/YYYY HH24:MI')
                from task t join project p on p.id = t.project_id join board_column c on c.id = t.column_id
                where t.project_id = ? order by t.number
                """, rs -> {
            sb.append(Csv.row(rs.getString(1), rs.getString(2), rs.getString(3), Csv.priority(rs.getString(4)), rs.getString(5),
                    rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10)));
        }, projectId);
        return new Csv.File("tarefas-" + Csv.slug(ctx.key()) + ".csv", sb.toString());
    }

    /** Atividade recente de todos os projetos da organização que a pessoa enxerga (painel inicial). */
    @Transactional(readOnly = true)
    public List<History.Event> orgActivity(UUID orgId) {
        return history.forProjects(projects.visibleIds(orgId), 20);
    }
}
