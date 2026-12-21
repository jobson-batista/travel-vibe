package br.dev.jobson.tv.place;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for the number on the "Amigos" tab. Parameterised queries only. */
@Repository
public class FriendNewsStore {

    /**
     * What waits for the user: friend requests not answered yet and accepted friends' places published after the last
     * time the feed was seen.
     */
    public record FriendNews(int requests, int places) {}

    private final JdbcClient jdbc;

    public FriendNewsStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public FriendNews count(UUID userId) {
        return jdbc.sql("""
                SELECT (SELECT count(*) FROM friendships f
                        WHERE f.addressee_id = :u AND f.status = 'PENDING') AS requests,
                       (SELECT count(*) FROM places p
                        WHERE p.created_at > (SELECT feed_seen_at FROM users WHERE id = :u)
                          AND p.user_id IN (
                              SELECT CASE WHEN f.requester_id = :u THEN f.addressee_id ELSE f.requester_id END
                              FROM friendships f
                              WHERE f.status = 'ACCEPTED' AND (f.requester_id = :u OR f.addressee_id = :u))) AS places""")
                .param("u", userId)
                .query((rs, i) -> new FriendNews(rs.getInt("requests"), rs.getInt("places")))
                .single();
    }

    /** Only moves forward: a second device showing an older copy never brings seen places back. */
    public void markFeedSeen(UUID userId, Instant until) {
        jdbc.sql("UPDATE users SET feed_seen_at = :until WHERE id = :u AND feed_seen_at < :until")
                .param("u", userId).param("until", Timestamp.from(until)).update();
    }
}
