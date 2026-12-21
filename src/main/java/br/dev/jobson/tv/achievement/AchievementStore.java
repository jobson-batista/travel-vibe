package br.dev.jobson.tv.achievement;

import br.dev.jobson.tv.achievement.AchievementCalculator.PlaceFact;
import br.dev.jobson.tv.achievement.AchievementCalculator.Referral;
import br.dev.jobson.tv.achievement.AchievementCalculator.SavedFact;
import br.dev.jobson.tv.place.PlaceType;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for achievements. Parameterised queries only, always limited to one user's own rows. */
@Repository
public class AchievementStore {

    /** An unlocked achievement; {@code seenAt} null means the owner has not seen it in the app yet. */
    public record Unlocked(Instant unlockedAt, Instant seenAt) {}

    private final JdbcClient jdbc;

    public AchievementStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<PlaceFact> places(UUID userId) {
        return jdbc.sql("""
                SELECT p.id, p.type, p.latitude, p.longitude, p.city, p.trip_id, p.visited_on, p.created_at,
                       (p.tip_order IS NOT NULL OR p.tip_avoid IS NOT NULL OR p.price_level IS NOT NULL
                        OR p.best_time IS NOT NULL OR p.other_notes IS NOT NULL) AS has_tip,
                       (SELECT count(*) FROM photos f WHERE f.place_id = p.id) AS photos
                FROM places p WHERE p.user_id = :u""")
                .param("u", userId)
                .query((rs, n) -> new PlaceFact(rs.getObject("id", UUID.class), PlaceType.valueOf(rs.getString("type")),
                        rs.getDouble("latitude"), rs.getDouble("longitude"), rs.getString("city"),
                        rs.getObject("trip_id", UUID.class), rs.getDate("visited_on").toLocalDate(),
                        rs.getTimestamp("created_at").toInstant(), rs.getBoolean("has_tip"), rs.getInt("photos")))
                .list();
    }

    /** Places of accepted friends on the user's "Quero ir". */
    List<SavedFact> savedFromFriends(UUID userId) {
        return jdbc.sql("""
                SELECT s.place_id, p.user_id, p.latitude, p.longitude, s.created_at
                FROM saved_places s JOIN places p ON p.id = s.place_id
                WHERE s.user_id = :u AND p.user_id <> :u AND EXISTS (
                    SELECT 1 FROM friendships f WHERE f.status = 'ACCEPTED'
                    AND ((f.requester_id = :u AND f.addressee_id = p.user_id)
                      OR (f.addressee_id = :u AND f.requester_id = p.user_id)))""")
                .param("u", userId)
                .query((rs, n) -> new SavedFact(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getDouble(3),
                        rs.getDouble(4), rs.getTimestamp(5).toInstant()))
                .list();
    }

    Set<UUID> referralPlaces(UUID userId) {
        return new HashSet<>(jdbc.sql("SELECT place_id FROM place_referrals WHERE user_id = :u")
                .param("u", userId).query(UUID.class).list());
    }

    void addReferral(UUID userId, Referral r, Instant now) {
        jdbc.sql("""
                INSERT INTO place_referrals (place_id, user_id, source_place_id, source_user_id, created_at)
                VALUES (:p, :u, :sp, :su, :now) ON CONFLICT (place_id) DO NOTHING""")
                .param("p", r.placeId()).param("u", userId).param("sp", r.sourcePlaceId())
                .param("su", r.sourceUserId()).param("now", Timestamp.from(now)).update();
    }

    /** true only for the call that marks the account's first check (safe with concurrent calls). */
    boolean markFirstCheck(UUID userId, Instant now) {
        return jdbc.sql("UPDATE users SET achievements_checked_at = :now WHERE id = :u AND achievements_checked_at IS NULL")
                .param("now", Timestamp.from(now)).param("u", userId).update() == 1;
    }

    /** Records the unlock; true if it is new. Never changes or removes an existing one. */
    boolean unlock(UUID userId, Achievement a, Instant now, boolean seen) {
        return jdbc.sql("""
                INSERT INTO user_achievements (user_id, code, unlocked_at, seen_at) VALUES (:u, :c, :now, :seen)
                ON CONFLICT (user_id, code) DO NOTHING""")
                .param("u", userId).param("c", a.name()).param("now", Timestamp.from(now))
                .param("seen", seen ? Timestamp.from(now) : null).update() == 1;
    }

    Map<String, Unlocked> unlocked(UUID userId) {
        Map<String, Unlocked> out = new LinkedHashMap<>();
        jdbc.sql("SELECT code, unlocked_at, seen_at FROM user_achievements WHERE user_id = :u ORDER BY unlocked_at")
                .param("u", userId)
                .query((rs, n) -> {
                    Timestamp seen = rs.getTimestamp(3);
                    out.put(rs.getString(1), new Unlocked(rs.getTimestamp(2).toInstant(),
                            seen == null ? null : seen.toInstant()));
                    return null;
                }).list();
        return out;
    }

    void markSeen(UUID userId, Instant now) {
        jdbc.sql("UPDATE user_achievements SET seen_at = :now WHERE user_id = :u AND seen_at IS NULL")
                .param("now", Timestamp.from(now)).param("u", userId).update();
    }
}
