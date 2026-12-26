package io.riskstream.cases.auth;

import io.riskstream.cases.audit.AuditLog;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    /** Compared against when the user does not exist, so timing does not reveal valid usernames. */
    private final String dummyHash;

    private final UserStore users;
    private final PasswordEncoder encoder;
    private final TokenService tokens;
    private final AuditLog audit;

    public AuthController(UserStore users, PasswordEncoder encoder, TokenService tokens, AuditLog audit) {
        this.users = users;
        this.encoder = encoder;
        this.tokens = tokens;
        this.audit = audit;
        this.dummyHash = encoder.encode("not-a-real-password");
    }

    public record LoginRequest(@NotBlank @Size(max = 64) String username, @NotBlank @Size(max = 128) String password) {
    }

    @PostMapping("/token")
    public ResponseEntity<?> token(@Valid @RequestBody LoginRequest req) {
        var user = users.find(req.username());
        boolean ok = encoder.matches(req.password(), user.map(UserStore.User::passwordHash).orElse(dummyHash))
                && user.isPresent() && user.get().enabled();
        if (!ok) {
            audit.append(req.username(), "LOGIN_FAILED", null, Map.of());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "invalid credentials"));
        }
        if (!"SERVICE".equals(String.join(",", user.get().roles()))) {
            audit.append(req.username(), "LOGIN", null, Map.of("roles", user.get().roles()));
        }
        return ResponseEntity.ok(tokens.issue(user.get().username(), user.get().roles()));
    }
}
