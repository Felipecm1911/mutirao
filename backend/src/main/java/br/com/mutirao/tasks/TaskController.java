package br.com.mutirao.tasks;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.com.mutirao.history.History;
import br.com.mutirao.tasks.TaskService.Fields;
import br.com.mutirao.tasks.TaskService.Filter;
import br.com.mutirao.tasks.TaskService.Priority;

@RestController
class TaskController {

    record TaskRequest(
            @NotBlank(message = "Informe o título") @Size(max = 200, message = "Título: até 200 caracteres") String title,
            @Size(max = 20000, message = "Descrição: até 20 mil caracteres") String description,
            @NotNull(message = "Escolha a prioridade") Priority priority,
            LocalDate startDate, LocalDate dueDate,
            @Size(max = 20, message = "Até 20 responsáveis") Set<UUID> assigneeIds,
            @Size(max = 20, message = "Até 20 etiquetas") Set<UUID> labelIds,
            UUID columnId, Integer version) {

        Fields fields() {
            return new Fields(title, description, priority, startDate, dueDate, assigneeIds == null ? Set.of() : assigneeIds,
                    labelIds == null ? Set.of() : labelIds);
        }
    }

    record MoveRequest(@NotNull UUID columnId, UUID afterTaskId, @NotNull Integer version) {}

    private final TaskService tasks;

    TaskController(TaskService tasks) {
        this.tasks = tasks;
    }

    @GetMapping("/api/projects/{projectId}/tasks")
    List<TaskService.Summary> list(@PathVariable UUID projectId, @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID assignee, @RequestParam(required = false) UUID label,
            @RequestParam(required = false) Priority priority, @RequestParam(required = false) String due,
            @RequestParam(required = false) String status) {
        return tasks.list(projectId, new Filter(q, assignee, label, priority, due, status));
    }

    @GetMapping("/api/orgs/{orgId}/my-tasks")
    List<TaskService.Summary> mine(@PathVariable UUID orgId) {
        return tasks.assignedToMe(orgId);
    }

    @PostMapping("/api/projects/{projectId}/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    TaskService.Detail create(@PathVariable UUID projectId, @Valid @RequestBody TaskRequest req) {
        return tasks.get(tasks.create(projectId, req.columnId(), req.fields()));
    }

    @GetMapping("/api/tasks/{id}")
    TaskService.Detail get(@PathVariable UUID id) {
        return tasks.get(id);
    }

    @PutMapping("/api/tasks/{id}")
    TaskService.Detail update(@PathVariable UUID id, @Valid @RequestBody TaskRequest req) {
        if (req.version() == null) {
            throw br.com.mutirao.shared.error.BusinessException.badRequest("Envie a versão da tarefa que você editou.");
        }
        tasks.update(id, req.version(), req.fields());
        return tasks.get(id);
    }

    @PostMapping("/api/tasks/{id}/move")
    TaskService.Detail move(@PathVariable UUID id, @Valid @RequestBody MoveRequest req) {
        tasks.move(id, req.columnId(), req.afterTaskId(), req.version());
        return tasks.get(id);
    }

    @DeleteMapping("/api/tasks/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        tasks.delete(id);
    }

    @GetMapping("/api/tasks/{id}/history")
    List<History.Event> history(@PathVariable UUID id) {
        return tasks.history(id);
    }

    @GetMapping("/api/projects/{projectId}/activity")
    List<History.Event> activity(@PathVariable UUID projectId, @RequestParam(required = false) Long before) {
        return tasks.activity(projectId, before);
    }
}
