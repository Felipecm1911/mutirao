package br.com.mutirao.projects;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.mutirao.orgs.OrgAccess;
import br.com.mutirao.orgs.OrgService;
import br.com.mutirao.orgs.domain.Access.OrgRole;
import br.com.mutirao.orgs.domain.Access.ProjectRole;
import br.com.mutirao.projects.ProjectAccess.Ctx;
import br.com.mutirao.shared.error.BusinessException;
import br.com.mutirao.shared.events.ProjectChanged;
import br.com.mutirao.shared.security.CurrentUser;

@Service
public class ProjectService {

    public enum Category { TODO, IN_PROGRESS, DONE }

    public record Summary(UUID id, String key, String name, String description, boolean archived, ProjectRole role,
            int total, int done, int overdue) {}

    public record Column(UUID id, String name, int position, Category category, Integer wipLimit) {}

    public record Label(UUID id, String name, String color) {}

    public record Member(UUID id, String name, String email, ProjectRole role) {}

    public record Detail(UUID id, UUID orgId, String key, String name, String description, boolean archived,
            ProjectRole role, int version, List<Column> columns, List<Label> labels, List<Member> members) {}

    private final JdbcTemplate jdbc;
    private final ProjectAccess access;
    private final OrgAccess orgAccess;
    private final OrgService orgs;
    private final ApplicationEventPublisher events;

    ProjectService(JdbcTemplate jdbc, ProjectAccess access, OrgAccess orgAccess, OrgService orgs,
            ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.access = access;
        this.orgAccess = orgAccess;
        this.orgs = orgs;
        this.events = events;
    }

    /** Projetos da organização que a pessoa enxerga (admin e dono: todos), com números para o painel. */
    @Transactional(readOnly = true)
    public List<Summary> list(UUID orgId) {
        OrgRole orgRole = orgAccess.require(orgId, OrgRole.MEMBER);
        boolean all = orgRole.atLeast(OrgRole.ADMIN);
        return jdbc.query("""
                select p.id, p.key, p.name, p.description, p.archived_at is not null, pm.role,
                  (select count(*) from task t where t.project_id = p.id),
                  (select count(*) from task t where t.project_id = p.id and t.completed_at is not null),
                  (select count(*) from task t where t.project_id = p.id and t.completed_at is null and t.due_date < current_date)
                from project p left join project_member pm on pm.project_id = p.id and pm.user_id = ?
                where p.org_id = ? and (? or pm.user_id is not null)
                order by p.archived_at is not null, p.name
                """, (rs, i) -> new Summary(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getBoolean(5), all ? ProjectRole.MANAGER : ProjectRole.valueOf(rs.getString(6)), rs.getInt(7), rs.getInt(8),
                rs.getInt(9)), CurrentUser.get().id(), orgId, all);
    }

    /** Só os ids dos projetos que a pessoa enxerga na organização (sem as contagens da lista). */
    @Transactional(readOnly = true)
    public List<UUID> visibleIds(UUID orgId) {
        boolean all = orgAccess.require(orgId, OrgRole.MEMBER).atLeast(OrgRole.ADMIN);
        return jdbc.queryForList("""
                select p.id from project p left join project_member pm on pm.project_id = p.id and pm.user_id = ?
                where p.org_id = ? and (? or pm.user_id is not null)
                """, UUID.class, CurrentUser.get().id(), orgId, all);
    }

    /** Qualquer membro da organização cria projetos e vira gerente deles. Já nasce com um quadro padrão. */
    @Transactional
    public UUID create(UUID orgId, String key, String name, String description) {
        orgAccess.require(orgId, OrgRole.MEMBER);
        String k = key.trim().toUpperCase(java.util.Locale.ROOT);
        Boolean taken = jdbc.queryForObject("select exists (select 1 from project where org_id = ? and key = ?)", Boolean.class,
                orgId, k);
        if (Boolean.TRUE.equals(taken)) {
            throw BusinessException.conflict("A sigla " + k + " já é usada por outro projeto da organização.");
        }
        UUID id = UUID.randomUUID();
        UUID me = CurrentUser.get().id();
        jdbc.update("insert into project (id, org_id, key, name, description, created_by) values (?, ?, ?, ?, ?, ?)", id, orgId,
                k, name.trim(), description == null ? "" : description.trim(), me);
        jdbc.update("insert into project_member (project_id, org_id, user_id, role) values (?, ?, ?, 'MANAGER')", id, orgId, me);
        String[][] board = { { "A fazer", "TODO" }, { "Em andamento", "IN_PROGRESS" }, { "Em revisão", "IN_PROGRESS" },
                { "Concluído", "DONE" } };
        for (int i = 0; i < board.length; i++) {
            jdbc.update("insert into board_column (id, project_id, name, position, category) values (?, ?, ?, ?, ?)",
                    UUID.randomUUID(), id, board[i][0], i, board[i][1]);
        }
        return id;
    }

    @Transactional(readOnly = true)
    public Detail get(UUID projectId) {
        Ctx ctx = access.read(projectId);
        record Head(String name, String description, int version) {}
        Head head = jdbc.queryForObject("select name, description, version from project where id = ?",
                (rs, i) -> new Head(rs.getString(1), rs.getString(2), rs.getInt(3)), projectId);
        return new Detail(projectId, ctx.orgId(), ctx.key(), head.name(), head.description(), ctx.archived(), ctx.role(),
                head.version(), columns(projectId), labels(projectId), members(projectId));
    }

    public List<Column> columns(UUID projectId) {
        return jdbc.query("select id, name, position, category, wip_limit from board_column where project_id = ? order by position",
                (rs, i) -> new Column(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3),
                        Category.valueOf(rs.getString(4)), (Integer) rs.getObject(5)), projectId);
    }

    List<Label> labels(UUID projectId) {
        return jdbc.query("select id, name, color from label where project_id = ? order by name",
                (rs, i) -> new Label(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), projectId);
    }

    List<Member> members(UUID projectId) {
        return jdbc.query("""
                select u.id, u.name, u.email, pm.role from project_member pm join app_user u on u.id = pm.user_id
                where pm.project_id = ? order by u.name
                """, (rs, i) -> new Member(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                ProjectRole.valueOf(rs.getString(4))), projectId);
    }

    @Transactional
    public void update(UUID projectId, String name, String description, int version) {
        access.write(projectId, ProjectRole.MANAGER);
        int n = jdbc.update("update project set name = ?, description = ?, version = version + 1 where id = ? and version = ?",
                name.trim(), description == null ? "" : description.trim(), projectId, version);
        if (n == 0) {
            throw BusinessException.conflict("O projeto foi alterado por outra pessoa. Recarregue e tente de novo.");
        }
        changed(projectId);
    }

    @Transactional
    public void setArchived(UUID projectId, boolean archived) {
        access.require(projectId, ProjectRole.MANAGER);
        jdbc.update("update project set archived_at = case when ? then coalesce(archived_at, now()) end, version = version + 1 "
                + "where id = ?", archived, projectId);
        changed(projectId);
    }

    @Transactional
    public void delete(UUID projectId) {
        access.require(projectId, ProjectRole.MANAGER);
        changed(projectId);
        jdbc.update("delete from project where id = ?", projectId);
    }

    // ===== membros =====

    /** Inclui ou muda o papel de alguém da organização no projeto. */
    @Transactional
    public void setMember(UUID projectId, UUID userId, ProjectRole role) {
        Ctx ctx = access.write(projectId, ProjectRole.MANAGER);
        orgs.requireOrgMembers(ctx.orgId(), Set.of(userId));
        jdbc.update("""
                insert into project_member (project_id, org_id, user_id, role) values (?, ?, ?, ?)
                on conflict (project_id, user_id) do update set role = excluded.role
                """, projectId, ctx.orgId(), userId, role.name());
        changed(projectId);
    }

    /** Tira do projeto (e das tarefas em que era responsável, pela cascata). */
    @Transactional
    public void removeMember(UUID projectId, UUID userId) {
        boolean self = userId.equals(CurrentUser.get().id());
        // sair por conta própria vale até em projeto arquivado; tirar outra pessoa, não
        if (self) access.read(projectId);
        else access.write(projectId, ProjectRole.MANAGER);
        jdbc.update("delete from project_member where project_id = ? and user_id = ?", projectId, userId);
        changed(projectId);
    }

    /** Copia os membros atuais da equipe para o projeto como MEMBER (quem já está mantém o papel). */
    @Transactional
    public void addTeam(UUID projectId, UUID teamId) {
        Ctx ctx = access.write(projectId, ProjectRole.MANAGER);
        if (!orgs.teamOrg(teamId).equals(ctx.orgId())) {
            throw BusinessException.notFound("Equipe não encontrada.");
        }
        jdbc.update("""
                insert into project_member (project_id, org_id, user_id, role)
                select ?, org_id, user_id, 'MEMBER' from team_member where team_id = ?
                on conflict (project_id, user_id) do nothing
                """, projectId, teamId);
        changed(projectId);
    }

    // ===== colunas =====

    @Transactional
    public UUID createColumn(UUID projectId, String name, Category category, Integer wipLimit) {
        access.write(projectId, ProjectRole.MANAGER);
        // trava o quadro: duas colunas criadas juntas não furam o limite nem pegam a mesma posição
        Long count = (long) jdbc.queryForList("select id from board_column where project_id = ? for update", projectId).size();
        if (count >= 12) {
            throw BusinessException.badRequest("O quadro aceita até 12 colunas.");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into board_column (id, project_id, name, position, category, wip_limit)
                values (?, ?, ?, (select coalesce(max(position) + 1, 0) from board_column where project_id = ?), ?, ?)
                """, id, projectId, name.trim(), projectId, category.name(), wipLimit);
        changed(projectId);
        return id;
    }

    /** Renomeia, muda categoria ou limite. Virar (ou deixar de ser) "concluído" marca (ou desmarca) as tarefas dela. */
    @Transactional
    public void updateColumn(UUID columnId, String name, Category category, Integer wipLimit) {
        UUID projectId = columnProject(columnId);
        access.write(projectId, ProjectRole.MANAGER);
        jdbc.update("update board_column set name = ?, category = ?, wip_limit = ? where id = ?", name.trim(), category.name(),
                wipLimit, columnId);
        jdbc.update("""
                update task set completed_at = case when ? then coalesce(completed_at, now()) end, version = version + 1,
                  updated_at = now()
                where column_id = ? and (completed_at is null) = ?
                """, category == Category.DONE, columnId, category == Category.DONE);
        changed(projectId);
    }

    @Transactional
    public void deleteColumn(UUID columnId) {
        UUID projectId = columnProject(columnId);
        access.write(projectId, ProjectRole.MANAGER);
        // trava o quadro: ninguém move um cartão para a coluna enquanto ela é apagada
        jdbc.queryForList("select id from board_column where project_id = ? for update", projectId);
        Boolean hasTasks = jdbc.queryForObject("select exists (select 1 from task where column_id = ?)", Boolean.class, columnId);
        if (Boolean.TRUE.equals(hasTasks)) {
            throw BusinessException.conflict("Mova as tarefas desta coluna antes de apagá-la.");
        }
        Long count = jdbc.queryForObject("select count(*) from board_column where project_id = ?", Long.class, projectId);
        if (count != null && count <= 1) {
            throw BusinessException.conflict("O quadro precisa de pelo menos uma coluna.");
        }
        jdbc.update("delete from board_column where id = ?", columnId);
        changed(projectId);
    }

    /** Nova ordem das colunas: a lista precisa ter exatamente as colunas do projeto. */
    @Transactional
    public void reorderColumns(UUID projectId, List<UUID> ids) {
        access.write(projectId, ProjectRole.MANAGER);
        List<UUID> current = jdbc.queryForList("select id from board_column where project_id = ? for update", UUID.class,
                projectId);
        if (ids.size() != current.size() || !Set.copyOf(ids).equals(Set.copyOf(current))) {
            throw BusinessException.conflict("As colunas mudaram enquanto você editava. Recarregue e tente de novo.");
        }
        for (int i = 0; i < ids.size(); i++) {
            jdbc.update("update board_column set position = ? where id = ?", i, ids.get(i));
        }
        changed(projectId);
    }

    private UUID columnProject(UUID columnId) {
        UUID projectId = jdbc.query("select project_id from board_column where id = ?",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, columnId);
        if (projectId == null) {
            throw BusinessException.notFound("Coluna não encontrada.");
        }
        return projectId;
    }

    // ===== etiquetas =====

    @Transactional
    public UUID createLabel(UUID projectId, String name, String color) {
        access.write(projectId, ProjectRole.MANAGER);
        UUID id = UUID.randomUUID();
        jdbc.update("insert into label (id, project_id, name, color) values (?, ?, ?, ?)", id, projectId, name.trim(), color);
        changed(projectId);
        return id;
    }

    @Transactional
    public void updateLabel(UUID labelId, String name, String color) {
        UUID projectId = labelProject(labelId);
        access.write(projectId, ProjectRole.MANAGER);
        jdbc.update("update label set name = ?, color = ? where id = ?", name.trim(), color, labelId);
        changed(projectId);
    }

    @Transactional
    public void deleteLabel(UUID labelId) {
        UUID projectId = labelProject(labelId);
        access.write(projectId, ProjectRole.MANAGER);
        jdbc.update("delete from label where id = ?", labelId);
        changed(projectId);
    }

    private UUID labelProject(UUID labelId) {
        UUID projectId = jdbc.query("select project_id from label where id = ?",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, labelId);
        if (projectId == null) {
            throw BusinessException.notFound("Etiqueta não encontrada.");
        }
        return projectId;
    }

    private void changed(UUID projectId) {
        events.publishEvent(new ProjectChanged(projectId, ProjectChanged.PROJECT, null, CurrentUser.get().id()));
    }
}
