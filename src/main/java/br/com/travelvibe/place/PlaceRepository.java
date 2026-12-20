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
}
