package io.riskstream.cases.agent;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class InvestigationRepository {

    public record StoredInvestigation(UUID id, UUID caseId, String provider, String model, String status,
                                      String summary, Recommendation recommendation, double confidence,
                                      List<String> evidenceIds, List<EvidenceItem> evidencePack,
                                      String fallbackReason, boolean injectionSuspected, long latencyMs,
                                      Instant createdAt) {
    }

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public InvestigationRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public UUID save(UUID caseId, InvestigationResult r, Instant at) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO investigations (id, case_id, provider, model, status, summary, recommendation, confidence,
                  evidence_ids, evidence_pack, fallback_reason, injection_suspected, raw_output, latency_ms, created_at)
                VALUES (:id, :caseId, :provider, :model, :status, :summary, :rec, :conf,
                  string_to_array(:evidence, ','), CAST(:pack AS jsonb), :reason, :injection, :raw, :latency, :at)
                """)
                .param("id", id).param("caseId", caseId).param("provider", r.provider()).param("model", r.model())
                .param("status", r.status()).param("summary", r.output().summary())
                .param("rec", r.output().recommendation().name()).param("conf", r.output().confidence())
                .param("evidence", String.join(",", r.output().evidenceIds()))
                .param("pack", json.writeValueAsString(r.evidencePack()))
                .param("reason", r.fallbackReason()).param("injection", r.injectionSuspected())
                .param("raw", r.rawOutput() == null ? null : r.rawOutput().substring(0, Math.min(8000, r.rawOutput().length())))
                .param("latency", r.latencyMs()).param("at", Timestamp.from(at))
                .update();
        return id;
    }

    public Optional<StoredInvestigation> latest(UUID caseId) {
        return jdbc.sql("SELECT * FROM investigations WHERE case_id = :c ORDER BY created_at DESC LIMIT 1")
                .param("c", caseId).query(this::map).optional();
    }

    private StoredInvestigation map(ResultSet rs, int i) throws SQLException {
        return new StoredInvestigation(rs.getObject("id", UUID.class), rs.getObject("case_id", UUID.class),
                rs.getString("provider"), rs.getString("model"), rs.getString("status"), rs.getString("summary"),
                Recommendation.valueOf(rs.getString("recommendation")), rs.getDouble("confidence"),
                Arrays.asList((String[]) rs.getArray("evidence_ids").getArray()),
                json.readValue(rs.getString("evidence_pack"), new TypeReference<List<EvidenceItem>>() {
                }),
                rs.getString("fallback_reason"), rs.getBoolean("injection_suspected"), rs.getLong("latency_ms"),
                rs.getTimestamp("created_at").toInstant());
    }
}
