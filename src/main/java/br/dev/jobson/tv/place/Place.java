package br.dev.jobson.tv.place;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "places")
public class Place {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PlaceType type;

    @Column(nullable = false)
    private Double latitude;

    @Column(nullable = false)
    private Double longitude;

    @Column(length = 300)
    private String address;

    @Column(length = 100)
    private String city;

    @Column(nullable = false)
    private Short rating;

    @Column(length = 2000)
    private String comment;

    @Column(name = "visited_on", nullable = false)
    private LocalDate visitedOn;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "tip_order", length = 200)
    private String tipOrder;

    @Column(name = "tip_avoid", length = 200)
    private String tipAvoid;

    @Column(name = "price_level")
    private Short priceLevel;

    @Column(name = "best_time", length = 100)
    private String bestTime;

    @Column(name = "other_notes", length = 2000)
    private String otherNotes;

    @Column(name = "trip_id")
    private UUID tripId;

    protected Place() {}

    public Place(UUID id, UUID userId, Instant createdAt) {
        this.id = id;
        this.userId = userId;
        this.createdAt = createdAt;
    }

    public void update(String name, PlaceType type, double latitude, double longitude, String address,
                       String city, int rating, String comment, LocalDate visitedOn, Instant updatedAt) {
        this.name = name;
        this.type = type;
        this.latitude = latitude;
        this.longitude = longitude;
        this.address = address;
        this.city = city;
        this.rating = (short) rating;
        this.comment = comment;
        this.visitedOn = visitedOn;
        this.updatedAt = updatedAt;
    }

    /** Tips and the trip; every value already validated by the service. */
    public void updateExtras(String tipOrder, String tipAvoid, Integer priceLevel, String bestTime,
                             String otherNotes, UUID tripId) {
        this.tipOrder = tipOrder;
        this.tipAvoid = tipAvoid;
        this.priceLevel = priceLevel == null ? null : priceLevel.shortValue();
        this.bestTime = bestTime;
        this.otherNotes = otherNotes;
        this.tripId = tripId;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getName() { return name; }
    public PlaceType getType() { return type; }
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
    public String getAddress() { return address; }
    public String getCity() { return city; }
    public Short getRating() { return rating; }
    public String getComment() { return comment; }
    public LocalDate getVisitedOn() { return visitedOn; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getTipOrder() { return tipOrder; }
    public String getTipAvoid() { return tipAvoid; }
    public Short getPriceLevel() { return priceLevel; }
    public String getBestTime() { return bestTime; }
    public String getOtherNotes() { return otherNotes; }
    public UUID getTripId() { return tripId; }
}
