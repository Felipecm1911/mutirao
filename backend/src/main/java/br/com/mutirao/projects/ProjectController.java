package br.com.mutirao.projects;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.com.mutirao.orgs.domain.Access.ProjectRole;
import br.com.mutirao.projects.ProjectService.Category;

@RestController
class ProjectController {

    record CreateRequest(
            @NotBlank(message = "Informe a sigla") @Pattern(regexp = "^[A-Za-z][A-Za-z0-9]{1,9}$",
                    message = "Sigla: de 2 a 10 letras ou números, começando por letra") String key,
            @NotBlank(message = "Informe o nome") @Size(max = 120) String name,
            @Size(max = 2000) String description) {}

    record UpdateRequest(@NotBlank(message = "Informe o nome") @Size(max = 120) String name, @Size(max = 2000) String description,
            @NotNull Integer version) {}

    record ArchiveRequest(@NotNull Boolean archived) {}

    record MemberRequest(@NotNull ProjectRole role) {}

    record ColumnRequest(@NotBlank(message = "Informe o nome") @Size(max = 40) String name, @NotNull Category category,
            @Min(value = 1, message = "Limite mínimo: 1") @Max(value = 999, message = "Limite máximo: 999") Integer wipLimit) {}

    record OrderRequest(@NotNull @Size(min = 1, max = 12) List<UUID> ids) {}

    record LabelRequest(@NotBlank(message = "Informe o nome") @Size(max = 30) String name,
            @NotNull @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Cor inválida") String color) {}

    private final ProjectService projects;

    ProjectController(ProjectService projects) {
        this.projects = projects;
    }

    @GetMapping("/api/orgs/{orgId}/projects")
    List<ProjectService.Summary> list(@PathVariable UUID orgId) {
        return projects.list(orgId);
    }

    @PostMapping("/api/orgs/{orgId}/projects")
    @ResponseStatus(HttpStatus.CREATED)
    ProjectService.Detail create(@PathVariable UUID orgId, @Valid @RequestBody CreateRequest req) {
        return projects.get(projects.create(orgId, req.key(), req.name(), req.description()));
    }

    @GetMapping("/api/projects/{id}")
    ProjectService.Detail get(@PathVariable UUID id) {
        return projects.get(id);
    }

    @PatchMapping("/api/projects/{id}")
    ProjectService.Detail update(@PathVariable UUID id, @Valid @RequestBody UpdateRequest req) {
        projects.update(id, req.name(), req.description(), req.version());
        return projects.get(id);
    }

    @PostMapping("/api/projects/{id}/archive")
    ProjectService.Detail archive(@PathVariable UUID id, @Valid @RequestBody ArchiveRequest req) {
        projects.setArchived(id, req.archived());
        return projects.get(id);
    }

    @DeleteMapping("/api/projects/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        projects.delete(id);
    }

    @PutMapping("/api/projects/{id}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setMember(@PathVariable UUID id, @PathVariable UUID userId, @Valid @RequestBody MemberRequest req) {
        projects.setMember(id, userId, req.role());
    }

    @DeleteMapping("/api/projects/{id}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeMember(@PathVariable UUID id, @PathVariable UUID userId) {
        projects.removeMember(id, userId);
    }

    @PostMapping("/api/projects/{id}/teams/{teamId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void addTeam(@PathVariable UUID id, @PathVariable UUID teamId) {
        projects.addTeam(id, teamId);
    }

    @PostMapping("/api/projects/{id}/columns")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, UUID> createColumn(@PathVariable UUID id, @Valid @RequestBody ColumnRequest req) {
        return Map.of("id", projects.createColumn(id, req.name(), req.category(), req.wipLimit()));
    }

    @PutMapping("/api/projects/{id}/columns/order")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reorder(@PathVariable UUID id, @Valid @RequestBody OrderRequest req) {
        projects.reorderColumns(id, req.ids());
    }

    @PatchMapping("/api/columns/{columnId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateColumn(@PathVariable UUID columnId, @Valid @RequestBody ColumnRequest req) {
        projects.updateColumn(columnId, req.name(), req.category(), req.wipLimit());
    }

    @DeleteMapping("/api/columns/{columnId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteColumn(@PathVariable UUID columnId) {
        projects.deleteColumn(columnId);
    }

    @PostMapping("/api/projects/{id}/labels")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, UUID> createLabel(@PathVariable UUID id, @Valid @RequestBody LabelRequest req) {
        return Map.of("id", projects.createLabel(id, req.name(), req.color()));
    }

    @PatchMapping("/api/labels/{labelId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateLabel(@PathVariable UUID labelId, @Valid @RequestBody LabelRequest req) {
        projects.updateLabel(labelId, req.name(), req.color());
    }

    @DeleteMapping("/api/labels/{labelId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteLabel(@PathVariable UUID labelId) {
        projects.deleteLabel(labelId);
    }
}
