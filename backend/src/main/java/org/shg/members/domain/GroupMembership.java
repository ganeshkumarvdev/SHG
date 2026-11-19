package org.shg.members.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "group_memberships")
public class GroupMembership {
    @Id private UUID id;
    @Column(name = "member_id", nullable = false) private UUID memberId;
    @Column(name = "group_id", nullable = false) private UUID groupId;
    @Column(name = "start_date", nullable = false) private LocalDate startDate;
    @Column(name = "end_date") private LocalDate endDate;
    @Version private long version;
    @Column(name = "created_by", nullable = false) private UUID createdBy;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected GroupMembership() { }
    public static GroupMembership create(UUID member, UUID group, LocalDate start, LocalDate end, UUID actor, Instant now) {
        var membership = new GroupMembership();
        membership.id = UUID.randomUUID(); membership.memberId = member; membership.groupId = group;
        membership.startDate = start; membership.endDate = end; membership.createdBy = actor; membership.createdAt = now;
        return membership;
    }
    public void end(LocalDate date) { endDate = date; }
    public UUID getId() { return id; }
    public UUID getMemberId() { return memberId; }
    public UUID getGroupId() { return groupId; }
    public LocalDate getStartDate() { return startDate; }
    public LocalDate getEndDate() { return endDate; }
    public long getVersion() { return version; }
}
