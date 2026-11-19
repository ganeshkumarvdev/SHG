package org.shg.roles.api;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.shg.authorization.domain.Permission;
import org.shg.roles.service.RoleAdministrationService;
import org.shg.roles.service.RoleAdministrationService.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class RoleAdministrationController {
    public record CreateRole(@NotBlank @Pattern(regexp = "[A-Z][A-Z0-9_]{2,59}") String code,
                             @NotBlank @Size(max = 150) String name, @NotBlank @Size(max = 1000) String reason) { }
    public record PermissionChange(@NotNull @Size(max = 100) Set<@NotNull Permission> permissions,
                                   @Min(0) long expectedVersion, @NotBlank @Size(max = 1000) String reason) { }
    public record RoleChange(@NotBlank @Size(max = 150) String name, boolean enabled,
                             @Min(0) long expectedVersion, @NotBlank @Size(max = 1000) String reason) { }
    public record GrantRequest(@NotNull UUID roleId, @NotNull ScopeKind scopeKind, UUID scopeId,
                                Boolean includeDescendants, Instant validFrom, Instant validTo,
                                @NotBlank @Size(max = 1000) String reason) { }
    public record RevokeRequest(@NotBlank @Size(max = 1000) String reason) { }
    private final RoleAdministrationService roles;
    public RoleAdministrationController(RoleAdministrationService roles) { this.roles = roles; }
    @GetMapping("/roles") RolePage list(@RequestParam(defaultValue = "0") @Min(0) int page,
                                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) { return roles.roles(page, size); }
    @GetMapping("/permissions") List<String> permissions() { return roles.permissions(); }
    @GetMapping("/roles/{id}") RoleResponse get(@PathVariable UUID id) { return roles.get(id); }
    @PostMapping("/roles") ResponseEntity<RoleResponse> create(@Valid @RequestBody CreateRole request) {
        var role = roles.create(request.code(), request.name(), request.reason());
        return ResponseEntity.created(java.net.URI.create("/api/v1/roles/" + role.id())).body(role);
    }
    @PutMapping("/roles/{id}/permissions") RoleResponse permissions(@PathVariable UUID id, @Valid @RequestBody PermissionChange request) {
        return roles.replacePermissions(id, request.permissions(), request.expectedVersion(), request.reason());
    }
    @PatchMapping("/roles/{id}") RoleResponse update(@PathVariable UUID id, @Valid @RequestBody RoleChange request) {
        return roles.update(id, request.name(), request.enabled(), request.expectedVersion(), request.reason());
    }
    @PostMapping("/users/{id}/role-assignments") ResponseEntity<AssignmentResponse> assign(@PathVariable UUID id, @Valid @RequestBody GrantRequest request) {
        var result = roles.assign(id, request.roleId(), request.scopeKind(), request.scopeId(), Boolean.TRUE.equals(request.includeDescendants()),
                request.validFrom(), request.validTo(), request.reason());
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }
    @GetMapping("/users/{id}/role-assignments") AssignmentPage assignments(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) { return roles.assignments(id, page, size); }
    @PostMapping("/users/{id}/role-assignments/{assignmentId}/revocation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable UUID id, @PathVariable UUID assignmentId, @Valid @RequestBody RevokeRequest request) {
        roles.revoke(id, assignmentId, request.reason());
    }
}
