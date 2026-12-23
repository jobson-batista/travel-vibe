package br.dev.jobson.tv.place;

import br.dev.jobson.tv.achievement.AchievementService;
import br.dev.jobson.tv.challenge.ChallengeService;
import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.friendship.FriendshipService;
import br.dev.jobson.tv.photo.Photo;
import br.dev.jobson.tv.photo.PhotoRepository;
import br.dev.jobson.tv.photo.PhotoStorage;
import br.dev.jobson.tv.push.PushNotifier;
import br.dev.jobson.tv.trip.Trip;
import br.dev.jobson.tv.trip.TripMemberStore;
import br.dev.jobson.tv.trip.TripRepository;
import br.dev.jobson.tv.trip.TripStopStore;
import br.dev.jobson.tv.user.User;
import br.dev.jobson.tv.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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

    /** A comment as the API returns it. {@code canDelete}: the author or the place owner. */
    public record CommentResponse(String id, String authorName, String authorAvatar, String text, Instant createdAt,
                                  boolean mine, boolean canDelete) {}

    /** Upper bound for "all friends' places" (enough for a small group; keeps the answer small). */
    static final int MAX_FRIEND_PLACES = 2000;

    private final PlaceRepository places;
    private final PhotoRepository photos;
    private final UserRepository users;
    private final FriendshipService friendships;
    private final PhotoStorage storage;
    private final TripRepository trips;
    private final TripMemberStore tripMembers;
    private final TripStopStore tripStops;
    private final PlaceSocialStore social;
    private final PushNotifier push;
    private final AchievementService achievements;
    private final ChallengeService challenges;
    private final Clock clock;

    public PlaceService(PlaceRepository places, PhotoRepository photos, UserRepository users,
                        FriendshipService friendships, PhotoStorage storage, TripRepository trips, TripMemberStore tripMembers,
                        TripStopStore tripStops, PlaceSocialStore social, PushNotifier push, AchievementService achievements, ChallengeService challenges,
                        Clock clock) {
        this.places = places;
        this.photos = photos;
        this.users = users;
        this.friendships = friendships;
        this.storage = storage;
        this.trips = trips;
        this.tripMembers = tripMembers;
        this.tripStops = tripStops;
        this.social = social;
        this.push = push;
        this.achievements = achievements;
        this.challenges = challenges;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<PlaceResponse> mine(UUID me) {
        return toResponses(places.findByUserIdOrderByVisitedOnDescCreatedAtDesc(me), me);
    }

    @Transactional(readOnly = true)
    public PlaceResponse get(UUID me, UUID id) {
        return toResponses(List.of(visible(me, id)), me).getFirst();
    }

    /** The place, if {@code me} is its owner or an accepted friend of the owner; otherwise 404. */
    @Transactional(readOnly = true)
    public Place visible(UUID me, UUID id) {
        Place p = places.findById(id).orElseThrow(NotFoundException::new);
        if (!friendships.canView(me, p.getUserId())) {
            throw new NotFoundException();
        }
        return p;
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
        // A trip that is neither mine nor shared with me (or was deleted while offline) is ignored instead of
        // rejecting the whole place: a rejected save would be dropped from the phone's queue.
        UUID tripId = r.tripId() != null && trips.findById(r.tripId())
                .filter(t -> t.getUserId().equals(me) || tripMembers.isMember(t.getId(), me)).isPresent()
                ? r.tripId() : null;
        p.updateExtras(blankToNull(r.tipOrder()), blankToNull(r.tipAvoid()), r.priceLevel(),
                blankToNull(r.bestTime()), blankToNull(r.otherNotes()), tripId);
        places.saveAndFlush(p);
        if (tripId != null) {
            tripStops.markVisited(tripId, p.getId(), p.getLatitude(), p.getLongitude()); // "Cheguei" at a stop
        }
        PlaceResponse response = toResponses(List.of(p), me).getFirst();
        if (created) {
            notifyNewPlace(me, response);
        }
        achievements.evaluate(me); // a new place, city, type or tip may unlock an achievement
        challenges.evaluateFor(me); // and may complete a group goal
        return new SaveResult(response, created);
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

    /** All places of my accepted friends (for "perto de mim", the city guide and the friends' map). */
    @Transactional(readOnly = true)
    public List<PlaceResponse> friendsPlaces(UUID me) {
        List<UUID> friends = friendships.friendIds(me);
        if (friends.isEmpty()) {
            return List.of();
        }
        return toResponses(places.byAuthors(friends, PageRequest.of(0, MAX_FRIEND_PLACES)), me);
    }

    // ---------- "Quero ir" ----------

    @Transactional
    public void savePlace(UUID me, UUID placeId) {
        visible(me, placeId);
        social.save(me, placeId, clock.instant());
    }

    @Transactional
    public void unsavePlace(UUID me, UUID placeId) {
        social.unsave(me, placeId);
    }

    /** My saved places that I can still see (a friendship may have ended), newest saved first. */
    @Transactional(readOnly = true)
    public List<PlaceResponse> saved(UUID me) {
        List<UUID> ids = social.savedIds(me);
        if (ids.isEmpty()) {
            return List.of();
        }
        Set<UUID> allowed = new java.util.HashSet<>(friendships.friendIds(me));
        allowed.add(me);
        Map<UUID, Place> byId = places.findAllById(ids).stream()
                .filter(p -> allowed.contains(p.getUserId()))
                .collect(Collectors.toMap(Place::getId, Function.identity()));
        return toResponses(ids.stream().map(byId::get).filter(java.util.Objects::nonNull).toList(), me);
    }

    // ---------- Comments ----------

    @Transactional(readOnly = true)
    public List<CommentResponse> comments(UUID me, UUID placeId) {
        Place p = visible(me, placeId);
        return social.comments(placeId).stream().map(c -> comment(c, me, p.getUserId())).toList();
    }

    @Transactional
    public CommentResponse addComment(UUID me, UUID placeId, String text) {
        Place p = visible(me, placeId);
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Escreva o comentário.");
        }
        User author = users.findById(me).orElseThrow(NotFoundException::new);
        CommentResponse saved = comment(social.addComment(placeId, me, author.getName(), author.getAvatarId(), clean,
                clock.instant()), me, p.getUserId());
        if (!p.getUserId().equals(me)) {
            push.notify(List.of(p.getUserId()), new PushNotifier.Message(
                    author.getName() + " comentou em " + PushNotifier.shorten(p.getName(), 60),
                    PushNotifier.shorten(clean, 140), "/place/" + placeId, "comment-" + placeId));
        }
        return saved;
    }

    /** Tells the author's friends about a place registered just now (not about edits). */
    private void notifyNewPlace(UUID me, PlaceResponse place) {
        List<UUID> friends = friendships.friendIds(me);
        if (friends.isEmpty()) {
            return;
        }
        String where = place.city() == null ? "" : " em " + place.city();
        push.notify(friends, new PushNotifier.Message(
                place.authorName() + " registrou um lugar",
                PushNotifier.shorten(place.name() + where, 140), "/place/" + place.id(), "place-" + place.id()));
    }

    /** The author or the place owner may delete. Idempotent; someone else gets 404. */
    @Transactional
    public void deleteComment(UUID me, UUID commentId) {
        social.commentOwners(commentId).ifPresent(owners -> {
            if (!owners[0].equals(me) && !owners[1].equals(me)) {
                throw new NotFoundException();
            }
            social.deleteComment(commentId);
        });
    }

    private static CommentResponse comment(PlaceSocialStore.CommentRow c, UUID me, UUID placeOwner) {
        boolean mine = c.authorId().equals(me);
        return new CommentResponse(c.id().toString(), c.authorName(),
                c.authorAvatar() == null ? null : c.authorAvatar().toString(), c.text(), c.createdAt(), mine,
                mine || placeOwner.equals(me));
    }

    /** Builds the API view of places (photos, author, trip, saved, comment count) with a few bulk queries. */
    @Transactional(readOnly = true)
    public List<PlaceResponse> describe(List<Place> list, UUID me) {
        return toResponses(list, me);
    }

    private List<PlaceResponse> toResponses(List<Place> list, UUID me) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<String>> photosByPlace = photos.findByPlaceIdInOrderByCreatedAt(ids(list, Place::getId))
                .stream().collect(Collectors.groupingBy(Photo::getPlaceId,
                        Collectors.mapping(f -> f.getId().toString(), Collectors.toList())));
        Map<UUID, User> authors = users.findByIdIn(ids(list, Place::getUserId)).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Collection<UUID> placeIds = ids(list, Place::getId);
        Set<UUID> tripIds = list.stream().map(Place::getTripId).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, String> tripNames = tripIds.isEmpty() ? Map.of() : trips.findAllById(tripIds).stream()
                .collect(Collectors.toMap(Trip::getId, Trip::getName));
        Set<UUID> saved = social.savedAmong(me, placeIds);
        Map<UUID, Integer> commentCounts = social.commentCounts(placeIds);
        return list.stream().map(p -> PlaceResponse.of(p, new PlaceResponse.Context(
                authors.get(p.getUserId()).getName(), avatarOf(authors.get(p.getUserId())), p.getUserId().equals(me), photosByPlace.getOrDefault(p.getId(), List.of()),
                p.getTripId() == null ? null : tripNames.get(p.getTripId()), saved.contains(p.getId()),
                commentCounts.getOrDefault(p.getId(), 0)))).toList();
    }

    private static String avatarOf(User u) {
        return u.getAvatarId() == null ? null : u.getAvatarId().toString();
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
