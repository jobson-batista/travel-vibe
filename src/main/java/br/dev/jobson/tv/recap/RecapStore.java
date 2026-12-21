package br.dev.jobson.tv.recap;

import br.dev.jobson.tv.place.PlaceType;
import br.dev.jobson.tv.recap.RecapCalculator.Companion;
import br.dev.jobson.tv.recap.RecapCalculator.PlaceFact;
import br.dev.jobson.tv.recap.RecapCalculator.UnlockFact;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reads only the user's own rows, plus the names of accepted friends who share a trip with them. */
@Repository
public class RecapStore {

    private final JdbcClient jdbc;

    public RecapStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<PlaceFact> places(UUID userId, int year) {
        return jdbc.sql("""
                SELECT p.id, p.name, p.city, p.type, p.rating, p.visited_on, p.trip_id,
                       (SELECT f.id FROM photos f WHERE f.place_id = p.id ORDER BY f.created_at, f.id LIMIT 1) AS photo_id
                FROM places p
                WHERE p.user_id = :u AND p.visited_on >= :from AND p.visited_on < :to""")
                .param("u", userId).param("from", LocalDate.of(year, 1, 1)).param("to", LocalDate.of(year + 1, 1, 1))
                .query((rs, n) -> new PlaceFact(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("city"), PlaceType.valueOf(rs.getString("type")), rs.getInt("rating"),
                        rs.getDate("visited_on").toLocalDate(), rs.getObject("trip_id", UUID.class),
                        rs.getObject("photo_id", UUID.class)))
                .list();
    }

    Map<UUID, Integer> photosPerPlace(UUID userId, int year) {
        Map<UUID, Integer> out = new HashMap<>();
        jdbc.sql("""
                SELECT f.place_id, count(*) FROM photos f JOIN places p ON p.id = f.place_id
                WHERE p.user_id = :u AND p.visited_on >= :from AND p.visited_on < :to GROUP BY f.place_id""")
                .param("u", userId).param("from", LocalDate.of(year, 1, 1)).param("to", LocalDate.of(year + 1, 1, 1))
                .query((rs, n) -> out.put(rs.getObject(1, UUID.class), rs.getInt(2))).list();
        return out;
    }

    /**
     * For each trip the user has a place in: its owner and members other than the user, only if they are accepted
     * friends now. Someone who is not (or no longer) a friend never shows up.
     */
    List<Companion> companions(UUID userId) {
        return jdbc.sql("""
                WITH my_trips AS (SELECT DISTINCT trip_id FROM places WHERE user_id = :u AND trip_id IS NOT NULL),
                     people AS (
                         SELECT t.id AS trip_id, t.user_id FROM trips t JOIN my_trips m ON m.trip_id = t.id
                         UNION
                         SELECT tm.trip_id, tm.user_id FROM trip_members tm JOIN my_trips m ON m.trip_id = tm.trip_id)
                SELECT p.trip_id, u.id, u.name, u.username, u.avatar_id
                FROM people p JOIN users u ON u.id = p.user_id
                WHERE p.user_id <> :u AND EXISTS (
                    SELECT 1 FROM friendships f WHERE f.status = 'ACCEPTED'
                    AND ((f.requester_id = :u AND f.addressee_id = u.id) OR (f.addressee_id = :u AND f.requester_id = u.id)))""")
                .param("u", userId)
                .query((rs, n) -> new Companion(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class)))
                .list();
    }

    List<UnlockFact> unlocks(UUID userId) {
        return jdbc.sql("SELECT code, unlocked_at FROM user_achievements WHERE user_id = :u")
                .param("u", userId)
                .query((rs, n) -> new UnlockFact(rs.getString(1), rs.getTimestamp(2).toInstant())).list();
    }
}
