package io.riskstream.risk.messaging;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

/**
 * Replays dead letters to their original topic. Safe to repeat: the consumer is idempotent, so replaying a
 * record that was eventually processed some other way creates no second decision.
 */
@Service
public class DeadLetterService {

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;

    public DeadLetterService(JdbcClient jdbc, KafkaTemplate<String, String> kafka) {
        this.jdbc = jdbc;
        this.kafka = kafka;
    }

    public List<DeadLetter> list(boolean pendingOnly, int limit) {
        String where = pendingOnly ? "WHERE replayed_at IS NULL" : "";
        return jdbc.sql("SELECT * FROM dead_letters " + where + " ORDER BY id DESC LIMIT :l").param("l", limit)
                .query(DeadLetterService::map).list();
    }

    public record ReplayResult(List<Long> replayed, List<Long> failed) {
    }

    /** Replays the given ids, or every not-yet-replayed dead letter when {@code ids} is empty. */
    public ReplayResult replay(List<Long> ids, int limit) {
        List<DeadLetter> targets = ids == null || ids.isEmpty()
                ? list(true, limit)
                : jdbc.sql("SELECT * FROM dead_letters WHERE id IN (:ids) ORDER BY id").param("ids", ids)
                        .query(DeadLetterService::map).list();
        List<Long> ok = new ArrayList<>();
        List<Long> failed = new ArrayList<>();
        for (DeadLetter d : targets) {
            ProducerRecord<String, String> rec = new ProducerRecord<>(d.originalTopic(), d.key(), d.payload());
            rec.headers().add("replayed-from-dlt", Long.toString(d.id()).getBytes(StandardCharsets.UTF_8));
            try {
                kafka.send(rec).get(10, TimeUnit.SECONDS);
                jdbc.sql("UPDATE dead_letters SET replayed_at = now(), replay_count = replay_count + 1 WHERE id = :id")
                        .param("id", d.id()).update();
                ok.add(d.id());
            } catch (Exception e) {
                failed.add(d.id());
            }
        }
        return new ReplayResult(ok, failed);
    }

    private static DeadLetter map(ResultSet rs, int i) throws SQLException {
        return new DeadLetter(rs.getLong("id"), rs.getString("original_topic"),
                (Integer) rs.getObject("original_partition"), (Long) rs.getObject("original_offset"),
                rs.getString("msg_key"), rs.getString("payload"), rs.getString("exception_class"),
                rs.getString("exception_message"), rs.getTimestamp("received_at").toInstant(),
                rs.getTimestamp("replayed_at") == null ? null : rs.getTimestamp("replayed_at").toInstant(),
                rs.getInt("replay_count"));
    }
}
