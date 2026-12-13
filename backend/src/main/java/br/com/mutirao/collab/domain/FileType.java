package br.com.mutirao.collab.domain;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/**
 * Tipo de um anexo decidido pelos primeiros bytes (assinatura), não pelo nome nem pelo que o navegador declarou:
 * um HTML renomeado para .png é recusado. O nome só desempata o que a assinatura não distingue (ZIP × DOCX,
 * texto × CSV). Fora da lista: recusado.
 */
public final class FileType {

    private static final Map<String, String> OFFICE = Map.of(
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation");
    private static final Map<String, String> TEXT = Map.of("txt", "text/plain", "log", "text/plain", "csv", "text/csv",
            "md", "text/markdown");

    private FileType() {}

    /** Content-Type aceito, ou null se o arquivo não for de um tipo permitido. */
    public static String detect(byte[] data, String filename) {
        String ext = extension(filename);
        if (starts(data, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) return "image/png";
        if (starts(data, 0xFF, 0xD8, 0xFF)) return "image/jpeg";
        if (starts(data, 'G', 'I', 'F', '8', '7', 'a') || starts(data, 'G', 'I', 'F', '8', '9', 'a')) return "image/gif";
        if (starts(data, 'R', 'I', 'F', 'F') && data.length >= 12 && data[8] == 'W' && data[9] == 'E' && data[10] == 'B'
                && data[11] == 'P') return "image/webp";
        if (starts(data, '%', 'P', 'D', 'F', '-')) return "application/pdf";
        if (starts(data, 'P', 'K', 3, 4)) return OFFICE.getOrDefault(ext, "application/zip");
        if (TEXT.containsKey(ext) && isUtf8Text(data)) return TEXT.get(ext);
        return null;
    }

    /** Só o nome (sem pastas), sem caracteres de controle, até 200 caracteres preservando a extensão. */
    public static String safeName(String original) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("\\p{Cntrl}", "").trim();
        if (name.isEmpty()) return "arquivo";
        if (name.length() > 200) {
            String ext = extension(name);
            String suffix = ext.isEmpty() || ext.length() > 10 ? "" : "." + ext;
            int end = 200 - suffix.length();
            if (Character.isHighSurrogate(name.charAt(end - 1))) end--; // não parte um emoji ao meio
            name = name.substring(0, end) + suffix;
        }
        return name;
    }

    private static String extension(String filename) {
        if (filename == null) return "";
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean starts(byte[] data, int... signature) {
        if (data.length < signature.length) return false;
        for (int i = 0; i < signature.length; i++) {
            if ((data[i] & 0xFF) != signature[i]) return false;
        }
        return true;
    }

    private static boolean isUtf8Text(byte[] data) {
        if (data.length == 0) return false;
        for (byte b : data) {
            if (b == 0) return false;
        }
        try {
            StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }
}
