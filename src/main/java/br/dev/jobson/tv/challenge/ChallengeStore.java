package br.dev.jobson.tv.challenge;

import br.dev.jobson.tv.achievement.AchievementCalculator.PlaceFact;
import br.dev.jobson.tv.place.PlaceType;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for group challenges. Parameterised queries only. */
@Repository
public class ChallengeStore {

    public enum Status { INVITED, JOINED, LEFT }

    public record Row(UUID id, UUID creatorId, String creatorName, String title, int target, LocalDate startsOn,
                      LocalDate endsOn, Instant completedAt) {}

    public record Member(UUID userId, String name, String username, UUID avatarId, Status status) {}

    private static final String SELECT = """
            SELECT c.id, c.creator_id, u.name AS creator_name, c.title, c.target, c.starts_on, c.ends_on, c.completed_at
            FROM challenges c LEFT JOIN users u ON u.id = c.creator_id""";

    private final JdbcClient jdbc;

    public ChallengeStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp done = rs.getTimestamp("completed_at");
        return new Row(rs.getObject("id", UUID.class), rs.getObject("creator_id", UUID.class),
                rs.getString("creator_name"), rs.getString("title"), rs.getInt("target"),
                rs.getDate("starts_on").toLocalDate(), rs.getDate("ends_on").toLocalDate(),
                done == null ? null : done.toInstant());
    }

    void create(UUID id, UUID creator, String title, int target, LocalDate startsOn, LocalDate endsOn,
                Collection<UUID> invited, Instant now) {
        jdbc.sql("""
                INSERT INTO challenges (id, creator_id, title, target, starts_on, ends_on, created_at)
                VALUES (:id, :creator, :title, :target, :starts, :ends, :now)""")
                .param("id", id).param("creator", creator).param("title", title).param("target", target)
                .param("starts", startsOn).param("ends", endsOn).param("now", Timestamp.from(now)).update();
        addMember(id, creator, Status.JOINED, now);
        for (UUID u : invited) {
            addMember(id, u, Status.INVITED, now);
        }
    }

    private void addMember(UUID challenge, UUID user, Status status, Instant now) {
        jdbc.sql("""
                INSERT INTO challenge_members (challenge_id, user_id, status, invited_at)
                VALUES (:c, :u, :s, :now) ON CONFLICT DO NOTHING""")
                .param("c", challenge).param("u", user).param("s", status.name()).param("now", Timestamp.from(now))
                .update();
    }

    Optional<Row> find(UUID id) {
        return jdbc.sql(SELECT + " WHERE c.id = :id").param("id", id).query((rs, n) -> row(rs)).optional();
    }

    /** Challenges the user was invited to or takes part in (not the ones they left), most recent first. */
    List<Row> of(UUID userId) {
        return jdbc.sql(SELECT + """
                 JOIN challenge_members m ON m.challenge_id = c.id
                WHERE m.user_id = :u AND m.status IN ('INVITED', 'JOINED')
                ORDER BY c.ends_on DESC, c.created_at DESC""")
                .param("u", userId).query((rs, n) -> row(rs)).list();
    }

    /** Challenges not yet over (or not yet started) that the user takes part in or was invited to. */
    int openCount(UUID userId, LocalDate today) {
        return jdbc.sql("""
                SELECT count(*) FROM challenges c JOIN challenge_members m ON m.challenge_id = c.id
                WHERE m.user_id = :u AND m.status IN ('INVITED', 'JOINED') AND c.ends_on >= :today""")
                .param("u", userId).param("today", today).query(Integer.class).single();
    }

    /** Challenges the user takes part in whose goal is still open: a new place may complete them. */
    List<UUID> openJoined(UUID userId) {
        return jdbc.sql("""
                SELECT c.id FROM challenges c JOIN challenge_members m ON m.challenge_id = c.id
                WHERE m.user_id = :u AND m.status = 'JOINED' AND c.completed_at IS NULL""")
                .param("u", userId).query(UUID.class).list();
    }

    Optional<Status> status(UUID challenge, UUID user) {
        return jdbc.sql("SELECT status FROM challenge_members WHERE challenge_id = :c AND user_id = :u")
                .param("c", challenge).param("u", user).query(String.class).optional().map(Status::valueOf);
    }

    List<Member> members(UUID challenge) {
        return jdbc.sql("""
                SELECT u.id, u.name, u.username, u.avatar_id, m.status
                FROM challenge_members m JOIN users u ON u.id = m.user_id
                WHERE m.challenge_id = :c ORDER BY m.status = 'JOINED' DESC, m.invited_at, u.name""")
                .param("c", challenge)
                .query((rs, n) -> new Member(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getObject(4, UUID.class), Status.valueOf(rs.getString(5))))
                .list();
    }

    void join(UUID challenge, UUID user) {
        jdbc.sql("UPDATE challenge_members SET status = 'JOINED', left_at = NULL WHERE challenge_id = :c AND user_id = :u")
                .param("c", challenge).param("u", user).update();
    }

    void leave(UUID challenge, UUID user, Instant now) {
        jdbc.sql("UPDATE challenge_members SET status = 'LEFT', left_at = :now WHERE challenge_id = :c AND user_id = :u")
                .param("c", challenge).param("u", user).param("now", Timestamp.from(now)).update();
    }

    void decline(UUID challenge, UUID user) {
        jdbc.sql("DELETE FROM challenge_members WHERE challenge_id = :c AND user_id = :u AND status = 'INVITED'")
                .param("c", challenge).param("u", user).update();
    }

    /**
     * Places that may count for the group: visited within the period, by members who take part, or by members who
     * left, registered before they left.
     */
    List<PlaceFact> contributions(UUID challenge, LocalDate startsOn, LocalDate endsOn) {
        return jdbc.sql("""
                SELECT p.id, p.type, p.latitude, p.longitude, p.city, p.trip_id, p.visited_on, p.created_at
                FROM places p JOIN challenge_members m ON m.user_id = p.user_id AND m.challenge_id = :c
                WHERE p.visited_on BETWEEN :starts AND :ends
                  AND (m.status = 'JOINED' OR (m.status = 'LEFT' AND p.created_at < m.left_at))""")
                .param("c", challenge).param("starts", startsOn).param("ends", endsOn)
                .query((rs, n) -> new PlaceFact(rs.getObject("id", UUID.class), PlaceType.valueOf(rs.getString("type")),
                        rs.getDouble("latitude"), rs.getDouble("longitude"), rs.getString("city"),
                        rs.getObject("trip_id", UUID.class), rs.getDate("visited_on").toLocalDate(),
                        rs.getTimestamp("created_at").toInstant(), false, 0))
                .list();
    }

    /** true only for the call that marks the goal as reached. */
    boolean complete(UUID challenge, Instant now) {
        return jdbc.sql("UPDATE challenges SET completed_at = :now WHERE id = :c AND completed_at IS NULL")
                .param("now", Timestamp.from(now)).param("c", challenge).update() == 1;
    }

    /** People the user may invite: accepted friends, and the owner and members of trips the user is part of. */
    Set<UUID> invitable(UUID userId) {
        return new HashSet<>(jdbc.sql("""
                SELECT CASE WHEN f.requester_id = :u THEN f.addressee_id ELSE f.requester_id END
                FROM friendships f WHERE f.status = 'ACCEPTED' AND (f.requester_id = :u OR f.addressee_id = :u)
                UNION
                SELECT t.user_id FROM trips t JOIN trip_members tm ON tm.trip_id = t.id WHERE tm.user_id = :u
                UNION
                SELECT tm.user_id FROM trip_members tm JOIN trips t ON t.id = tm.trip_id
                WHERE t.user_id = :u OR EXISTS (
                    SELECT 1 FROM trip_members me WHERE me.trip_id = tm.trip_id AND me.user_id = :u)""")
                .param("u", userId).query(UUID.class).list());
    }

    /** Owner and members of a trip, if the user is one of them; empty otherwise. */
    List<UUID> tripPeople(UUID tripId, UUID userId) {
        List<UUID> people = jdbc.sql("""
                SELECT user_id FROM trips WHERE id = :t
                UNION SELECT user_id FROM trip_members WHERE trip_id = :t""")
                .param("t", tripId).query(UUID.class).list();
        return people.contains(userId) ? people : List.of();
    }
}
