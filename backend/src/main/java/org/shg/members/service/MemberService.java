package org.shg.members.service;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.geography.contract.GeographyDirectory;
import org.shg.groups.contract.GroupMembershipDirectory;
import org.shg.members.api.MemberResponse;
import org.shg.members.api.MembershipResponse;
import org.shg.members.domain.GroupMembership;
import org.shg.members.domain.Member;
import org.shg.members.repository.GroupMembershipRepository;
import org.shg.members.repository.MemberQueries;
import org.shg.members.repository.MemberRepository;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class MemberService {
    public enum ConcurrentGroupsPolicy { UNCONFIRMED, ALLOW, DENY }
    public record Created(UUID memberId, UUID membershipId, long memberVersion, long membershipVersion) { }
    private final MemberRepository members;
    private final GroupMembershipRepository memberships;
    private final MemberQueries queries;
    private final DataAccessGuard access;
    private final GroupMembershipDirectory groups;
    private final GeographyDirectory geography;
    private final AuditWriter audit;
    private final ConcurrentGroupsPolicy concurrentGroups;
    public MemberService(MemberRepository members, GroupMembershipRepository memberships, MemberQueries queries,
            DataAccessGuard access, GroupMembershipDirectory groups, GeographyDirectory geography, AuditWriter audit,
            @Value("${shg.membership.concurrent-groups-policy:UNCONFIRMED}") ConcurrentGroupsPolicy concurrentGroups) {
        this.members = members; this.memberships = memberships; this.queries = queries; this.access = access;
        this.groups = groups; this.geography = geography; this.audit = audit; this.concurrentGroups = concurrentGroups;
    }
    public PageResponse<MemberResponse> list(UUID groupId, String search, int page, int size) {
        var context = access.current(false);
        if (groupId != null) { groups.require(context, groupId, Permission.MEMBER_VIEW); }
        return queries.list(context, groupId, search, page, size);
    }
    public MemberResponse get(UUID id) { return queries.get(access.current(false), id); }
    public PageResponse<MembershipResponse> history(UUID memberId, UUID groupId, int page, int size) {
        var context = access.current(false);
        if (memberId != null) { queries.get(context, memberId); }
        if (groupId != null) { groups.require(context, groupId, Permission.MEMBER_VIEW); }
        return queries.memberships(context, memberId, groupId, page, size);
    }
    public Created register(UUID groupId, String name, String mobile, String alternate, String address, UUID village,
                            LocalDate start, LocalDate end, String reason) {
        var context = access.current(true);
        groups.requireEnrollment(context, groupId);
        dates(start, end);
        if (mobile != null || alternate != null || address != null || village != null) {
            groups.require(context, groupId, Permission.MEMBER_CONTACT_VIEW);
        }
        if (village != null) { geography.requireVillage(village); }
        var member = members.saveAndFlush(Member.create(name, mobile, alternate, address, village, context.actor().userId(), context.now()));
        var membership = memberships.saveAndFlush(GroupMembership.create(member.getId(), groupId, start, end, context.actor().userId(), context.now()));
        audit.appendChange(context.actor().userId(), "MEMBER_REGISTERED", "MEMBER", member.getId(), reason,
                Map.of("groupId", groupId, "membershipId", membership.getId(), "startDate", start.toString(), "contactsEntered", mobile != null || address != null || alternate != null || village != null));
        return new Created(member.getId(), membership.getId(), member.getVersion(), membership.getVersion());
    }
    public Created join(UUID groupId, UUID memberId, LocalDate start, LocalDate end, String reason) {
        var context = access.current(true);
        groups.requireEnrollment(context, groupId);
        // Knowing a person's UUID must not permit attaching an inaccessible person to one's own group.
        queries.get(context, memberId);
        var member = members.findById(memberId).orElseThrow(ApiException::missing);
        if (member.getStatus() != Member.Status.ACTIVE) { throw new ApiException(409, "MEMBER_NOT_ACTIVE", "The person must be active before joining."); }
        dates(start, end);
        if (queries.overlaps(memberId, groupId, start, end, false)) { throw new ApiException(409, "MEMBERSHIP_OVERLAP", "Membership dates overlap an existing period."); }
        if (queries.overlaps(memberId, groupId, start, end, true) && concurrentGroups != ConcurrentGroupsPolicy.ALLOW) {
            throw new ApiException(409, concurrentGroups == ConcurrentGroupsPolicy.UNCONFIRMED ? "MEMBERSHIP_POLICY_UNCONFIRMED" : "CONCURRENT_MEMBERSHIP_DENIED",
                    "The configured membership policy does not permit this overlapping enrollment.");
        }
        var membership = memberships.saveAndFlush(GroupMembership.create(memberId, groupId, start, end, context.actor().userId(), context.now()));
        audit.appendChange(context.actor().userId(), "MEMBERSHIP_CREATED", "MEMBERSHIP", membership.getId(), reason,
                Map.of("memberId", memberId, "groupId", groupId, "startDate", start.toString()));
        return new Created(memberId, membership.getId(), member.getVersion(), membership.getVersion());
    }
    public void profile(UUID id, String name, Member.Status status, long version, String reason) {
        var context = access.current(true);
        queries.requireAllContexts(context, id, "MEMBER_UPDATE");
        var member = members.findById(id).orElseThrow(ApiException::missing);
        if (member.getVersion() != version) { throw ApiException.conflict(); }
        if (status == Member.Status.EXITED && queries.hasPresentOrFutureMembership(id, context.today())) {
            throw new ApiException(409, "MEMBERSHIP_STILL_PRESENT", "End outstanding membership periods before marking a person exited.");
        }
        var before = Map.of("name", member.getName(), "status", member.getStatus().name());
        member.profile(name, status);
        members.saveAndFlush(member);
        audit.appendChange(context.actor().userId(), "MEMBER_PROFILE_UPDATED", "MEMBER", id, reason,
                Map.of("before", before, "after", Map.of("name", name, "status", status.name())));
    }
    public void contacts(UUID id, String mobile, String alternate, String address, UUID village, long version, String reason) {
        var context = access.current(true);
        queries.requireAllContexts(context, id, "MEMBER_UPDATE");
        queries.requireAllContexts(context, id, "MEMBER_CONTACT_VIEW");
        if (!queries.get(context, id).contactsVisible()) { throw ApiException.denied(); }
        if (village != null) { geography.requireVillage(village); }
        var member = members.findById(id).orElseThrow(ApiException::missing);
        if (member.getVersion() != version) { throw ApiException.conflict(); }
        member.contacts(mobile, alternate, address, village);
        members.saveAndFlush(member);
        // PII values are deliberately excluded from the general operational audit stream.
        audit.appendChange(context.actor().userId(), "MEMBER_CONTACTS_UPDATED", "MEMBER", id, reason, Map.of("contactsChanged", true));
    }
    public void exit(UUID groupId, UUID membershipId, LocalDate end, long version, String reason) {
        if (end == null) { throw new IllegalArgumentException("An exit date is required"); }
        var context = access.current(true);
        groups.require(context, groupId, Permission.MEMBER_UPDATE);
        var membership = memberships.findById(membershipId).orElseThrow(ApiException::missing);
        if (!membership.getGroupId().equals(groupId)) { throw ApiException.missing(); }
        if (membership.getVersion() != version || membership.getEndDate() != null) { throw ApiException.conflict(); }
        dates(membership.getStartDate(), end);
        membership.end(end);
        memberships.saveAndFlush(membership);
        audit.appendChange(context.actor().userId(), "MEMBERSHIP_ENDED", "MEMBERSHIP", membershipId, reason,
                Map.of("memberId", membership.getMemberId(), "groupId", groupId, "endDate", end.toString()));
    }
    private static void dates(LocalDate start, LocalDate end) {
        if (start == null || (end != null && !end.isAfter(start))) { throw new IllegalArgumentException("Invalid membership date interval"); }
    }
}
