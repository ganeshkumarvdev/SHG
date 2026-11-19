package org.shg.groups.api;

import java.time.LocalDate;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.groups.domain.ShgGroup.Status;
import org.shg.groups.service.GroupService;
import org.shg.shared.api.PageResponse;
import org.shg.roles.contract.GroupStaffDirectory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/groups")
public class GroupController {
    public record Create(@NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]{1,59}") String code,
                         @NotBlank @Size(max = 200) String name, @Size(max = 150) String registrationReference,
                         LocalDate formationDate, @NotNull UUID villageId, @NotBlank @Size(max = 1000) String reason) { }
    public record Update(@NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]{1,59}") String code,
                         @NotBlank @Size(max = 200) String name, @Size(max = 150) String registrationReference,
                         LocalDate formationDate, @NotNull UUID villageId, @Min(0) long expectedVersion,
                         @NotBlank @Size(max = 1000) String reason) { }
    public record StatusChange(@NotNull Status status, @Min(0) long expectedVersion, @NotBlank @Size(max = 1000) String reason) { }
    private final GroupService groups;
    public GroupController(GroupService groups) { this.groups = groups; }
    @GetMapping PageResponse<GroupResponse> list(@RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return groups.list(search, page, size);
    }
    @GetMapping("/{id}") GroupResponse get(@PathVariable UUID id) { return groups.get(id); }
    @GetMapping("/{id}/staff") PageResponse<GroupStaffDirectory.Staff> staff(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return groups.staff(id, page, size);
    }
    @PostMapping ResponseEntity<GroupResponse> create(@Valid @RequestBody Create request) {
        var group = groups.create(request.code(), request.name(), request.registrationReference(), request.formationDate(), request.villageId(), request.reason());
        return ResponseEntity.created(java.net.URI.create("/api/v1/groups/" + group.id())).body(group);
    }
    @PatchMapping("/{id}") GroupResponse update(@PathVariable UUID id, @Valid @RequestBody Update request) {
        return groups.update(id, request.code(), request.name(), request.registrationReference(), request.formationDate(), request.villageId(), request.expectedVersion(), request.reason());
    }
    @PostMapping("/{id}/status-changes") GroupResponse status(@PathVariable UUID id, @Valid @RequestBody StatusChange request) {
        return groups.status(id, request.status(), request.expectedVersion(), request.reason());
    }
}
