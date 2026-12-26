package io.riskstream.risk.shadow;

import io.riskstream.contracts.Outcome;
import java.sql.Array;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class ShadowReportService {

    private final JdbcClient jdbc;

    public ShadowReportService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public ShadowReport report(int candidateVersion) {
        Map<String, Map<String, Long>> matrix = new LinkedHashMap<>();
        for (Outcome live : Outcome.values()) {
            Map<String, Long> row = new LinkedHashMap<>();
            for (Outcome sh : Outcome.values()) {
                row.put(sh.name(), 0L);
            }
            matrix.put(live.name(), row);
        }
        int[] liveVersion = {0};
        jdbc.sql("""
                SELECT live_outcome, outcome, count(*), max(live_version) FROM shadow_decisions
                WHERE ruleset_version = :v GROUP BY live_outcome, outcome
                """).param("v", candidateVersion).query((rs, i) -> {
            matrix.get(rs.getString(1)).put(rs.getString(2), rs.getLong(3));
            liveVersion[0] = Math.max(liveVersion[0], rs.getInt(4));
            return null;
        }).list();

        long compared = 0;
        long agreed = 0;
        long escalated = 0;
        long relaxed = 0;
        for (var live : matrix.entrySet()) {
            for (var sh : live.getValue().entrySet()) {
                long n = sh.getValue();
                compared += n;
                int cmp = Outcome.valueOf(sh.getKey()).compareTo(Outcome.valueOf(live.getKey()));
                if (cmp == 0) agreed += n;
                else if (cmp > 0) escalated += n;
                else relaxed += n;
            }
        }

        Map<String, long[]> reasons = new java.util.TreeMap<>();
        jdbc.sql("""
                SELECT code, sum(live_hit), sum(shadow_hit) FROM (
                  SELECT unnest(d.reason_codes) AS code, 1 AS live_hit, 0 AS shadow_hit
                    FROM shadow_decisions s JOIN decisions d ON d.transaction_id = s.transaction_id
                    WHERE s.ruleset_version = :v
                  UNION ALL
                  SELECT unnest(s.reason_codes), 0, 1 FROM shadow_decisions s WHERE s.ruleset_version = :v
                ) x GROUP BY code
                """).param("v", candidateVersion)
                .query((rs, i) -> reasons.put(rs.getString(1), new long[] {rs.getLong(2), rs.getLong(3)})).list();

        List<ShadowReport.Difference> diffs = jdbc.sql("""
                SELECT s.transaction_id, d.account_id, d.amount_minor, s.live_outcome, s.live_score, s.outcome,
                       s.score, d.reason_codes, s.reason_codes AS shadow_reasons, s.decided_at
                FROM shadow_decisions s JOIN decisions d ON d.transaction_id = s.transaction_id
                WHERE s.ruleset_version = :v AND s.outcome <> s.live_outcome
                ORDER BY s.decided_at DESC LIMIT 25
                """).param("v", candidateVersion)
                .query((rs, i) -> new ShadowReport.Difference(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getLong(3), rs.getString(4), rs.getInt(5), rs.getString(6), rs.getInt(7),
                        strings(rs.getArray(8)), strings(rs.getArray(9)), rs.getTimestamp(10).toInstant()))
                .list();

        double rate = compared == 0 ? 0 : (double) agreed / compared;
        return new ShadowReport(candidateVersion, liveVersion[0], compared, agreed, rate, escalated, relaxed, matrix,
                reasons, diffs);
    }

    private static List<String> strings(Array a) throws SQLException {
        return a == null ? List.of() : Arrays.stream((String[]) a.getArray()).filter(s -> !s.isEmpty()).toList();
    }
}
