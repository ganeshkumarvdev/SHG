package org.shg.users.contract;

import java.util.Optional;
import java.util.UUID;
import org.shg.users.repository.UserAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Credential-only contract for authentication; never used as an API response. */
@Service
@Transactional(readOnly = true)
public class CredentialDirectory {
    public record Credential(UUID id, String login, String hash, boolean active, long authorizationVersion) {
        @Override public String toString() { return "Credential[redacted]"; }
    }
    private final UserAccountRepository users;
    public CredentialDirectory(UserAccountRepository users) { this.users = users; }
    public Optional<Credential> find(String login) {
        return users.findByLoginNormalized(login).map(user -> new Credential(user.getId(),
                user.getLoginNormalized(), user.getPasswordHash(), user.isActive(), user.getAuthorizationVersion()));
    }
}
