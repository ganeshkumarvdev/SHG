package org.shg.groups.contract;

import java.util.UUID;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.groups.domain.ShgGroup.Status;
import org.shg.groups.repository.GroupQueries;
import org.shg.groups.repository.ShgGroupRepository;
import org.shg.shared.error.ApiException;
import org.springframework.stereotype.Service;

/** Published boundary for membership services; no mutable group entity crosses modules. */
@Service
public class GroupMembershipDirectory {
    private final GroupQueries queries;
    private final ShgGroupRepository groups;
    public GroupMembershipDirectory(GroupQueries queries, ShgGroupRepository groups) { this.queries = queries; this.groups = groups; }
    public void require(Context context, UUID groupId, Permission permission) { queries.require(context, groupId, permission); }
    public void requireEnrollment(Context context, UUID groupId) {
        queries.require(context, groupId, Permission.MEMBER_CREATE);
        var group = groups.findById(groupId).orElseThrow(ApiException::missing);
        if (group.getStatus() != Status.DRAFT && group.getStatus() != Status.ACTIVE) {
            throw new ApiException(409, "GROUP_NOT_ENROLLING", "This group is not accepting new memberships.");
        }
    }
}
