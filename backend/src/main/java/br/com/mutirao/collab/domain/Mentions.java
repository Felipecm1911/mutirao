package br.com.mutirao.collab.domain;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * @menções num comentário: "@Nome Completo" de um membro do projeto, sem diferenciar maiúsculas. Quando dois nomes
 * casam ("@Ana" e "@Ana Paula"), vale o mais longo. Um @ colado numa palavra (e-mail) não é menção.
 */
public final class Mentions {

    public record Person(UUID id, String name) {}

    private Mentions() {}

    public static List<UUID> find(String body, List<Person> people) {
        Set<UUID> found = new LinkedHashSet<>();
        for (int at = body.indexOf('@'); at >= 0; at = body.indexOf('@', at + 1)) {
            if (at > 0 && Character.isLetterOrDigit(body.charAt(at - 1))) continue;
            Person best = null;
            for (Person p : people) {
                int end = at + 1 + p.name().length();
                boolean matches = body.regionMatches(true, at + 1, p.name(), 0, p.name().length())
                        && (end == body.length() || !Character.isLetterOrDigit(body.charAt(end)));
                if (matches && (best == null || p.name().length() > best.name().length())) {
                    best = p;
                }
            }
            if (best != null) found.add(best.id());
        }
        return new ArrayList<>(found);
    }
}
