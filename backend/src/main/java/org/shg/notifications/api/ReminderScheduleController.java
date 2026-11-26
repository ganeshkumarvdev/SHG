package org.shg.notifications.api;

import java.time.Instant;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.notifications.service.ReminderScheduleService;
import org.shg.shared.api.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/loans/{loan}")
public class ReminderScheduleController {
    public enum Category { INSTALLMENTS, PAYMENT_REVIEW }
    public record Body(@NotNull @Min(0) Integer expectedRevision,@NotNull Boolean enabled,
            @NotNull @Min(1) Integer policyRevision,@NotNull @Min(1) @Max(1440) Integer pollMinutes,@NotBlank @Size(max=1000) String reason) { }
    public record Schedule(UUID id,UUID loanId,UUID recipientId,Category category,int revision,boolean enabled,int policyRevision,int pollMinutes,
            UUID configuredBy,long authorizationVersion,Instant configuredAt) { }
    public record Attempt(UUID id,UUID scheduleRevisionId,Instant attemptedAt,String status,UUID runId) { }
    private final ReminderScheduleService service;
    public ReminderScheduleController(ReminderScheduleService service) { this.service=service; }
    @PostMapping("/reminder-schedules/{recipient}/{category}") @ResponseStatus(HttpStatus.CREATED)
    Schedule configure(@PathVariable UUID loan,@PathVariable UUID recipient,@PathVariable Category category,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Body body) {
        return service.configure(loan,recipient,category,key,body);
    }
    @GetMapping("/reminder-schedules") PageResponse<Schedule> list(@PathVariable UUID loan,@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.list(loan,null,null,page,size); }
    @GetMapping("/reminder-schedules/{recipient}/{category}/revisions") PageResponse<Schedule> history(@PathVariable UUID loan,@PathVariable UUID recipient,@PathVariable Category category,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.list(loan,recipient,category,page,size); }
    @GetMapping("/reminder-schedule-attempts") PageResponse<Attempt> attempts(@PathVariable UUID loan,@RequestParam(defaultValue="0") @Min(0) int page,
            @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.attempts(loan,page,size); }
}
