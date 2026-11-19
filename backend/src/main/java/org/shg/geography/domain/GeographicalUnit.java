package org.shg.geography.domain;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "geographical_units")
public class GeographicalUnit {
    public enum Type { STATE, DISTRICT, BLOCK, PANCHAYAT, VILLAGE }
    @Id private UUID id;
    @Column(name = "parent_id") private UUID parentId;
    @Enumerated(EnumType.STRING) @Column(name = "unit_type", nullable = false, length = 30) private Type type;
    @Column(nullable = false, length = 60) private String code;
    @Column(nullable = false, length = 200) private String name;
    @Version private long version;
    @Column(name = "created_by") private UUID createdBy;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected GeographicalUnit() { }
    public static GeographicalUnit create(String code, String name, Type type, UUID parentId, UUID actor, Instant now) {
        var unit = new GeographicalUnit();
        unit.id = UUID.randomUUID(); unit.createdBy = actor; unit.createdAt = now;
        unit.update(code, name, type, parentId);
        return unit;
    }
    public void update(String code, String name, Type type, UUID parentId) {
        this.code = code; this.name = name; this.type = type; this.parentId = parentId;
    }
    public UUID getId() { return id; }
    public UUID getParentId() { return parentId; }
    public Type getType() { return type; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public long getVersion() { return version; }
}
