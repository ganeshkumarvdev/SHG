package org.shg.followups.api;

import java.time.*;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.followups.service.FollowupService;
import org.shg.shared.api.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/loans/{loan}/followups")
public class FollowupController {
    public record Body(@NotNull @Min(0) Integer expectedRevision,
            @NotNull UUID assignedUserId, @NotNull LocalDate followupDate,
            @NotBlank @Size(max=100) String method, @NotBlank @Size(max=500) String outcome,
            @NotBlank @Size(max=2000) String remarks, LocalDate nextFollowupDate,
            @NotNull Boolean noPaymentReported, @NotBlank @Size(max=1000) String reason) { }
    public record Saved(UUID id, int revision) { }
    public record Entry(UUID id, UUID loanId, UUID groupId, int revision, UUID assignedUserId,
            LocalDate followupDate, String method, String outcome, String remarks, LocalDate nextFollowupDate,
            boolean noPaymentReported, UUID recordedBy, Instant recordedAt, String reason) { }
    private final FollowupService service;
    public FollowupController(FollowupService service) { this.service=service; }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    Saved create(@PathVariable UUID loan, @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody Body body) {
        return service.save(loan,null,key,body);
    }
    @PostMapping("/{id}/revisions") @ResponseStatus(HttpStatus.CREATED)
    Saved revise(@PathVariable UUID loan,@PathVariable UUID id,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Body body) {
        return service.save(loan,id,key,body);
    }
    @GetMapping PageResponse<Entry> list(@PathVariable UUID loan,@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.list(loan,null,page,size); }
    @GetMapping("/{id}/revisions") PageResponse<Entry> history(@PathVariable UUID loan,@PathVariable UUID id,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return service.list(loan,id,page,size);
    }
}
