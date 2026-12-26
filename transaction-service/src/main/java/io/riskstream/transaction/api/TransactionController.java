package io.riskstream.transaction.api;

import io.riskstream.transaction.domain.SubmissionResult;
import io.riskstream.transaction.domain.TransactionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@Validated
public class TransactionController {

    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    public static final String REPLAYED = "Idempotent-Replayed";

    private final TransactionService service;

    public TransactionController(TransactionService service) {
        this.service = service;
    }

    /**
     * 201 on first submission, 200 with {@code Idempotent-Replayed: true} for a retry with the same key and body,
     * 422 when the key was used with a different body.
     */
    @PostMapping("/transactions")
    public ResponseEntity<TransactionView> submit(
            @RequestHeader(IDEMPOTENCY_KEY) @Pattern(regexp = "[A-Za-z0-9_:.-]{1,128}") String idempotencyKey,
            @Valid @RequestBody SubmitTransactionRequest request,
            @AuthenticationPrincipal Jwt principal) {
        SubmissionResult result = service.submit(principal.getSubject(), idempotencyKey, request.toDomain());
        TransactionView view = TransactionView.of(result.transaction());
        return switch (result) {
            case SubmissionResult.Created c -> ResponseEntity
                    .created(URI.create("/api/transactions/" + view.transactionId())).body(view);
            case SubmissionResult.Replayed r -> ResponseEntity.ok().header(REPLAYED, "true").body(view);
        };
    }

    @GetMapping("/transactions/{id}")
    public ResponseEntity<TransactionView> get(@PathVariable UUID id) {
        return ResponseEntity.of(service.find(id).map(TransactionView::of));
    }

    @GetMapping("/accounts/{accountId}/transactions")
    public List<TransactionView> history(@PathVariable String accountId,
                                         @RequestParam(defaultValue = "50") int limit) {
        return service.history(accountId, limit).stream().map(TransactionView::of).toList();
    }
}
