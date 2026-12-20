package br.com.travelvibe.place;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL for "Quero ir" (saved places) and comments. Parameterised queries only. */
@Repository
public class PlaceSocialStore {

    /** A comment row with its author's display name. */
    public record CommentRow(UUID id, UUID placeId, UUID authorId, String authorName, UUID authorAvatar, String text,
                             Instant createdAt) {}

    private final JdbcClient jdbc;

    public PlaceSocialStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // ---------- Saved places ----------

    public void save(UUID userId, UUID placeId, Instant now) {
        jdbc.sql("""
                INSERT INTO saved_places (user_id, place_id, created_at) VALUES (:u, :p, :now)
                ON CONFLICT (user_id, place_id) DO NOTHING""")
                .param("u", userId).param("p", placeId).param("now", java.sql.Timestamp.from(now)).update();
    }

    public void unsave(UUID userId, UUID placeId) {
        jdbc.sql("DELETE FROM saved_places WHERE user_id = :u AND place_id = :p")
                .param("u", userId).param("p", placeId).update();
    }

    /** Ids of my saved places, newest first. */
    public List<UUID> savedIds(UUID userId) {
        return jdbc.sql("SELECT place_id FROM saved_places WHERE user_id = :u ORDER BY created_at DESC")
                .param("u", userId).query(UUID.class).list();
    }

    public Set<UUID> savedAmong(UUID userId, Collection<UUID> placeIds) {
        if (placeIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jdbc.sql("SELECT place_id FROM saved_places WHERE user_id = :u AND place_id IN (:ids)")
                .param("u", userId).param("ids", placeIds).query(UUID.class).list());
    }

    // ---------- Comments ----------

    public Map<UUID, Integer> commentCounts(Collection<UUID> placeIds) {
        if (placeIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("SELECT place_id, count(*) AS n FROM place_comments WHERE place_id IN (:ids) GROUP BY place_id")
                .param("ids", placeIds)
                .query((rs, i) -> Map.entry(rs.getObject("place_id", UUID.class), rs.getInt("n")))
                .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public List<CommentRow> comments(UUID placeId) {
        return jdbc.sql("""
                SELECT c.id, c.place_id, c.author_id, u.name, u.avatar_id, c.text, c.created_at
                FROM place_comments c JOIN users u ON u.id = c.author_id
                WHERE c.place_id = :p ORDER BY c.created_at, c.id""")
                .param("p", placeId)
                .query((rs, i) -> new CommentRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6),
                        rs.getTimestamp(7).toInstant()))
                .list();
    }

    public CommentRow addComment(UUID placeId, UUID authorId, String authorName, UUID authorAvatar, String text,
                                 Instant now) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO place_comments (id, place_id, author_id, text, created_at)
                VALUES (:id, :p, :a, :t, :now)""")
                .param("id", id).param("p", placeId).param("a", authorId).param("t", text)
                .param("now", java.sql.Timestamp.from(now)).update();
        return new CommentRow(id, placeId, authorId, authorName, authorAvatar, text, now);
    }

    /** [comment author, place owner] for a comment, if it exists. */
    public java.util.Optional<UUID[]> commentOwners(UUID commentId) {
        return jdbc.sql("""
                SELECT c.author_id, p.user_id FROM place_comments c JOIN places p ON p.id = c.place_id
                WHERE c.id = :id""")
                .param("id", commentId)
                .query((rs, i) -> new UUID[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)})
                .optional();
    }

    public void deleteComment(UUID commentId) {
        jdbc.sql("DELETE FROM place_comments WHERE id = :id").param("id", commentId).update();
    }
}
