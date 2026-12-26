package io.riskstream.transaction.it;

import static org.assertj.core.api.Assertions.assertThat;

import io.riskstream.transaction.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

class IdempotencyConcurrencyIT extends IntegrationTest {

    static final int CONCURRENT_REQUESTS = 32;

    @RepeatedTest(3)
    void concurrentDuplicatesCreateExactlyOneTransactionAndOneEvent() throws Exception {
        String key = newKey();
        String account = "acc-conc-" + key.substring(0, 8);
        Map<String, Object> body = validBody(account, 4_200);
        var client = gateway();

        CountDownLatch start = new CountDownLatch(1);
        List<Callable<ResponseEntity<Map>>> calls = new ArrayList<>();
        for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
            calls.add(() -> {
                start.await();
                return post(client, key, body);
            });
        }
        List<ResponseEntity<Map>> responses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(CONCURRENT_REQUESTS)) {
            List<Future<ResponseEntity<Map>>> futures = calls.stream().map(pool::submit).toList();
            start.countDown();
            for (Future<ResponseEntity<Map>> f : futures) {
                responses.add(f.get());
            }
        }

        assertThat(responses).extracting(r -> r.getStatusCode().value()).containsOnly(200, 201);
        assertThat(responses).filteredOn(r -> r.getStatusCode().value() == 201).hasSize(1);
        assertThat(responses).filteredOn(r -> r.getStatusCode().value() == 200)
                .allSatisfy(r -> assertThat(r.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("true"));
        assertThat(responses).extracting(r -> r.getBody().get("transactionId")).containsOnly(
                responses.getFirst().getBody().get("transactionId"));

        Long rows = jdbc.sql("SELECT count(*) FROM transactions WHERE account_id = :a").param("a", account)
                .query(Long.class).single();
        Long events = jdbc.sql("""
                SELECT count(*) FROM outbox o JOIN transactions t ON t.id = o.aggregate_id WHERE t.account_id = :a
                """).param("a", account).query(Long.class).single();
        assertThat(rows).isEqualTo(1);
        assertThat(events).isEqualTo(1);
    }

    @Test
    void sameKeyWithDifferentBodyIsRejectedWith422() {
        String key = newKey();
        var client = gateway();
        assertThat(post(client, key, validBody("acc-mismatch", 100)).getStatusCode().value()).isEqualTo(201);
        var second = post(client, key, validBody("acc-mismatch", 200));
        assertThat(second.getStatusCode().value()).isEqualTo(422);
    }

    @Test
    void idempotencyKeysAreScopedPerClient() {
        String key = newKey();
        Map<String, Object> body = validBody("acc-scope", 100);
        var a = post(client(io.riskstream.transaction.support.TestJwt.token("client-a", "SERVICE")), key, body);
        var b = post(client(io.riskstream.transaction.support.TestJwt.token("client-b", "SERVICE")), key, body);
        assertThat(a.getStatusCode().value()).isEqualTo(201);
        assertThat(b.getStatusCode().value()).isEqualTo(201);
        assertThat(a.getBody().get("transactionId")).isNotEqualTo(b.getBody().get("transactionId"));
    }
}
