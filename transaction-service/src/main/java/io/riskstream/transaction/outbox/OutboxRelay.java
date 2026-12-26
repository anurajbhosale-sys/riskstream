package io.riskstream.transaction.outbox;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Polls the outbox and publishes rows to Kafka in {@code seq} order.
 *
 * <p>Guarantees: at-least-once delivery, and per-key order. Only one relay instance publishes at a time
 * (transaction-scoped advisory lock), and a batch stops at the first failed send so a later event for the same
 * key is never marked published ahead of an earlier one. Rows sent after the failure point are re-sent on the next
 * tick; consumers are idempotent on event id, so the duplicates are harmless.
 *
 * <p>Latency: a dedicated loop drains the outbox as soon as {@link #wakeup()} is called (after each commit that
 * wrote an outbox row), and otherwise every poll interval as a safety net. Signals that arrive while a drain is
 * running coalesce, so under load rows are still published in batches. (Before this, a fixed-delay 100 ms poll
 * was the largest part of submit-to-decision latency; see docs/PERFORMANCE.md.)
 */
@Component
public class OutboxRelay implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    /** Arbitrary constant identifying the outbox relay lock. */
    private static final long RELAY_LOCK_ID = 0x5253_4F42L;

    private final JdbcClient jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate tx;
    private final OutboxProperties props;
    private final JsonMapper json;
    private final Counter published;
    private final Counter failures;
    private final Semaphore signal = new Semaphore(0);
    private volatile boolean running;
    private Thread loop;

    public OutboxRelay(JdbcClient jdbc, KafkaTemplate<String, String> kafka, TransactionTemplate tx,
                       OutboxProperties props, JsonMapper json, MeterRegistry meters) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.tx = tx;
        this.props = props;
        this.json = json;
        this.published = Counter.builder("riskstream.outbox.published").register(meters);
        this.failures = Counter.builder("riskstream.outbox.publish.failures").register(meters);
        Gauge.builder("riskstream.outbox.pending", this, OutboxRelay::pendingCount)
                .description("Outbox rows not yet published").register(meters);
    }

    record Row(UUID id, String topic, String key, String payload, String headers) {
    }

    /** Asks the relay to publish now. Cheap and non-blocking; repeated calls coalesce. */
    public void wakeup() {
        if (props.wakeupOnCommit() && signal.availablePermits() == 0) {
            signal.release();
        }
    }

    @Override
    public void start() {
        running = true;
        loop = Thread.ofVirtual().name("outbox-relay").start(() -> {
            long lastDrain = 0;
            while (running) {
                try {
                    signal.tryAcquire(props.pollInterval().toMillis(), TimeUnit.MILLISECONDS);
                    long wait = lastDrain + props.linger().toNanos() - System.nanoTime();
                    if (wait > 0) {
                        TimeUnit.NANOSECONDS.sleep(wait);
                    }
                    signal.drainPermits();
                    lastDrain = System.nanoTime();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                if (running) {
                    tick();
                }
            }
        });
    }

    @Override
    public void stop() {
        running = false;
        if (loop != null) {
            loop.interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    public void tick() {
        try {
            // Keep draining while batches come back full.
            while (publishBatch() == props.batchSize()) {
                // continue
            }
        } catch (RuntimeException e) {
            log.warn("outbox relay tick failed: {}", e.toString());
        }
    }

    /** @return number of rows published, or -1 if the batch stopped on a failure or the lock was held. */
    public int publishBatch() {
        Integer n = tx.execute(status -> {
            Boolean locked = jdbc.sql("SELECT pg_try_advisory_xact_lock(:id)").param("id", RELAY_LOCK_ID)
                    .query(Boolean.class).single();
            if (!locked) {
                return -1;
            }
            List<Row> rows = jdbc.sql("""
                    SELECT id, topic, msg_key, payload, headers::text FROM outbox
                    WHERE published_at IS NULL ORDER BY seq LIMIT :limit FOR UPDATE
                    """)
                    .param("limit", props.batchSize())
                    .query((rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                            rs.getString(4), rs.getString(5)))
                    .list();
            if (rows.isEmpty()) {
                return 0;
            }
            List<CompletableFuture<SendResult<String, String>>> futures = new ArrayList<>(rows.size());
            for (Row r : rows) {
                futures.add(send(r));
            }
            List<UUID> ok = new ArrayList<>(rows.size());
            for (int i = 0; i < rows.size(); i++) {
                Row r = rows.get(i);
                try {
                    futures.get(i).get(props.sendTimeout().toMillis(), TimeUnit.MILLISECONDS);
                    ok.add(r.id());
                } catch (Exception e) {
                    failures.increment();
                    String reason = e.getCause() != null ? e.getCause().toString() : e.toString();
                    log.warn("outbox publish failed at {} ({} of {} sent): {}", r.id(), ok.size(), rows.size(), reason);
                    jdbc.sql("UPDATE outbox SET attempts = attempts + 1, last_error = :err WHERE id = :id")
                            .param("err", truncate(reason)).param("id", r.id()).update();
                    break;
                }
            }
            if (!ok.isEmpty()) {
                jdbc.sql("UPDATE outbox SET published_at = :now, attempts = attempts + 1 WHERE id IN (:ids)")
                        .param("now", Timestamp.from(Instant.now())).param("ids", ok).update();
                published.increment(ok.size());
            }
            return ok.size() == rows.size() ? ok.size() : -1;
        });
        return n == null ? -1 : n;
    }

    private CompletableFuture<SendResult<String, String>> send(Row r) {
        ProducerRecord<String, String> record = new ProducerRecord<>(r.topic(), r.key(), r.payload());
        Map<String, String> headers = json.readValue(r.headers(), new TypeReference<Map<String, String>>() {
        });
        headers.forEach((k, v) -> record.headers().add(k, v.getBytes(StandardCharsets.UTF_8)));
        record.headers().add("event-id", r.id().toString().getBytes(StandardCharsets.UTF_8));
        try {
            return kafka.send(record);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    public void purgePublished() {
        int deleted = jdbc.sql("""
                DELETE FROM outbox WHERE id IN (
                  SELECT id FROM outbox WHERE published_at < :cutoff LIMIT 5000)
                """).param("cutoff", Timestamp.from(Instant.now().minus(props.retention()))).update();
        if (deleted > 0) {
            log.debug("purged {} published outbox rows", deleted);
        }
    }

    private double pendingCount() {
        try {
            Long c = jdbc.sql("SELECT count(*) FROM outbox WHERE published_at IS NULL").query(Long.class).single();
            return c;
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    private static String truncate(String s) {
        return s.length() > 1000 ? s.substring(0, 1000) : s;
    }
}
