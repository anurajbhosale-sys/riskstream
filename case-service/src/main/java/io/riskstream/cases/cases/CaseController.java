package io.riskstream.cases.cases;

import io.riskstream.cases.agent.InvestigationRepository;
import io.riskstream.cases.agent.InvestigationRepository.StoredInvestigation;
import io.riskstream.cases.agent.InvestigationService;
import io.riskstream.cases.audit.AuditLog;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class CaseController {

    private final CaseRepository cases;
    private final CaseService service;
    private final InvestigationRepository investigations;
    private final InvestigationService investigationService;
    private final AuditLog audit;

    public CaseController(CaseRepository cases, CaseService service, InvestigationRepository investigations,
                          InvestigationService investigationService, AuditLog audit) {
        this.cases = cases;
        this.service = service;
        this.investigations = investigations;
        this.investigationService = investigationService;
        this.audit = audit;
    }

    public record CaseSummary(CaseRecord caseRecord, String aiRecommendation, Double aiConfidence, String aiStatus,
                              Boolean injectionSuspected) {
    }

    public record CaseDetail(CaseRecord caseRecord, StoredInvestigation investigation, List<AuditLog.Entry> audit) {
    }

    public record DecisionRequest(@NotNull CaseService.AnalystDecision decision, @Size(max = 1000) String note) {
    }

    /** Queue: undecided cases by default; {@code status=APPROVED,REJECTED} for history. */
    @GetMapping("/cases")
    public List<CaseSummary> list(@RequestParam(defaultValue = "OPEN,INVESTIGATING,AWAITING_REVIEW") String status,
                                  @RequestParam(defaultValue = "100") int limit) {
        List<CaseStatus> statuses = Arrays.stream(status.split(",")).map(String::trim).map(CaseStatus::valueOf).toList();
        return cases.list(statuses, Math.clamp(limit, 1, 500)).stream().map(c -> {
            var ai = investigations.latest(c.id());
            return new CaseSummary(c, ai.map(i -> i.recommendation().name()).orElse(null),
                    ai.map(StoredInvestigation::confidence).orElse(null), ai.map(StoredInvestigation::status).orElse(null),
                    ai.map(StoredInvestigation::injectionSuspected).orElse(null));
        }).toList();
    }

    @GetMapping("/cases/stats")
    public Map<String, Long> stats() {
        return cases.countsByStatus();
    }

    @GetMapping("/cases/{id}")
    public ResponseEntity<CaseDetail> get(@PathVariable UUID id) {
        return ResponseEntity.of(cases.find(id).map(c ->
                new CaseDetail(c, investigations.latest(id).orElse(null), audit.forCase(id))));
    }

    @PostMapping("/cases/{id}/decision")
    public ResponseEntity<?> decide(@PathVariable UUID id, @Valid @RequestBody DecisionRequest req,
                                    @AuthenticationPrincipal Jwt analyst) {
        return switch (service.decide(id, req.decision(), analyst.getSubject(), req.note())) {
            case CaseService.DecideResult.Decided d -> ResponseEntity.ok(d.c());
            case CaseService.DecideResult.NotFound n -> ResponseEntity.notFound().build();
            case CaseService.DecideResult.AlreadyDecided a -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                            "case already " + a.c().status() + " by " + a.c().decidedBy()));
        };
    }

    /** Re-runs the investigation of an OPEN case (ADMIN). */
    @PostMapping("/cases/{id}/investigate")
    public ResponseEntity<?> investigate(@PathVariable UUID id) {
        if (cases.find(id).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        boolean ran = investigationService.investigate(id);
        return ran ? ResponseEntity.ok(investigations.latest(id).orElseThrow())
                : ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "case is not OPEN"));
    }

    @GetMapping("/audit")
    public List<AuditLog.Entry> auditLog(@RequestParam(defaultValue = "100") int limit) {
        return audit.recent(Math.clamp(limit, 1, 1000));
    }

    @GetMapping("/audit/verify")
    public AuditLog.Verification verifyAudit() {
        return audit.verify();
    }
}
