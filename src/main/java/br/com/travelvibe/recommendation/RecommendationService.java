package br.com.travelvibe.recommendation;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.NotFoundException;
import br.com.travelvibe.friendship.FriendshipService;
import br.com.travelvibe.place.Place;
import br.com.travelvibe.place.PlaceRepository;
import br.com.travelvibe.place.PlaceResponse;
import br.com.travelvibe.place.PlaceService;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A place sent from one friend to another. The recipient must be an accepted friend of the sender AND be
 * able to see the place (owner or friend of the owner): recommending never widens who sees a place (RF09).
 */
@Service
public class RecommendationService {

    private static final Logger log = LoggerFactory.getLogger(RecommendationService.class);
    private static final int INBOX_LIMIT = 100;

    public record Recipient(String userId, String name) {}

    public record RecommendationResponse(String id, String senderName, String message, Instant createdAt,
                                         PlaceResponse place) {}

    private record Row(UUID id, UUID placeId, String senderName, String message, Instant createdAt) {}

    private final JdbcClient jdbc;
    private final PlaceService places;
    private final PlaceRepository placeRepository;
    private final FriendshipService friendships;
    private final Clock clock;

    public RecommendationService(JdbcClient jdbc, PlaceService places, PlaceRepository placeRepository,
                                 FriendshipService friendships, Clock clock) {
        this.jdbc = jdbc;
        this.places = places;
        this.placeRepository = placeRepository;
        this.friendships = friendships;
        this.clock = clock;
    }

    /** My friends who can see the place (so they can receive it), never the place owner. */
    @Transactional(readOnly = true)
    public List<Recipient> recipients(UUID me, UUID placeId) {
        Place p = places.visible(me, placeId);
        return friendships.list(me).friends().stream()
                .filter(f -> eligible(UUID.fromString(f.userId()), me, p))
                .map(f -> new Recipient(f.userId(), f.name()))
                .toList();
    }

    @Transactional
    public int send(UUID me, UUID placeId, List<UUID> recipientIds, String message) {
        Place p = places.visible(me, placeId);
        Set<UUID> myFriends = new HashSet<>(friendships.friendIds(me));
        Set<UUID> targets = new LinkedHashSet<>(recipientIds);
        for (UUID r : targets) {
            if (!myFriends.contains(r) || !eligible(r, me, p)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        "Só dá para recomendar para amigos que também veem os lugares de quem registrou.");
            }
        }
        String text = message == null || message.isBlank() ? null : message.strip();
        Timestamp now = Timestamp.from(clock.instant());
        for (UUID r : targets) {
            // Sending the same place again to the same friend just refreshes the message.
            jdbc.sql("""
                    INSERT INTO recommendations (id, place_id, sender_id, recipient_id, message, created_at)
                    VALUES (:id, :p, :s, :r, :m, :now)
                    ON CONFLICT (place_id, sender_id, recipient_id) DO UPDATE SET message = :m, created_at = :now""")
                    .param("id", UUID.randomUUID()).param("p", placeId).param("s", me).param("r", r)
                    .param("m", text).param("now", now).update();
        }
        log.info("Recommendation sent: placeId={} senderId={} recipients={}", placeId, me, targets.size());
        return targets.size();
    }

    /** Received recommendations whose place I can still see, newest first. */
    @Transactional(readOnly = true)
    public List<RecommendationResponse> inbox(UUID me) {
        List<Row> rows = jdbc.sql("""
                SELECT r.id, r.place_id, u.name, r.message, r.created_at
                FROM recommendations r JOIN users u ON u.id = r.sender_id
                WHERE r.recipient_id = :me ORDER BY r.created_at DESC LIMIT :limit""")
                .param("me", me).param("limit", INBOX_LIMIT)
                .query((rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getString(4), rs.getTimestamp(5).toInstant()))
                .list();
        if (rows.isEmpty()) {
            return List.of();
        }
        Set<UUID> allowed = new HashSet<>(friendships.friendIds(me));
        allowed.add(me);
        List<Place> visible = placeRepository.findAllById(rows.stream().map(Row::placeId).collect(Collectors.toSet()))
                .stream().filter(p -> allowed.contains(p.getUserId())).toList();
        Map<String, PlaceResponse> described = places.describe(visible, me).stream()
                .collect(Collectors.toMap(PlaceResponse::id, Function.identity()));
        return rows.stream()
                .map(r -> {
                    PlaceResponse p = described.get(r.placeId().toString());
                    return p == null ? null : new RecommendationResponse(r.id().toString(), r.senderName(),
                            r.message(), r.createdAt(), p);
                })
                .filter(Objects::nonNull)
                .toList();
    }

    /** The recipient dismisses it, or the sender takes it back. Idempotent; anyone else gets 404. */
    @Transactional
    public void delete(UUID me, UUID id) {
        jdbc.sql("SELECT sender_id, recipient_id FROM recommendations WHERE id = :id").param("id", id)
                .query((rs, i) -> new UUID[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)})
                .optional()
                .ifPresent(pair -> {
                    if (!pair[0].equals(me) && !pair[1].equals(me)) {
                        throw new NotFoundException();
                    }
                    jdbc.sql("DELETE FROM recommendations WHERE id = :id").param("id", id).update();
                });
    }

    private boolean eligible(UUID recipient, UUID me, Place p) {
        return !recipient.equals(me) && !recipient.equals(p.getUserId()) && friendships.canView(recipient, p.getUserId());
    }
}
