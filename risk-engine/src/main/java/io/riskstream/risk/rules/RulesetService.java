package io.riskstream.risk.rules;

import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Owns ruleset lifecycle (DRAFT -> SHADOW -> ACTIVE -> RETIRED) and an in-memory snapshot of the live and
 * shadow rulesets used on the hot path. The snapshot refreshes on a timer, so every replica converges within
 * {@code riskstream.rulesets.refresh-interval} after a change.
 */
@Service
public class RulesetService implements SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(RulesetService.class);

    public record Snapshot(Ruleset live, Optional<Ruleset> shadow) {
    }

    private final RulesetRepository repository;
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private volatile Snapshot snapshot;

    public RulesetService(RulesetRepository repository, JdbcClient jdbc, TransactionTemplate tx) {
        this.repository = repository;
        this.jdbc = jdbc;
        this.tx = tx;
    }

    /**
     * Runs before any Kafka listener starts, so the first record never sees an empty rule table.
     * Installs the seed rulesets on an empty database (v1 live, v2 shadow) under an advisory lock so two
     * replicas starting together cannot both seed.
     */
    @Override
    public void afterSingletonsInstantiated() {
        tx.executeWithoutResult(status -> {
            jdbc.sql("SELECT pg_advisory_xact_lock(7710001)").query(Object.class).single();
            if (repository.findAll().isEmpty()) {
                repository.insert(SeedRulesets.baseline(), RulesetStatus.ACTIVE, "system", "seed: baseline rules");
                repository.insert(SeedRulesets.candidate(), RulesetStatus.SHADOW, "system",
                        "seed: adds card-testing burst and recent-device rules");
                log.info("installed seed rulesets v1 (ACTIVE) and v2 (SHADOW)");
            }
        });
        refresh();
    }

    @Scheduled(fixedDelayString = "${riskstream.rulesets.refresh-interval:5s}")
    public void refresh() {
        Optional<StoredRuleset> live = repository.findByStatus(RulesetStatus.ACTIVE);
        if (live.isEmpty()) {
            return;
        }
        Optional<Ruleset> shadow = repository.findByStatus(RulesetStatus.SHADOW).map(StoredRuleset::ruleset);
        Snapshot next = new Snapshot(live.get().ruleset(), shadow);
        Snapshot prev = snapshot;
        if (prev == null || prev.live().version() != next.live().version()
                || !prev.shadow().map(Ruleset::version).equals(next.shadow().map(Ruleset::version))) {
            log.info("rulesets now live=v{} shadow={}", next.live().version(),
                    next.shadow().map(r -> "v" + r.version()).orElse("none"));
        }
        snapshot = next;
    }

    public Snapshot current() {
        Snapshot s = snapshot;
        if (s == null) {
            refresh();
            s = snapshot;
        }
        if (s == null) {
            throw new IllegalStateException("no ACTIVE ruleset");
        }
        return s;
    }

    public List<StoredRuleset> list() {
        return repository.findAll();
    }

    public Optional<StoredRuleset> get(int version) {
        return repository.find(version);
    }

    /** Creates a new immutable DRAFT version. */
    @Transactional
    public StoredRuleset create(String name, int review, int decline, long degradedAmount,
                                List<RuleDefinition> rules, String by, String notes) {
        int version = repository.nextVersion();
        Ruleset r = new Ruleset(version, name, review, decline, degradedAmount, rules);
        repository.insert(r, RulesetStatus.DRAFT, by, notes);
        return repository.find(version).orElseThrow();
    }

    /** Promotes a version to live. The previous live version is retired. */
    @Transactional
    public StoredRuleset activate(int version) {
        StoredRuleset target = repository.find(version).orElseThrow(() -> new UnknownRulesetException(version));
        if (target.status() == RulesetStatus.ACTIVE) {
            return target;
        }
        repository.demote(RulesetStatus.ACTIVE, RulesetStatus.RETIRED);
        repository.updateStatus(version, RulesetStatus.ACTIVE);
        refresh();
        return repository.find(version).orElseThrow();
    }

    /** Runs a version beside the live one. Only one shadow at a time; the previous shadow goes back to DRAFT. */
    @Transactional
    public StoredRuleset shadow(int version) {
        StoredRuleset target = repository.find(version).orElseThrow(() -> new UnknownRulesetException(version));
        if (target.status() == RulesetStatus.ACTIVE) {
            throw new IllegalArgumentException("v" + version + " is live; it cannot also be the shadow");
        }
        repository.demote(RulesetStatus.SHADOW, RulesetStatus.DRAFT);
        repository.updateStatus(version, RulesetStatus.SHADOW);
        refresh();
        return repository.find(version).orElseThrow();
    }

    @Transactional
    public void stopShadow() {
        repository.demote(RulesetStatus.SHADOW, RulesetStatus.DRAFT);
        refresh();
    }

    public static class UnknownRulesetException extends RuntimeException {
        public UnknownRulesetException(int version) {
            super("no ruleset v" + version);
        }
    }
}
