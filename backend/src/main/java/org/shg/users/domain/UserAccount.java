package org.shg.users.domain;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Credential aggregate. Never expose this entity through HTTP or log its fields. */
@Entity
@Table(name = "users")
public class UserAccount {
    @Id
    private UUID id;
    @Column(name = "login_normalized", nullable = false, unique = true, length = 150)
    private String loginNormalized;
    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;
    @Column(nullable = false)
    private boolean active;
    @Column(name = "preferred_language", nullable = false, length = 2)
    private String preferredLanguage;
    @Column(name = "authorization_version", nullable = false)
    private long authorizationVersion;
    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword;
    @Version
    private long version;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected UserAccount() { }

    public static UserAccount create(String login, String encodedPassword, Instant now) {
        var account = new UserAccount();
        account.id = UUID.randomUUID();
        account.loginNormalized = login;
        account.passwordHash = encodedPassword;
        account.active = true;
        account.preferredLanguage = "en";
        account.mustChangePassword = true;
        account.createdAt = now;
        return account;
    }

    public void changePassword(String encodedPassword) {
        passwordHash = encodedPassword;
        mustChangePassword = false;
        authorizationVersion++;
    }

    public void setActive(boolean value) {
        active = value;
        authorizationVersion++;
    }

    public UUID getId() { return id; }
    public String getLoginNormalized() { return loginNormalized; }
    public String getPasswordHash() { return passwordHash; }
    public boolean isActive() { return active; }
    public long getAuthorizationVersion() { return authorizationVersion; }
    public boolean isMustChangePassword() { return mustChangePassword; }
    public long getVersion() { return version; }
}
