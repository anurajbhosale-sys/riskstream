package io.riskstream.risk.decision;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.riskstream.contracts.RiskDecisionMade;
import io.riskstream.contracts.Topics;
import io.riskstream.contracts.TransactionSubmitted;
import io.riskstream.risk.features.FeatureStore;
import io.riskstream.risk.features.FeatureVector;
import io.riskstream.risk.outbox.OutboxWriter;
import io.riskstream.risk.rules.Evaluation;
import io.riskstream.risk.rules.RuleEngine;
import io.riskstream.risk.rules.Ruleset;
import io.riskstream.risk.rules.RulesetService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Turns one {@link TransactionSubmitted} into exactly one stored decision and one {@link RiskDecisionMade}
 * event, however many times the event is delivered.
 */
@Service
public class DecisionService {

    public enum Result { DECIDED, DUPLICATE }

    private final DecisionRepository decisions;
    private final FeatureStore features;
    private final RulesetService rulesets;
    private final OutboxWriter outbox;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final RuleEngine engine = new RuleEngine();
    private final MeterRegistry meters;
    private final Counter duplicates;
    private final Timer endToEnd;

    public DecisionService(DecisionRepository decisions, FeatureStore features, RulesetService rulesets,
                           OutboxWriter outbox, TransactionTemplate tx, Clock clock, MeterRegistry meters) {
        this.decisions = decisions;
        this.features = features;
        this.rulesets = rulesets;
        this.outbox = outbox;
        this.tx = tx;
        this.clock = clock;
        this.meters = meters;
        this.duplicates = Counter.builder("riskstream.decisions.duplicates")
                .description("Redelivered transactions that already had a decision").register(meters);
        this.endToEnd = Timer.builder("riskstream.decision.latency")
                .description("Time from transaction-service acceptance to decision commit")
                .publishPercentileHistogram().register(meters);
    }

    public Result process(TransactionSubmitted event) {
        // Fast path for redeliveries: no Redis writes, no evaluation.
        if (decisions.exists(event.transactionId())) {
            duplicates.increment();
            return Result.DUPLICATE;
        }
        // Idempotent: features exclude this transaction and its history write is a set-add.
        FeatureVector f = features.computeAndRecord(event);
        RulesetService.Snapshot snap = rulesets.current();
        Evaluation live = engine.evaluate(event, f, snap.live());
        Optional<Evaluation> shadow = snap.shadow().map((Ruleset s) -> engine.evaluate(event, f, s));
        Instant decidedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        UUID eventId = UUID.randomUUID();
        RiskDecisionMade decision = new RiskDecisionMade(RiskDecisionMade.CURRENT_SCHEMA_VERSION, eventId,
                event.transactionId(), event.accountId(), live.outcome(), live.score(), live.reasonCodes(),
                live.triggered(), live.rulesetVersion(), f.asMap(), live.degraded(), event, decidedAt);

        Boolean inserted = tx.execute(status -> {
            if (!decisions.insertIfAbsent(decision)) {
                return false;
            }
            outbox.append(eventId, event.transactionId(), Topics.DECISIONS, event.accountId(),
                    RiskDecisionMade.EVENT_TYPE, RiskDecisionMade.CURRENT_SCHEMA_VERSION, decision);
            shadow.ifPresent(s -> decisions.insertShadow(event.transactionId(), s, live, decidedAt));
            return true;
        });
        if (!Boolean.TRUE.equals(inserted)) {
            duplicates.increment();
            return Result.DUPLICATE;
        }
        meters.counter("riskstream.decisions", "outcome", live.outcome().name(),
                "degraded", Boolean.toString(live.degraded())).increment();
        endToEnd.record(Duration.between(event.receivedAt(), decidedAt));
        return Result.DECIDED;
    }
}
