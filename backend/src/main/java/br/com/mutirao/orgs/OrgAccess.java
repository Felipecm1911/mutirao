package br.com.mutirao.orgs;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import br.com.mutirao.orgs.domain.Access.OrgRole;
import br.com.mutirao.shared.error.BusinessException;
import br.com.mutirao.shared.security.CurrentUser;

/** Papel do usuário logado numa organização. Fora dela: 404 (não revela que existe); papel baixo: 403. */
@Component
public class OrgAccess {

    private final JdbcTemplate jdbc;

    OrgAccess(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public OrgRole role(UUID orgId, UUID userId) {
        return jdbc.query("select role from org_member where org_id = ? and user_id = ?",
                rs -> rs.next() ? OrgRole.valueOf(rs.getString(1)) : null, orgId, userId);
    }

    public OrgRole require(UUID orgId, OrgRole min) {
        OrgRole role = role(orgId, CurrentUser.get().id());
        if (role == null) {
            throw BusinessException.notFound("Organização não encontrada.");
        }
        if (!role.atLeast(min)) {
            throw BusinessException.forbidden(min == OrgRole.OWNER ? "Só o dono da organização pode fazer isso."
                    : "Só administradores da organização podem fazer isso.");
        }
        return role;
    }
}
