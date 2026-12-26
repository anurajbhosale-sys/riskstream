package io.riskstream.risk.support;

import io.riskstream.contracts.Topics;
import io.riskstream.contracts.TransactionSubmitted;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "riskstream.kafka.retry.initial-interval=50ms",
        "riskstream.kafka.retry.max-interval=200ms",
        "resilience4j.circuitbreaker.instances.redis.wait-duration-in-open-state=1s",
        "riskstream.outbox.poll-interval=50ms"})
// One live application context at a time: every context runs Kafka listeners in the same consumer group, so a
// cached context from another test class would otherwise steal this class's records.
@DirtiesContext
public abstract class IntegrationTest {

    @LocalServerPort
    protected int port;

    @Autowired
    protected JdbcClient jdbc;

    @Autowired
    protected JsonMapper json;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", Containers.POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", Containers.POSTGRES::getUsername);
        r.add("spring.datasource.password", Containers.POSTGRES::getPassword);
        r.add("spring.kafka.bootstrap-servers", Containers.KAFKA::getBootstrapServers);
        r.add("spring.data.redis.host", Containers.REDIS::getHost);
        r.add("spring.data.redis.port", () -> Containers.REDIS.getMappedPort(6379));
        r.add("riskstream.security.jwt-secret", () -> TestJwt.SECRET);
    }

    protected void publish(TransactionSubmitted e) {
        TopicProbe.send(Topics.TRANSACTIONS, e.accountId(), json.writeValueAsString(e));
    }

    protected long decisionCount(java.util.UUID txId) {
        return jdbc.sql("SELECT count(*) FROM decisions WHERE transaction_id = :id").param("id", txId)
                .query(Long.class).single();
    }

    protected long decisionEventCount(java.util.UUID txId) {
        return jdbc.sql("SELECT count(*) FROM outbox WHERE aggregate_id = :id AND topic = 'decisions.v1'")
                .param("id", txId).query(Long.class).single();
    }

    protected RestClient client(String... roles) {
        return RestClient.builder().baseUrl("http://localhost:" + port)
                .defaultHeader("Authorization", "Bearer " + TestJwt.token("tester", roles))
                .defaultStatusHandler(s -> true, (req, res) -> { })
                .build();
    }
}
