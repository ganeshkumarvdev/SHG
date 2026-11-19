package org.shg.groups.contract;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Immutable group-owned metadata used for authorization, never supplied by an HTTP client. */
public record GroupScopeTarget(UUID groupId, UUID villageId, Set<UUID> ancestry) {
    public GroupScopeTarget {
        Objects.requireNonNull(groupId);
        Objects.requireNonNull(villageId);
        ancestry = Set.copyOf(ancestry);
        if (!ancestry.contains(villageId)) {
            throw new IllegalArgumentException("Geographical ancestry must include the group's village");
        }
    }
}
