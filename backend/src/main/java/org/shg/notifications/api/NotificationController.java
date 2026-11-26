package org.shg.notifications.api;

import java.time.*;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.notifications.service.NotificationService;
import org.shg.shared.api.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1")
public class NotificationController {
    public record PolicyBody(@NotNull @Min(0) Integer expectedRevision,@NotNull Boolean enabled,
            @NotNull @Min(1) @Max(8760) Integer intervalHours,@NotNull @Min(0) @Max(365) Integer upcomingDays,
            LocalTime quietStart,LocalTime quietEnd,@NotBlank @Size(max=1000) String reason) { }
    public record Policy(UUID loanId,int revision,boolean enabled,int intervalHours,int upcomingDays,
            LocalTime quietStart,LocalTime quietEnd,String timeZone) { }
    public record RunBody(@NotNull @Min(1) Integer expectedPolicyRevision,@NotNull UUID recipientId,@NotBlank @Size(max=1000) String reason) { }
    public record Run(UUID id,UUID loanId,int policyRevision,UUID recipientId,String status,int deliveredCount,UUID initiatedBy,Instant initiatedAt) { }
    public record Notice(UUID id,UUID loanId,UUID installmentId,String kind,LocalDate dueDate,String unpaidAmountAtDelivery,
            Instant createdAt,Instant readAt,UUID submissionId) { }
    public record Dashboard(long unreadNotifications,String basis) { }
    public record Acknowledged(UUID notificationId) { }
    private final NotificationService service;
    public NotificationController(NotificationService service) { this.service=service; }
    @PostMapping("/loans/{loan}/reminder-policies") @ResponseStatus(HttpStatus.CREATED)
    Policy configure(@PathVariable UUID loan,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody PolicyBody body) { return service.configure(loan,key,body); }
    @GetMapping("/loans/{loan}/reminder-policy") Policy policy(@PathVariable UUID loan) { return service.policy(loan); }
    @PostMapping("/loans/{loan}/reminder-runs") @ResponseStatus(HttpStatus.CREATED)
    Run run(@PathVariable UUID loan,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody RunBody body) { return service.run(loan,key,body); }
    @PostMapping("/loans/{loan}/payment-reminder-runs") @ResponseStatus(HttpStatus.CREATED)
    Run paymentRun(@PathVariable UUID loan,@RequestHeader("Idempotency-Key") String key,@Valid @RequestBody RunBody body) { return service.paymentRun(loan,key,body); }
    @GetMapping("/loans/{loan}/reminder-runs") PageResponse<Run> history(@PathVariable UUID loan,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.history(loan,page,size); }
    @GetMapping("/notifications") PageResponse<Notice> inbox(@RequestParam(defaultValue="false") boolean unreadOnly,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return service.inbox(unreadOnly,page,size); }
    @GetMapping("/dashboard/notification-summary") Dashboard dashboard() { return service.dashboard(); }
    @PostMapping("/notifications/{id}/read") Acknowledged acknowledge(@PathVariable UUID id,@RequestHeader("Idempotency-Key") String key) { return service.acknowledge(id,key); }
}
