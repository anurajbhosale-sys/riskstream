package io.riskstream.cases.cases;

import io.micrometer.core.instrument.MeterRegistry;
import io.riskstream.cases.agent.InvestigationRepository;
import io.riskstream.cases.agent.InvestigationService;
import io.riskstream.cases.audit.AuditLog;
import io.riskstream.contracts.RiskDecisionMade;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CaseService {

    private final CaseRepository cases;
    private final AccountTransactionRepository accountTransactions;
    private final InvestigationService investigations;
    private final InvestigationRepository investigationRepository;
    private final AuditLog audit;
    private final Clock clock;
    private final MeterRegistry meters;

    public CaseService(CaseRepository cases, AccountTransactionRepository accountTransactions,
                       InvestigationService investigations, InvestigationRepository investigationRepository,
                       AuditLog audit, Clock clock, MeterRegistry meters) {
        this.cases = cases;
        this.accountTransactions = accountTransactions;
        this.investigations = investigations;
        this.investigationRepository = investigationRepository;
        this.audit = audit;
        this.clock = clock;
        this.meters = meters;
    }

    /** Idempotent: a redelivered decision neither duplicates the read-model row nor opens a second case. */
    @Transactional
    public Optional<UUID> onDecision(RiskDecisionMade d) {
        accountTransactions.record(d);
        if (!d.outcome().needsCase()) {
            return Optional.empty();
        }
        Optional<UUID> opened = cases.openIfAbsent(d, clock.instant());
        opened.ifPresent(id -> {
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("transactionId", d.transactionId().toString());
            details.put("outcome", d.outcome().name());
            details.put("score", d.score());
            details.put("reasonCodes", d.reasonCodes());
            details.put("rulesetVersion", d.rulesetVersion());
            audit.append("system", "CASE_OPENED", id, details);
            meters.counter("riskstream.cases.opened", "outcome", d.outcome().name()).increment();
            investigations.investigateAfterCommit(id);
        });
        return opened;
    }

    public enum AnalystDecision { APPROVE, REJECT }

    public sealed interface DecideResult {
        record Decided(CaseRecord c) implements DecideResult { }
        record NotFound() implements DecideResult { }
        record AlreadyDecided(CaseRecord c) implements DecideResult { }
    }

    /** The human decision. The AI recommendation is recorded next to it for later agreement analysis. */
    @Transactional
    public DecideResult decide(UUID caseId, AnalystDecision decision, String analyst, String note) {
        Optional<CaseRecord> existing = cases.find(caseId);
        if (existing.isEmpty()) {
            return new DecideResult.NotFound();
        }
        CaseStatus status = decision == AnalystDecision.APPROVE ? CaseStatus.APPROVED : CaseStatus.REJECTED;
        Instant now = clock.instant();
        if (!cases.decide(caseId, status, analyst, note, now)) {
            return new DecideResult.AlreadyDecided(existing.get());
        }
        var ai = investigationRepository.latest(caseId);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("decision", decision.name());
        details.put("note", note == null ? "" : note);
        details.put("aiRecommendation", ai.map(i -> i.recommendation().name()).orElse("NONE"));
        details.put("aiProvider", ai.map(InvestigationRepository.StoredInvestigation::provider).orElse("NONE"));
        boolean agreed = ai.map(i -> i.recommendation().name().equals(decision.name())).orElse(false);
        details.put("agreedWithAi", agreed);
        audit.append(analyst, "CASE_DECIDED", caseId, details);
        meters.counter("riskstream.cases.decided", "decision", decision.name(), "agreedWithAi",
                Boolean.toString(agreed)).increment();
        return new DecideResult.Decided(cases.find(caseId).orElseThrow());
    }
}
