package org.shg.authorization.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.shg.authorization.domain.GroupAccessPolicy;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.repository.ScopeGrantRepository;
import org.shg.groups.contract.GroupScopeDirectory;
import org.shg.groups.contract.GroupScopeTarget;
import org.shg.users.contract.AccountDirectory;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GroupAuthorizationServiceTest {
    private final AccountDirectory accounts = mock(AccountDirectory.class);
    private final GroupScopeDirectory groups = mock(GroupScopeDirectory.class);
    private final ScopeGrantRepository grants = mock(ScopeGrantRepository.class);
    private final Instant now = Instant.parse("2026-11-19T10:00:00Z");
    private final GroupAuthorizationService service = new GroupAuthorizationService(
            accounts, groups, grants, Clock.fixed(now, ZoneOffset.UTC));

    @Test
    void inactiveAccountDoesNotLoadAnyGroupOrScopeData() {
        assertFalse(service.canAccessGroup(UUID.randomUUID(), Permission.GROUP_VIEW, UUID.randomUUID()));
        verifyNoInteractions(groups, grants);
    }

    @Test
    void missingGroupDeniesAccessWithoutLoadingGrants() {
        UUID user = UUID.randomUUID();
        UUID group = UUID.randomUUID();
        when(accounts.isActive(user)).thenReturn(true);
        when(groups.findTarget(group)).thenReturn(Optional.empty());
        assertFalse(service.canAccessGroup(user, Permission.GROUP_VIEW, group));
        verifyNoInteractions(grants);
    }

    @Test
    void evaluatesPersistedGrantsUsingTheInjectedClock() {
        UUID user = UUID.randomUUID();
        UUID group = UUID.randomUUID();
        UUID village = UUID.randomUUID();
        when(accounts.isActive(user)).thenReturn(true);
        when(groups.findTarget(group)).thenReturn(Optional.of(new GroupScopeTarget(group, village, Set.of(village))));
        when(grants.findGrants(user, Permission.GROUP_VIEW)).thenReturn(List.of(new GroupAccessPolicy.Grant(
                UUID.randomUUID(), Permission.GROUP_VIEW, now, null, now, null, new GroupAccessPolicy.Group(group))));
        assertTrue(service.canAccessGroup(user, Permission.GROUP_VIEW, group));
    }
}
