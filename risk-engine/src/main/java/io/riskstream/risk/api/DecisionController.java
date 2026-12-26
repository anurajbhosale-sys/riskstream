package io.riskstream.risk.api;

import io.riskstream.contracts.Outcome;
import io.riskstream.risk.decision.DecisionRecord;
import io.riskstream.risk.decision.DecisionRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/decisions")
public class DecisionController {

    private final DecisionRepository decisions;

    public DecisionController(DecisionRepository decisions) {
        this.decisions = decisions;
    }

    /** Most recent decisions first. The dashboard polls this for its live feed. */
    @GetMapping
    public List<DecisionRecord> recent(@RequestParam(defaultValue = "50") int limit,
                                       @RequestParam(required = false) Outcome outcome) {
        return decisions.recent(Math.clamp(limit, 1, 500), outcome);
    }

    @GetMapping("/{transactionId}")
    public ResponseEntity<DecisionRecord> get(@PathVariable UUID transactionId) {
        return ResponseEntity.of(decisions.find(transactionId));
    }

    @GetMapping("/stats")
    public Map<String, Long> stats(@RequestParam(defaultValue = "PT1H") Duration window) {
        return decisions.outcomeCountsSince(Instant.now().minus(window));
    }
}
