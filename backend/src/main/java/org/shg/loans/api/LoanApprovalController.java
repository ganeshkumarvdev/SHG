package org.shg.loans.api;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.loans.domain.AllocationMode;
import org.shg.loans.service.LoanApprovalService;
import org.shg.shared.api.PageResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/loans/{loan}")
public class LoanApprovalController {
    public record Select(@NotNull AllocationMode mode,@NotNull @Min(0) Long expectedVersion,
                         @NotBlank @Size(max=1000) String reason) { }
    public record Approve(@NotNull UUID termsVersionId,@NotNull UUID scheduleVersionId,@NotNull UUID allocationSettingId,
                          @NotNull @Min(0) Long expectedVersion,@NotBlank @Size(max=1000) String reason) { }
    public record Setting(UUID id,UUID loanId,int revision,AllocationMode mode,String calculationStatus,
                           UUID selectedBy,Instant selectedAt,String reason) { }
    public record Selected(UUID settingId,UUID loanId,int revision,long loanVersion) { }
    public record Approval(UUID id,UUID loanId,UUID termsVersionId,UUID scheduleVersionId,UUID allocationSettingId,
                           long approvedLoanVersion,UUID approvedBy,Instant approvedAt,LocalDate approvalDate,String reason) { }
    public record Activated(UUID approvalId,UUID loanId,long loanVersion,String status) { }
    private final LoanApprovalService service;
    public LoanApprovalController(LoanApprovalService service) { this.service=service; }
    @PostMapping("/allocation-settings") ResponseEntity<Selected> select(@PathVariable UUID loan,@RequestHeader("Idempotency-Key") String key,
                                                                        @Valid @RequestBody Select body) {
        var result=service.select(loan,key,body);
        return ResponseEntity.created(URI.create("/api/v1/loans/"+loan+"/allocation-settings")).body(result);
    }
    @GetMapping("/allocation-settings") PageResponse<Setting> settings(@PathVariable UUID loan,@RequestParam(defaultValue="0") @Min(0) int page,
                    @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.settings(loan,page,size); }
    @PostMapping("/approvals") ResponseEntity<Activated> approve(@PathVariable UUID loan,@RequestHeader("Idempotency-Key") String key,
                                                               @Valid @RequestBody Approve body) {
        var result=service.approve(loan,key,body);
        return ResponseEntity.created(URI.create("/api/v1/loans/"+loan+"/approval")).body(result);
    }
    @GetMapping("/approval") Approval approval(@PathVariable UUID loan) { return service.approval(loan); }
}
