package br.dev.jobson.tv.push;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for push subscriptions. Parameterised queries only; every change is limited to the signed-in user's rows. */
@Repository
public class PushSubscriptionStore {

    /** Devices kept per account; the oldest goes when a new one subscribes. */
    static final int MAX_PER_USER = 10;

    public record Subscription(UUID userId, String endpoint, String p256dh, String auth) {}

    private final JdbcClient jdbc;

    public PushSubscriptionStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Saves the device for {@code userId}. The same endpoint signed in with another account moves to this one: a
     * device only notifies the account that is using it.
     */
    public void save(UUID userId, String endpoint, String p256dh, String auth, Instant now) {
        jdbc.sql("""
                INSERT INTO push_subscriptions (id, user_id, endpoint, p256dh, auth, created_at, updated_at)
                VALUES (:id, :u, :e, :k, :a, :now, :now)
                ON CONFLICT (endpoint) DO UPDATE
                SET user_id = :u, p256dh = :k, auth = :a, updated_at = :now""")
                .param("id", UUID.randomUUID()).param("u", userId).param("e", endpoint).param("k", p256dh)
                .param("a", auth).param("now", Timestamp.from(now)).update();
        jdbc.sql("""
                DELETE FROM push_subscriptions WHERE user_id = :u AND id NOT IN (
                    SELECT id FROM push_subscriptions WHERE user_id = :u ORDER BY updated_at DESC LIMIT :max)""")
                .param("u", userId).param("max", MAX_PER_USER).update();
    }

    public void delete(UUID userId, String endpoint) {
        jdbc.sql("DELETE FROM push_subscriptions WHERE user_id = :u AND endpoint = :e")
                .param("u", userId).param("e", endpoint).update();
    }

    /** Removes a subscription the push service says no longer exists. */
    void deleteGone(String endpoint) {
        jdbc.sql("DELETE FROM push_subscriptions WHERE endpoint = :e").param("e", endpoint).update();
    }

    List<Subscription> forUsers(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT user_id, endpoint, p256dh, auth FROM push_subscriptions WHERE user_id IN (:ids)")
                .param("ids", userIds)
                .query((rs, n) -> new Subscription(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                        rs.getString(4)))
                .list();
    }
}
