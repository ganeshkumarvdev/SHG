package org.shg.authorization.domain;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.shg.authorization.domain.GroupAccessPolicy.Geography;
import org.shg.authorization.domain.GroupAccessPolicy.Grant;
import org.shg.authorization.domain.GroupAccessPolicy.Group;
import org.shg.authorization.domain.GroupAccessPolicy.Organization;
import org.shg.authorization.domain.GroupAccessPolicy.Scope;
import org.shg.groups.contract.GroupScopeTarget;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupAccessPolicyTest {
    private static final Instant NOW = Instant.parse("2026-11-19T10:00:00Z");
    private final UUID groupA = UUID.randomUUID();
    private final UUID groupB = UUID.randomUUID();
    private final UUID village = UUID.randomUUID();
    private final UUID block = UUID.randomUUID();
    private final GroupScopeTarget target = new GroupScopeTarget(groupA, village, Set.of(village, block));
    private final GroupAccessPolicy policy = new GroupAccessPolicy();

    @Test
    void noEffectiveGrantMeansNoAccess() {
        assertFalse(allowed(true, List.of(), Permission.GROUP_VIEW));
    }

    @Test
    void explicitGroupGrantDoesNotCoverAnotherGroup() {
        assertTrue(allowed(true, List.of(grant(Permission.GROUP_VIEW, new Group(groupA))), Permission.GROUP_VIEW));
        assertFalse(allowed(true, List.of(grant(Permission.GROUP_VIEW, new Group(groupB))), Permission.GROUP_VIEW));
    }

    @Test
    void approvalCannotInheritAnUnrelatedGlobalReadRoleScope() {
        var grants = List.of(grant(Permission.GROUP_VIEW, new Organization()),
                grant(Permission.REPAYMENT_APPROVE, new Group(groupB)));
        assertTrue(allowed(true, grants, Permission.GROUP_VIEW));
        assertFalse(allowed(true, grants, Permission.REPAYMENT_APPROVE));
    }

    @Test
    void deactivatedAccountCannotUseEvenAnOrganizationGrant() {
        assertFalse(allowed(false, List.of(grant(Permission.GROUP_VIEW, new Organization())), Permission.GROUP_VIEW));
    }

    @Test
    void roleAndScopeValidityHaveExclusiveEndBoundaries() {
        var roleExpired = new Grant(UUID.randomUUID(), Permission.GROUP_VIEW,
                NOW.minusSeconds(100), NOW, NOW.minusSeconds(100), null, new Organization());
        var scopeExpired = new Grant(UUID.randomUUID(), Permission.GROUP_VIEW,
                NOW.minusSeconds(100), null, NOW.minusSeconds(100), NOW, new Organization());
        assertFalse(allowed(true, List.of(roleExpired), Permission.GROUP_VIEW));
        assertFalse(allowed(true, List.of(scopeExpired), Permission.GROUP_VIEW));
    }

    @Test
    void futureRoleOrScopeCannotGrantEarlyAccess() {
        var futureRole = new Grant(UUID.randomUUID(), Permission.GROUP_VIEW,
                NOW.plusSeconds(1), null, NOW, null, new Organization());
        var futureScope = new Grant(UUID.randomUUID(), Permission.GROUP_VIEW,
                NOW, null, NOW.plusSeconds(1), null, new Organization());
        assertFalse(allowed(true, List.of(futureRole, futureScope), Permission.GROUP_VIEW));
    }

    @Test
    void startBoundaryIsInclusive() {
        var grant = new Grant(UUID.randomUUID(), Permission.GROUP_VIEW,
                NOW, null, NOW, null, new Group(groupA));
        assertTrue(allowed(true, List.of(grant), Permission.GROUP_VIEW));
    }

    @Test
    void areaGrantRequiresExplicitDescendantInclusion() {
        assertFalse(allowed(true, List.of(grant(Permission.GROUP_VIEW, new Geography(block, false))), Permission.GROUP_VIEW));
        assertTrue(allowed(true, List.of(grant(Permission.GROUP_VIEW, new Geography(block, true))), Permission.GROUP_VIEW));
        assertFalse(allowed(true, List.of(grant(Permission.GROUP_VIEW, new Geography(UUID.randomUUID(), true))), Permission.GROUP_VIEW));
    }

    @Test
    void exactVillageGrantCoversItsGroupWithoutDescendantExpansion() {
        assertTrue(allowed(true, List.of(grant(Permission.GROUP_VIEW, new Geography(village, false))), Permission.GROUP_VIEW));
    }

    private Grant grant(Permission permission, Scope scope) {
        return new Grant(UUID.randomUUID(), permission, NOW.minusSeconds(100), null,
                NOW.minusSeconds(100), null, scope);
    }

    private boolean allowed(boolean active, List<Grant> grants, Permission permission) {
        return policy.permits(active, grants, permission, target, NOW);
    }
}
