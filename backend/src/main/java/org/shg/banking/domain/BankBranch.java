package org.shg.banking.domain;
import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;

@Entity @Table(name = "bank_branches")
public class BankBranch {
    @Id private UUID id;
    @Column(name = "bank_id", nullable = false) private UUID bankId;
    @Column(nullable = false, length = 60) private String code;
    @Column(nullable = false, length = 200) private String name;
    @Column(name = "routing_reference", length = 60) private String routingReference;
    @Column(length = 1000) private String address;
    @Column(nullable = false) private boolean active;
    @Version private long version;
    @Column(name = "created_by", nullable = false) private UUID createdBy;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected BankBranch() { }
    public static BankBranch create(UUID bank, String code, String name, String routing, String address, UUID actor, Instant now) {
        var branch = new BankBranch(); branch.id = UUID.randomUUID(); branch.bankId = bank; branch.createdBy = actor; branch.createdAt = now;
        branch.update(code, name, routing, address, true); return branch;
    }
    public void update(String code, String name, String routing, String address, boolean active) {
        this.code = code; this.name = name; this.routingReference = routing; this.address = address; this.active = active;
    }
    public UUID getId() { return id; }
    public UUID getBankId() { return bankId; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public String getRoutingReference() { return routingReference; }
    public String getAddress() { return address; }
    public boolean isActive() { return active; }
    public long getVersion() { return version; }
}
