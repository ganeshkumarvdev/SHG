package org.shg.groups.service;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.geography.contract.GeographyDirectory;
import org.shg.groups.api.GroupResponse;
import org.shg.groups.domain.ShgGroup;
import org.shg.groups.repository.GroupQueries;
import org.shg.groups.repository.ShgGroupRepository;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.roles.contract.GroupStaffDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class GroupService {
    private final ShgGroupRepository groups;
    private final GroupQueries queries;
    private final DataAccessGuard access;
    private final AdministrationGuard administration;
    private final GeographyDirectory geography;
    private final AuditWriter audit;
    private final GroupStaffDirectory staff;
    public GroupService(ShgGroupRepository groups, GroupQueries queries, DataAccessGuard access,
                        AdministrationGuard administration, GeographyDirectory geography, AuditWriter audit, GroupStaffDirectory staff) {
        this.groups = groups; this.queries = queries; this.access = access; this.administration = administration;
        this.geography = geography; this.audit = audit; this.staff = staff;
    }
    public PageResponse<GroupResponse> list(String search, int page, int size) { return queries.list(access.current(false), search, page, size); }
    public GroupResponse get(UUID id) { return queries.get(access.current(false), id); }
    public PageResponse<GroupStaffDirectory.Staff> staff(UUID id, int page, int size) {
        var context = access.current(false);
        queries.require(context, id, Permission.GROUP_VIEW);
        return staff.list(context, id, page, size);
    }
    public GroupResponse create(String code, String name, String reference, LocalDate formed, UUID village, String reason) {
        var context = access.current(true);
        administration.require("GROUP_CREATE", false);
        geography.requireVillage(village);
        if (formed != null && formed.isAfter(context.today())) { throw new IllegalArgumentException("Formation date is in the future"); }
        var group = groups.saveAndFlush(ShgGroup.create(code, name, reference, formed, village, context.actor().userId(), context.now()));
        var result = GroupResponse.from(group);
        audit.appendChange(context.actor().userId(), "GROUP_CREATED", "GROUP", group.getId(), reason, Map.of("after", result));
        return result;
    }
    public GroupResponse update(UUID id, String code, String name, String reference, LocalDate formed, UUID village, long version, String reason) {
        var context = access.current(true);
        queries.require(context, id, Permission.GROUP_UPDATE);
        var group = groups.findById(id).orElseThrow(ApiException::missing);
        editable(group);
        if (group.getVersion() != version) { throw ApiException.conflict(); }
        if (!group.getVillageId().equals(village)) { administration.require("GROUP_ASSIGN", false); }
        geography.requireVillage(village);
        if (formed != null && formed.isAfter(context.today())) { throw new IllegalArgumentException("Formation date is in the future"); }
        var before = GroupResponse.from(group);
        group.update(code, name, reference, formed, village);
        groups.saveAndFlush(group);
        var after = GroupResponse.from(group);
        audit.appendChange(context.actor().userId(), "GROUP_UPDATED", "GROUP", id, reason, Map.of("before", before, "after", after));
        return after;
    }
    public GroupResponse status(UUID id, ShgGroup.Status status, long version, String reason) {
        var context = access.current(true);
        queries.require(context, id, Permission.GROUP_UPDATE);
        var group = groups.findById(id).orElseThrow(ApiException::missing);
        editable(group);
        if (group.getVersion() != version) { throw ApiException.conflict(); }
        if (status != ShgGroup.Status.ACTIVE && status != ShgGroup.Status.INACTIVE) {
            throw new ApiException(409, "GROUP_CLOSURE_NOT_ENABLED", "Formal group closure requires a confirmed obligations policy.");
        }
        String before = group.getStatus().name();
        group.changeStatus(status);
        groups.saveAndFlush(group);
        audit.appendChange(context.actor().userId(), "GROUP_STATUS_CHANGED", "GROUP", id, reason,
                Map.of("beforeStatus", before, "afterStatus", status.name()));
        return GroupResponse.from(group);
    }
    private static void editable(ShgGroup group) {
        if (group.getStatus() == ShgGroup.Status.CLOSED || group.getStatus() == ShgGroup.Status.CLOSURE_PENDING) {
            throw new ApiException(409, "GROUP_FROZEN", "Group closure records require a dedicated review workflow.");
        }
    }
}
