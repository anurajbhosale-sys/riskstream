package io.riskstream.cases.audit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Append-only, hash-chained audit log. The database rejects UPDATE, DELETE and TRUNCATE on the table
 * (trigger), and each entry's hash covers the previous entry's hash, so silently editing history breaks the
 * chain and {@link #verify()} reports where.
 */
@Component
public class AuditLog {

    static final String GENESIS = "0".repeat(64);
    private static final long CHAIN_LOCK = 7710042L;

    public record Entry(long id, Instant at, String actor, String action, UUID caseId, String details,
                        String prevHash, String hash) {
    }

    public record Verification(boolean valid, long entries, Long firstBrokenId) {
    }

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock;

    public AuditLog(JdbcClient jdbc, JsonMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public void append(String actor, String action, UUID caseId, Map<String, Object> details) {
        // Serialise appenders so each entry chains to the true predecessor.
        jdbc.sql("SELECT pg_advisory_xact_lock(:k)").param("k", CHAIN_LOCK).query(Object.class).single();
        String prev = jdbc.sql("SELECT hash FROM audit_log ORDER BY id DESC LIMIT 1").query(String.class).optional()
                .orElse(GENESIS);
        long micros = ChronoUnit.MICROS.between(Instant.EPOCH, clock.instant());
        String body = json.writeValueAsString(details);
        String hash = hash(prev, micros, actor, action, caseId, body);
        jdbc.sql("""
                INSERT INTO audit_log (at_micros, actor, action, case_id, details, prev_hash, hash)
                VALUES (:at, :actor, :action, :caseId, :details, :prev, :hash)
                """).param("at", micros).param("actor", actor).param("action", action).param("caseId", caseId)
                .param("details", body).param("prev", prev).param("hash", hash).update();
    }

    public List<Entry> forCase(UUID caseId) {
        return jdbc.sql("SELECT * FROM audit_log WHERE case_id = :c ORDER BY id").param("c", caseId)
                .query((rs, i) -> map(rs)).list();
    }

    public List<Entry> recent(int limit) {
        return jdbc.sql("SELECT * FROM audit_log ORDER BY id DESC LIMIT :l").param("l", limit)
                .query((rs, i) -> map(rs)).list();
    }

    /** Recomputes the whole chain. */
    @Transactional(readOnly = true)
    public Verification verify() {
        String expectedPrev = GENESIS;
        long n = 0;
        for (Entry e : jdbc.sql("SELECT * FROM audit_log ORDER BY id").query((rs, i) -> map(rs)).list()) {
            n++;
            long micros = ChronoUnit.MICROS.between(Instant.EPOCH, e.at());
            if (!e.prevHash().equals(expectedPrev)
                    || !e.hash().equals(hash(e.prevHash(), micros, e.actor(), e.action(), e.caseId(), e.details()))) {
                return new Verification(false, n, e.id());
            }
            expectedPrev = e.hash();
        }
        return new Verification(true, n, null);
    }

    static String hash(String prev, long micros, String actor, String action, UUID caseId, String details) {
        String input = String.join("\n", prev, Long.toString(micros), actor, action,
                caseId == null ? "" : caseId.toString(), details);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Entry map(java.sql.ResultSet rs) throws java.sql.SQLException {
        long micros = rs.getLong("at_micros");
        return new Entry(rs.getLong("id"), Instant.EPOCH.plus(micros, ChronoUnit.MICROS), rs.getString("actor"),
                rs.getString("action"), rs.getObject("case_id", UUID.class), rs.getString("details"),
                rs.getString("prev_hash"), rs.getString("hash"));
    }
}
