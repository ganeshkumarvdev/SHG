package org.shg.banking.api;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.shg.banking.service.BankService;
import org.shg.shared.api.PageResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1")
public class BankController {
    public record CreateBank(@NotBlank @Pattern(regexp="[A-Za-z0-9][A-Za-z0-9_-]{1,59}") String code,
                             @NotBlank @Size(max=200) String name, @NotBlank @Size(max=1000) String reason) { }
    public record UpdateBank(@NotBlank @Pattern(regexp="[A-Za-z0-9][A-Za-z0-9_-]{1,59}") String code,
                             @NotBlank @Size(max=200) String name, @NotNull Boolean active, @NotNull @Min(0) Long expectedVersion, @NotBlank @Size(max=1000) String reason) { }
    public record CreateBranch(@NotBlank @Pattern(regexp="[A-Za-z0-9][A-Za-z0-9_-]{1,59}") String code,
            @NotBlank @Size(max=200) String name, @Size(max=60) String routingReference, @Size(max=1000) String address,
            @NotBlank @Size(max=1000) String reason) { }
    public record UpdateBranch(@NotBlank @Pattern(regexp="[A-Za-z0-9][A-Za-z0-9_-]{1,59}") String code,
            @NotBlank @Size(max=200) String name, @Size(max=60) String routingReference, @Size(max=1000) String address,
            @NotNull Boolean active, @NotNull @Min(0) Long expectedVersion, @NotBlank @Size(max=1000) String reason) { }
    private final BankService banks;
    public BankController(BankService banks) { this.banks = banks; }
    @GetMapping("/banks") PageResponse<BankResponse> list(@RequestParam(defaultValue="false") boolean includeInactive,
            @RequestParam(defaultValue="0") @Min(0) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return banks.list(includeInactive, page, size); }
    @GetMapping("/banks/{id}") BankResponse get(@PathVariable UUID id) { return banks.get(id); }
    @PostMapping("/banks") ResponseEntity<BankResponse> create(@Valid @RequestBody CreateBank body) {
        var bank = banks.create(body.code(), body.name(), body.reason()); return ResponseEntity.created(java.net.URI.create("/api/v1/banks/" + bank.id())).body(bank);
    }
    @PatchMapping("/banks/{id}") BankResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateBank body) { return banks.update(id, body.code(), body.name(), body.active(), body.expectedVersion(), body.reason()); }
    @GetMapping("/banks/{id}/branches") PageResponse<BranchResponse> branches(@PathVariable UUID id, @RequestParam(defaultValue="false") boolean includeInactive,
            @RequestParam(defaultValue="0") @Min(0) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) { return banks.branches(id, includeInactive, page, size); }
    @GetMapping("/branches/{id}") BranchResponse branch(@PathVariable UUID id) { return banks.branch(id); }
    @PostMapping("/banks/{id}/branches") ResponseEntity<BranchResponse> createBranch(@PathVariable UUID id, @Valid @RequestBody CreateBranch body) {
        var branch = banks.createBranch(id, body.code(), body.name(), body.routingReference(), body.address(), body.reason());
        return ResponseEntity.created(java.net.URI.create("/api/v1/branches/" + branch.id())).body(branch);
    }
    @PatchMapping("/branches/{id}") BranchResponse updateBranch(@PathVariable UUID id, @Valid @RequestBody UpdateBranch body) {
        return banks.updateBranch(id, body.code(), body.name(), body.routingReference(), body.address(), body.active(), body.expectedVersion(), body.reason());
    }
}
