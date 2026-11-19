package org.shg.banking.domain;
import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;

@Entity @Table(name = "banks")
public class Bank {
    @Id private UUID id;
    @Column(nullable = false, length = 60) private String code;
    @Column(nullable = false, length = 200) private String name;
    @Column(nullable = false) private boolean active;
    @Version private long version;
    @Column(name = "created_by", nullable = false) private UUID createdBy;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    protected Bank() { }
    public static Bank create(String code, String name, UUID actor, Instant now) {
        var bank = new Bank(); bank.id = UUID.randomUUID(); bank.active = true; bank.createdBy = actor; bank.createdAt = now;
        bank.code = code; bank.name = name; return bank;
    }
    public void update(String code, String name, boolean active) { this.code = code; this.name = name; this.active = active; }
    public UUID getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public boolean isActive() { return active; }
    public long getVersion() { return version; }
}
