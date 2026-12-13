package br.com.mutirao.projects;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import br.com.mutirao.orgs.domain.Access;
import br.com.mutirao.orgs.domain.Access.OrgRole;
import br.com.mutirao.orgs.domain.Access.ProjectRole;
import br.com.mutirao.shared.error.BusinessException;
import br.com.mutirao.shared.security.CurrentUser;

/**
 * Porta única de autorização dos projetos (e de tudo que mora neles: tarefas, comentários, anexos, relatórios).
 * Sem acesso: 404, igual a um projeto inexistente. Com acesso mas papel insuficiente: 403.
 */
@Component
public class ProjectAccess {

    public record Ctx(UUID projectId, UUID orgId, String key, ProjectRole role, boolean archived) {}

    private final JdbcTemplate jdbc;

    ProjectAccess(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Papel do usuário no projeto, ou null sem acesso (também para projeto inexistente). */
    public Ctx find(UUID projectId, UUID userId) {
        return jdbc.query("""
                select p.org_id, p.key, p.archived_at is not null, om.role, pm.role from project p
                left join org_member om on om.org_id = p.org_id and om.user_id = ?
                left join project_member pm on pm.project_id = p.id and pm.user_id = ?
                where p.id = ?
                """, rs -> {
            if (!rs.next()) return null;
            String org = rs.getString(4);
            String proj = rs.getString(5);
            ProjectRole role = Access.effective(org == null ? null : OrgRole.valueOf(org),
                    proj == null ? null : ProjectRole.valueOf(proj));
            return role == null ? null : new Ctx(projectId, rs.getObject(1, UUID.class), rs.getString(2), role, rs.getBoolean(3));
        }, userId, userId, projectId);
    }

    /** Leitura: qualquer papel. */
    public Ctx read(UUID projectId) {
        Ctx ctx = find(projectId, CurrentUser.get().id());
        if (ctx == null) {
            throw BusinessException.notFound("Projeto não encontrado.");
        }
        return ctx;
    }

    /** Escrita: papel mínimo e projeto ativo (arquivado é só leitura). */
    public Ctx write(UUID projectId, ProjectRole min) {
        Ctx ctx = require(projectId, min);
        if (ctx.archived()) {
            throw BusinessException.conflict("Projeto arquivado: reative-o para fazer alterações.");
        }
        return ctx;
    }

    /** Papel mínimo, mesmo com o projeto arquivado (arquivar, reativar, apagar). */
    public Ctx require(UUID projectId, ProjectRole min) {
        Ctx ctx = read(projectId);
        if (!ctx.role().atLeast(min)) {
            throw BusinessException.forbidden(switch (min) {
                case MANAGER -> "Só gerentes do projeto podem fazer isso.";
                default -> "Seu papel neste projeto é só de leitura.";
            });
        }
        return ctx;
    }
}
