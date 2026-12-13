package br.com.mutirao.collab;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
class CollabController {

    record CommentRequest(@NotBlank(message = "Escreva o comentário") @Size(max = 5000, message = "Até 5 mil caracteres") String body) {}

    private final CommentService comments;
    private final AttachmentService attachments;

    CollabController(CommentService comments, AttachmentService attachments) {
        this.comments = comments;
        this.attachments = attachments;
    }

    @GetMapping("/api/tasks/{taskId}/comments")
    List<CommentService.Comment> comments(@PathVariable UUID taskId) {
        return comments.list(taskId);
    }

    @PostMapping("/api/tasks/{taskId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, UUID> comment(@PathVariable UUID taskId, @Valid @RequestBody CommentRequest req) {
        return Map.of("id", comments.create(taskId, req.body()));
    }

    @PatchMapping("/api/comments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void editComment(@PathVariable UUID id, @Valid @RequestBody CommentRequest req) {
        comments.edit(id, req.body());
    }

    @DeleteMapping("/api/comments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteComment(@PathVariable UUID id) {
        comments.delete(id);
    }

    @GetMapping("/api/tasks/{taskId}/attachments")
    List<AttachmentService.Attachment> attachments(@PathVariable UUID taskId) {
        return attachments.list(taskId);
    }

    @PostMapping(value = "/api/tasks/{taskId}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, UUID> upload(@PathVariable UUID taskId, @RequestParam("file") MultipartFile file) throws Exception {
        // o limite do multipart já barra antes; isto cobre o caso de o limite do servidor ser maior
        if (file.getSize() > AttachmentService.MAX_BYTES) {
            throw new br.com.mutirao.shared.error.BusinessException(HttpStatus.CONTENT_TOO_LARGE, "Envie arquivos de até 10 MB.");
        }
        // o arquivo só é lido para a memória dentro da vaga de transferência
        return Map.of("id", attachments.transfer(() -> attachments.upload(taskId, file.getOriginalFilename(), file.getBytes())));
    }

    /** Sempre como download (nunca aberto no domínio do app) e com nosniff: um arquivo não vira página. */
    @GetMapping("/api/attachments/{id}")
    ResponseEntity<byte[]> download(@PathVariable UUID id) throws Exception {
        AttachmentService.Download d = attachments.transfer(() -> attachments.download(id));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(d.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(d.filename(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "default-src 'none'; sandbox")
                .cacheControl(CacheControl.noStore())
                .body(d.data());
    }

    @DeleteMapping("/api/attachments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAttachment(@PathVariable UUID id) {
        attachments.delete(id);
    }
}
