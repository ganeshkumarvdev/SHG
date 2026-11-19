package org.shg.groups.contract;

import java.util.UUID;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.groups.domain.ShgGroup.Status;
import org.shg.groups.repository.GroupQueries;
import org.shg.groups.repository.ShgGroupRepository;
import org.shg.shared.error.ApiException;
import org.springframework.stereotype.Service;

@Service
public class GroupLoanDirectory {
    private final GroupQueries queries;
    private final ShgGroupRepository groups;
    public GroupLoanDirectory(GroupQueries queries, ShgGroupRepository groups) { this.queries = queries; this.groups = groups; }
    public void require(Context context, UUID id, Permission permission) { queries.require(context, id, permission); }
    public void requireRegistration(UUID id) {
        var group = groups.findById(id).orElseThrow(ApiException::missing);
        if (group.getStatus() == Status.CLOSED || group.getStatus() == Status.CLOSURE_PENDING) {
            throw new ApiException(409, "GROUP_FINANCIAL_INTAKE_CLOSED", "This group cannot register a new loan.");
        }
    }
}
