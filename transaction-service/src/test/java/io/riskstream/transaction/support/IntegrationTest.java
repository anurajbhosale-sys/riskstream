package io.riskstream.transaction.support;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class IntegrationTest {

    @LocalServerPort
    protected int port;

    @Autowired
    protected JdbcClient jdbc;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", Containers.POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", Containers.POSTGRES::getUsername);
        r.add("spring.datasource.password", Containers.POSTGRES::getPassword);
        r.add("spring.kafka.bootstrap-servers", Containers.KAFKA::getBootstrapServers);
        r.add("riskstream.security.jwt-secret", () -> TestJwt.SECRET);
    }

    protected RestClient client(String token) {
        RestClient.Builder b = RestClient.builder().baseUrl("http://localhost:" + port)
                .defaultStatusHandler(s -> true, (req, res) -> { });
        if (token != null) {
            b.defaultHeader("Authorization", "Bearer " + token);
        }
        return b.build();
    }

    protected RestClient gateway() {
        return client(TestJwt.token("gateway", "SERVICE"));
    }

    public static Map<String, Object> validBody(String accountId, long amountMinor) {
        return Map.ofEntries(
                Map.entry("accountId", accountId),
                Map.entry("amountMinor", amountMinor),
                Map.entry("currency", "USD"),
                Map.entry("merchantId", "m-grocer-01"),
                Map.entry("merchantName", "FreshMart Grocery"),
                Map.entry("merchantCategory", "5411"),
                Map.entry("country", "US"),
                Map.entry("deviceId", "dev-abc"),
                Map.entry("latitude", 40.71),
                Map.entry("longitude", -74.0),
                Map.entry("description", "Weekly groceries"),
                Map.entry("occurredAt", Instant.now().minusSeconds(5).toString()));
    }

    protected org.springframework.http.ResponseEntity<Map> post(RestClient c, String key, Map<String, Object> body) {
        var spec = c.post().uri("/api/transactions").contentType(MediaType.APPLICATION_JSON);
        if (key != null) {
            spec = spec.header("Idempotency-Key", key);
        }
        return spec.body(body).retrieve().toEntity(Map.class);
    }

    protected static String newKey() {
        return UUID.randomUUID().toString();
    }
}
