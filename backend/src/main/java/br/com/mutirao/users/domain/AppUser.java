package br.com.mutirao.users.domain;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

import br.com.mutirao.shared.security.CurrentUser;

/** Conta de usuário (tabela app_user), mapeada com Spring Data JPA. */
@Entity
public class AppUser {

    @Id
    private UUID id;
    private String name;
    private String email;
    private String passwordHash;
    private boolean active = true;
    private Instant createdAt = Instant.now();

    protected AppUser() {}

    public AppUser(String name, String email, String passwordHash) {
        this.id = UUID.randomUUID();
        this.name = name.trim();
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
    }

    /** Forma única de e-mail para gravar, buscar, convidar e contar tentativas de login. */
    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public CurrentUser toCurrentUser() {
        return new CurrentUser(id, email, name);
    }

    public UUID getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public boolean isActive() { return active; }
    public Instant getCreatedAt() { return createdAt; }

    public void setName(String name) { this.name = name.trim(); }
    public void setPasswordHash(String hash) { this.passwordHash = hash; }
}
