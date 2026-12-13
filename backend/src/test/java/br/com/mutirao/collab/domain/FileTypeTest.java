package br.com.mutirao.collab.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class FileTypeTest {

    private static byte[] bytes(int... b) {
        byte[] out = new byte[b.length];
        for (int i = 0; i < b.length; i++) out[i] = (byte) b[i];
        return out;
    }

    private static byte[] text(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void imagensEPdfPelosBytesIniciais() {
        assertThat(FileType.detect(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0), "x.png")).isEqualTo("image/png");
        assertThat(FileType.detect(bytes(0xFF, 0xD8, 0xFF, 0xE0), "foto.jpg")).isEqualTo("image/jpeg");
        assertThat(FileType.detect(text("GIF89a..."), "a.gif")).isEqualTo("image/gif");
        assertThat(FileType.detect(text("RIFF\0\0\0\0WEBPVP8 "), "a.webp")).isEqualTo("image/webp");
        assertThat(FileType.detect(text("%PDF-1.7\n"), "contrato.pdf")).isEqualTo("application/pdf");
    }

    @Test
    void oNomeNaoMandaNoTipo() {
        // PNG de verdade com nome .pdf continua PNG; HTML com nome .png é recusado
        assertThat(FileType.detect(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A), "nota.pdf")).isEqualTo("image/png");
        assertThat(FileType.detect(text("<html><script>alert(1)</script>"), "foto.png")).isNull();
    }

    @Test
    void zipEOffice() {
        byte[] zip = bytes('P', 'K', 3, 4, 20, 0);
        assertThat(FileType.detect(zip, "pacote.zip")).isEqualTo("application/zip");
        assertThat(FileType.detect(zip, "Relatório.DOCX"))
                .isEqualTo("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        assertThat(FileType.detect(zip, "planilha.xlsx")).isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        assertThat(FileType.detect(zip, "slides.pptx"))
                .isEqualTo("application/vnd.openxmlformats-officedocument.presentationml.presentation");
    }

    @Test
    void textoSoComExtensaoDeTextoEUtf8Valido() {
        assertThat(FileType.detect(text("nome;valor\nA;1\n"), "dados.csv")).isEqualTo("text/csv");
        assertThat(FileType.detect(text("# Título\nção"), "leia.md")).isEqualTo("text/markdown");
        assertThat(FileType.detect(text("log"), "app.log")).isEqualTo("text/plain");
        assertThat(FileType.detect(text("só extensão"), ".txt")).isEqualTo("text/plain");
        assertThat(FileType.detect(text("<html>"), "pagina.html")).isNull();
        assertThat(FileType.detect(text("echo"), "script.sh")).isNull();
        assertThat(FileType.detect(bytes('a', 0, 'b'), "binario.txt")).isNull();
        assertThat(FileType.detect(bytes(0xC3, 0x28), "quebrado.txt")).isNull();
    }

    @Test
    void vazioOuDesconhecidoEhRecusado() {
        assertThat(FileType.detect(new byte[0], "a.txt")).isNull();
        assertThat(FileType.detect(bytes(0x7F, 'E', 'L', 'F'), "programa")).isNull();
        assertThat(FileType.detect(bytes(0xFF), "a.jpg")).isNull();
    }

    @Test
    void limitesExatos() {
        // assinaturas com o tamanho mínimo exato
        assertThat(FileType.detect(bytes(0xFF, 0xD8, 0xFF), "a.jpg")).isEqualTo("image/jpeg");
        assertThat(FileType.detect(text("RIFF\0\0\0\0WEBP"), "a.webp")).isEqualTo("image/webp");
        assertThat(FileType.detect(text("RIFF\0\0\0\0WEB"), "a.webp")).isNull();
        // 200 caracteres cabem; extensão de 10 é preservada, de 11 não
        String exato = "a".repeat(196) + ".pdf";
        assertThat(FileType.safeName(exato)).isEqualTo(exato);
        assertThat(FileType.safeName("b".repeat(250) + ".abcdefghij")).hasSize(200).endsWith(".abcdefghij");
        assertThat(FileType.safeName("b".repeat(250) + ".abcdefghijk")).hasSize(200).doesNotContain(".");
    }

    @Test
    void nomeDeArquivoLimpo() {
        assertThat(FileType.safeName("../../etc/passwd")).isEqualTo("passwd");
        assertThat(FileType.safeName("C:\\Users\\x\\nota fiscal.pdf")).isEqualTo("nota fiscal.pdf");
        assertThat(FileType.safeName("a\r\nb\u0000.txt")).isEqualTo("ab.txt");
        assertThat(FileType.safeName("  ")).isEqualTo("arquivo");
        assertThat(FileType.safeName(null)).isEqualTo("arquivo");
        assertThat(FileType.safeName("x".repeat(300) + ".pdf")).hasSize(200).endsWith(".pdf");
        // o corte cairia no meio de um emoji: ele sai inteiro, nunca pela metade
        String cut = FileType.safeName("x".repeat(195) + "😀" + "y".repeat(50) + ".pdf");
        assertThat(cut).isEqualTo("x".repeat(195) + ".pdf");
    }
}
