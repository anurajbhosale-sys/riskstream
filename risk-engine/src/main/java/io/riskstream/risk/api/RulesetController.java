package io.riskstream.risk.api;

import io.riskstream.risk.rules.RuleDefinition;
import io.riskstream.risk.rules.RuleType;
import io.riskstream.risk.rules.RulesetService;
import io.riskstream.risk.rules.StoredRuleset;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rulesets")
public class RulesetController {

    private final RulesetService rulesets;

    public RulesetController(RulesetService rulesets) {
        this.rulesets = rulesets;
    }

    public record RuleRequest(@NotBlank String code, @NotNull RuleType type, int weight,
                              @NotNull Map<String, Object> params) {
    }

    public record CreateRulesetRequest(@NotBlank String name, int reviewThreshold, int declineThreshold,
                                       long degradedReviewAmountMinor, @NotEmpty List<@Valid RuleRequest> rules,
                                       String notes) {
    }

    @GetMapping
    public List<StoredRuleset> list() {
        return rulesets.list();
    }

    @GetMapping("/{version}")
    public ResponseEntity<StoredRuleset> get(@PathVariable int version) {
        return ResponseEntity.of(rulesets.get(version));
    }

    @PostMapping
    public ResponseEntity<StoredRuleset> create(@Valid @RequestBody CreateRulesetRequest req,
                                                @AuthenticationPrincipal Jwt user) {
        List<RuleDefinition> rules = req.rules().stream()
                .map(r -> new RuleDefinition(r.code(), r.type(), r.weight(), r.params())).toList();
        StoredRuleset created = rulesets.create(req.name(), req.reviewThreshold(), req.declineThreshold(),
                req.degradedReviewAmountMinor(), rules, user.getSubject(), req.notes());
        return ResponseEntity.created(URI.create("/api/rulesets/" + created.ruleset().version())).body(created);
    }

    @PostMapping("/{version}/activate")
    public StoredRuleset activate(@PathVariable int version) {
        return rulesets.activate(version);
    }

    @PostMapping("/{version}/shadow")
    public StoredRuleset shadow(@PathVariable int version) {
        return rulesets.shadow(version);
    }

    @DeleteMapping("/shadow")
    public ResponseEntity<Void> stopShadow() {
        rulesets.stopShadow();
        return ResponseEntity.noContent().build();
    }
}
