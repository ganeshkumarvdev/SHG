package org.shg.reversals.api;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.reversals.service.ReversalService;
import org.shg.shared.api.PageResponse;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/repayment-submissions/{submission}/reversal-requests")
public class ReversalController {
    public enum Verdict { APPROVED,REJECTED }
    public record Request(@NotNull UUID originalBatchId,@NotNull @Min(0) Integer expectedRequestRevision,
                          @NotBlank @Size(max=200) String bankEvidenceReference,@NotBlank @Size(max=1000) String reason) { }
    public record Decide(@NotNull Verdict verdict,@NotNull @Min(1) Integer expectedRequestRevision,
                         @NotNull @Size(max=10) List<@NotNull UUID> evidenceIds,@NotNull Boolean bankReversalConfirmed,
                         @NotBlank @Size(max=1000) String reason) { }
    public record Requested(UUID requestId,UUID submissionId,int revision,String status) { }
    public record Changed(UUID decisionId,UUID requestId,String status,UUID reversalBatchId) { }
    public record Decision(UUID id,String verdict,UUID decidedBy,Instant decidedAt,boolean bankReversalConfirmed,String reason) { }
    public record View(UUID id,UUID submissionId,UUID originalBatchId,UUID loanId,int revision,UUID requestedBy,Instant requestedAt,
                       String bankEvidenceReference,String reason,String status,Decision decision) { }
    public record CounterEntry(UUID id,UUID originalEntryId,String side,String account,UUID installmentId,MoneyAmount amount) { }
    public record CounterLedger(UUID id,UUID originalBatchId,MoneyAmount amount,UUID postedBy,Instant postedAt,List<CounterEntry> entries) { }
    private final ReversalService service;
    public ReversalController(ReversalService service) { this.service=service; }
    @PostMapping ResponseEntity<Requested> request(@PathVariable UUID submission,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Request body) {
        var result=service.request(submission,key,body);return ResponseEntity.created(URI.create("/api/v1/repayment-submissions/"+submission+"/reversal-requests/"+result.requestId())).body(result);
    }
    @GetMapping PageResponse<View> history(@PathVariable UUID submission,@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.history(submission,page,size); }
    @GetMapping("/{request}") View get(@PathVariable UUID submission,@PathVariable UUID request) { return service.get(submission,request); }
    @PostMapping("/{request}/decisions") ResponseEntity<Changed> decide(@PathVariable UUID submission,@PathVariable UUID request,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Decide body) {
        return ResponseEntity.created(URI.create("/api/v1/repayment-submissions/"+submission+"/reversal-requests/"+request)).body(service.decide(submission,request,key,body));
    }
    @GetMapping("/{request}/ledger") CounterLedger ledger(@PathVariable UUID submission,@PathVariable UUID request) { return service.ledger(submission,request); }
}
