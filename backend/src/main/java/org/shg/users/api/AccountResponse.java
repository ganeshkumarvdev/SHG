package org.shg.users.api;

import java.util.UUID;
import org.shg.users.domain.UserAccount;

public record AccountResponse(UUID id, String login, boolean active, boolean passwordChangeRequired, long version) {
    public static AccountResponse from(UserAccount account) {
        return new AccountResponse(account.getId(), account.getLoginNormalized(), account.isActive(),
                account.isMustChangePassword(), account.getVersion());
    }
}
