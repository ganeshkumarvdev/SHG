package org.shg.members.domain;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;

/** Person record, independent from a login account or any one group membership. */
@Entity
@Table(name = "members")
public class Member {
    public enum Status { ACTIVE, INACTIVE, EXITED }
    @Id private UUID id;
    @Column(nullable = false, length = 200) private String name;
    @Column(length = 30) private String mobile;
    @Column(name = "alternate_mobile", length = 30) private String alternateMobile;
    @Column(length = 1000) private String address;
    @Column(name = "village_id") private UUID villageId;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) private Status status;
    @Version private long version;
    @Column(name = "created_by", nullable = false) private UUID createdBy;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected Member() { }
    public static Member create(String name, String mobile, String alternate, String address, UUID village, UUID actor, Instant now) {
        var member = new Member();
        member.id = UUID.randomUUID(); member.name = name; member.status = Status.ACTIVE; member.createdBy = actor; member.createdAt = now;
        member.contacts(mobile, alternate, address, village); return member;
    }
    public void profile(String name, Status status) { this.name = name; this.status = status; }
    public void contacts(String mobile, String alternate, String address, UUID village) {
        this.mobile = mobile; this.alternateMobile = alternate; this.address = address; this.villageId = village;
    }
    public UUID getId() { return id; }
    public String getName() { return name; }
    public Status getStatus() { return status; }
    public long getVersion() { return version; }
}
