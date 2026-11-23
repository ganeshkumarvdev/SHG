package org.shg.reconciliation.api;

import java.net.URI;
import java.time.*;
import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.reconciliation.domain.BankStatementCsv;
import org.shg.reconciliation.service.ReconciliationService;
import org.shg.shared.api.PageResponse;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController @RequestMapping("/api/v1/loans/{loan}")
public class ReconciliationController {
    public record ImportMeta(LocalDate periodFrom,LocalDate periodTo,int expectedImportRevision,String statementReference,boolean bankIdentityConfirmed,String reason) { }
    public record Conflict(int row,String code) { }
    public record Preview(UUID loanId,String schemaVersion,int currentImportRevision,int rows,int newTransactions,int duplicateTransactions,boolean canImport,List<Conflict> conflicts) { }
    public record Imported(UUID importId,UUID loanId,int revision,int rows,int newTransactions,int duplicateTransactions) { }
    public record Import(UUID id,UUID loanId,int revision,String schemaVersion,LocalDate periodFrom,LocalDate periodTo,String originalName,String sourceHash,
                         String statementReference,int rows,UUID importedBy,Instant importedAt,String reason) { }
    public record Transaction(UUID id,String transactionId,LocalDate bookingDate,LocalDate valueDate,String kind,MoneyAmount amount,String currency,String reference,UUID originalImportId,String status,int currentMatchRevision) { }
    public record StatementRow(int rowNumber,Transaction transaction) { }
    public record MatchBody(@NotNull UUID eventId,@NotNull @Min(0) Integer expectedMatchRevision,@NotNull Boolean bankEvidenceConfirmed,@NotBlank @Size(max=1000) String reason) { }
    public record UnmatchBody(@NotNull @Min(1) Integer expectedMatchRevision,@NotBlank @Size(max=1000) String reason) { }
    public record Matched(UUID matchId,UUID transactionId,int revision,String status) { }
    public record Unmatched(UUID unlinkId,UUID matchId,String status) { }
    public record Match(UUID id,UUID transactionId,UUID eventId,String kind,int revision,UUID matchedBy,Instant matchedAt,String reason,String status,UUID unlinkedBy,Instant unlinkedAt,String unlinkReason) { }
    public record Summary(UUID loanId,LocalDate from,LocalDate to,long bankTransactions,long unmatchedBankTransactions,long internalEvents,long unmatchedInternalEvents,
                          long timingDifferences,String bankNetMovement,String internalNetMovement,String periodMovementDifference,String status,boolean bankBalanceCertified) { }
    private final ReconciliationService service;
    public ReconciliationController(ReconciliationService service) { this.service=service; }
    @GetMapping("/bank-statement-template") ResponseEntity<String> template(@PathVariable UUID loan) {
        service.requireRead(loan);return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(new MediaType("text","csv",java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=loan-payments-v1.csv").header("X-Content-Type-Options","nosniff").body(BankStatementCsv.HEADER+"\r\n");
    }
    @PostMapping(value="/bank-statements",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<Imported> upload(@PathVariable UUID loan,@RequestPart("file") MultipartFile file,
            @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate periodFrom,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate periodTo,
            @RequestParam @Min(0) int expectedImportRevision,@RequestParam @NotBlank @Size(max=200) String statementReference,
            @RequestParam boolean bankIdentityConfirmed,@RequestParam @NotBlank @Size(max=1000) String reason,
            @RequestHeader("Idempotency-Key") String key) {
        var meta=new ImportMeta(periodFrom,periodTo,expectedImportRevision,statementReference,bankIdentityConfirmed,reason);
        var result=service.importStatement(loan,file,meta,key);return ResponseEntity.created(URI.create("/api/v1/loans/"+loan+"/bank-statements/"+result.importId())).body(result);
    }
    @PostMapping(value="/bank-statement-previews",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    Preview preview(@PathVariable UUID loan,@RequestPart("file") MultipartFile file,
            @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate periodFrom,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate periodTo,
            @RequestParam @Min(0) int expectedImportRevision,@RequestParam @NotBlank @Size(max=200) String statementReference,
            @RequestParam boolean bankIdentityConfirmed,@RequestParam @NotBlank @Size(max=1000) String reason) {
        return service.preview(loan,file,new ImportMeta(periodFrom,periodTo,expectedImportRevision,statementReference,bankIdentityConfirmed,reason));
    }
    @GetMapping("/bank-statements") PageResponse<Import> imports(@PathVariable UUID loan,@RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.imports(loan,page,size); }
    @GetMapping("/bank-statements/{id}") Import getImport(@PathVariable UUID loan,@PathVariable UUID id) { return service.getImport(loan,id); }
    @GetMapping("/bank-statements/{id}/rows") PageResponse<StatementRow> rows(@PathVariable UUID loan,@PathVariable UUID id,@RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.rows(loan,id,page,size); }
    @GetMapping("/bank-transactions") PageResponse<Transaction> transactions(@PathVariable UUID loan,@RequestParam(defaultValue="false") boolean unmatchedOnly,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.transactions(loan,unmatchedOnly,page,size); }
    @GetMapping("/bank-transactions/{transaction}/candidates") PageResponse<org.shg.ledger.contract.LedgerReconciliationDirectory.Candidate> candidates(@PathVariable UUID loan,@PathVariable UUID transaction,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.candidates(loan,transaction,page,size); }
    @PostMapping("/bank-transactions/{transaction}/matches") ResponseEntity<Matched> match(@PathVariable UUID loan,@PathVariable UUID transaction,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody MatchBody body) {
        var result=service.match(loan,transaction,key,body);return ResponseEntity.created(URI.create("/api/v1/loans/"+loan+"/bank-transactions/"+transaction+"/matches")).body(result);
    }
    @GetMapping("/bank-transactions/{transaction}/matches") PageResponse<Match> matches(@PathVariable UUID loan,@PathVariable UUID transaction,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.matches(loan,transaction,page,size); }
    @PostMapping("/bank-transactions/{transaction}/matches/{match}/unlinks") ResponseEntity<Unmatched> unlink(@PathVariable UUID loan,@PathVariable UUID transaction,@PathVariable UUID match,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody UnmatchBody body) { return ResponseEntity.status(201).body(service.unlink(loan,transaction,match,key,body)); }
    @GetMapping("/reconciliation-unmatched-events") PageResponse<org.shg.ledger.contract.LedgerReconciliationDirectory.Event> unmatchedEvents(@PathVariable UUID loan,
            @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.unmatchedEvents(loan,from,to,page,size); }
    @GetMapping("/reconciliation-summary") Summary summary(@PathVariable UUID loan,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to) { return service.summary(loan,from,to); }
}
