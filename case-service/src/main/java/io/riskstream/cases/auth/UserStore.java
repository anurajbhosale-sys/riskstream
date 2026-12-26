package io.riskstream.cases.auth;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Local user store (BCrypt). Seeds three demo users on an empty database; passwords come from config. */
@Component
public class UserStore {

    private static final Logger log = LoggerFactory.getLogger(UserStore.class);

    public record User(String username, String passwordHash, List<String> roles, boolean enabled) {
    }

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final String analystPassword;
    private final String adminPassword;
    private final String gatewayPassword;

    public UserStore(JdbcClient jdbc, PasswordEncoder encoder,
                     @Value("${riskstream.demo-users.analyst-password}") String analystPassword,
                     @Value("${riskstream.demo-users.admin-password}") String adminPassword,
                     @Value("${riskstream.demo-users.gateway-password}") String gatewayPassword) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.analystPassword = analystPassword;
        this.adminPassword = adminPassword;
        this.gatewayPassword = gatewayPassword;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void seedDemoUsers() {
        Long n = jdbc.sql("SELECT count(*) FROM users").query(Long.class).single();
        if (n > 0) {
            return;
        }
        insert("analyst", analystPassword, "ANALYST");
        insert("admin", adminPassword, "ADMIN", "ANALYST");
        insert("gateway", gatewayPassword, "SERVICE");
        log.info("seeded demo users analyst, admin and gateway");
    }

    private void insert(String user, String password, String... roles) {
        jdbc.sql("INSERT INTO users (username, password_hash, roles) VALUES (:u, :h, string_to_array(:r, ',')) "
                        + "ON CONFLICT DO NOTHING")
                .param("u", user).param("h", encoder.encode(password)).param("r", String.join(",", roles)).update();
    }

    public Optional<User> find(String username) {
        return jdbc.sql("SELECT username, password_hash, roles, enabled FROM users WHERE username = :u")
                .param("u", username)
                .query((rs, i) -> new User(rs.getString(1), rs.getString(2),
                        Arrays.asList((String[]) rs.getArray(3).getArray()), rs.getBoolean(4)))
                .optional();
    }
}
