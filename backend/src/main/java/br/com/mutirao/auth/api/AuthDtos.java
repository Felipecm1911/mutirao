package br.com.mutirao.auth.api;

import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthDtos {

    private AuthDtos() {}

    public record SignupRequest(
            @NotBlank(message = "Informe seu nome") @Size(max = 120) String name,
            @NotBlank(message = "Informe o e-mail") @Email(message = "E-mail inválido") @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72, message = "A senha precisa ter de 8 a 72 caracteres") String password) {}

    public record LoginRequest(@NotBlank String email, @NotBlank @Size(max = 72) String password) {}

    public record MeResponse(UUID id, String name, String email) {}

    public record ProfileRequest(@NotBlank(message = "Informe seu nome") @Size(max = 120) String name) {}

    public record CsrfResponse(String headerName, String token) {}

    public record ForgotRequest(@NotBlank(message = "Informe o e-mail") @Size(max = 254) String email) {}

    public record ResetRequest(@NotBlank @Size(max = 100) String token,
            @NotBlank @Size(min = 8, max = 72, message = "A senha precisa ter de 8 a 72 caracteres") String password) {}
}
