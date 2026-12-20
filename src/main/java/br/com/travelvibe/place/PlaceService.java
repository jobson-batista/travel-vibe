package br.com.travelvibe.place;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.NotFoundException;
import br.com.travelvibe.friendship.FriendshipService;
import br.com.travelvibe.photo.Photo;
import br.com.travelvibe.photo.PhotoRepository;
import br.com.travelvibe.photo.PhotoStorage;
import br.com.travelvibe.user.User;
import br.com.travelvibe.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class PlaceService {

    /** Result of a save: the place and whether it was just created. */
    public record SaveResult(PlaceResponse place, boolean created) {}

    private final PlaceRepository places;
    private final PhotoRepository photos;
    private final UserRepository users;
    private final FriendshipService friendships;
    private final PhotoStorage storage;
    private final Clock clock;

    public PlaceService(PlaceRepository places, PhotoRepository photos, UserRepository users,
                        FriendshipService friendships, PhotoStorage storage, Clock clock) {
        this.places = places;
        this.photos = photos;
        this.users = users;
        this.friendships = friendships;
        this.storage = storage;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<PlaceResponse> mine(UUID me) {
        return toResponses(places.findByUserIdOrderByVisitedOnDescCreatedAtDesc(me), me);
    }

    @Transactional(readOnly = true)
    public PlaceResponse get(UUID me, UUID id) {
        Place p = places.findById(id).orElseThrow(NotFoundException::new);
        if (!friendships.canView(me, p.getUserId())) {
            throw new NotFoundException();
        }
        return toResponses(List.of(p), me).getFirst();
    }

    /**
     * Creates or updates (idempotent PUT with an id generated on the phone). Only the owner may change it.
     * An edit older than the stored one is ignored (last edit wins).
     */
    @Transactional
    public SaveResult save(UUID me, UUID id, PlaceRequest r) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        if (r.visitedOn().isAfter(today.plusDays(1))) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "A data da visita não pode estar no futuro.");
        }
        // A phone clock set ahead must not "win" every future conflict.
        Instant editedAt = r.updatedAt().isAfter(now) ? now : r.updatedAt();

        Optional<Place> existing = places.findById(id);
        boolean created = existing.isEmpty();
        Place p;
        if (existing.isPresent()) {
            p = existing.get();
            if (!p.getUserId().equals(me)) {
                throw new NotFoundException();
            }
            if (!editedAt.isAfter(p.getUpdatedAt())) {
                return new SaveResult(toResponses(List.of(p), me).getFirst(), false);
            }
        } else {
            p = new Place(id, me, now);
        }
        p.update(r.name().trim(), r.type(), r.latitude(), r.longitude(), blankToNull(r.address()),
                blankToNull(r.city()), r.rating(), blankToNull(r.comment()), r.visitedOn(), editedAt);
        places.saveAndFlush(p);
        return new SaveResult(toResponses(List.of(p), me).getFirst(), created);
    }

    /** Deletes the place and its photos. Idempotent: does nothing if it no longer exists. */
    @Transactional
    public void delete(UUID me, UUID id) {
        places.findById(id).ifPresent(p -> {
            if (!p.getUserId().equals(me)) {
                throw new NotFoundException();
            }
            List<UUID> photoIds = photos.findByPlaceId(id).stream().map(Photo::getId).toList();
            places.delete(p);
            afterCommit(() -> photoIds.forEach(storage::delete));
        });
    }

    /** Friends' places, newest first, paged. */
    @Transactional(readOnly = true)
    public List<PlaceResponse> feed(UUID me, Instant before, int limit) {
        List<UUID> friends = friendships.friendIds(me);
        if (friends.isEmpty()) {
            return List.of();
        }
        return toResponses(places.feed(friends, before, PageRequest.of(0, limit)), me);
    }

    private List<PlaceResponse> toResponses(List<Place> list, UUID me) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<String>> photosByPlace = photos.findByPlaceIdInOrderByCreatedAt(ids(list, Place::getId))
                .stream().collect(Collectors.groupingBy(Photo::getPlaceId,
                        Collectors.mapping(f -> f.getId().toString(), Collectors.toList())));
        Map<UUID, String> names = users.findByIdIn(ids(list, Place::getUserId)).stream()
                .collect(Collectors.toMap(User::getId, User::getName));
        return list.stream().map(p -> PlaceResponse.of(p, names.get(p.getUserId()), p.getUserId().equals(me),
                photosByPlace.getOrDefault(p.getId(), List.of()))).toList();
    }

    private static Collection<UUID> ids(List<Place> list, Function<Place, UUID> field) {
        return list.stream().map(field).collect(Collectors.toSet());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
