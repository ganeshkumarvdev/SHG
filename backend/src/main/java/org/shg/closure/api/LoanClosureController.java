package org.shg.closure.api;

import java.time.*;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.closure.service.LoanClosureService;
import org.shg.shared.api.PageResponse;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/loans/{loan}")
public class LoanClosureController {
    public enum VerificationVerdict { VERIFIED, REJECTED }
    public enum Verdict { APPROVED, REJECTED }
    public record Request(@NotNull @Min(0) Integer expectedRequestRevision,@NotNull @Min(0) Long expectedLoanVersion,
            @NotBlank @Size(max=200) String bankClosureReference,@NotNull LocalDate bankClosureDate,@NotNull MoneyAmount bankOutstandingAmount,
            @NotBlank @Size(max=1000) String reason) { }
    public record Verify(@NotNull @Min(1) Integer expectedRequestRevision,@NotNull VerificationVerdict verdict,
            @NotNull Boolean bankZeroBalanceConfirmed,@NotNull Boolean allChargesSettled,@NotNull Boolean bankStatementReconciled,
            @NotNull @Size(max=10) List<@NotNull UUID> evidenceIds,@NotBlank @Size(max=1000) String reason) { }
    public record Decide(@NotNull @Min(1) Integer expectedRequestRevision,@NotNull Verdict verdict,
            @NotNull Boolean bankZeroBalanceConfirmed,@NotNull Boolean allChargesSettled,@NotNull Boolean bankStatementReconciled,@NotBlank @Size(max=1000) String reason) { }
    public record Eligibility(UUID loanId,long loanVersion,String loanStatus,List<String> blockers,String financialHash,LocalDate asOfDate) { }
    public record Requested(UUID requestId,UUID loanId,int revision,String status) { }
    public record Changed(UUID eventId,UUID requestId,String status,String loanStatus) { }
    public record Proof(UUID id,String hash) { }
    public record View(UUID requestId,UUID loanId,int revision,long loanVersion,String financialHash,String bankClosureReference,LocalDate bankClosureDate,
            MoneyAmount bankOutstandingAmount,UUID requestedBy,Instant requestedAt,String reason,String status,UUID verificationId,UUID verifiedBy,
            Instant verifiedAt,String verificationReason,UUID decisionId,UUID decidedBy,Instant decidedAt,String decisionReason,List<Proof> evidence) { }
    private final LoanClosureService service;
    public LoanClosureController(LoanClosureService service) { this.service=service; }
    @GetMapping("/closure-eligibility") Eligibility eligibility(@PathVariable UUID loan) { return service.eligibility(loan); }
    @PostMapping("/closure-requests") @ResponseStatus(HttpStatus.CREATED)
    Requested request(@PathVariable UUID loan,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Request body) { return service.request(loan,key,body); }
    @GetMapping("/closure-requests") PageResponse<View> history(@PathVariable UUID loan,@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.history(loan,page,size); }
    @GetMapping("/closure-requests/{request}") View get(@PathVariable UUID loan,@PathVariable UUID request) { return service.get(loan,request); }
    @PostMapping("/closure-requests/{request}/verification-decisions") @ResponseStatus(HttpStatus.CREATED)
    Changed verify(@PathVariable UUID loan,@PathVariable UUID request,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Verify body) { return service.verify(loan,request,key,body); }
    @PostMapping("/closure-requests/{request}/approval-decisions") @ResponseStatus(HttpStatus.CREATED)
    Changed decide(@PathVariable UUID loan,@PathVariable UUID request,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Decide body) { return service.decide(loan,request,key,body); }
}
