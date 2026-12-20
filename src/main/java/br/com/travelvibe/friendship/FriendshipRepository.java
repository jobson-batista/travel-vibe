package br.com.travelvibe.friendship;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FriendshipRepository extends JpaRepository<Friendship, UUID> {

    @Query("""
            select f from Friendship f
            where (f.requesterId = :a and f.addresseeId = :b)
               or (f.requesterId = :b and f.addresseeId = :a)""")
    Optional<Friendship> findPair(@Param("a") UUID a, @Param("b") UUID b);

    @Query("select f from Friendship f where f.requesterId = :u or f.addresseeId = :u order by f.createdAt desc")
    List<Friendship> involving(@Param("u") UUID userId);

    @Query("""
            select case when f.requesterId = :u then f.addresseeId else f.requesterId end
            from Friendship f
            where f.status = br.com.travelvibe.friendship.Friendship.Status.ACCEPTED
              and (f.requesterId = :u or f.addresseeId = :u)""")
    List<UUID> friendIds(@Param("u") UUID userId);
}
