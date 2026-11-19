package org.shg.schedules.api;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.loans.api.LoanResponse.Captured;
import org.shg.schedules.domain.Installment;
import org.shg.schedules.service.ScheduleService;
import org.shg.shared.api.PageResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/loans/{loan}/schedule-versions")
public class ScheduleController {
    public record Capture(@NotNull UUID termsVersionId, @NotNull LocalDate effectiveFrom,
            @NotBlank @Size(max=200) String sourceReference, @NotNull @Min(0) Long expectedVersion,
            @NotEmpty @Size(max=1000) List<@NotNull @Valid Installment> installments,
            @NotBlank @Size(max=1000) String reason) { }
    public record Summary(UUID id, UUID termsVersionId, int revision, LocalDate effectiveFrom,
                          String sourceReference, String captureState, long installmentCount, String totalScheduledAmount) { }
    private final ScheduleService schedules;
    public ScheduleController(ScheduleService schedules) { this.schedules = schedules; }
    @PostMapping ResponseEntity<Captured> capture(@PathVariable UUID loan, @RequestHeader("Idempotency-Key") String key,
                                                @Valid @RequestBody Capture body) {
        var result = schedules.capture(loan, key, body);
        return ResponseEntity.created(URI.create("/api/v1/loans/" + loan + "/schedule-versions/" + result.versionId())).body(result);
    }
    @GetMapping PageResponse<Summary> list(@PathVariable UUID loan, @RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return schedules.list(loan, page, size); }
    @GetMapping("/{id}") Summary get(@PathVariable UUID loan, @PathVariable UUID id) { return schedules.get(loan, id); }
    @GetMapping("/{id}/installments") PageResponse<Installment> installments(@PathVariable UUID loan, @PathVariable UUID id,
            @RequestParam(defaultValue="0") @Min(0) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return schedules.installments(loan, id, page, size);
    }
}
