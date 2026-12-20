package br.dev.jobson.tv.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {

    @Id
    private UUID id;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(nullable = false, length = 60)
    private String name;

    @Column(nullable = false, length = 30)
    private String username;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "avatar_id")
    private UUID avatarId;

    @Column(name = "avatar_type", length = 20)
    private String avatarType;

    @Column(name = "onboarded_at")
    private Instant onboardedAt;

    protected User() {}

    public User(String email, String name, String username, String passwordHash, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.email = email;
        this.name = name;
        this.username = username;
        this.passwordHash = passwordHash;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public String getName() { return name; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public Instant getCreatedAt() { return createdAt; }
    public UUID getAvatarId() { return avatarId; }
    public String getAvatarType() { return avatarType; }
    public Instant getOnboardedAt() { return onboardedAt; }

    public void updateProfile(String name, String username, String email) {
        this.name = name;
        this.username = username;
        this.email = email;
    }

    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    /** Records the first time the welcome screens were finished or skipped; later calls keep that time. */
    public void markOnboarded(Instant at) {
        if (onboardedAt == null) {
            onboardedAt = at;
        }
    }

    public void changeAvatar(UUID id, String contentType) {
        this.avatarId = id;
        this.avatarType = contentType;
    }
}
