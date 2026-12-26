package io.riskstream.cases.agent;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.riskstream.cases.audit.AuditLog;
import io.riskstream.cases.cases.CaseRecord;
import io.riskstream.cases.cases.CaseRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs investigations asynchronously after a case is opened. The LLM call happens outside any database
 * transaction; the result, the status change and the audit entry are then written in one transaction.
 */
@Service
public class InvestigationService {

    private static final Logger log = LoggerFactory.getLogger(InvestigationService.class);

    private final CaseRepository cases;
    private final InvestigationRepository investigations;
    private final InvestigationTools tools;
    private final GuardedInvestigator investigator;
    private final AuditLog audit;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int similarCases;
    private final int historySize;
    private final Timer latency;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    /** Caps concurrent investigations so a burst of REVIEW decisions cannot exhaust the DB pool or the LLM quota. */
    private final Semaphore slots;

    public InvestigationService(CaseRepository cases, InvestigationRepository investigations, InvestigationTools tools,
                                GuardedInvestigator investigator, AuditLog audit, TransactionTemplate tx, Clock clock,
                                MeterRegistry meters,
                                @Value("${riskstream.agent.similar-cases:5}") int similarCases,
                                @Value("${riskstream.agent.history-size:15}") int historySize,
                                @Value("${riskstream.agent.max-concurrent:4}") int maxConcurrent) {
        this.slots = new Semaphore(maxConcurrent);
        this.cases = cases;
        this.investigations = investigations;
        this.tools = tools;
        this.investigator = investigator;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
        this.similarCases = similarCases;
        this.historySize = historySize;
        this.latency = Timer.builder("riskstream.agent.latency").publishPercentileHistogram().register(meters);
    }

    /** Schedules an investigation once the surrounding transaction commits (or immediately if there is none). */
    public void investigateAfterCommit(UUID caseId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executor.submit(() -> investigateQuietly(caseId));
                }
            });
        } else {
            executor.submit(() -> investigateQuietly(caseId));
        }
    }

    private void investigateQuietly(UUID caseId) {
        // Over capacity: leave the case OPEN; the sweeper picks it up later.
        if (!slots.tryAcquire()) {
            return;
        }
        try {
            investigate(caseId);
        } catch (RuntimeException e) {
            log.warn("investigation of case {} failed; the sweeper will retry: {}", caseId, e.toString());
        } finally {
            slots.release();
        }
    }

    /** @return false if the case was not OPEN (already being investigated or decided). */
    public boolean investigate(UUID caseId) {
        if (!cases.claimForInvestigation(caseId)) {
            return false;
        }
        CaseRecord c = cases.find(caseId).orElseThrow();
        CaseContext ctx = buildContext(c);
        InvestigationResult result = latency.record(() -> investigator.investigate(ctx));
        tx.executeWithoutResult(s -> {
            UUID id = investigations.save(caseId, result, clock.instant());
            cases.markAwaitingReview(caseId);
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("investigationId", id.toString());
            details.put("provider", result.provider());
            details.put("model", result.model());
            details.put("status", result.status());
            details.put("recommendation", result.output().recommendation().name());
            details.put("confidence", result.output().confidence());
            details.put("evidenceIds", result.output().evidenceIds());
            details.put("injectionSuspected", result.injectionSuspected());
            if (result.fallbackReason() != null) {
                details.put("fallbackReason", result.fallbackReason());
            }
            audit.append("agent:" + result.provider(),
                    InvestigationResult.COMPLETED.equals(result.status()) ? "AI_RECOMMENDATION" : "AI_FALLBACK",
                    caseId, details);
        });
        return true;
    }

    public CaseContext buildContext(CaseRecord c) {
        List<EvidenceItem> evidence = new ArrayList<>();
        evidence.add(tools.currentTransaction(c));
        evidence.addAll(tools.triggeredRules(c));
        evidence.addAll(tools.similarCases(c.id(), similarCases));
        evidence.addAll(tools.transactionHistory(c.accountId(), c.transactionId(), historySize));
        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("amountMinor", c.amountMinor());
        facts.put("currency", c.currency());
        facts.put("merchantCategory", c.merchantCategory());
        facts.put("country", c.country());
        facts.put("reasonCodes", c.reasonCodes());
        facts.put("features", c.features());
        facts.put("degradedScoring", c.degraded());
        return new CaseContext(c.id(), c.transactionId(), c.accountId(), c.outcome(), c.score(), facts, evidence);
    }

    /** Recovers cases whose async investigation never ran or died mid-way. */
    @Scheduled(fixedDelayString = "${riskstream.agent.sweep-interval:15s}", initialDelayString = "PT10S")
    public void sweep() {
        var now = clock.instant();
        for (UUID id : cases.staleForInvestigation(now.minus(Duration.ofSeconds(20)), now.minus(Duration.ofMinutes(5)))) {
            try {
                slots.acquire();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            try {
                investigate(id);
            } catch (RuntimeException e) {
                log.warn("sweep investigation of case {} failed: {}", id, e.toString());
            } finally {
                slots.release();
            }
        }
    }
}
