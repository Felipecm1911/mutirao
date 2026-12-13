package br.com.mutirao.collab;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import br.com.mutirao.collab.domain.FileType;
import br.com.mutirao.history.History;
import br.com.mutirao.history.History.Change;
import br.com.mutirao.orgs.domain.Access.ProjectRole;
import br.com.mutirao.projects.ProjectAccess;
import br.com.mutirao.projects.ProjectAccess.Ctx;
import br.com.mutirao.shared.RateLimiter;
import br.com.mutirao.shared.Tokens;
import br.com.mutirao.shared.error.BusinessException;
import br.com.mutirao.shared.events.ProjectChanged;
import br.com.mutirao.shared.security.CurrentUser;
import br.com.mutirao.tasks.TaskService;

/**
 * Anexos das tarefas, guardados no banco (backup único, apagados junto com a tarefa). Limites: 10 MB por arquivo,
 * 50 por tarefa, 100 envios por hora por pessoa; tipo conferido pelos bytes (FileType).
 */
@Service
public class AttachmentService {

    public static final int MAX_BYTES = 10 * 1024 * 1024;
    static final int MAX_PER_TASK = 50;

    public record Attachment(UUID id, String filename, String contentType, int size, UUID uploaderId, String uploaderName,
            Instant createdAt) {}

    public record Download(String filename, String contentType, byte[] data) {}

    private final JdbcTemplate jdbc;
    private final ProjectAccess access;
    private final TaskService tasks;
    private final History history;
    private final RateLimiter rateLimiter;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    static final int MAX_TRANSFERS = 6;
    private final java.util.concurrent.Semaphore transfers = new java.util.concurrent.Semaphore(MAX_TRANSFERS);
    /** Quanto quem chega com as vagas cheias espera antes do 503 (o teste baixa para não demorar). */
    long waitMillis = 10_000;

    AttachmentService(JdbcTemplate jdbc, ProjectAccess access, TaskService tasks, History history, RateLimiter rateLimiter,
            ApplicationEventPublisher events, TransactionTemplate tx) {
        this.tx = tx;
        this.jdbc = jdbc;
        this.access = access;
        this.tasks = tasks;
        this.history = history;
        this.rateLimiter = rateLimiter;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public List<Attachment> list(UUID taskId) {
        access.read(tasks.projectOf(taskId));
        return jdbc.query("""
                select a.id, a.filename, a.content_type, a.size_bytes, a.uploader_id, u.name, a.created_at
                from attachment a join app_user u on u.id = a.uploader_id where a.task_id = ? order by a.created_at
                """, (rs, i) -> new Attachment(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getInt(4),
                rs.getObject(5, UUID.class), rs.getString(6), rs.getTimestamp(7).toInstant()), taskId);
    }

    /**
     * Arquivos de até 10 MB passam inteiros pela memória (o driver do Postgres lê o bytea de uma vez). Para a memória
     * não estourar com muita gente enviando ou baixando junto, no máximo MAX_TRANSFERS ao mesmo tempo; quem passa disso
     * espera até 10 s e depois recebe 503.
     */
    public <T> T transfer(java.util.concurrent.Callable<T> work) throws Exception {
        if (!transfers.tryAcquire(waitMillis, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            throw new BusinessException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Muitos arquivos sendo transferidos agora. Tente de novo em instantes.");
        }
        try {
            return work.call();
        } finally {
            transfers.release();
        }
    }

    /** Checagens e limite antes da transação (uma conexão do banco por vez, ver AuthService.signup). */
    public UUID upload(UUID taskId, String originalName, byte[] data) {
        UUID projectId = tasks.projectOf(taskId);
        access.write(projectId, ProjectRole.MEMBER);
        if (data.length == 0) {
            throw BusinessException.badRequest("O arquivo está vazio.");
        }
        if (data.length > MAX_BYTES) {
            throw new BusinessException(org.springframework.http.HttpStatus.CONTENT_TOO_LARGE, "Envie arquivos de até 10 MB.");
        }
        String name = FileType.safeName(originalName);
        String type = FileType.detect(data, name);
        if (type == null) {
            throw BusinessException.badRequest(
                    "Tipo de arquivo não aceito. Use imagens (PNG, JPEG, GIF, WebP), PDF, ZIP, DOCX, XLSX, PPTX, TXT, CSV ou MD.");
        }
        UUID me = CurrentUser.get().id();
        rateLimiter.hit("upload:" + me, 100, Duration.ofHours(1), "Limite de 100 arquivos por hora atingido.");
        return tx.execute(s -> store(taskId, projectId, me, name, type, data));
    }

    private UUID store(UUID taskId, UUID projectId, UUID me, String name, String type, byte[] data) {
        Ctx ctx = access.write(projectId, ProjectRole.MEMBER); // de novo, já na transação (pode ter sido arquivado)
        // trava a tarefa: dois envios simultâneos não passam juntos do limite por tarefa
        Integer number = jdbc.queryForObject("select number from task where id = ? for update", Integer.class, taskId);
        Integer count = jdbc.queryForObject("select count(*) from attachment where task_id = ?", Integer.class, taskId);
        if (count != null && count >= MAX_PER_TASK) {
            throw BusinessException.conflict("Esta tarefa já tem " + MAX_PER_TASK + " anexos. Apague algum antes de enviar outro.");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into attachment (id, task_id, uploader_id, filename, content_type, size_bytes, sha256, data)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, taskId, me, name, type, data.length, Tokens.sha256Hex(data), data);
        history.record(projectId, taskId, ctx.key() + "-" + number, me, History.Type.ATTACHED, List.of(new Change("file", null, name)));
        changed(projectId, taskId);
        return id;
    }

    @Transactional(readOnly = true)
    public Download download(UUID attachmentId) {
        Row a = row(attachmentId);
        access.read(a.projectId());
        return jdbc.queryForObject("select filename, content_type, data from attachment where id = ?",
                (rs, i) -> new Download(rs.getString(1), rs.getString(2), rs.getBytes(3)), attachmentId);
    }

    @Transactional
    public void delete(UUID attachmentId) {
        Row a = row(attachmentId);
        boolean own = a.uploaderId().equals(CurrentUser.get().id());
        Ctx ctx = access.write(a.projectId(), own ? ProjectRole.MEMBER : ProjectRole.MANAGER);
        jdbc.update("delete from attachment where id = ?", attachmentId);
        Integer number = jdbc.queryForObject("select number from task where id = ?", Integer.class, a.taskId());
        history.record(a.projectId(), a.taskId(), ctx.key() + "-" + number, CurrentUser.get().id(), History.Type.ATTACHMENT_DELETED,
                List.of(new Change("file", a.filename(), null)));
        changed(a.projectId(), a.taskId());
    }

    private record Row(UUID taskId, UUID projectId, UUID uploaderId, String filename) {}

    private Row row(UUID attachmentId) {
        Row r = jdbc.query("""
                select a.task_id, t.project_id, a.uploader_id, a.filename from attachment a join task t on t.id = a.task_id
                where a.id = ?
                """, rs -> rs.next() ? new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                rs.getString(4)) : null, attachmentId);
        if (r == null) {
            throw BusinessException.notFound("Anexo não encontrado.");
        }
        return r;
    }

    private void changed(UUID projectId, UUID taskId) {
        events.publishEvent(new ProjectChanged(projectId, ProjectChanged.TASK, taskId, CurrentUser.get().id()));
    }
}
