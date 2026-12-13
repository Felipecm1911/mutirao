package br.com.mutirao.orgs;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.com.mutirao.orgs.domain.Access.OrgRole;

@RestController
class OrgController {

    record NameRequest(@NotBlank(message = "Informe o nome") @Size(max = 120) String name) {}

    record RoleRequest(@NotNull OrgRole role) {}

    record TeamRequest(@NotBlank(message = "Informe o nome") @Size(max = 80) String name, @Size(max = 500) String description) {}

    record TeamMembersRequest(@NotNull @Size(max = 500) List<UUID> userIds) {}

    record InviteRequest(@NotBlank(message = "Informe o e-mail") @Email(message = "E-mail inválido") @Size(max = 254) String email,
            @NotNull OrgRole role) {}

    record TokenRequest(@NotBlank @Size(max = 100) String token) {}

    private final OrgService orgs;
    private final InviteService invites;

    OrgController(OrgService orgs, InviteService invites) {
        this.orgs = orgs;
        this.invites = invites;
    }

    @GetMapping("/api/orgs")
    List<OrgService.OrgSummary> mine() {
        return orgs.mine();
    }

    @PostMapping("/api/orgs")
    @ResponseStatus(HttpStatus.CREATED)
    OrgService.OrgDetail create(@Valid @RequestBody NameRequest req) {
        return orgs.get(orgs.create(req.name()));
    }

    @GetMapping("/api/orgs/{orgId}")
    OrgService.OrgDetail get(@PathVariable UUID orgId) {
        return orgs.get(orgId);
    }

    @PatchMapping("/api/orgs/{orgId}")
    OrgService.OrgDetail rename(@PathVariable UUID orgId, @Valid @RequestBody NameRequest req) {
        orgs.rename(orgId, req.name());
        return orgs.get(orgId);
    }

    @PatchMapping("/api/orgs/{orgId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeRole(@PathVariable UUID orgId, @PathVariable UUID userId, @Valid @RequestBody RoleRequest req) {
        orgs.changeRole(orgId, userId, req.role());
    }

    @DeleteMapping("/api/orgs/{orgId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeMember(@PathVariable UUID orgId, @PathVariable UUID userId) {
        orgs.removeMember(orgId, userId);
    }

    // ===== equipes =====

    @GetMapping("/api/orgs/{orgId}/teams")
    List<OrgService.Team> teams(@PathVariable UUID orgId) {
        return orgs.teams(orgId);
    }

    @PostMapping("/api/orgs/{orgId}/teams")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, UUID> createTeam(@PathVariable UUID orgId, @Valid @RequestBody TeamRequest req) {
        return Map.of("id", orgs.createTeam(orgId, req.name(), req.description()));
    }

    @PatchMapping("/api/teams/{teamId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateTeam(@PathVariable UUID teamId, @Valid @RequestBody TeamRequest req) {
        orgs.updateTeam(teamId, req.name(), req.description());
    }

    @DeleteMapping("/api/teams/{teamId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteTeam(@PathVariable UUID teamId) {
        orgs.deleteTeam(teamId);
    }

    @PutMapping("/api/teams/{teamId}/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setTeamMembers(@PathVariable UUID teamId, @Valid @RequestBody TeamMembersRequest req) {
        orgs.setTeamMembers(teamId, req.userIds());
    }

    // ===== convites =====

    @GetMapping("/api/orgs/{orgId}/invites")
    List<InviteService.Invite> invites(@PathVariable UUID orgId) {
        return invites.pending(orgId);
    }

    @PostMapping("/api/orgs/{orgId}/invites")
    @ResponseStatus(HttpStatus.CREATED)
    InviteService.Invite invite(@PathVariable UUID orgId, @Valid @RequestBody InviteRequest req) {
        return invites.create(orgId, req.email(), req.role());
    }

    @DeleteMapping("/api/invites/{inviteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID inviteId) {
        invites.revoke(inviteId);
    }

    @GetMapping("/api/invites/preview")
    InviteService.Preview preview(@RequestParam String token) {
        return invites.preview(token);
    }

    @PostMapping("/api/invites/accept")
    Map<String, UUID> accept(@Valid @RequestBody TokenRequest req) {
        return Map.of("orgId", invites.accept(req.token()));
    }
}
