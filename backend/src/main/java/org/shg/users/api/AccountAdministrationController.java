package org.shg.users.api;

import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.shg.users.service.AccountAdministrationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
public class AccountAdministrationController {
    public record CreateRequest(@NotBlank @Size(max = 150) String login,
                                @NotBlank @Size(max = 200) String temporaryPassword,
                                @NotBlank @Size(max = 1000) String reason) {
        @Override public String toString() { return "CreateRequest[redacted]"; }
    }
    public record DecisionRequest(@Min(0) long expectedVersion, @NotBlank @Size(max = 1000) String reason) { }
    public record AccountPage(List<AccountResponse> items, int page, int size, long totalElements) { }
    private final AccountAdministrationService accounts;
    public AccountAdministrationController(AccountAdministrationService accounts) { this.accounts = accounts; }

    @GetMapping
    AccountPage list(@RequestParam(defaultValue = "0") @Min(0) int page,
                     @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var result = accounts.list(page, size);
        return new AccountPage(result.getContent(), page, size, result.getTotalElements());
    }
    @PostMapping
    ResponseEntity<AccountResponse> create(@Valid @RequestBody CreateRequest request) {
        var account = accounts.create(request.login(), request.temporaryPassword(), request.reason());
        return ResponseEntity.created(java.net.URI.create("/api/v1/users/" + account.id())).body(account);
    }
    @GetMapping("/{id}")
    AccountResponse get(@PathVariable UUID id) { return accounts.get(id); }
    @PostMapping("/{id}/activation")
    AccountResponse activate(@PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return accounts.setActive(id, true, request.expectedVersion(), request.reason());
    }
    @PostMapping("/{id}/deactivation")
    AccountResponse deactivate(@PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return accounts.setActive(id, false, request.expectedVersion(), request.reason());
    }
}
