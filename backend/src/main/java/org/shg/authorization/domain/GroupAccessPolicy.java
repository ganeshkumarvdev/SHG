package org.shg.authorization.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.Objects;
import java.util.UUID;
import org.shg.groups.contract.GroupScopeTarget;

/** Each grant carries permission and scope from the SAME effective user-role assignment. */
public final class GroupAccessPolicy {
    public sealed interface Scope permits Organization, Group, Geography {
        boolean covers(GroupScopeTarget target);
    }
    public record Organization() implements Scope {
        public boolean covers(GroupScopeTarget target) { return true; }
    }
    public record Group(UUID groupId) implements Scope {
        public Group { Objects.requireNonNull(groupId); }
        public boolean covers(GroupScopeTarget target) { return groupId.equals(target.groupId()); }
    }
    public record Geography(UUID unitId, boolean includeDescendants) implements Scope {
        public Geography { Objects.requireNonNull(unitId); }
        public boolean covers(GroupScopeTarget target) {
            return unitId.equals(target.villageId())
                    || (includeDescendants && target.ancestry().contains(unitId));
        }
    }

    public record Grant(UUID userRoleId, Permission permission, Instant roleFrom, Instant roleUntil,
                        Instant scopeFrom, Instant scopeUntil, Scope scope) {
        public Grant {
            Objects.requireNonNull(userRoleId);
            Objects.requireNonNull(permission);
            Objects.requireNonNull(roleFrom);
            Objects.requireNonNull(scopeFrom);
            Objects.requireNonNull(scope);
            if ((roleUntil != null && !roleUntil.isAfter(roleFrom))
                    || (scopeUntil != null && !scopeUntil.isAfter(scopeFrom))) {
                throw new IllegalArgumentException("Grant validity must have a positive duration");
            }
        }
        boolean effective(Instant now) {
            return !now.isBefore(roleFrom) && (roleUntil == null || now.isBefore(roleUntil))
                    && !now.isBefore(scopeFrom) && (scopeUntil == null || now.isBefore(scopeUntil));
        }
    }

    public boolean permits(boolean activeAccount, Collection<Grant> grants,
                           Permission permission, GroupScopeTarget target, Instant now) {
        Objects.requireNonNull(permission);
        Objects.requireNonNull(target);
        Objects.requireNonNull(now);
        return activeAccount && grants.stream().anyMatch(grant -> grant.permission() == permission
                && grant.effective(now) && grant.scope().covers(target));
    }
}
