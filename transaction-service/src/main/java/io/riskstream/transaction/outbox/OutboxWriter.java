package io.riskstream.transaction.outbox;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import tools.jackson.databind.json.JsonMapper;

/**
 * Appends an event to the outbox. Must run inside the caller's transaction so the event is committed
 * atomically with the business change, or not at all.
 */
@Component
public class OutboxWriter {

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final ObjectProvider<Tracer> tracer;
    private final ObjectProvider<Propagator> propagator;
    private final ObjectProvider<OutboxRelay> relay;

    public OutboxWriter(JdbcClient jdbc, JsonMapper json, ObjectProvider<Tracer> tracer,
                        ObjectProvider<Propagator> propagator, ObjectProvider<OutboxRelay> relay) {
        this.jdbc = jdbc;
        this.relay = relay;
        this.json = json;
        this.tracer = tracer;
        this.propagator = propagator;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(UUID eventId, UUID aggregateId, String topic, String key, String eventType,
                       int schemaVersion, Object payload) {
        Map<String, String> headers = new HashMap<>();
        headers.put("event-type", eventType);
        headers.put("schema-version", Integer.toString(schemaVersion));
        captureTraceContext(headers);
        jdbc.sql("""
                INSERT INTO outbox (id, aggregate_id, topic, msg_key, event_type, payload, headers)
                VALUES (:id, :aggregateId, :topic, :key, :eventType, :payload, CAST(:headers AS jsonb))
                """)
                .param("id", eventId)
                .param("aggregateId", aggregateId)
                .param("topic", topic)
                .param("key", key)
                .param("eventType", eventType)
                .param("payload", json.writeValueAsString(payload))
                .param("headers", json.writeValueAsString(headers))
                .update();
        // Publish right after commit instead of waiting for the next poll.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                OutboxRelay r = relay.getIfAvailable();
                if (r != null) {
                    r.wakeup();
                }
            }
        });
    }

    /** Stores the W3C trace context so the trace continues when the relay publishes later. */
    private void captureTraceContext(Map<String, String> headers) {
        Tracer t = tracer.getIfAvailable();
        Propagator p = propagator.getIfAvailable();
        if (t == null || p == null || t.currentSpan() == null) {
            return;
        }
        p.inject(t.currentSpan().context(), headers, Map::put);
    }
}
