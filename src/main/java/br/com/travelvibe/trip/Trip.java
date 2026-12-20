package br.com.travelvibe.trip;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A trip groups places (for example a road trip). Owned by one user, seen by their accepted friends. */
@Entity
@Table(name = "trips")
public class Trip {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, length = 80)
    private String name;

    @Column(name = "started_on", nullable = false)
    private LocalDate startedOn;

    @Column(name = "ended_on")
    private LocalDate endedOn;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Trip() {}

    public Trip(UUID userId, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.createdAt = createdAt;
    }

    public void update(String name, LocalDate startedOn, LocalDate endedOn) {
        this.name = name;
        this.startedOn = startedOn;
        this.endedOn = endedOn;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getName() { return name; }
    public LocalDate getStartedOn() { return startedOn; }
    public LocalDate getEndedOn() { return endedOn; }
    public Instant getCreatedAt() { return createdAt; }
}
