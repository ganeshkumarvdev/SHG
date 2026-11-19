package org.shg.members.api;

import java.time.LocalDate;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.members.domain.Member.Status;
import org.shg.members.service.MemberService;
import org.shg.shared.api.PageResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class MemberController {
    public record Register(@NotBlank @Size(max = 200) String name,
            @Size(max = 30) String mobile, @Size(max = 30) String alternateMobile,
            @Size(max = 1000) String address, UUID villageId, @NotNull LocalDate startDate, LocalDate endDate,
            @NotBlank @Size(max = 1000) String reason) {
        @Override public String toString() { return "Register[personal-data-redacted]"; }
    }
    public record Join(@NotNull UUID memberId, @NotNull LocalDate startDate, LocalDate endDate,
                       @NotBlank @Size(max = 1000) String reason) { }
    public record Profile(@NotBlank @Size(max = 200) String name, @NotNull Status status,
                          @Min(0) long expectedVersion, @NotBlank @Size(max = 1000) String reason) { }
    public record ContactUpdate(@Size(max = 30) String mobile, @Size(max = 30) String alternateMobile,
            @Size(max = 1000) String address, UUID villageId, @Min(0) long expectedVersion,
            @NotBlank @Size(max = 1000) String reason) {
        @Override public String toString() { return "ContactUpdate[personal-data-redacted]"; }
    }
    public record Exit(@NotNull LocalDate endDate, @Min(0) long expectedVersion, @NotBlank @Size(max = 1000) String reason) { }
    private final MemberService members;
    public MemberController(MemberService members) { this.members = members; }
    @GetMapping("/members") PageResponse<MemberResponse> list(@RequestParam(required = false) UUID groupId,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return members.list(groupId, search, page, size);
    }
    @GetMapping("/members/{id}") MemberResponse get(@PathVariable UUID id) { return members.get(id); }
    @GetMapping("/members/{id}/memberships") PageResponse<MembershipResponse> history(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return members.history(id, null, page, size);
    }
    @GetMapping("/groups/{id}/members") PageResponse<MemberResponse> roster(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return members.list(id, "", page, size);
    }
    @GetMapping("/groups/{id}/memberships") PageResponse<MembershipResponse> groupHistory(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return members.history(null, id, page, size);
    }
    @PostMapping("/groups/{id}/members") ResponseEntity<MemberService.Created> register(@PathVariable UUID id, @Valid @RequestBody Register request) {
        var result = members.register(id, request.name(), request.mobile(), request.alternateMobile(), request.address(), request.villageId(),
                request.startDate(), request.endDate(), request.reason());
        return ResponseEntity.created(java.net.URI.create("/api/v1/members/" + result.memberId())).body(result);
    }
    @PostMapping("/groups/{id}/memberships") ResponseEntity<MemberService.Created> join(@PathVariable UUID id, @Valid @RequestBody Join request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(members.join(id, request.memberId(), request.startDate(), request.endDate(), request.reason()));
    }
    @PatchMapping("/members/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    void profile(@PathVariable UUID id, @Valid @RequestBody Profile request) {
        members.profile(id, request.name(), request.status(), request.expectedVersion(), request.reason());
    }
    @PutMapping("/members/{id}/contacts") @ResponseStatus(HttpStatus.NO_CONTENT)
    void contacts(@PathVariable UUID id, @Valid @RequestBody ContactUpdate request) {
        members.contacts(id, request.mobile(), request.alternateMobile(), request.address(), request.villageId(), request.expectedVersion(), request.reason());
    }
    @PostMapping("/groups/{id}/memberships/{membershipId}/exit") @ResponseStatus(HttpStatus.NO_CONTENT)
    void exit(@PathVariable UUID id, @PathVariable UUID membershipId, @Valid @RequestBody Exit request) {
        members.exit(id, membershipId, request.endDate(), request.expectedVersion(), request.reason());
    }
}
