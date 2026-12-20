package br.com.travelvibe.photo;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PhotoRepository extends JpaRepository<Photo, UUID> {

    List<Photo> findByPlaceIdInOrderByCreatedAt(Collection<UUID> placeIds);

    List<Photo> findByPlaceId(UUID placeId);

    long countByPlaceId(UUID placeId);
}
