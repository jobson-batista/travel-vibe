package br.com.travelvibe.place;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlaceRepository extends JpaRepository<Place, UUID> {

    List<Place> findByUserIdOrderByVisitedOnDescCreatedAtDesc(UUID userId);

    @Query("""
            select p from Place p
            where p.userId in :authors and p.createdAt < :before
            order by p.createdAt desc""")
    List<Place> feed(@Param("authors") Collection<UUID> authors, @Param("before") Instant before, Pageable page);

    /** Every place of the given authors (friends' places for "perto de mim", the city guide and the map). */
    @Query("select p from Place p where p.userId in :authors order by p.createdAt desc")
    List<Place> byAuthors(@Param("authors") Collection<UUID> authors, Pageable page);

    List<Place> findByTripIdOrderByVisitedOnAscCreatedAtAsc(UUID tripId);

    /** Rows of [tripId, count]. */
    @Query("select p.tripId, count(p) from Place p where p.tripId in :trips group by p.tripId")
    List<Object[]> countByTrip(@Param("trips") Collection<UUID> tripIds);
}
