package org.shg.loans.api;

import java.net.URI;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.loans.domain.BankTerms;
import org.shg.loans.service.LoanService;
import org.shg.shared.api.PageResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1")
public class LoanController {
    public record Register(@NotNull UUID branchId, @NotBlank @Size(max=80) String registrationReference,
            @NotNull @Valid BankTerms terms, @NotBlank @Size(max=1000) String reason,
            org.shg.loans.domain.AllocationMode allocationMode) { }
    public record Revise(@NotNull @Valid BankTerms terms, @NotNull @Min(0) Long expectedVersion,
                         @NotBlank @Size(max=1000) String reason) { }
    private final LoanService loans;
    public LoanController(LoanService loans) { this.loans = loans; }
    @GetMapping("/loans") PageResponse<LoanResponse> list(@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return loans.list(null, page, size); }
    @GetMapping("/groups/{group}/loans") PageResponse<LoanResponse> groupList(@PathVariable UUID group,
            @RequestParam(defaultValue="0") @Min(0) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return loans.list(group, page, size); }
    @GetMapping("/loans/{id}") LoanResponse get(@PathVariable UUID id) { return loans.get(id); }
    @PostMapping("/groups/{group}/loans") ResponseEntity<LoanResponse.Captured> register(@PathVariable UUID group,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Register body) {
        var captured = loans.register(group, key, body);
        return ResponseEntity.created(URI.create("/api/v1/loans/" + captured.loanId())).body(captured);
    }
    @PostMapping("/loans/{id}/term-versions") ResponseEntity<LoanResponse.Captured> revise(@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Revise body) {
        var captured = loans.revise(id, key, body);
        return ResponseEntity.created(URI.create("/api/v1/loans/" + id + "/term-versions/" + captured.versionId())).body(captured);
    }
    @GetMapping("/loans/{id}/term-versions") PageResponse<LoanResponse.TermResponse> terms(@PathVariable UUID id,
            @RequestParam(defaultValue="0") @Min(0) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return loans.terms(id, page, size); }
    @GetMapping("/loans/{id}/term-versions/{version}") LoanResponse.TermResponse term(@PathVariable UUID id, @PathVariable UUID version) { return loans.term(id, version); }
}
