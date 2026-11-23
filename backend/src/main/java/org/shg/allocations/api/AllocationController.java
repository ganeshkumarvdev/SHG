package org.shg.allocations.api;

import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.allocations.service.AllocationService;
import org.shg.shared.api.PageResponse;
import org.shg.shared.financial.MoneyAmount;
import org.shg.schedules.contract.ScheduleAllocationDirectory.Installment;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/repayment-submissions/{submission}")
public class AllocationController {
    public record Line(@NotNull UUID installmentId,@NotNull MoneyAmount amount) { }
    public record Prepare(@NotNull @Min(0) Long expectedDraftVersion,@NotNull @Min(0) Integer expectedPlanRevision,
                          @NotNull @Size(max=1000) List<@NotNull @Valid Line> lines,@NotNull MoneyAmount unappliedAmount,
                          @NotNull Boolean advanceRequested,@NotBlank @Size(max=200) String bankSourceReference,
                          @NotBlank @Size(max=1000) String reason) { }
    public record Preview(UUID submissionId,UUID loanId,UUID loanApprovalId,UUID scheduleVersionId,UUID allocationSettingId,
                          UUID verificationId,long draftVersion,int currentPlanRevision,MoneyAmount receiptAmount,MoneyAmount allocatedAmount,
                          MoneyAmount unappliedAmount,boolean advanceRequested,String status,String balanceBasis,List<Proposed> lines) { }
    public record Proposed(UUID installmentId,int installmentNumber,LocalDate dueDate,MoneyAmount scheduledTotal,MoneyAmount amount,boolean advance) { }
    public record Prepared(UUID planId,UUID submissionId,int revision,String status) { }
    public record Plan(UUID id,UUID submissionId,UUID loanId,UUID revisionId,UUID verificationId,UUID loanApprovalId,UUID scheduleVersionId,
                       UUID allocationSettingId,int revision,MoneyAmount receiptAmount,MoneyAmount unappliedAmount,boolean advanceRequested,
                       UUID preparedBy,Instant preparedAt,String bankSourceReference,String reason,String status) { }
    public record Detail(Plan plan,List<Proposed> lines,String balanceBasis,String officialEffect) { }
    private final AllocationService service;
    public AllocationController(AllocationService service) { this.service=service; }
    @GetMapping("/allocation-installments") PageResponse<Installment> installments(@PathVariable UUID submission,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.installments(submission,page,size); }
    @PostMapping("/allocation-previews") Preview preview(@PathVariable UUID submission,@Valid @RequestBody Prepare body) { return service.preview(submission,body); }
    @PostMapping("/allocation-plans") ResponseEntity<Prepared> prepare(@PathVariable UUID submission,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Prepare body) {
        var result=service.prepare(submission,key,body);
        return ResponseEntity.created(URI.create("/api/v1/repayment-submissions/"+submission+"/allocation-plans/"+result.planId())).body(result);
    }
    @GetMapping("/allocation-plans") PageResponse<Plan> history(@PathVariable UUID submission,@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.history(submission,page,size); }
    @GetMapping("/allocation-plans/{plan}") Detail detail(@PathVariable UUID submission,@PathVariable UUID plan) { return service.detail(submission,plan); }
}
