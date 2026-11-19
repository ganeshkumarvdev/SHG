package org.shg.users.contract;

import java.util.UUID;
import org.shg.users.repository.UserAccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Minimal cross-module account projection; credentials remain in the users module. */
@Service
@Transactional(readOnly = true)
public class AccountDirectory {
    private final UserAccountRepository accounts;

    public AccountDirectory(UserAccountRepository accounts) { this.accounts = accounts; }

    public boolean isActive(UUID userId) {
        return accounts.findById(userId).map(account -> account.isActive() && !account.isMustChangePassword()).orElse(false);
    }
}
