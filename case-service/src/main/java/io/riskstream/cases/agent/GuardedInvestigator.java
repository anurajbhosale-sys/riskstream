package io.riskstream.cases.agent;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Wraps any {@link InvestigationAgent} with the guardrails:
 * <ol>
 *   <li>timeout (TimeLimiter) and circuit breaker around the call;</li>
 *   <li>schema and evidence-grounding validation of the output (citing a non-existent id rejects it);</li>
 *   <li>prompt-injection signal from untrusted text: confidence capped at {@value #INJECTION_CONFIDENCE_CAP}
 *       and the flag stored for the analyst;</li>
 *   <li>a deterministic rule-based fallback (recommendation ESCALATE, confidence 0) whenever 1 or 2 fails.</li>
 * </ol>
 * The agent never decides; the analyst does.
 */
public class GuardedInvestigator {

    private static final Logger log = LoggerFactory.getLogger(GuardedInvestigator.class);
    static final double INJECTION_CONFIDENCE_CAP = 0.5;

    private final InvestigationAgent agent;
    private final CircuitBreaker breaker;
    private final TimeLimiter timeLimiter;
    private final MeterRegistry meters;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public GuardedInvestigator(InvestigationAgent agent, CircuitBreaker breaker, TimeLimiter timeLimiter,
                               MeterRegistry meters) {
        this.agent = agent;
        this.breaker = breaker;
        this.timeLimiter = timeLimiter;
        this.meters = meters;
    }

    public InvestigationAgent agent() {
        return agent;
    }

    public InvestigationResult investigate(CaseContext ctx) {
        EvidenceLedger ledger = new EvidenceLedger(ctx.evidence());
        long started = System.nanoTime();
        AgentOutput out;
        String raw = null;
        try {
            out = breaker.executeCallable(() -> timeLimiter.executeFutureSupplier(
                    () -> CompletableFuture.supplyAsync(() -> call(ctx, ledger), executor)));
        } catch (CallNotPermittedException e) {
            return fallback(ctx, ledger, "circuit breaker open: LLM calls suspended", null, started);
        } catch (TimeoutException e) {
            return fallback(ctx, ledger, "agent timed out after " + timeLimiter.getTimeLimiterConfig()
                    .getTimeoutDuration().toSeconds() + "s", null, started);
        } catch (InvalidAgentOutputException e) {
            return fallback(ctx, ledger, "invalid output: " + e.getMessage(), e.raw(), started);
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof InvalidAgentOutputException iao) {
                return fallback(ctx, ledger, "invalid output: " + iao.getMessage(), iao.raw(), started);
            }
            log.warn("agent {} failed for case {}: {}", agent.provider(), ctx.caseId(), cause.toString());
            return fallback(ctx, ledger, "agent error: " + cause.getClass().getSimpleName(), null, started);
        }

        List<String> violations = OutputValidator.validate(out, ledger);
        if (!violations.isEmpty()) {
            meters.counter("riskstream.agent.rejected_outputs").increment();
            log.warn("rejected agent output for case {}: {}", ctx.caseId(), violations);
            return fallback(ctx, ledger, "output rejected: " + String.join("; ", violations), String.valueOf(out),
                    started);
        }
        boolean injection = InjectionDetector.anySuspicious(ledger.all());
        if (injection) {
            meters.counter("riskstream.agent.injection_suspected").increment();
            out = out.withConfidence(Math.min(out.confidence(), INJECTION_CONFIDENCE_CAP));
        }
        long ms = (System.nanoTime() - started) / 1_000_000;
        meters.counter("riskstream.agent.investigations", "provider", agent.provider(), "status", "COMPLETED")
                .increment();
        return new InvestigationResult(agent.provider(), agent.model(), InvestigationResult.COMPLETED, out, null,
                injection, ms, raw, ledger.all());
    }

    private AgentOutput call(CaseContext ctx, EvidenceLedger ledger) {
        try {
            return agent.investigate(ctx, ledger);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Deterministic summary built only from trusted, structured facts. */
    InvestigationResult fallback(CaseContext ctx, EvidenceLedger ledger, String reason, String raw, long started) {
        meters.counter("riskstream.agent.investigations", "provider", agent.provider(), "status", "FALLBACK")
                .increment();
        List<String> cited = new ArrayList<>();
        cited.add(ctx.transactionEvidenceId());
        List<String> ruleNames = new ArrayList<>();
        for (EvidenceItem e : ledger.all()) {
            if (EvidenceItem.RULE.equals(e.type())) {
                cited.add(e.id());
                ruleNames.add(e.title());
            }
        }
        String summary = String.format(Locale.ROOT,
                "Automated investigation unavailable (%s). The risk engine decided %s with score %d; rules fired: %s. "
                        + "Review the evidence manually.",
                reason.length() > 160 ? reason.substring(0, 160) + "..." : reason, ctx.outcome(), ctx.score(),
                ruleNames.isEmpty() ? "none" : String.join(", ", ruleNames));
        AgentOutput out = new AgentOutput(summary, cited, Recommendation.ESCALATE, 0.0);
        long ms = (System.nanoTime() - started) / 1_000_000;
        return new InvestigationResult(agent.provider(), agent.model(), InvestigationResult.FALLBACK, out, reason,
                InjectionDetector.anySuspicious(ledger.all()), ms, raw, ledger.all());
    }
}
