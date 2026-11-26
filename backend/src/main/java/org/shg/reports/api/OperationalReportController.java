package org.shg.reports.api;

import java.time.LocalDate;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.reports.service.OperationalReportService;
import org.shg.shared.api.PageResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1")
public class OperationalReportController {
    public enum GroupState { DRAFT, ACTIVE, INACTIVE, CLOSURE_PENDING, CLOSED }
    public enum LoanState { DRAFT, ACTIVE, SETTLED, CLOSED }
    public enum PaymentState { SUBMITTED, VERIFIED, RETURNED_FOR_CORRECTION, REJECTED, APPROVED, REVERSED }
    public record Filters(UUID geographyId,UUID groupId,UUID assignedUserId,GroupState groupStatus,LoanState loanStatus,
            @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,@DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to,Boolean overdueOnly) { }
    public record ExportBody(@NotNull @Valid Filters filters,PaymentState paymentStatus,@NotBlank @Size(max=1000) String reason) { }
    public record LoanRow(UUID loanId,UUID groupId,String groupCode,String groupName,UUID villageId,String groupStatus,String loanStatus,
            String bankName,LocalDate registeredDate,boolean approvedSchedule,String sanctionedAmount,String disbursedAmount,String scheduledTotal,
            String appliedTotal,String scheduledUnpaidTotal,String overdueScheduledTotal,LocalDate nextUnpaidDueDate,
            String grossPostedReceiptTotal,String reversedReceiptTotal,String netPostedReceiptTotal,LocalDate asOfDate,String balanceBasis,boolean bankBalanceCertified) { }
    public record PaymentRow(UUID submissionId,UUID loanId,UUID groupId,String groupCode,String groupName,LocalDate paymentDate,String submittedAmount,
            String status,boolean currentSubmission,boolean currentlyEffectivePosted,LocalDate asOfDate) { }
    public record Summary(LocalDate asOfDate,long groups,long activeGroups,long loans,long activeLoans,long approvedLoans,long loansWithoutApprovedSchedule,
            long groupsWithOverdueInstallments,long pendingVerification,long pendingApproval,long returnedForCorrection,
            String approvedSanctionedTotal,String approvedDisbursedTotal,String approvedScheduledUnpaidTotal,String approvedOverdueScheduledTotal,
            String grossPostedReceiptTotal,String reversedReceiptTotal,String netPostedReceiptTotal,String balanceBasis,boolean bankBalanceCertified) { }
    private final OperationalReportService service;
    public OperationalReportController(OperationalReportService service) { this.service=service; }
    @GetMapping("/dashboard/operations") Summary summary(@Valid @ModelAttribute Filters filters) { return service.summary(filters); }
    @GetMapping("/reports/loans") PageResponse<LoanRow> loans(@Valid @ModelAttribute Filters filters,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.loans(filters,page,size); }
    @GetMapping("/reports/payments") PageResponse<PaymentRow> payments(@Valid @ModelAttribute Filters filters,@RequestParam(required=false) PaymentState paymentStatus,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.payments(filters,paymentStatus,page,size); }
    @PostMapping("/reports/loans/exports") ResponseEntity<byte[]> exportLoans(@Valid @RequestBody ExportBody body) { return response(service.exportLoans(body),"loan-report.csv"); }
    @PostMapping("/reports/payments/exports") ResponseEntity<byte[]> exportPayments(@Valid @RequestBody ExportBody body) { return response(service.exportPayments(body),"payment-report.csv"); }
    private ResponseEntity<byte[]> response(byte[] bytes,String name) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(new MediaType("text","csv",java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(name).build().toString()).header("X-Content-Type-Options","nosniff").body(bytes);
    }
}
