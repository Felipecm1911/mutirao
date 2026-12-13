package br.com.mutirao.reports;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import br.com.mutirao.history.History;

@RestController
class ReportController {

    private final ReportService reports;

    ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/api/projects/{id}/report")
    ReportService.Report report(@PathVariable UUID id) {
        return reports.project(id);
    }

    @GetMapping("/api/projects/{id}/tasks.csv")
    ResponseEntity<byte[]> csv(@PathVariable UUID id) {
        Csv.File f = reports.csv(id);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(f.name()).build().toString())
                .body(f.content().getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/api/orgs/{orgId}/activity")
    List<History.Event> activity(@PathVariable UUID orgId) {
        return reports.orgActivity(orgId);
    }
}
