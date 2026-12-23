package br.dev.jobson.tv.trip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.place.PlaceService;
import br.dev.jobson.tv.route.RouteException;
import br.dev.jobson.tv.route.Router;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class TripStopServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");
    private final TripService trips = mock(TripService.class);
    private final TripStopStore stops = mock(TripStopStore.class);
    private final Router router = mock(Router.class);
    private final TripStopService service = new TripStopService(trips, stops, mock(PlaceService.class), router,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID me = UUID.randomUUID();
    private final Trip trip = new Trip(me, NOW);

    @BeforeEach
    void setUp() {
        trip.update("Costa", LocalDate.of(2027, 1, 10), null);
        when(trips.canEdit(me, trip.getId())).thenReturn(true);
        when(trips.find(trip.getId())).thenReturn(trip);
    }

    private static TripStopStore.StopRow row(double lat) {
        return new TripStopStore.StopRow(UUID.randomUUID(), 0, null, "P", lat, 1, null, null, null, null, null);
    }

    @Test
    void aTripTakesUpToFiftyStopsAndOnlyDaysAfterTheStart() {
        when(stops.count(trip.getId())).thenReturn(50L);
        var request = new TripStopRequest("P", 1.0, 1.0, null, null, null);
        assertThatThrownBy(() -> service.add(me, trip.getId(), request)).hasMessageContaining("50 paradas");
        assertThatThrownBy(() -> service.update(me, trip.getId(), UUID.randomUUID(),
                new TripStopUpdate("P", LocalDate.of(2027, 1, 9), null))).hasMessageContaining("entre a ida e a volta");
        assertThatThrownBy(() -> service.update(me, trip.getId(), UUID.randomUUID(), new TripStopUpdate("P", null, " ")))
                .isInstanceOf(NotFoundException.class); // not a stop of this trip
        UUID other = UUID.randomUUID();
        assertThatThrownBy(() -> service.delete(UUID.randomUUID(), other, UUID.randomUUID()))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void aRouteNeedsTwoStopsAndEachFailureHasItsOwnMessage() {
        when(stops.stops(trip.getId())).thenReturn(List.of(row(1)));
        assertThatThrownBy(() -> service.route(me, trip.getId())).hasMessageContaining("duas paradas");

        when(stops.stops(trip.getId())).thenReturn(List.of(row(1), row(2)));
        when(stops.route(trip.getId())).thenReturn(Optional.empty());
        for (var reason : RouteException.Reason.values()) {
            org.mockito.Mockito.doThrow(new RouteException(reason)).when(router).route(anyList());
            var e = (BusinessException) org.assertj.core.api.Assertions.catchThrowable(() -> service.route(me, trip.getId()));
            assertThat(e.getMessage()).isNotBlank();
            assertThat(e.status()).isIn(HttpStatus.SERVICE_UNAVAILABLE, HttpStatus.BAD_REQUEST, HttpStatus.BAD_GATEWAY);
        }
    }

    @Test
    void theHashFollowsPositionsAndOrder() {
        var a = row(1);
        var b = row(2);
        assertThat(TripService.stopsHash(List.of(a, b))).isNotEqualTo(TripService.stopsHash(List.of(b, a)));
        assertThat(TripService.stopsHash(List.of(a, b))).isEqualTo(TripService.stopsHash(List.of(row(1), row(2))));
    }
}
