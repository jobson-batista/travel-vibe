package br.dev.jobson.tv.trip;

import java.sql.Array;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Stops and stored routes of trips. Parameterized SQL only. */
@Repository
public class TripStopStore {

    /** A stop, with the owners of the places it points to (to hide links the viewer may not follow). */
    public record StopRow(UUID id, int position, LocalDate day, String name, double latitude, double longitude,
                          String note, UUID sourcePlaceId, UUID sourceOwnerId, UUID visitedPlaceId,
                          UUID visitedOwnerId) {}

    public record RouteRow(String stopsHash, String geometry, int[] legMeters, int[] legSeconds, Instant computedAt) {}

    /** Distance in metres within which a place registered in the trip marks the nearest stop as visited. */
    public static final int VISITED_RADIUS_M = 300;

    private final JdbcClient jdbc;

    public TripStopStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<StopRow> stops(UUID tripId) {
        return jdbc.sql("""
                SELECT s.id, s.position, s.day, s.name, s.latitude, s.longitude, s.note,
                       s.source_place_id, sp.user_id, s.visited_place_id, vp.user_id
                FROM trip_stops s
                LEFT JOIN places sp ON sp.id = s.source_place_id
                LEFT JOIN places vp ON vp.id = s.visited_place_id
                WHERE s.trip_id = :t ORDER BY s.position, s.created_at""")
                .param("t", tripId)
                .query((rs, i) -> {
                    Date day = rs.getDate(3);
                    return new StopRow(rs.getObject(1, UUID.class), rs.getInt(2), day == null ? null : day.toLocalDate(),
                            rs.getString(4), rs.getDouble(5), rs.getDouble(6), rs.getString(7),
                            rs.getObject(8, UUID.class), rs.getObject(9, UUID.class), rs.getObject(10, UUID.class),
                            rs.getObject(11, UUID.class));
                })
                .list();
    }

    public long count(UUID tripId) {
        return jdbc.sql("SELECT count(*) FROM trip_stops WHERE trip_id = :t")
                .param("t", tripId).query(Long.class).single();
    }

    public void add(UUID tripId, UUID id, LocalDate day, String name, double latitude, double longitude, String note,
                    UUID sourcePlaceId, UUID addedBy, Instant now) {
        jdbc.sql("""
                INSERT INTO trip_stops (id, trip_id, position, day, name, latitude, longitude, note, source_place_id,
                                        added_by, created_at)
                VALUES (:id, :t, (SELECT coalesce(max(position), -1) + 1 FROM trip_stops WHERE trip_id = :t),
                        :day, :name, :lat, :lon, :note, :src, :by, :now)""")
                .param("id", id).param("t", tripId).param("day", day == null ? null : Date.valueOf(day))
                .param("name", name).param("lat", latitude).param("lon", longitude).param("note", note)
                .param("src", sourcePlaceId).param("by", addedBy).param("now", Timestamp.from(now))
                .update();
    }

    /** Changes name, day and note. Returns false if the stop is not in this trip. */
    public boolean update(UUID tripId, UUID stopId, String name, LocalDate day, String note) {
        return jdbc.sql("UPDATE trip_stops SET name = :name, day = :day, note = :note WHERE id = :s AND trip_id = :t")
                .param("name", name).param("day", day == null ? null : Date.valueOf(day)).param("note", note)
                .param("s", stopId).param("t", tripId).update() > 0;
    }

    public void delete(UUID tripId, UUID stopId) {
        jdbc.sql("DELETE FROM trip_stops WHERE id = :s AND trip_id = :t")
                .param("s", stopId).param("t", tripId).update();
    }

    /** Sets the order; {@code ids} must be exactly the trip's stops (checked by the caller). */
    public void reorder(UUID tripId, List<UUID> ids) {
        for (int i = 0; i < ids.size(); i++) {
            jdbc.sql("UPDATE trip_stops SET position = :p WHERE id = :s AND trip_id = :t")
                    .param("p", i).param("s", ids.get(i)).param("t", tripId).update();
        }
    }

    /**
     * A place registered in the trip marks the nearest not-yet-visited stop within {@link #VISITED_RADIUS_M} as
     * visited. A place already linked to a stop links nothing else. Flat-earth distance: fine at this range.
     */
    public void markVisited(UUID tripId, UUID placeId, double latitude, double longitude) {
        jdbc.sql("""
                UPDATE trip_stops SET visited_place_id = :p
                WHERE id = (
                    SELECT id FROM trip_stops
                    WHERE trip_id = :t AND visited_place_id IS NULL
                      AND power((latitude - :lat) * 111320, 2)
                        + power((longitude - :lon) * 111320 * cos(radians(:lat)), 2) <= :r2
                    ORDER BY power((latitude - :lat) * 111320, 2)
                           + power((longitude - :lon) * 111320 * cos(radians(:lat)), 2)
                    LIMIT 1)
                  AND NOT EXISTS (SELECT 1 FROM trip_stops WHERE visited_place_id = :p)""")
                .param("p", placeId).param("t", tripId).param("lat", latitude).param("lon", longitude)
                .param("r2", (double) VISITED_RADIUS_M * VISITED_RADIUS_M)
                .update();
    }

    public Optional<RouteRow> route(UUID tripId) {
        return jdbc.sql("""
                SELECT stops_hash, geometry, leg_meters, leg_seconds, computed_at FROM trip_routes
                WHERE trip_id = :t""")
                .param("t", tripId)
                .query((rs, i) -> new RouteRow(rs.getString(1), rs.getString(2), ints(rs.getArray(3)),
                        ints(rs.getArray(4)), rs.getTimestamp(5).toInstant()))
                .optional();
    }

    public void saveRoute(UUID tripId, RouteRow r) {
        jdbc.sql("""
                INSERT INTO trip_routes (trip_id, stops_hash, geometry, leg_meters, leg_seconds, computed_at)
                VALUES (:t, :h, :g, :m, :s, :at)
                ON CONFLICT (trip_id) DO UPDATE SET stops_hash = :h, geometry = :g, leg_meters = :m,
                    leg_seconds = :s, computed_at = :at""")
                .param("t", tripId).param("h", r.stopsHash()).param("g", r.geometry())
                .param("m", boxed(r.legMeters())).param("s", boxed(r.legSeconds()))
                .param("at", Timestamp.from(r.computedAt()))
                .update();
    }

    private static Integer[] boxed(int[] values) {
        Integer[] out = new Integer[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = values[i];
        }
        return out;
    }

    private static int[] ints(Array array) throws SQLException {
        Object[] values = (Object[]) array.getArray();
        int[] out = new int[values.length];
        for (int i = 0; i < values.length; i++) {
            out[i] = ((Number) values[i]).intValue();
        }
        return out;
    }
}
