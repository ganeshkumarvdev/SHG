package org.shg.repayments.api;

import java.net.URI;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.repayments.domain.RepaymentFacts;
import org.shg.repayments.service.RepaymentDraftService;
import org.shg.shared.api.PageResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1")
public class RepaymentDraftController {
    public record Create(@NotNull @Valid RepaymentFacts facts, @NotBlank @Size(max=1000) String reason) { }
    public record Revise(@NotNull @Valid RepaymentFacts facts, @NotNull @Min(0) Long expectedVersion,
                         @NotBlank @Size(max=1000) String reason) { }
    public record Cancel(@NotNull @Min(0) Long expectedVersion, @NotBlank @Size(max=1000) String reason) { }
    private final RepaymentDraftService drafts;
    public RepaymentDraftController(RepaymentDraftService drafts) { this.drafts = drafts; }
    @PostMapping("/loans/{loan}/repayment-drafts") ResponseEntity<RepaymentDraftResponse.Changed> create(@PathVariable UUID loan,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Create body) {
        var result = drafts.create(loan, key, body);
        return ResponseEntity.created(URI.create("/api/v1/repayment-drafts/" + result.draftId())).body(result);
    }
    @GetMapping("/repayment-drafts") PageResponse<RepaymentDraftResponse> list(@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return drafts.list(null, page, size); }
    @GetMapping("/loans/{loan}/repayment-drafts") PageResponse<RepaymentDraftResponse> byLoan(@PathVariable UUID loan,
            @RequestParam(defaultValue="0") @Min(0) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return drafts.list(loan, page, size); }
    @GetMapping("/repayment-drafts/{id}") RepaymentDraftResponse get(@PathVariable UUID id) { return drafts.get(id); }
    @PostMapping("/repayment-drafts/{id}/revisions") ResponseEntity<RepaymentDraftResponse.Changed> revise(@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Revise body) {
        var result = drafts.revise(id, key, body);
        return ResponseEntity.created(URI.create("/api/v1/repayment-drafts/" + id + "/revisions/" + result.revisionId())).body(result);
    }
    @GetMapping("/repayment-drafts/{id}/revisions") PageResponse<RepaymentDraftResponse.Revision> revisions(@PathVariable UUID id,
            @RequestParam(defaultValue="0") @Min(0) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return drafts.revisions(id, page, size); }
    @GetMapping("/repayment-drafts/{id}/revisions/{revision}") RepaymentDraftResponse.Revision revision(@PathVariable UUID id, @PathVariable UUID revision) { return drafts.revision(id, revision); }
    @PostMapping("/repayment-drafts/{id}/cancellation") RepaymentDraftResponse.Changed cancel(@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Cancel body) { return drafts.cancel(id, key, body); }
}
