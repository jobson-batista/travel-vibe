package br.dev.jobson.tv.trip;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.friendship.FriendshipService;
import br.dev.jobson.tv.place.Place;
import br.dev.jobson.tv.place.PlaceRepository;
import br.dev.jobson.tv.place.PlaceResponse;
import br.dev.jobson.tv.place.PlaceService;
import br.dev.jobson.tv.user.User;
import br.dev.jobson.tv.user.UserRepository;
import br.dev.jobson.tv.user.Usernames;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Trips. The owner can add accepted friends as participants; participants put their own places in the trip.
 * Who sees a trip: the owner, the participants, and friends of any of them. Each place inside still follows
 * RF09: it shows only to its author and the author's friends.
 */
@Service
public class TripService {

    public static final int MAX_MEMBERS = 20;
    private static final String NOT_A_FRIEND =
            "Só dá para adicionar seus amigos. Confira o nome de usuário ou o e-mail.";

    private static final Logger log = LoggerFactory.getLogger(TripService.class);

    private final TripRepository trips;
    private final TripMemberStore members;
    private final PlaceRepository places;
    private final PlaceService placeService;
    private final FriendshipService friendships;
    private final UserRepository users;
    private final TripStopStore stops;
    private final Clock clock;

    public TripService(TripRepository trips, TripMemberStore members, PlaceRepository places,
                       PlaceService placeService, FriendshipService friendships, UserRepository users,
                       TripStopStore stops, Clock clock) {
        this.trips = trips;
        this.members = members;
        this.stops = stops;
        this.places = places;
        this.placeService = placeService;
        this.friendships = friendships;
        this.users = users;
        this.clock = clock;
    }

    /** Trips I created and trips I was added to (the place form offers all of them). */
    @Transactional(readOnly = true)
    public List<TripResponse> mine(UUID me) {
        List<Trip> list = new ArrayList<>(trips.findByUserIdOrderByStartedOnDescCreatedAtDesc(me));
        list.addAll(trips.findAllById(members.tripsOf(me)));
        list.sort(Comparator.comparing(Trip::getStartedOn).reversed());
        Map<UUID, Long> counts = places.countByTrip(list.stream().map(Trip::getId).toList()).stream()
                .collect(Collectors.toMap(r -> (UUID) r[0], r -> (Long) r[1]));
        Map<UUID, String> owners = users.findByIdIn(list.stream().map(Trip::getUserId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(User::getId, User::getName));
        return list.stream().map(t -> {
            boolean mine = t.getUserId().equals(me);
            return summary(t, counts.getOrDefault(t.getId(), 0L), mine, true, mine ? null : owners.get(t.getUserId()));
        }).toList();
    }

    /** The trip, its participants and the places I may see, in visit order. */
    @Transactional(readOnly = true)
    public TripResponse get(UUID me, UUID id) {
        Trip t = trips.findById(id).orElseThrow(NotFoundException::new);
        List<TripMemberStore.MemberRow> rows = members.members(id);
        Set<UUID> myFriends = new HashSet<>(friendships.friendIds(me));
        boolean mine = t.getUserId().equals(me);
        boolean member = rows.stream().anyMatch(r -> r.userId().equals(me));
        boolean visible = mine || member || myFriends.contains(t.getUserId())
                || rows.stream().anyMatch(r -> myFriends.contains(r.userId()));
        if (!visible) {
            throw new NotFoundException();
        }
        java.util.function.Predicate<UUID> canOpen = owner -> owner != null
                && (owner.equals(me) || myFriends.contains(owner));
        List<Place> list = places.findByTripIdOrderByVisitedOnAscCreatedAtAsc(id).stream()
                .filter(p -> canOpen.test(p.getUserId()))
                .toList();
        List<TripStopStore.StopRow> stopRows = stops.stops(id);
        List<TripResponse.Stop> stopList = stopRows.stream().map(s -> new TripResponse.Stop(s.id().toString(),
                s.day(), s.name(), s.latitude(), s.longitude(), s.note(),
                canOpen.test(s.sourceOwnerId()) ? s.sourcePlaceId().toString() : null,
                canOpen.test(s.visitedOwnerId()) ? s.visitedPlaceId().toString() : null)).toList();
        String hash = stopsHash(stopRows);
        TripResponse.Route route = stopRows.size() < 2 ? null : stops.route(id)
                .filter(r -> r.stopsHash().equals(hash))
                .map(r -> new TripResponse.Route(r.geometry(), r.legMeters(), r.legSeconds(), r.computedAt()))
                .orElse(null);
        List<PlaceResponse> described = placeService.describe(list, me);
        User owner = users.findById(t.getUserId()).orElseThrow(NotFoundException::new);
        List<TripResponse.Member> people = new ArrayList<>();
        people.add(new TripResponse.Member(owner.getId().toString(), owner.getName(), avatar(owner.getAvatarId()),
                true, mine));
        rows.forEach(r -> people.add(new TripResponse.Member(r.userId().toString(), r.name(), avatar(r.avatarId()),
                false, r.userId().equals(me))));
        return new TripResponse(t.getId().toString(), t.getName(), t.getStartedOn(), t.getEndedOn(), list.size(),
                mine, mine || member, owner.getName(), described, people, stopList, route);
    }

    /** true if {@code me} created the trip or takes part in it: they plan its stops. 404 if the trip is gone. */
    @Transactional(readOnly = true)
    public boolean canEdit(UUID me, UUID id) {
        Trip t = trips.findById(id).orElseThrow(NotFoundException::new);
        return t.getUserId().equals(me) || members.isMember(id, me);
    }

    /** The trip's dates, to check a stop's day. */
    @Transactional(readOnly = true)
    public Trip find(UUID id) {
        return trips.findById(id).orElseThrow(NotFoundException::new);
    }

    /** Identifies the stops' positions in order: a stored route is valid while this matches. */
    static String stopsHash(List<TripStopStore.StopRow> rows) {
        StringBuilder sb = new StringBuilder();
        rows.forEach(r -> sb.append(String.format(Locale.ROOT, "%.5f,%.5f;", r.latitude(), r.longitude())));
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(sb.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Transactional
    public TripResponse create(UUID me, TripRequest r) {
        Trip t = new Trip(me, clock.instant());
        apply(t, r);
        trips.saveAndFlush(t);
        return summary(t, 0, true, true, null);
    }

    @Transactional
    public TripResponse update(UUID me, UUID id, TripRequest r) {
        Trip t = owned(me, id);
        apply(t, r);
        return summary(t, places.countByTrip(List.of(id)).stream().mapToLong(x -> (Long) x[1]).sum(), true, true, null);
    }

    /** Deletes the trip; its places stay, just without a trip. Idempotent. */
    @Transactional
    public void delete(UUID me, UUID id) {
        trips.findById(id).ifPresent(t -> {
            if (!t.getUserId().equals(me)) {
                throw new NotFoundException();
            }
            trips.delete(t);
        });
    }

    /**
     * The owner adds an accepted friend by email or username. Anyone else (unknown, not a friend) gets the same
     * answer, so this never tells who has an account.
     */
    @Transactional
    public TripResponse addMember(UUID me, UUID id, String login) {
        Trip t = owned(me, id);
        User friend = findByLogin(login)
                .filter(u -> !u.getId().equals(me) && friendships.canView(me, u.getId()))
                .orElseThrow(() -> login != null && isMe(me, login)
                        ? new BusinessException(HttpStatus.BAD_REQUEST, "Você já está na viagem: foi você que criou.")
                        : new BusinessException(HttpStatus.BAD_REQUEST, NOT_A_FRIEND));
        if (!members.isMember(id, friend.getId())) {
            if (members.count(id) >= MAX_MEMBERS) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "Uma viagem pode ter até 20 participantes.");
            }
            members.add(id, friend.getId(), clock.instant());
            log.info("Trip member added: tripId={} userId={}", t.getId(), friend.getId());
        }
        return get(me, id);
    }

    /** The owner removes anyone; a participant can leave. Their places leave the trip too. Idempotent. */
    @Transactional
    public void removeMember(UUID me, UUID id, UUID userId) {
        Trip t = trips.findById(id).orElseThrow(NotFoundException::new);
        if (!t.getUserId().equals(me) && !userId.equals(me)) {
            throw new NotFoundException();
        }
        if (userId.equals(t.getUserId())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "Quem criou a viagem não sai dela. Para encerrar, exclua a viagem.");
        }
        if (!t.getUserId().equals(me) && !members.isMember(id, me)) {
            throw new NotFoundException();
        }
        members.remove(id, userId);
        log.info("Trip member removed: tripId={} userId={} by={}", id, userId, me);
    }

    private Optional<User> findByLogin(String login) {
        if (login == null || login.isBlank()) {
            return Optional.empty();
        }
        String l = login.strip().toLowerCase(Locale.ROOT);
        return l.indexOf('@') > 0 ? users.findByEmail(l) : users.findByUsername(Usernames.normalize(l));
    }

    private boolean isMe(UUID me, String login) {
        return findByLogin(login).map(u -> u.getId().equals(me)).orElse(false);
    }

    private Trip owned(UUID me, UUID id) {
        Trip t = trips.findById(id).orElseThrow(NotFoundException::new);
        if (!t.getUserId().equals(me)) {
            throw new NotFoundException();
        }
        return t;
    }

    private static void apply(Trip t, TripRequest r) {
        if (r.endedOn() != null && r.endedOn().isBefore(r.startedOn())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "A volta não pode ser antes da ida.");
        }
        t.update(r.name().trim(), r.startedOn(), r.endedOn());
    }

    private static String avatar(UUID id) {
        return id == null ? null : id.toString();
    }

    private static TripResponse summary(Trip t, long count, boolean mine, boolean canPost, String author) {
        return new TripResponse(t.getId().toString(), t.getName(), t.getStartedOn(), t.getEndedOn(), count,
                mine, canPost, author, null, null, null, null);
    }
}
