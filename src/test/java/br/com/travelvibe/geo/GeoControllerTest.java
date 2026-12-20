package br.com.travelvibe.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.NotFoundException;
import br.com.travelvibe.common.RateLimiter;
import br.com.travelvibe.config.CurrentUser;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.ResourceAccessException;

class GeoControllerTest {

    private final Geocoder geocoder = mock(Geocoder.class);
    private final RateLimiter limiter = new RateLimiter(Duration.ofMinutes(15), Clock.systemUTC());
    private final GeoController controller = new GeoController(geocoder, limiter);
    private final CurrentUser me = new CurrentUser(UUID.randomUUID(), "Ana");
    private final GeoResult recife = new GeoResult("Marco Zero", "Marco Zero, Recife", "Recife", -8.06, -34.87);

    @Test
    void searchesOnceForTheSameTextWrittenDifferently() {
        when(geocoder.search("marco zero recife")).thenReturn(List.of(recife));
        assertThat(controller.search(me, "Marco  Zero RECIFE ")).containsExactly(recife);
        assertThat(controller.search(me, "marco zero recife")).containsExactly(recife);
        verify(geocoder, times(1)).search(anyString());
    }

    @Test
    void reverseLookupIsCachedByNearbyPointsAndNothingFoundIs404() {
        when(geocoder.reverse(-8.06, -34.87)).thenReturn(Optional.of(recife));
        assertThat(controller.reverse(me, -8.06, -34.87)).isEqualTo(recife);
        assertThat(controller.reverse(me, -8.06001, -34.87001)).isEqualTo(recife); // same ~11 m cell
        verify(geocoder, times(1)).reverse(anyDouble(), anyDouble());

        when(geocoder.reverse(0, 0)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> controller.reverse(me, 0, 0)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> controller.reverse(me, 0, 0)).isInstanceOf(NotFoundException.class);
        verify(geocoder, times(1)).reverse(0, 0); // the "nothing here" answer is cached too
    }

    @Test
    void limitsLookupsPerPerson() {
        when(geocoder.search(anyString())).thenReturn(List.of());
        for (int i = 0; i < 60; i++) {
            controller.search(me, "rua " + i);
        }
        assertThatThrownBy(() -> controller.search(me, "rua nova"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(e.getMessage()).isEqualTo("Muitas buscas. Aguarde alguns minutos.");
                });
        assertThat(controller.search(me, "rua 1")).isEmpty(); // cached answers are still served
    }

    @Test
    void anUnreachableServiceIsABadGatewayAndIsNotCached() {
        when(geocoder.search(anyString())).thenThrow(new ResourceAccessException("timeout"));
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> controller.search(me, "gramado"))
                    .isInstanceOfSatisfying(BusinessException.class,
                            e -> assertThat(e.status()).isEqualTo(HttpStatus.BAD_GATEWAY));
        }
        verify(geocoder, times(2)).search("gramado");
        verify(geocoder, never()).reverse(anyDouble(), anyDouble());
    }

    @Test
    void keepsAtMost500AnswersDroppingTheOldest() {
        when(geocoder.search(anyString())).thenReturn(List.of());
        RateLimiter generous = mock(RateLimiter.class);
        GeoController c = new GeoController(geocoder, generous);
        for (int i = 0; i <= 500; i++) {
            c.search(me, "lugar " + i);
        }
        c.search(me, "lugar 0"); // evicted: asked again
        c.search(me, "lugar 500"); // still cached
        verify(geocoder, times(2)).search("lugar 0");
        verify(geocoder, times(1)).search("lugar 500");
    }
}
