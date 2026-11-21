package org.shg.verification.api;

import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.submissions.api.SubmissionResponse.Changed;
import org.shg.verification.service.PaymentVerificationService;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/repayment-submissions/{id}/verification-decisions")
public class PaymentVerificationController {
    public enum Verdict { VERIFIED,RETURNED_FOR_CORRECTION,REJECTED }
    public record Review(@NotNull Verdict verdict,@NotNull @Min(0) Long expectedVersion,@NotBlank @Size(max=1000) String reason) { }
    private final PaymentVerificationService verification;
    public PaymentVerificationController(PaymentVerificationService verification) { this.verification=verification; }
    @PostMapping Changed decide(@PathVariable UUID id,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Review body) {
        return verification.review(id,key,body);
    }
}
