package br.com.travelvibe.geo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.travelvibe.config.TravelProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

class NominatimClientTest {

    private final RestClient.Builder builder = RestClient.builder().baseUrl("https://nominatim.test");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final NominatimClient client = new NominatimClient(builder, 0);

    private void answer(String path, String json) {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://nominatim.test" + path)))
                .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
    }

    @Test
    void searchTurnsResultsIntoPlacesWithTheCity() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://nominatim.test/search")))
                .andExpect(queryParam("q", "marco%20zero"))
                .andExpect(queryParam("limit", "6"))
                .andRespond(withSuccess("""
                        [{"lat":"-8.06","lon":"-34.87","name":"Marco Zero","display_name":"Marco Zero, Recife, PE",
                          "address":{"county":"Região","town":"Recife"},"place_rank":30},
                         {"lat":"1","lon":"2","name":"","display_name":"Praça, Olinda, PE","address":{"village":7}},
                         {"lat":"3","lon":"4","display_name":null}]""", MediaType.APPLICATION_JSON));

        var results = client.search("marco zero");
        assertThat(results).hasSize(3);
        assertThat(results.get(0)).isEqualTo(new GeoResult("Marco Zero", "Marco Zero, Recife, PE", "Recife", -8.06, -34.87));
        assertThat(results.get(1).name()).isEqualTo("Praça"); // no name: first part of the address
        assertThat(results.get(1).city()).isNull(); // a value that is not text is ignored
        assertThat(results.get(2).name()).isNull();
        server.verify();
    }

    @Test
    void longTextIsCutToTheColumnSizes() {
        String longName = "n".repeat(150);
        answer("/search", "[{\"lat\":\"0\",\"lon\":\"0\",\"name\":\"" + longName + "\",\"display_name\":\""
                + "d".repeat(400) + "\",\"address\":{\"city\":\"" + "c".repeat(120) + "\"}}]");
        var r = client.search("x").getFirst();
        assertThat(r.name()).hasSize(120);
        assertThat(r.address()).hasSize(300);
        assertThat(r.city()).hasSize(100);
    }

    @Test
    void anEmptyAnswerIsAnEmptyList() {
        answer("/search", "null");
        assertThat(client.search("x")).isEmpty();
    }

    @Test
    void reverseFindsTheAddressOrNothing() {
        answer("/reverse", "{\"lat\":\"-8.06\",\"lon\":\"-34.87\",\"name\":\"Marco Zero\",\"display_name\":\"Marco Zero, Recife\",\"address\":{\"city\":\"Recife\"}}");
        answer("/reverse", "{\"error\":\"Unable to geocode\"}");
        answer("/reverse", "{\"name\":\"sem coordenadas\"}");
        answer("/reverse", "null");

        assertThat(client.reverse(-8.06, -34.87)).hasValueSatisfying(r -> assertThat(r.city()).isEqualTo("Recife"));
        assertThat(client.reverse(0, 0)).isEmpty(); // the service found nothing
        assertThat(client.reverse(0, 0)).isEmpty(); // an answer without coordinates
        assertThat(client.reverse(0, 0)).isEmpty(); // an empty answer
        server.verify();
    }

    @Test
    void serverErrorsReachTheCaller() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://nominatim.test/search"))).andRespond(withServerError());
        assertThatThrownBy(() -> client.search("x")).isInstanceOf(RestClientException.class);
    }

    @Test
    void waitsBetweenCallsToRespectTheUsagePolicy() {
        RestClient.Builder b = RestClient.builder().baseUrl("https://nominatim.test");
        MockRestServiceServer s = MockRestServiceServer.bindTo(b).build();
        NominatimClient slow = new NominatimClient(b, 200);
        s.expect(org.springframework.test.web.client.ExpectedCount.twice(),
                requestTo(org.hamcrest.Matchers.startsWith("https://nominatim.test/search")))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        long start = System.nanoTime();
        slow.search("a");
        slow.search("b");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(190));
    }

    @Test
    void anInterruptedWaitStopsTheCall() throws Exception {
        RestClient.Builder b = RestClient.builder().baseUrl("https://nominatim.test");
        MockRestServiceServer s = MockRestServiceServer.bindTo(b).build();
        NominatimClient slow = new NominatimClient(b, 60_000);
        s.expect(requestTo(org.hamcrest.Matchers.startsWith("https://nominatim.test/search")))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        slow.search("a");
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> slow.search("b")).isInstanceOf(IllegalStateException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void springBuildsTheRealClientFromTheConfiguration() {
        // The integration tests replace the Geocoder, so this is what checks that Spring can create the real one.
        var props = new TravelProperties("/tmp", false, 5, Duration.ofMinutes(15), "https://nominatim.test", "tv-test");
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.registerBean(TravelProperties.class, () -> props);
            context.register(NominatimClient.class);
            context.refresh();
            assertThat(context.getBean(Geocoder.class)).isInstanceOf(NominatimClient.class);
        }
    }
}
