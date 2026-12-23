package br.dev.jobson.tv.route;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class OrsRouterTest {

    private static final List<Router.Point> TWO = List.of(new Router.Point(-3.73, -38.52), new Router.Point(-4.56, -37.77));
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-23T12:00:00Z"), ZoneOffset.UTC);
    private final RestClient.Builder builder = RestClient.builder().baseUrl("https://ors.test")
            .defaultHeader("Authorization", "test-key");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

    private OrsRouter router(int dailyLimit) {
        return new OrsRouter(builder, true, dailyLimit, clock);
    }

    private void fail(HttpStatus status) {
        server.expect(requestTo("https://ors.test/v2/directions/driving-car"))
                .andRespond(withStatus(status).body("{\"error\":{\"code\":2010}}").contentType(MediaType.APPLICATION_JSON));
    }

    @Test
    void sendsLongitudeFirstWithTheKeyAndReadsEachLeg() {
        server.expect(requestTo("https://ors.test/v2/directions/driving-car"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "test-key"))
                .andExpect(content().json("{\"coordinates\":[[-38.52,-3.73],[-37.77,-4.56]]}"))
                .andRespond(withSuccess("""
                        {"routes":[{"summary":{"distance":160000},"geometry":"_p~iF~ps|U_ulLnnqC",
                          "segments":[{"distance":160123.6,"duration":7200.4,"steps":[]}],"way_points":[0,1]}]}""",
                        MediaType.APPLICATION_JSON));
        var r = router(10).route(TWO);
        assertThat(r.geometry()).isEqualTo("_p~iF~ps|U_ulLnnqC");
        assertThat(r.legMeters()).containsExactly(160124);
        assertThat(r.legSeconds()).containsExactly(7200);
        server.verify();
    }

    @Test
    void withoutSegmentsSplitsTheLineByItsWayPoints() {
        // Google's sample line: (38.5,-120.2) (40.7,-120.95) (43.252,-126.453)
        var item = new OrsRouter.RouteItem("_p~iF~ps|U_ulLnnqC_mqNvxq`@", null, List.of(0, 1, 2));
        var r = OrsRouter.convert(item, 2);
        assertThat(r.legMeters()[0]).isBetween(250_000, 260_000);
        assertThat(r.legMeters()[1]).isBetween(520_000, 560_000);
        assertThat(r.legSeconds()[0]).isEqualTo(Math.round(r.legMeters()[0] / (70_000 / 3600.0)));
        assertThatThrownBy(() -> OrsRouter.convert(new OrsRouter.RouteItem("_p~iF", null, List.of(0)), 2))
                .isInstanceOf(RouteException.class);
        assertThatThrownBy(() -> OrsRouter.Polyline.decode("_p~i"))
                .isInstanceOf(RouteException.class);
    }

    @Test
    void mapsTheServiceErrorsToReasons() {
        fail(HttpStatus.NOT_FOUND);
        fail(HttpStatus.FORBIDDEN);
        fail(HttpStatus.TOO_MANY_REQUESTS);
        server.expect(requestTo("https://ors.test/v2/directions/driving-car")).andRespond(withServerError());
        server.expect(requestTo("https://ors.test/v2/directions/driving-car"))
                .andRespond(withSuccess("{\"routes\":[]}", MediaType.APPLICATION_JSON));
        var router = router(10);
        assertThat(reason(router)).isEqualTo(RouteException.Reason.UNROUTABLE);
        assertThat(reason(router)).isEqualTo(RouteException.Reason.QUOTA);
        assertThat(reason(router)).isEqualTo(RouteException.Reason.QUOTA);
        assertThat(reason(router)).isEqualTo(RouteException.Reason.UNAVAILABLE);
        assertThat(reason(router)).isEqualTo(RouteException.Reason.UNAVAILABLE);
    }

    @Test
    void stopsCallingOnceTheDailyLimitIsReachedAndWhenTurnedOff() {
        fail(HttpStatus.BAD_REQUEST);
        var router = router(1);
        assertThat(reason(router)).isEqualTo(RouteException.Reason.UNROUTABLE);
        assertThat(reason(router)).isEqualTo(RouteException.Reason.QUOTA); // not sent
        server.verify();

        var off = new OrsRouter(new RoutingProperties(null, " ", 0), clock);
        assertThat(off.enabled()).isFalse();
        assertThat(reason(off)).isEqualTo(RouteException.Reason.DISABLED);
        assertThatThrownBy(() -> router(5).route(TWO.subList(0, 1))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void propertiesNeedHttpsAndHaveDefaults() {
        var p = new RoutingProperties("", "k", -1);
        assertThat(p.orsUrl()).isEqualTo("https://api.heigit.org/openrouteservice");
        assertThat(p.dailyLimit()).isEqualTo(1800);
        assertThat(p.enabled()).isTrue();
        assertThatThrownBy(() -> new RoutingProperties("http://x", "k", 1)).isInstanceOf(IllegalArgumentException.class);
    }

    private static RouteException.Reason reason(OrsRouter router) {
        try {
            router.route(TWO);
            throw new AssertionError("expected a failure");
        } catch (RouteException e) {
            return e.reason();
        }
    }
}
