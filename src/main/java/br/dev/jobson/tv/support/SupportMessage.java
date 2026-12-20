package br.dev.jobson.tv.support;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A message sent from the Help screen. Deleted with the account that sent it. */
@Entity
@Table(name = "support_messages")
public class SupportMessage {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SupportCategory category;

    @Column(nullable = false, length = 2000)
    private String message;

    @Column(name = "app_version", length = 40)
    private String appVersion;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected SupportMessage() {}

    public SupportMessage(UUID userId, SupportCategory category, String message, String appVersion,
                          Instant createdAt) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.category = category;
        this.message = message;
        this.appVersion = appVersion;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public SupportCategory getCategory() { return category; }
    public String getMessage() { return message; }
    public String getAppVersion() { return appVersion; }
    public Instant getCreatedAt() { return createdAt; }
}
