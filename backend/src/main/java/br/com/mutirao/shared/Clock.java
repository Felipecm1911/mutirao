package br.com.mutirao.shared;

import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Fuso único para "hoje" (avisos de prazo): não depende do fuso do servidor. */
@Component
public class Clock {

    private final ZoneId zone;
    private final LocalDate fixedToday;

    /** app.today fixa a data (só nos testes). Proibido no perfil prod. */
    Clock(@Value("${app.zone}") String zone, @Value("${app.today:}") String fixedToday, Environment env) {
        this.zone = ZoneId.of(zone);
        this.fixedToday = fixedToday.isBlank() ? null : LocalDate.parse(fixedToday);
        if (this.fixedToday != null && env.matchesProfiles("prod")) {
            // data congelada em produção = sequências, desafios e revisões errados para todo mundo
            throw new IllegalStateException("app.today só existe para testes; remova-o do perfil prod.");
        }
    }

    public ZoneId zone() {
        return zone;
    }

    public LocalDate today() {
        return fixedToday != null ? fixedToday : LocalDate.now(zone);
    }
}
