package org.shg.groups.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "shg_groups")
public class ShgGroup {
    public enum Status { DRAFT, ACTIVE, INACTIVE, CLOSURE_PENDING, CLOSED }
    @Id private UUID id;
    @Column(nullable = false, length = 60) private String code;
    @Column(nullable = false, length = 200) private String name;
    @Column(name = "registration_reference", length = 150) private String registrationReference;
    @Column(name = "formation_date") private LocalDate formationDate;
    @Column(name = "village_id", nullable = false) private UUID villageId;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 30) private Status status;
    @Version private long version;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected ShgGroup() { }
    public static ShgGroup create(String code, String name, String reference, LocalDate formed, UUID village, UUID actor, Instant now) {
        var group = new ShgGroup();
        group.id = UUID.randomUUID(); group.status = Status.DRAFT; group.createdBy = actor; group.createdAt = now;
        group.update(code, name, reference, formed, village); return group;
    }
    public void update(String code, String name, String reference, LocalDate formed, UUID village) {
        this.code = code; this.name = name; this.registrationReference = reference; this.formationDate = formed; this.villageId = village;
    }
    public void changeStatus(Status value) { status = value; }
    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getRegistrationReference() { return registrationReference; }
    public LocalDate getFormationDate() { return formationDate; }
    public UUID getVillageId() { return villageId; }
    public Status getStatus() { return status; }
    public long getVersion() { return version; }
}
