package br.com.mutirao.orgs;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.mutirao.orgs.domain.Access.OrgRole;
import br.com.mutirao.shared.error.BusinessException;
import br.com.mutirao.shared.security.CurrentUser;

@Service
public class OrgService {

    public record OrgSummary(UUID id, String name, OrgRole role, int memberCount) {}

    public record Member(UUID id, String name, String email, OrgRole role, Instant joinedAt) {}

    public record OrgDetail(UUID id, String name, OrgRole role, List<Member> members) {}

    public record TeamMember(UUID id, String name) {}

    public record Team(UUID id, String name, String description, List<TeamMember> members) {}

    private final JdbcTemplate jdbc;
    private final OrgAccess access;

    OrgService(JdbcTemplate jdbc, OrgAccess access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<OrgSummary> mine() {
        return jdbc.query("""
                select o.id, o.name, m.role, (select count(*) from org_member x where x.org_id = o.id)
                from org_member m join organization o on o.id = m.org_id
                where m.user_id = ? order by o.name
                """, (rs, i) -> new OrgSummary(rs.getObject(1, UUID.class), rs.getString(2), OrgRole.valueOf(rs.getString(3)),
                rs.getInt(4)), CurrentUser.get().id());
    }

    @Transactional
    public UUID create(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into organization (id, name) values (?, ?)", id, name.trim());
        jdbc.update("insert into org_member (org_id, user_id, role) values (?, ?, 'OWNER')", id, CurrentUser.get().id());
        return id;
    }

    @Transactional(readOnly = true)
    public OrgDetail get(UUID orgId) {
        OrgRole role = access.require(orgId, OrgRole.MEMBER);
        String name = jdbc.queryForObject("select name from organization where id = ?", String.class, orgId);
        List<Member> members = jdbc.query("""
                select u.id, u.name, u.email, m.role, m.joined_at from org_member m join app_user u on u.id = m.user_id
                where m.org_id = ? order by u.name
                """, (rs, i) -> new Member(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                OrgRole.valueOf(rs.getString(4)), rs.getTimestamp(5).toInstant()), orgId);
        return new OrgDetail(orgId, name, role, members);
    }

    @Transactional
    public void rename(UUID orgId, String name) {
        access.require(orgId, OrgRole.ADMIN);
        jdbc.update("update organization set name = ? where id = ?", name.trim(), orgId);
    }

    /** Só o dono muda papéis; a organização nunca fica sem dono. */
    @Transactional
    public void changeRole(UUID orgId, UUID userId, OrgRole role) {
        access.require(orgId, OrgRole.OWNER);
        OrgRole current = lockMember(orgId, userId);
        if (current == OrgRole.OWNER && role != OrgRole.OWNER) {
            requireAnotherOwner(orgId, userId);
        }
        jdbc.update("update org_member set role = ? where org_id = ? and user_id = ?", role.name(), orgId, userId);
    }

    /**
     * Remove alguém (ou a própria pessoa sai). Admin remove membros e admins; só dono remove dono. A pessoa sai junto
     * das equipes, dos projetos e das tarefas em que era responsável (cascata no banco).
     */
    @Transactional
    public void removeMember(UUID orgId, UUID userId) {
        boolean self = userId.equals(CurrentUser.get().id());
        OrgRole actor = access.require(orgId, self ? OrgRole.MEMBER : OrgRole.ADMIN);
        OrgRole target = lockMember(orgId, userId);
        if (target == OrgRole.OWNER) {
            if (!actor.atLeast(OrgRole.OWNER)) {
                throw BusinessException.forbidden("Só o dono pode remover outro dono.");
            }
            requireAnotherOwner(orgId, userId);
        }
        jdbc.update("delete from org_member where org_id = ? and user_id = ?", orgId, userId);
    }

    private OrgRole lockMember(UUID orgId, UUID userId) {
        // trava os donos da org: duas remoções simultâneas não deixam a organização sem nenhum
        jdbc.queryForList("select user_id from org_member where org_id = ? and role = 'OWNER' for update", orgId);
        OrgRole role = access.role(orgId, userId);
        if (role == null) {
            throw BusinessException.notFound("Membro não encontrado.");
        }
        return role;
    }

    private void requireAnotherOwner(UUID orgId, UUID userId) {
        Long others = jdbc.queryForObject("select count(*) from org_member where org_id = ? and role = 'OWNER' and user_id <> ?",
                Long.class, orgId, userId);
        if (others == null || others == 0) {
            throw BusinessException.conflict("A organização precisa de pelo menos um dono. Promova outra pessoa antes.");
        }
    }

    // ===== equipes =====

    @Transactional(readOnly = true)
    public List<Team> teams(UUID orgId) {
        access.require(orgId, OrgRole.MEMBER);
        Map<UUID, List<TeamMember>> members = jdbc.query("""
                select tm.team_id, u.id, u.name from team_member tm join app_user u on u.id = tm.user_id
                where tm.org_id = ? order by u.name
                """, (rs, i) -> Map.entry(rs.getObject(1, UUID.class), new TeamMember(rs.getObject(2, UUID.class), rs.getString(3))),
                orgId).stream().collect(Collectors.groupingBy(Map.Entry::getKey, Collectors.mapping(Map.Entry::getValue,
                Collectors.toList())));
        return jdbc.query("select id, name, description from team where org_id = ? order by name",
                (rs, i) -> {
                    UUID id = rs.getObject(1, UUID.class);
                    return new Team(id, rs.getString(2), rs.getString(3), members.getOrDefault(id, List.of()));
                }, orgId);
    }

    @Transactional
    public UUID createTeam(UUID orgId, String name, String description) {
        access.require(orgId, OrgRole.ADMIN);
        UUID id = UUID.randomUUID();
        jdbc.update("insert into team (id, org_id, name, description) values (?, ?, ?, ?)", id, orgId, name.trim(),
                description == null ? "" : description.trim());
        return id;
    }

    @Transactional
    public void updateTeam(UUID teamId, String name, String description) {
        access.require(teamOrg(teamId), OrgRole.ADMIN);
        jdbc.update("update team set name = ?, description = ? where id = ?", name.trim(),
                description == null ? "" : description.trim(), teamId);
    }

    @Transactional
    public void deleteTeam(UUID teamId) {
        access.require(teamOrg(teamId), OrgRole.ADMIN);
        jdbc.update("delete from team where id = ?", teamId);
    }

    /** Substitui a lista de membros; todos precisam ser da organização. */
    @Transactional
    public void setTeamMembers(UUID teamId, List<UUID> userIds) {
        UUID orgId = teamOrg(teamId);
        access.require(orgId, OrgRole.ADMIN);
        Set<UUID> ids = new LinkedHashSet<>(userIds);
        requireOrgMembers(orgId, ids);
        jdbc.update("delete from team_member where team_id = ?", teamId);
        for (UUID u : ids) {
            jdbc.update("insert into team_member (team_id, org_id, user_id) values (?, ?, ?)", teamId, orgId, u);
        }
    }

    public void requireOrgMembers(UUID orgId, Set<UUID> ids) {
        if (ids.isEmpty()) return;
        Integer found = jdbc.queryForObject("select count(*) from org_member where org_id = ? and user_id = any(?)",
                Integer.class, orgId, ids.toArray(UUID[]::new));
        if (found == null || found != ids.size()) {
            throw BusinessException.badRequest("Só membros da organização podem ser incluídos.");
        }
    }

    /** Organização da equipe; equipe inexistente ou de outra organização responde 404 do mesmo jeito. */
    public UUID teamOrg(UUID teamId) {
        UUID orgId = jdbc.query("select org_id from team where id = ?", rs -> rs.next() ? rs.getObject(1, UUID.class) : null,
                teamId);
        if (orgId == null || access.role(orgId, CurrentUser.get().id()) == null) {
            throw BusinessException.notFound("Equipe não encontrada.");
        }
        return orgId;
    }
}
