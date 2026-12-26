package io.riskstream.risk.features;

import io.riskstream.contracts.TransactionSubmitted;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Same semantics as {@link RedisFeatureStore} (via {@link FeatureCalculator}), without Redis. */
public class InMemoryFeatureStore implements FeatureStore {

    private final Map<String, Map<java.util.UUID, HistoryEvent>> events = new HashMap<>();
    private final Map<String, Map<String, HistoryEvent>> devices = new HashMap<>();

    @Override
    public FeatureVector computeAndRecord(TransactionSubmitted tx) {
        Map<java.util.UUID, HistoryEvent> history = events.computeIfAbsent(tx.accountId(), k -> new HashMap<>());
        Map<String, HistoryEvent> devs = devices.computeIfAbsent(tx.accountId(), k -> new HashMap<>());
        HistoryEvent first = devs.get(tx.deviceId());
        Long firstSeen = first != null && !first.transactionId().equals(tx.transactionId())
                ? first.occurredAtMillis() : null;
        List<HistoryEvent> snapshot = new ArrayList<>(history.values());
        FeatureVector f = FeatureCalculator.compute(tx, snapshot, firstSeen);
        history.putIfAbsent(tx.transactionId(), HistoryEvent.of(tx));
        devs.putIfAbsent(tx.deviceId(), HistoryEvent.of(tx));
        return f;
    }
}
