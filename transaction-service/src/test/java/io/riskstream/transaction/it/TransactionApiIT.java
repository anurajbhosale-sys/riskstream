package io.riskstream.transaction.it;

import static org.assertj.core.api.Assertions.assertThat;

import io.riskstream.transaction.support.IntegrationTest;
import io.riskstream.transaction.support.TestJwt;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TransactionApiIT extends IntegrationTest {

    @Test
    void rejectsMissingToken() {
        assertThat(post(client(null), newKey(), validBody("acc-auth", 100)).getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void rejectsTokenSignedWithAnotherKey() {
        String forged = TestJwt.token("gateway", "SERVICE").replaceAll(".$", "A");
        assertThat(post(client(forged), newKey(), validBody("acc-auth", 100)).getStatusCode().value()).isEqualTo(401);
    }

    @Test
    void analystCannotSubmitButCanRead() {
        var analyst = client(TestJwt.token("ana", "ANALYST"));
        assertThat(post(analyst, newKey(), validBody("acc-roles", 100)).getStatusCode().value()).isEqualTo(403);

        var created = post(gateway(), newKey(), validBody("acc-roles", 100));
        String id = (String) created.getBody().get("transactionId");
        var read = analyst.get().uri("/api/transactions/" + id).retrieve().toEntity(Map.class);
        assertThat(read.getStatusCode().value()).isEqualTo(200);
        assertThat(read.getBody().get("accountId")).isEqualTo("acc-roles");

        var history = analyst.get().uri("/api/accounts/acc-roles/transactions").retrieve().toEntity(List.class);
        assertThat(history.getBody()).isNotEmpty();
    }

    @Test
    void requiresIdempotencyKey() {
        assertThat(post(gateway(), null, validBody("acc-nokey", 100)).getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void validatesBody() {
        Map<String, Object> bad = new HashMap<>(validBody("acc-bad", 100));
        bad.put("amountMinor", -5);
        bad.put("currency", "usd");
        var res = post(gateway(), newKey(), bad);
        assertThat(res.getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void rejectsFutureDatedTransactions() {
        Map<String, Object> future = new HashMap<>(validBody("acc-future", 100));
        future.put("occurredAt", Instant.now().plusSeconds(3600).toString());
        assertThat(post(gateway(), newKey(), future).getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void unknownTransactionIs404() {
        var res = client(TestJwt.token("ana", "ANALYST")).get()
                .uri("/api/transactions/00000000-0000-0000-0000-000000000000").retrieve().toBodilessEntity();
        assertThat(res.getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void healthIsPublic() {
        assertThat(client(null).get().uri("/actuator/health/readiness").retrieve().toBodilessEntity()
                .getStatusCode().value()).isEqualTo(200);
    }
}
