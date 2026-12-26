package io.riskstream.risk.api;

import io.riskstream.risk.rules.Ruleset;
import io.riskstream.risk.rules.RulesetService;
import io.riskstream.risk.shadow.ShadowReport;
import io.riskstream.risk.shadow.ShadowReportService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shadow")
public class ShadowController {

    private final ShadowReportService reports;
    private final RulesetService rulesets;

    public ShadowController(ShadowReportService reports, RulesetService rulesets) {
        this.reports = reports;
        this.rulesets = rulesets;
    }

    /** Comparison for the given candidate version, or for the current shadow ruleset. */
    @GetMapping("/report")
    public ResponseEntity<ShadowReport> report(@RequestParam(required = false) Integer version) {
        Integer v = version != null ? version : rulesets.current().shadow().map(Ruleset::version).orElse(null);
        return v == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(reports.report(v));
    }
}
