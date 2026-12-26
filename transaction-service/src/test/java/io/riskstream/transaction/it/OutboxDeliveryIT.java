package io.riskstream.transaction.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.riskstream.contracts.Topics;
import io.riskstream.transaction.support.Containers;
import io.riskstream.transaction.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Outbox relay behaviour against a real broker, including a broker outage. */
class OutboxDeliveryIT extends IntegrationTest {

    final JsonMapper json = JsonMapper.builder().build();
    final Map<String, ConsumerRecord<String, String>> received = new ConcurrentHashMap<>();
    final AtomicBoolean running = new AtomicBoolean(true);
    Thread consumerThread;

    @BeforeEach
    void startConsumer() {
        Properties p = new Properties();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, Containers.KAFKA.getBootstrapServers());
        p.put(ConsumerConfig.GROUP_ID_CONFIG, "it-" + UUID.randomUUID());
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        consumerThread = new Thread(() -> {
            try (KafkaConsumer<String, String> c = new KafkaConsumer<>(p)) {
                c.subscribe(List.of(Topics.TRANSACTIONS));
                while (running.get()) {
                    try {
                        for (ConsumerRecord<String, String> r : c.poll(Duration.ofMillis(200))) {
                            JsonNode n = json.readTree(r.value());
                            received.put(n.get("transactionId").asString(), r);
                        }
                    } catch (org.apache.kafka.common.errors.InterruptException e) {
                        return;
                    }
                }
            }
        });
        consumerThread.start();
    }

    @AfterEach
    void stopConsumer() throws InterruptedException {
        running.set(false);
        consumerThread.join(5000);
    }

    @Test
    void publishesEventKeyedByAccountWithHeaders() {
        var res = post(gateway(), newKey(), validBody("acc-headers", 1234));
        String id = (String) res.getBody().get("transactionId");
        await().atMost(Duration.ofSeconds(20)).until(() -> received.containsKey(id));
        ConsumerRecord<String, String> r = received.get(id);
        assertThat(r.key()).isEqualTo("acc-headers");
        assertThat(new String(r.headers().lastHeader("event-type").value(), StandardCharsets.UTF_8))
                .isEqualTo("TransactionSubmitted");
        assertThat(new String(r.headers().lastHeader("schema-version").value(), StandardCharsets.UTF_8))
                .isEqualTo("1");
        JsonNode body = json.readTree(r.value());
        assertThat(body.get("amountMinor").asLong()).isEqualTo(1234);
        assertThat(body.get("receivedAt").asString()).isNotBlank();
    }

    @Test
    void brokerOutageLosesNoEvents() {
        int n = 40;
        Set<String> ids = new HashSet<>();
        Containers.pauseKafka();
        try {
            // The API keeps accepting while Kafka is down: events wait in the outbox.
            for (int i = 0; i < n; i++) {
                var res = post(gateway(), newKey(), validBody("acc-outage-" + (i % 5), 100 + i));
                assertThat(res.getStatusCode().value()).isEqualTo(201);
                ids.add((String) res.getBody().get("transactionId"));
            }
            Long pending = jdbc.sql("""
                    SELECT count(*) FROM outbox WHERE published_at IS NULL AND aggregate_id IN (:ids)
                    """).param("ids", ids.stream().map(UUID::fromString).toList()).query(Long.class).single();
            assertThat(pending).isEqualTo(n);
        } finally {
            Containers.unpauseKafka();
        }

        await().atMost(Duration.ofSeconds(90)).pollInterval(Duration.ofMillis(500))
                .untilAsserted(() -> assertThat(received.keySet()).containsAll(ids));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            Long pending = jdbc.sql("SELECT count(*) FROM outbox WHERE published_at IS NULL AND aggregate_id IN (:ids)")
                    .param("ids", ids.stream().map(UUID::fromString).toList()).query(Long.class).single();
            assertThat(pending).isZero();
        });
    }

    @Test
    void preservesPerAccountOrder() {
        String account = "acc-order-" + UUID.randomUUID().toString().substring(0, 6);
        List<String> sent = new java.util.ArrayList<>();
        for (int i = 0; i < 15; i++) {
            sent.add((String) post(gateway(), newKey(), validBody(account, 1000 + i)).getBody().get("transactionId"));
        }
        await().atMost(Duration.ofSeconds(20)).until(() -> received.keySet().containsAll(sent));
        List<Long> offsets = sent.stream().map(id -> received.get(id).offset()).toList();
        assertThat(sent.stream().map(id -> received.get(id).partition()).distinct()).hasSize(1);
        assertThat(offsets).isSorted();
    }
}
