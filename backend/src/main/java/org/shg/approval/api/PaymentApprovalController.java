package org.shg.approval.api;

import java.net.URI;
import java.time.Instant;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.approval.service.PaymentApprovalService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/repayment-submissions/{submission}")
public class PaymentApprovalController {
    public enum Verdict { APPROVED,RETURNED_FOR_CORRECTION,REJECTED }
    public record Decide(@NotNull Verdict verdict,UUID planId,@NotNull @Min(0) Long expectedDraftVersion,
                         @NotNull @Min(0) Integer expectedPlanRevision,@NotNull Boolean bankAllocationConfirmed,
                         @NotNull Boolean advanceApproved,@NotBlank @Size(max=1000) String reason) { }
    public record Changed(UUID approvalId,UUID submissionId,long draftVersion,String status,UUID ledgerBatchId) { }
    public record Decision(UUID id,UUID submissionId,UUID planId,String verdict,UUID decidedBy,Instant decidedAt,String reason,
                           boolean bankAllocationConfirmed,boolean advanceApproved) { }
    private final PaymentApprovalService service;
    public PaymentApprovalController(PaymentApprovalService service) { this.service=service; }
    @PostMapping("/approval-decisions") ResponseEntity<Changed> decide(@PathVariable UUID submission,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Decide body) {
        var result=service.decide(submission,key,body);return ResponseEntity.created(URI.create("/api/v1/repayment-submissions/"+submission+"/approval")).body(result);
    }
    @GetMapping("/approval") Decision get(@PathVariable UUID submission) { return service.get(submission); }
}
