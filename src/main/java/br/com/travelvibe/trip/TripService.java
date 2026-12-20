package br.com.travelvibe.trip;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.NotFoundException;
import br.com.travelvibe.friendship.FriendshipService;
import br.com.travelvibe.place.Place;
import br.com.travelvibe.place.PlaceRepository;
import br.com.travelvibe.place.PlaceResponse;
import br.com.travelvibe.place.PlaceService;
import br.com.travelvibe.user.User;
import br.com.travelvibe.user.UserRepository;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TripService {

    private final TripRepository trips;
    private final PlaceRepository places;
    private final PlaceService placeService;
    private final FriendshipService friendships;
    private final UserRepository users;
    private final Clock clock;

    public TripService(TripRepository trips, PlaceRepository places, PlaceService placeService,
                       FriendshipService friendships, UserRepository users, Clock clock) {
        this.trips = trips;
        this.places = places;
        this.placeService = placeService;
        this.friendships = friendships;
        this.users = users;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<TripResponse> mine(UUID me) {
        List<Trip> list = trips.findByUserIdOrderByStartedOnDescCreatedAtDesc(me);
        Map<UUID, Long> counts = places.countByTrip(list.stream().map(Trip::getId).toList()).stream()
                .collect(java.util.stream.Collectors.toMap(r -> (UUID) r[0], r -> (Long) r[1]));
        return list.stream().map(t -> summary(t, counts.getOrDefault(t.getId(), 0L), true, null)).toList();
    }

    /** The trip and its places in visit order. Visible to the owner and their accepted friends. */
    @Transactional(readOnly = true)
    public TripResponse get(UUID me, UUID id) {
        Trip t = trips.findById(id).orElseThrow(NotFoundException::new);
        if (!friendships.canView(me, t.getUserId())) {
            throw new NotFoundException();
        }
        List<Place> list = places.findByTripIdOrderByVisitedOnAscCreatedAtAsc(id);
        List<PlaceResponse> described = placeService.describe(list, me);
        String author = users.findById(t.getUserId()).map(User::getName).orElse(null);
        return new TripResponse(t.getId().toString(), t.getName(), t.getStartedOn(), t.getEndedOn(), list.size(),
                t.getUserId().equals(me), author, described);
    }

    @Transactional
    public TripResponse create(UUID me, TripRequest r) {
        Trip t = new Trip(me, clock.instant());
        apply(t, r);
        trips.saveAndFlush(t);
        return summary(t, 0, true, null);
    }

    @Transactional
    public TripResponse update(UUID me, UUID id, TripRequest r) {
        Trip t = owned(me, id);
        apply(t, r);
        return summary(t, places.countByTrip(List.of(id)).stream().mapToLong(x -> (Long) x[1]).sum(), true, null);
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

    private static TripResponse summary(Trip t, long count, boolean mine, String author) {
        return new TripResponse(t.getId().toString(), t.getName(), t.getStartedOn(), t.getEndedOn(), count,
                mine, author, null);
    }
}
