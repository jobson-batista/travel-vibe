package br.com.travelvibe.trip;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Trip participants (besides the owner). Parameterized SQL only. */
@Repository
public class TripMemberStore {

    public record MemberRow(UUID userId, String name, UUID avatarId) {}

    private final JdbcClient jdbc;

    public TripMemberStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isMember(UUID tripId, UUID userId) {
        return jdbc.sql("SELECT count(*) FROM trip_members WHERE trip_id = :t AND user_id = :u")
                .param("t", tripId).param("u", userId).query(Long.class).single() > 0;
    }

    public void add(UUID tripId, UUID userId, Instant now) {
        jdbc.sql("""
                INSERT INTO trip_members (trip_id, user_id, added_at) VALUES (:t, :u, :now)
                ON CONFLICT DO NOTHING""")
                .param("t", tripId).param("u", userId).param("now", Timestamp.from(now)).update();
    }

    /** Removes the member and takes their places out of the trip (they stay registered). */
    public void remove(UUID tripId, UUID userId) {
        jdbc.sql("DELETE FROM trip_members WHERE trip_id = :t AND user_id = :u")
                .param("t", tripId).param("u", userId).update();
        jdbc.sql("UPDATE places SET trip_id = NULL WHERE trip_id = :t AND user_id = :u")
                .param("t", tripId).param("u", userId).update();
    }

    public long count(UUID tripId) {
        return jdbc.sql("SELECT count(*) FROM trip_members WHERE trip_id = :t")
                .param("t", tripId).query(Long.class).single();
    }

    public List<MemberRow> members(UUID tripId) {
        return jdbc.sql("""
                SELECT u.id, u.name, u.avatar_id FROM trip_members m JOIN users u ON u.id = m.user_id
                WHERE m.trip_id = :t ORDER BY m.added_at, u.name""")
                .param("t", tripId)
                .query((rs, i) -> new MemberRow(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getObject(3, UUID.class)))
                .list();
    }

    public List<UUID> memberIds(UUID tripId) {
        return jdbc.sql("SELECT user_id FROM trip_members WHERE trip_id = :t")
                .param("t", tripId).query(UUID.class).list();
    }

    /** Trips where the user takes part without being the owner. */
    public List<UUID> tripsOf(UUID userId) {
        return jdbc.sql("SELECT trip_id FROM trip_members WHERE user_id = :u")
                .param("u", userId).query(UUID.class).list();
    }
}
