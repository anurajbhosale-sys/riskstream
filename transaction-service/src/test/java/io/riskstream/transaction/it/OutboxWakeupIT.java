package io.riskstream.transaction.it;

import static org.assertj.core.api.Assertions.assertThat;

import io.riskstream.contracts.Topics;
import io.riskstream.transaction.support.Containers;
import io.riskstream.transaction.support.IntegrationTest;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;

/** With polling effectively disabled (30 s), events must still be published promptly via the commit wakeup. */
@DirtiesContext
@TestPropertySource(properties = "riskstream.outbox.poll-interval=30s")
class OutboxWakeupIT extends IntegrationTest {

    @Test
    void commitWakesTheRelayWithoutWaitingForThePoll() {
        Properties p = new Properties();
        p.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, Containers.KAFKA.getBootstrapServers());
        p.put(ConsumerConfig.GROUP_ID_CONFIG, "wakeup-" + UUID.randomUUID());
        p.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "latest");
        p.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        p.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        try (KafkaConsumer<String, String> c = new KafkaConsumer<>(p)) {
            c.subscribe(List.of(Topics.TRANSACTIONS));
            while (c.assignment().isEmpty()) {
                c.poll(Duration.ofMillis(100));
            }
            c.seekToEnd(c.assignment());
            c.assignment().forEach(c::position);

            // Let the relay's first poll pass so the next one is ~30 s away.
            String account = "acc-wakeup-" + UUID.randomUUID();
            long start = System.nanoTime();
            var res = post(gateway(), newKey(), validBody(account, 777));
            String id = (String) res.getBody().get("transactionId");
            boolean seen = false;
            while (!seen && System.nanoTime() - start < Duration.ofSeconds(3).toNanos()) {
                for (var r : c.poll(Duration.ofMillis(100))) {
                    seen |= r.value().contains(id);
                }
            }
            assertThat(seen).as("published within 3 s although the poll interval is 30 s").isTrue();
        }
    }
}
