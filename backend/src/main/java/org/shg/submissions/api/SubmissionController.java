package org.shg.submissions.api;

import java.net.URI;
import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.shared.api.PageResponse;
import org.shg.submissions.service.SubmissionService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1")
public class SubmissionController {
    public enum Status { SUBMITTED,VERIFIED,RETURNED_FOR_CORRECTION,REJECTED,APPROVED,REVERSED }
    public record Submit(@NotNull @Min(0) Long expectedVersion,@NotEmpty @Size(max=10) List<@NotNull UUID> evidenceIds,
                         @NotBlank @Size(max=1000) String reason) { }
    private final SubmissionService submissions;
    public SubmissionController(SubmissionService submissions) { this.submissions=submissions; }
    @PostMapping("/repayment-drafts/{draft}/submissions") ResponseEntity<SubmissionResponse.Changed> submit(@PathVariable UUID draft,
            @RequestHeader("Idempotency-Key") String key,@Valid @RequestBody Submit body) {
        var result=submissions.submit(draft,key,body); return ResponseEntity.created(URI.create("/api/v1/repayment-submissions/"+result.submissionId())).body(result);
    }
    @GetMapping("/repayment-submissions/{id}") SubmissionResponse get(@PathVariable UUID id) { return submissions.get(id); }
    @GetMapping("/repayment-submissions") PageResponse<SubmissionResponse> list(@RequestParam(required=false) Status status,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return submissions.list(null,status==null?null:status.name(),page,size);
    }
    @GetMapping("/repayment-drafts/{draft}/submissions") PageResponse<SubmissionResponse> history(@PathVariable UUID draft,
            @RequestParam(defaultValue="0") @Min(0) int page,@RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return submissions.list(draft,null,page,size);
    }
}
