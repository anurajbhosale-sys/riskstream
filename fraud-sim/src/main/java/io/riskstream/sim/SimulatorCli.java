package io.riskstream.sim;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Replays a generated scenario against a running stack.
 *
 * <pre>
 *   java -jar fraud-sim-exec.jar --api http://localhost:8081 --auth http://localhost:8083 \
 *        --seed 7 --accounts 40 --days 3 --rate 25
 * </pre>
 *
 * Timestamps are rebased so the generated history ends "now"; the risk engine uses event time for its windows,
 * so replaying three simulated days takes seconds without inflating velocity.
 */
public final class SimulatorCli {

    public static void main(String[] args) throws Exception {
        Map<String, String> opts = parse(args);
        String api = opts.getOrDefault("api", "http://localhost:8081");
        String auth = opts.getOrDefault("auth", "http://localhost:8083");
        long seed = Long.parseLong(opts.getOrDefault("seed", "7"));
        int accounts = Integer.parseInt(opts.getOrDefault("accounts", "40"));
        int days = Integer.parseInt(opts.getOrDefault("days", "3"));
        double rate = Double.parseDouble(opts.getOrDefault("rate", "25"));
        String user = opts.getOrDefault("user", "gateway");
        String password = opts.getOrDefault("password", env("SIM_PASSWORD", "gateway-demo"));

        JsonMapper json = JsonMapper.builder().build();
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        String token = waitForToken(http, json, auth, user, password);

        List<SimTransaction> txs = SyntheticGenerator.generate(SyntheticGenerator.Config.of(seed, accounts, days));
        Instant last = txs.getLast().occurredAt();
        Duration shift = Duration.between(last, Instant.now().minusSeconds(5));
        long fraud = txs.stream().filter(SimTransaction::fraud).count();
        System.out.printf("Replaying %d transactions (%d labeled fraud) for %d accounts at %.0f/s%n",
                txs.size(), fraud, accounts, rate);

        long pauseNanos = (long) (1_000_000_000L / rate);
        int ok = 0;
        int failed = 0;
        for (SimTransaction t : txs) {
            long started = System.nanoTime();
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("accountId", t.accountId());
            body.put("amountMinor", t.amountMinor());
            body.put("currency", t.currency());
            body.put("merchantId", t.merchantId());
            body.put("merchantName", t.merchantName());
            body.put("merchantCategory", t.merchantCategory());
            body.put("country", t.country());
            body.put("deviceId", t.deviceId());
            body.put("latitude", t.latitude());
            body.put("longitude", t.longitude());
            body.put("description", t.description());
            body.put("occurredAt", t.occurredAt().plus(shift).toString());
            HttpRequest req = HttpRequest.newBuilder(URI.create(api + "/api/transactions"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 == 2) {
                ok++;
            } else {
                failed++;
                if (failed <= 5) {
                    System.err.println("HTTP " + res.statusCode() + ": " + res.body());
                }
            }
            long sleep = pauseNanos - (System.nanoTime() - started);
            if (sleep > 0) {
                Thread.sleep(sleep / 1_000_000, (int) (sleep % 1_000_000));
            }
        }
        System.out.printf("Done: %d accepted, %d failed%n", ok, failed);
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static String waitForToken(HttpClient http, JsonMapper json, String auth, String user, String pw)
            throws InterruptedException {
        String body = json.writeValueAsString(Map.of("username", user, "password", pw));
        for (int attempt = 1; attempt <= 60; attempt++) {
            try {
                HttpResponse<String> res = http.send(HttpRequest.newBuilder(URI.create(auth + "/api/auth/token"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
                if (res.statusCode() == 200) {
                    JsonNode node = json.readTree(res.body());
                    return node.get("accessToken").asString();
                }
                System.err.println("auth returned HTTP " + res.statusCode() + ", retrying");
            } catch (java.io.IOException e) {
                System.err.println("auth not reachable yet (" + e.getClass().getSimpleName() + "), retrying");
            }
            Thread.sleep(2000);
        }
        throw new IllegalStateException("could not obtain a token from " + auth);
    }

    private static Map<String, String> parse(String[] args) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < args.length; i += 2) {
            m.put(args[i].replaceFirst("^--", ""), args[i + 1]);
        }
        return m;
    }

    private static String env(String k, String def) {
        String v = System.getenv(k);
        return v == null || v.isBlank() ? def : v;
    }
}
