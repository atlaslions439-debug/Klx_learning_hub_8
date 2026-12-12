package pt.klx.learninghub.identity;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.identity.AuthService.DemoSession;
import pt.klx.learninghub.identity.AuthService.Session;
import pt.klx.learninghub.shared.security.AppRole;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    public record LoginRequest(@NotBlank @Size(max = 254) String email, @NotNull AppRole role) {
    }

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    /** Public list of the FD §3.9 demo sessions (fictional people, not credentials). */
    @GetMapping("/demo-sessions")
    public List<DemoSession> demoSessions() {
        return AuthService.DEMO;
    }

    @PostMapping("/login")
    public Session login(@Valid @RequestBody LoginRequest req, HttpServletRequest http) {
        return auth.login(req.email(), req.role(), http.getRemoteAddr());
    }

    @PostMapping("/extend")
    public Session extend(@AuthenticationPrincipal Jwt jwt) {
        return auth.extend(jwt);
    }

    @PostMapping("/logout")
    public void logout(@AuthenticationPrincipal Jwt jwt) {
        auth.logout(jwt);
    }
}
