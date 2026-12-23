package br.dev.jobson.tv.trip;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.place.Place;
import br.dev.jobson.tv.place.PlaceService;
import br.dev.jobson.tv.route.RouteException;
import br.dev.jobson.tv.route.Router;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Trip planner: the stops of a trip and its driving route. The owner and the participants plan; whoever sees the
 * trip sees the plan. Every change answers with the whole trip, as {@link TripService#get} gives it.
 */
@Service
public class TripStopService {

    public static final int MAX_STOPS = 50;
    private static final Logger log = LoggerFactory.getLogger(TripStopService.class);

    private final TripService trips;
    private final TripStopStore stops;
    private final PlaceService places;
    private final Router router;
    private final Clock clock;

    public TripStopService(TripService trips, TripStopStore stops, PlaceService places, Router router, Clock clock) {
        this.trips = trips;
        this.stops = stops;
        this.places = places;
        this.router = router;
        this.clock = clock;
    }

    @Transactional
    public TripResponse add(UUID me, UUID tripId, TripStopRequest r) {
        Trip t = editable(me, tripId);
        if (stops.count(tripId) >= MAX_STOPS) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Uma viagem pode ter até 50 paradas.");
        }
        checkDay(t, r.day());
        String name = r.name().strip();
        double lat = r.latitude();
        double lon = r.longitude();
        if (r.sourcePlaceId() != null) {
            Place p = places.visible(me, r.sourcePlaceId()); // 404 if I may not see it
            name = p.getName();
            lat = p.getLatitude();
            lon = p.getLongitude();
        }
        stops.add(tripId, UUID.randomUUID(), r.day(), name, lat, lon, blankToNull(r.note()), r.sourcePlaceId(), me,
                clock.instant());
        return trips.get(me, tripId);
    }

    @Transactional
    public TripResponse update(UUID me, UUID tripId, UUID stopId, TripStopUpdate r) {
        Trip t = editable(me, tripId);
        checkDay(t, r.day());
        if (!stops.update(tripId, stopId, r.name().strip(), r.day(), blankToNull(r.note()))) {
            throw new NotFoundException();
        }
        return trips.get(me, tripId);
    }

    @Transactional
    public TripResponse delete(UUID me, UUID tripId, UUID stopId) {
        editable(me, tripId);
        stops.delete(tripId, stopId);
        return trips.get(me, tripId);
    }

    /** {@code ids}: every stop of the trip, once, in the new order. */
    @Transactional
    public TripResponse reorder(UUID me, UUID tripId, List<UUID> ids) {
        editable(me, tripId);
        List<UUID> current = stops.stops(tripId).stream().map(TripStopStore.StopRow::id).toList();
        if (ids.size() != current.size() || !new HashSet<>(ids).equals(new HashSet<>(current))) {
            throw new BusinessException(HttpStatus.CONFLICT,
                    "As paradas mudaram enquanto você editava. Abra a viagem de novo.");
        }
        stops.reorder(tripId, ids);
        return trips.get(me, tripId);
    }

    /**
     * Computes the driving route through the stops, unless the stored one still matches them. Only who plans the
     * trip may spend the quota.
     */
    @Transactional
    public TripResponse route(UUID me, UUID tripId) {
        editable(me, tripId);
        List<TripStopStore.StopRow> rows = stops.stops(tripId);
        if (rows.size() < 2) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Adicione pelo menos duas paradas para ver a rota.");
        }
        String hash = TripService.stopsHash(rows);
        boolean fresh = stops.route(tripId).filter(r -> r.stopsHash().equals(hash)).isPresent();
        if (!fresh) {
            List<Router.Point> points = rows.stream().map(s -> new Router.Point(s.latitude(), s.longitude())).toList();
            Router.Route route;
            try {
                route = router.route(points);
            } catch (RouteException e) {
                throw failure(e.reason());
            }
            stops.saveRoute(tripId, new TripStopStore.RouteRow(hash, route.geometry(), route.legMeters(),
                    route.legSeconds(), clock.instant()));
            log.info("Trip route computed: tripId={} stops={}", tripId, rows.size());
        }
        return trips.get(me, tripId);
    }

    private static BusinessException failure(RouteException.Reason reason) {
        return switch (reason) {
            case DISABLED -> new BusinessException(HttpStatus.SERVICE_UNAVAILABLE,
                    "O cálculo de rota pelas estradas não está ligado neste servidor.");
            case QUOTA -> new BusinessException(HttpStatus.SERVICE_UNAVAILABLE,
                    "O limite de rotas de hoje acabou. Tente de novo amanhã.");
            case UNROUTABLE -> new BusinessException(HttpStatus.BAD_REQUEST,
                    "Não achei um caminho de carro entre as paradas. Confira se alguma está longe de uma estrada.");
            case UNAVAILABLE -> new BusinessException(HttpStatus.BAD_GATEWAY,
                    "O serviço de rotas não respondeu. Tente de novo em instantes.");
        };
    }

    private Trip editable(UUID me, UUID tripId) {
        if (!trips.canEdit(me, tripId)) {
            throw new NotFoundException();
        }
        return trips.find(tripId);
    }

    private static void checkDay(Trip t, LocalDate day) {
        if (day == null) {
            return;
        }
        if (day.isBefore(t.getStartedOn()) || t.getEndedOn() != null && day.isAfter(t.getEndedOn())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "O dia da parada precisa estar entre a ida e a volta.");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
