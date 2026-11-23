package org.shg.ledger.api;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import jakarta.validation.constraints.*;
import org.shg.ledger.service.LedgerService;
import org.shg.shared.api.PageResponse;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1")
public class LedgerController {
    public record Entry(UUID id,String side,String account,UUID installmentId,MoneyAmount amount) { }
    public record Batch(UUID id,UUID approvalId,UUID loanId,String currency,MoneyAmount receiptAmount,UUID postedBy,Instant postedAt,List<Entry> entries,String financialEffect,UUID reversalBatchId) { }
    public record Summary(UUID loanId,UUID scheduleVersionId,String scheduledTotal,String postedReceiptTotal,String appliedTotal,String unappliedTotal,
                          String scheduledUnpaidTotal,LocalDate asOfDate,String balanceBasis,boolean bankReconciled,String reversedReceiptTotal,String netReceiptTotal) { }
    public record Installment(UUID id,int installmentNumber,LocalDate dueDate,MoneyAmount scheduledTotal,MoneyAmount appliedAmount,MoneyAmount unpaidAmount,String state) { }
    private final LedgerService service;
    public LedgerController(LedgerService service) { this.service=service; }
    @GetMapping("/repayment-submissions/{submission}/ledger") Batch batch(@PathVariable UUID submission) { return service.batch(submission); }
    @GetMapping("/loans/{loan}/financial-summary") Summary summary(@PathVariable UUID loan) { return service.summary(loan); }
    @GetMapping("/loans/{loan}/financial-installments") PageResponse<Installment> installments(@PathVariable UUID loan,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.installments(loan,page,size); }
}
