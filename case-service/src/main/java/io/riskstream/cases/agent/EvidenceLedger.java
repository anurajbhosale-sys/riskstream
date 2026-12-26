package io.riskstream.cases.agent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every evidence item actually retrieved for this investigation, by the orchestrator or by a tool call the
 * model made. Output that cites anything outside the ledger is rejected.
 */
public final class EvidenceLedger {

    private final Map<String, EvidenceItem> items = new LinkedHashMap<>();

    public EvidenceLedger(Collection<EvidenceItem> initial) {
        record(initial);
    }

    public synchronized void record(Collection<EvidenceItem> more) {
        for (EvidenceItem i : more) {
            items.putIfAbsent(i.id(), i);
        }
    }

    public synchronized boolean contains(String id) {
        return items.containsKey(id);
    }

    public synchronized EvidenceItem get(String id) {
        return items.get(id);
    }

    public synchronized List<EvidenceItem> all() {
        return new ArrayList<>(items.values());
    }
}
