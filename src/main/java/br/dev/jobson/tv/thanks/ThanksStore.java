package br.dev.jobson.tv.thanks;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for "Valeu a dica". Parameterised queries; every read is limited to accepted friends of the user. */
@Repository
public class ThanksStore {

    public enum Reason { SAVED, RECOMMENDED, REFERRAL }

    public record Received(UUID placeId, String placeName, String giverName, UUID giverAvatarId, Reason reason,
                           Instant createdAt, boolean fresh) {}

    /** One owner's thanks not yet notified: how many, from how many friends, and the latest one. */
    public record Pending(UUID ownerId, int count, int givers, String lastGiver, String lastPlace) {}

    private static final String FRIENDS = """
            EXISTS (SELECT 1 FROM friendships f WHERE f.status = 'ACCEPTED'
                AND ((f.requester_id = %1$s AND f.addressee_id = %2$s) OR (f.requester_id = %2$s AND f.addressee_id = %1$s)))""";

    private final JdbcClient jdbc;

    public ThanksStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Owner of a place, if the user is an accepted friend of the owner (never the user's own place). */
    Optional<UUID> friendOwner(UUID placeId, UUID userId) {
        return jdbc.sql("SELECT p.user_id FROM places p WHERE p.id = :p AND p.user_id <> :u AND "
                        + FRIENDS.formatted(":u", "p.user_id"))
                .param("p", placeId).param("u", userId).query(UUID.class).optional();
    }

    /** What the user did with the tip; the strongest reason when there are several. Empty: nothing yet. */
    Optional<Reason> reason(UUID placeId, UUID userId) {
        return jdbc.sql("""
                SELECT CASE
                    WHEN EXISTS (SELECT 1 FROM place_referrals r WHERE r.source_place_id = :p AND r.user_id = :u) THEN 'REFERRAL'
                    WHEN EXISTS (SELECT 1 FROM recommendations r WHERE r.place_id = :p AND r.sender_id = :u) THEN 'RECOMMENDED'
                    WHEN EXISTS (SELECT 1 FROM saved_places s WHERE s.place_id = :p AND s.user_id = :u) THEN 'SAVED'
                END""")
                .param("p", placeId).param("u", userId).query(String.class).optional().map(Reason::valueOf);
    }

    boolean thanked(UUID placeId, UUID giverId) {
        return jdbc.sql("SELECT count(*) FROM tip_thanks WHERE place_id = :p AND giver_id = :g")
                .param("p", placeId).param("g", giverId).query(Integer.class).single() > 0;
    }

    /** true if it is new; a second tap changes nothing. */
    boolean add(UUID placeId, UUID giverId, UUID ownerId, Reason reason, Instant now) {
        return jdbc.sql("""
                INSERT INTO tip_thanks (place_id, giver_id, owner_id, reason, created_at)
                VALUES (:p, :g, :o, :r, :now) ON CONFLICT DO NOTHING""")
                .param("p", placeId).param("g", giverId).param("o", ownerId).param("r", reason.name())
                .param("now", Timestamp.from(now)).update() == 1;
    }

    /** The owner's latest thanks, only from people who are still friends. */
    List<Received> received(UUID ownerId, int limit) {
        return jdbc.sql("""
                SELECT t.place_id, p.name, g.name, g.avatar_id, t.reason, t.created_at, t.seen_at IS NULL
                FROM tip_thanks t JOIN places p ON p.id = t.place_id JOIN users g ON g.id = t.giver_id
                WHERE t.owner_id = :o AND\s""" + FRIENDS.formatted(":o", "t.giver_id") + """
                \sORDER BY t.created_at DESC LIMIT :limit""")
                .param("o", ownerId).param("limit", limit)
                .query((rs, n) -> new Received(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getObject(4, UUID.class), Reason.valueOf(rs.getString(5)), rs.getTimestamp(6).toInstant(),
                        rs.getBoolean(7)))
                .list();
    }

    void markSeen(UUID ownerId, Instant now) {
        jdbc.sql("UPDATE tip_thanks SET seen_at = :now WHERE owner_id = :o AND seen_at IS NULL")
                .param("now", Timestamp.from(now)).param("o", ownerId).update();
    }

    /** Thanks not notified yet, grouped by owner (only from people who are still friends). */
    List<Pending> pending() {
        return jdbc.sql("""
                SELECT t.owner_id, count(*), count(DISTINCT t.giver_id),
                       (array_agg(g.name ORDER BY t.created_at DESC))[1],
                       (array_agg(p.name ORDER BY t.created_at DESC))[1]
                FROM tip_thanks t JOIN users g ON g.id = t.giver_id JOIN places p ON p.id = t.place_id
                WHERE t.notified_at IS NULL AND\s""" + FRIENDS.formatted("t.owner_id", "t.giver_id") + """
                \sGROUP BY t.owner_id""")
                .query((rs, n) -> new Pending(rs.getObject(1, UUID.class), rs.getInt(2), rs.getInt(3), rs.getString(4),
                        rs.getString(5)))
                .list();
    }

    /** Marks everything pending as notified, also what came from someone who is no longer a friend. */
    void markNotified(UUID ownerId, Instant now) {
        jdbc.sql("UPDATE tip_thanks SET notified_at = :now WHERE owner_id = :o AND notified_at IS NULL")
                .param("now", Timestamp.from(now)).param("o", ownerId).update();
    }
}
