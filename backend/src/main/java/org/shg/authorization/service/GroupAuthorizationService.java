package org.shg.authorization.service;

import java.time.Clock;
import java.util.UUID;
import org.shg.authorization.domain.GroupAccessPolicy;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.repository.ScopeGrantRepository;
import org.shg.groups.contract.GroupScopeDirectory;
import org.shg.users.contract.AccountDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Internal contract. Future HTTP callers must derive userId from authenticated identity. */
@Service
@Transactional(readOnly = true)
public class GroupAuthorizationService {
    private final AccountDirectory accounts;
    private final GroupScopeDirectory groups;
    private final ScopeGrantRepository grants;
    private final Clock clock;
    private final GroupAccessPolicy policy = new GroupAccessPolicy();

    public GroupAuthorizationService(AccountDirectory accounts, GroupScopeDirectory groups,
                                     ScopeGrantRepository grants, Clock clock) {
        this.accounts = accounts;
        this.groups = groups;
        this.grants = grants;
        this.clock = clock;
    }

    public boolean canAccessGroup(UUID userId, Permission permission, UUID groupId) {
        if (!accounts.isActive(userId)) { return false; }
        return groups.findTarget(groupId)
                .map(target -> policy.permits(true, grants.findGrants(userId, permission),
                        permission, target, clock.instant()))
                .orElse(false);
    }
}
