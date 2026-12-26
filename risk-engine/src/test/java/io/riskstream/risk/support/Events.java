package io.riskstream.risk.support;

import io.riskstream.contracts.TransactionSubmitted;
import java.time.Instant;
import java.util.UUID;

/** Builder for test events. */
public final class Events {
    private String accountId = "acc-1";
    private long amount = 2_500;
    private String mcc = "5411";
    private String device = "dev-1";
    private double lat = 40.71;
    private double lon = -74.0;
    private Instant at = Instant.parse("2026-02-01T12:00:00Z");
    private UUID id = UUID.randomUUID();
    private String description = "groceries";

    public static Events tx() {
        return new Events();
    }

    public Events account(String a) { this.accountId = a; return this; }
    public Events amount(long a) { this.amount = a; return this; }
    public Events mcc(String m) { this.mcc = m; return this; }
    public Events device(String d) { this.device = d; return this; }
    public Events at(Instant t) { this.at = t; return this; }
    public Events location(double la, double lo) { this.lat = la; this.lon = lo; return this; }
    public Events id(UUID u) { this.id = u; return this; }
    public Events description(String d) { this.description = d; return this; }

    public TransactionSubmitted build() {
        return new TransactionSubmitted(1, UUID.randomUUID(), id, accountId, amount, "USD", "m-1", "Shop", mcc, "US",
                device, lat, lon, description, at, Instant.now());
    }
}
