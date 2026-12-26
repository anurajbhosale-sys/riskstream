package io.riskstream.risk.rules;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class RulesetRepository {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public RulesetRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public int nextVersion() {
        return jdbc.sql("SELECT coalesce(max(version), 0) + 1 FROM rulesets").query(Integer.class).single();
    }

    public void insert(Ruleset r, RulesetStatus status, String createdBy, String notes) {
        jdbc.sql("""
                INSERT INTO rulesets (version, name, status, review_threshold, decline_threshold,
                  degraded_review_amount_minor, created_by, notes)
                VALUES (:v, :name, :status, :review, :decline, :degraded, :by, :notes)
                """)
                .param("v", r.version()).param("name", r.name()).param("status", status.name())
                .param("review", r.reviewThreshold()).param("decline", r.declineThreshold())
                .param("degraded", r.degradedReviewAmountMinor()).param("by", createdBy).param("notes", notes)
                .update();
        int pos = 0;
        for (RuleDefinition d : r.rules()) {
            jdbc.sql("""
                    INSERT INTO rules (ruleset_version, position, code, type, weight, params)
                    VALUES (:v, :pos, :code, :type, :weight, CAST(:params AS jsonb))
                    """)
                    .param("v", r.version()).param("pos", pos++).param("code", d.code())
                    .param("type", d.type().name()).param("weight", d.weight())
                    .param("params", json.writeValueAsString(d.params())).update();
        }
    }

    public List<StoredRuleset> findAll() {
        List<StoredRuleset> out = new ArrayList<>();
        for (Header h : jdbc.sql("SELECT * FROM rulesets ORDER BY version DESC").query(RulesetRepository::header).list()) {
            out.add(h.withRules(rulesFor(h.version)));
        }
        return out;
    }

    public Optional<StoredRuleset> find(int version) {
        return jdbc.sql("SELECT * FROM rulesets WHERE version = :v").param("v", version)
                .query(RulesetRepository::header).optional().map(h -> h.withRules(rulesFor(h.version)));
    }

    public Optional<StoredRuleset> findByStatus(RulesetStatus status) {
        return jdbc.sql("SELECT * FROM rulesets WHERE status = :s").param("s", status.name())
                .query(RulesetRepository::header).optional().map(h -> h.withRules(rulesFor(h.version)));
    }

    public void updateStatus(int version, RulesetStatus status) {
        jdbc.sql("UPDATE rulesets SET status = :s, status_changed_at = now() WHERE version = :v")
                .param("s", status.name()).param("v", version).update();
    }

    public void demote(RulesetStatus from, RulesetStatus to) {
        jdbc.sql("UPDATE rulesets SET status = :to, status_changed_at = now() WHERE status = :from")
                .param("to", to.name()).param("from", from.name()).update();
    }

    private List<RuleDefinition> rulesFor(int version) {
        return jdbc.sql("SELECT code, type, weight, params::text FROM rules WHERE ruleset_version = :v ORDER BY position")
                .param("v", version)
                .query((rs, i) -> new RuleDefinition(rs.getString(1), RuleType.valueOf(rs.getString(2)), rs.getInt(3),
                        json.readValue(rs.getString(4), new TypeReference<Map<String, Object>>() {
                        })))
                .list();
    }

    private record Header(int version, String name, RulesetStatus status, int review, int decline, long degraded,
                          String createdBy, java.time.Instant createdAt, java.time.Instant changedAt, String notes) {
        StoredRuleset withRules(List<RuleDefinition> rules) {
            return new StoredRuleset(new Ruleset(version, name, review, decline, degraded, rules), status, createdBy,
                    createdAt, changedAt, notes);
        }
    }

    private static Header header(ResultSet rs, int i) throws SQLException {
        return new Header(rs.getInt("version"), rs.getString("name"), RulesetStatus.valueOf(rs.getString("status")),
                rs.getInt("review_threshold"), rs.getInt("decline_threshold"),
                rs.getLong("degraded_review_amount_minor"), rs.getString("created_by"),
                rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("status_changed_at").toInstant(),
                rs.getString("notes"));
    }
}
