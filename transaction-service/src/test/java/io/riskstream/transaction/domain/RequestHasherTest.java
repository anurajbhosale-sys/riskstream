package io.riskstream.transaction.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class RequestHasherTest {

    static NewTransaction tx(long amount, String description) {
        return new NewTransaction("acc-1", amount, "USD", "m-1", "Shop", "5411", "US", "dev-1", 1.5, 2.5,
                description, Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void identicalRequestsHashIdentically() {
        assertThat(RequestHasher.hash(tx(100, "a"))).isEqualTo(RequestHasher.hash(tx(100, "a")));
    }

    @Test
    void anyFieldChangeChangesHash() {
        assertThat(RequestHasher.hash(tx(100, "a"))).isNotEqualTo(RequestHasher.hash(tx(101, "a")));
        assertThat(RequestHasher.hash(tx(100, "a"))).isNotEqualTo(RequestHasher.hash(tx(100, "b")));
    }

    @Test
    void fieldBoundariesCannotBeShiftedToCollide() {
        NewTransaction a = new NewTransaction("acc-1", 1, "USD", "m-1", "ab", "5411", "US", "d", 0, 0, "c",
                Instant.EPOCH);
        NewTransaction b = new NewTransaction("acc-1", 1, "USD", "m-1", "a", "5411", "US", "d", 0, 0, "bc",
                Instant.EPOCH);
        assertThat(RequestHasher.hash(a)).isNotEqualTo(RequestHasher.hash(b));
    }

    @Test
    void hashIsHex64() {
        assertThat(RequestHasher.hash(tx(1, null))).matches("[0-9a-f]{64}");
    }
}
