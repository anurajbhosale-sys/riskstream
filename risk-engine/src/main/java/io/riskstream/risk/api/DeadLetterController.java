package io.riskstream.risk.api;

import io.riskstream.risk.messaging.DeadLetter;
import io.riskstream.risk.messaging.DeadLetterService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/dead-letters")
public class DeadLetterController {

    private final DeadLetterService service;

    public DeadLetterController(DeadLetterService service) {
        this.service = service;
    }

    @GetMapping
    public List<DeadLetter> list(@RequestParam(defaultValue = "false") boolean pendingOnly,
                                 @RequestParam(defaultValue = "100") int limit) {
        return service.list(pendingOnly, Math.clamp(limit, 1, 1000));
    }

    public record ReplayRequest(List<Long> ids, Integer limit) {
    }

    /** Body {@code {"ids":[1,2]}} replays those; an empty body replays all pending (up to limit). */
    @PostMapping("/replay")
    public DeadLetterService.ReplayResult replay(@RequestBody(required = false) ReplayRequest req) {
        List<Long> ids = req == null ? List.of() : req.ids();
        int limit = req == null || req.limit() == null ? 500 : Math.clamp(req.limit(), 1, 5000);
        return service.replay(ids, limit);
    }
}
