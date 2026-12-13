package br.com.mutirao.auth.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import br.com.mutirao.auth.api.AuthDtos.CsrfResponse;
import br.com.mutirao.auth.api.AuthDtos.LoginRequest;
import br.com.mutirao.auth.api.AuthDtos.MeResponse;
import br.com.mutirao.auth.api.AuthDtos.SignupRequest;
import br.com.mutirao.auth.service.AuthService;
import br.com.mutirao.auth.service.PasswordResetService;
import br.com.mutirao.shared.security.CurrentUser;

@RestController
@RequestMapping("/api/auth")
class AuthController {

    private final AuthService auth;
    private final PasswordResetService passwordReset;
    private final SecurityContextRepository contextRepository;

    AuthController(AuthService auth, PasswordResetService passwordReset, SecurityContextRepository contextRepository) {
        this.auth = auth;
        this.passwordReset = passwordReset;
        this.contextRepository = contextRepository;
    }

    /** Força a criação do cookie XSRF-TOKEN antes do primeiro POST. */
    @GetMapping("/csrf")
    CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(token.getHeaderName(), token.getToken());
    }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    MeResponse signup(@Valid @RequestBody SignupRequest req, HttpServletRequest request, HttpServletResponse response) {
        return startSession(auth.signup(req, request.getRemoteAddr()), request, response);
    }

    @PostMapping("/login")
    MeResponse login(@Valid @RequestBody LoginRequest req, HttpServletRequest request, HttpServletResponse response) {
        return startSession(auth.login(req.email(), req.password(), request.getRemoteAddr()), request, response);
    }

    /** Sempre 204, exista ou não a conta. */
    @PostMapping("/password/forgot")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void forgot(@Valid @RequestBody AuthDtos.ForgotRequest req, HttpServletRequest request) {
        passwordReset.request(req.email(), request.getRemoteAddr());
    }

    @PostMapping("/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@Valid @RequestBody AuthDtos.ResetRequest req) {
        passwordReset.reset(req.token(), req.password());
    }

    @GetMapping("/me")
    MeResponse me() {
        CurrentUser u = CurrentUser.get();
        return new MeResponse(u.id(), u.name(), u.email());
    }

    /** Troca o nome e atualiza a sessão (o nome aparece em comentários e no histórico). */
    @PatchMapping("/me")
    MeResponse updateProfile(@Valid @RequestBody AuthDtos.ProfileRequest req, HttpServletRequest request,
            HttpServletResponse response) {
        return startSession(auth.rename(CurrentUser.get().id(), req.name()), request, response, false);
    }

    private MeResponse startSession(CurrentUser user, HttpServletRequest request, HttpServletResponse response) {
        return startSession(user, request, response, true);
    }

    private MeResponse startSession(CurrentUser user, HttpServletRequest request, HttpServletResponse response,
            boolean newLogin) {
        if (newLogin && request.getSession(false) != null) {
            request.changeSessionId(); // evita fixação de sessão
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(user.toAuthentication());
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        return me();
    }
}
