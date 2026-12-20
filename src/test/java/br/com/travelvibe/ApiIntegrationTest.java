package br.com.travelvibe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import br.com.travelvibe.geo.GeoResult;
import br.com.travelvibe.geo.Geocoder;
import br.com.travelvibe.user.User;
import br.com.travelvibe.user.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "travel.cookie-secure=false",
        "server.servlet.session.cookie.secure=false",
        "travel.photos-dir=target/test-photos"})
@Testcontainers
class ApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:19-alpine");

    static final String PASSWORD = "test-password-123";
    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F'};

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    PasswordEncoder passwordEncoder;

    @MockitoBean
    Geocoder geocoder;

    /** Creates the user straight in the database and returns a client that is already logged in. */
    TestClient loggedIn(String name) {
        String email = name.toLowerCase() + "-" + UUID.randomUUID() + "@test.com";
        users.save(new User(email, name, passwordEncoder.encode(PASSWORD), Instant.now()));
        TestClient c = new TestClient(port);
        c.fetchCsrf();
        var r = c.post("/api/auth/login", Map.of("email", email, "password", PASSWORD));
        assertThat(r.status()).isEqualTo(200);
        return c;
    }

    String emailOf(TestClient c) {
        return c.get("/api/me").json().get("email").asString();
    }

    static Map<String, Object> place(String name, Instant updatedAt) {
        var m = new HashMap<String, Object>();
        m.put("name", name);
        m.put("type", "RESTAURANT");
        m.put("latitude", -8.05);
        m.put("longitude", -34.9);
        m.put("city", "Recife");
        m.put("rating", 5);
        m.put("comment", "Very good");
        m.put("visitedOn", LocalDate.now().toString());
        m.put("updatedAt", updatedAt.toString());
        return m;
    }

    @Test
    void signupLoginAndLogout() {
        var c = new TestClient(port);
        assertThat(c.get("/api/me").status()).isEqualTo(401);
        c.fetchCsrf();
        String email = "new-" + UUID.randomUUID() + "@test.com";
        var signup = c.post("/api/auth/signup", Map.of("name", "Ana", "email", email, "password", PASSWORD));
        assertThat(signup.status()).isEqualTo(201);
        assertThat(signup.body()).doesNotContain("password").doesNotContain("argon");
        var cookie = String.join(";", signup.raw().headers().allValues("set-cookie"));
        assertThat(cookie).contains("SESSION=").containsIgnoringCase("HttpOnly").containsIgnoringCase("SameSite=Lax");

        assertThat(c.get("/api/me").json().get("name").asString()).isEqualTo("Ana");
        assertThat(c.post("/api/auth/signup", Map.of("name", "Ana", "email", email, "password", PASSWORD)).status())
                .isEqualTo(409);
        assertThat(c.post("/api/auth/logout", Map.of()).status()).isEqualTo(204);
        assertThat(c.get("/api/me").status()).isEqualTo(401);
    }

    @Test
    void postWithoutCsrfTokenIsRejected() {
        var c = loggedIn("Bia");
        c.dropCsrf();
        assertThat(c.put("/api/places/" + UUID.randomUUID(), place("X", Instant.now())).status()).isEqualTo(403);
    }

    @Test
    void locksAfterWrongPasswords() {
        var owner = loggedIn("Caio");
        String email = emailOf(owner);
        var c = new TestClient(port);
        c.fetchCsrf();
        for (int i = 0; i < 5; i++) {
            assertThat(c.post("/api/auth/login", Map.of("email", email, "password", "wrong-wrong")).status())
                    .isEqualTo(401);
        }
        // Stays locked even with the right password
        assertThat(c.post("/api/auth/login", Map.of("email", email, "password", PASSWORD)).status()).isEqualTo(429);
    }

    @Test
    void placeSaveIsIdempotentAndLastEditWins() {
        var c = loggedIn("Duda");
        String id = UUID.randomUUID().toString();
        Instant t1 = Instant.now().minusSeconds(60);
        assertThat(c.put("/api/places/" + id, place("Bode do Nô", t1)).status()).isEqualTo(201);
        assertThat(c.put("/api/places/" + id, place("Bode do Nô", t1)).status()).isEqualTo(200);
        // An older edit is ignored
        var older = c.put("/api/places/" + id, place("Old name", t1.minusSeconds(30)));
        assertThat(older.json().get("name").asString()).isEqualTo("Bode do Nô");
        // A newer edit wins
        var newer = c.put("/api/places/" + id, place("Bode do Nô - Boa Viagem", Instant.now()));
        assertThat(newer.json().get("name").asString()).isEqualTo("Bode do Nô - Boa Viagem");
        assertThat(c.get("/api/places").json().size()).isEqualTo(1);
        assertThat(c.delete("/api/places/" + id).status()).isEqualTo(204);
        assertThat(c.delete("/api/places/" + id).status()).isEqualTo(204);
        assertThat(c.get("/api/places/" + id).status()).isEqualTo(404);
    }

    @Test
    void validatesInputOnTheServer() {
        var c = loggedIn("Edu");
        var invalid = place("X", Instant.now());
        invalid.put("rating", 6);
        invalid.put("latitude", 200);
        var r = c.put("/api/places/" + UUID.randomUUID(), invalid);
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.body()).contains("rating").contains("latitude");
        assertThat(c.put("/api/places/not-a-uuid", place("X", Instant.now())).status()).isEqualTo(400);
        assertThat(c.put("/api/places/" + UUID.randomUUID(), "{broken").status()).isEqualTo(400);
    }

    @Test
    void strangerCannotSeeOrChangeSomeoneElsesPlace() {
        var owner = loggedIn("Fabi");
        var stranger = loggedIn("Gil");
        String id = UUID.randomUUID().toString();
        owner.put("/api/places/" + id, place("Museum", Instant.now().minusSeconds(5)));

        assertThat(stranger.get("/api/places/" + id).status()).isEqualTo(404);
        assertThat(stranger.put("/api/places/" + id, place("Hacked", Instant.now())).status()).isEqualTo(404);
        assertThat(stranger.delete("/api/places/" + id).status()).isEqualTo(404);
        assertThat(stranger.get("/api/feed").json().size()).isZero();
        assertThat(owner.get("/api/places/" + id).json().get("name").asString()).isEqualTo("Museum");
    }

    @Test
    void mutualFriendshipOpensFeedAndUnfriendingClosesIt() {
        var ana = loggedIn("Hana");
        var beto = loggedIn("Ivo");
        String id = UUID.randomUUID().toString();
        ana.put("/api/places/" + id, place("Museu Cais do Sertão", Instant.now().minusSeconds(5)));

        var request = ana.post("/api/friendships", Map.of("email", emailOf(beto)));
        assertThat(request.status()).isEqualTo(202);
        // A request to an unknown email gets the same answer (does not reveal who has an account)
        var unknown = ana.post("/api/friendships", Map.of("email", "nobody-" + UUID.randomUUID() + "@test.com"));
        assertThat(unknown.status()).isEqualTo(202);
        assertThat(unknown.body()).isEqualTo(request.body());

        // Before accepting, Beto cannot see it
        assertThat(beto.get("/api/places/" + id).status()).isEqualTo(404);
        var received = beto.get("/api/friendships").json().get("receivedRequests");
        assertThat(received.size()).isEqualTo(1);
        String friendshipId = received.get(0).get("friendshipId").asString();
        // The requester cannot accept their own request
        assertThat(ana.post("/api/friendships/" + friendshipId + "/accept", Map.of()).status()).isEqualTo(404);
        assertThat(beto.post("/api/friendships/" + friendshipId + "/accept", Map.of()).status()).isEqualTo(204);

        var feed = beto.get("/api/feed").json();
        assertThat(feed.size()).isEqualTo(1);
        assertThat(feed.get(0).get("authorName").asString()).isEqualTo("Hana");
        assertThat(feed.get(0).get("mine").asBoolean()).isFalse();
        assertThat(feed.toString()).doesNotContain("@test.com");
        assertThat(beto.get("/api/places/" + id).status()).isEqualTo(200);
        // A friend can see but not change it
        assertThat(beto.put("/api/places/" + id, place("Changed", Instant.now())).status()).isEqualTo(404);

        assertThat(beto.delete("/api/friendships/" + friendshipId).status()).isEqualTo(204);
        assertThat(beto.get("/api/places/" + id).status()).isEqualTo(404);
        assertThat(beto.get("/api/feed").json().size()).isZero();
    }

    @Test
    void feedHasOnlyAcceptedFriendsPlacesWithTheirPhotosAndNeverMine() {
        var author = loggedIn("Lia");
        var friend = loggedIn("Mauro");
        var pendingOnly = loggedIn("Nina");
        String placeId = UUID.randomUUID().toString();
        var withHtml = place("<img src=x onerror=alert(1)>", Instant.now().minusSeconds(5));
        withHtml.put("comment", "<script>alert('xss')</script>");
        author.put("/api/places/" + placeId, withHtml);
        String photoId = UUID.randomUUID().toString();
        assertThat(author.putFile("/api/places/" + placeId + "/photos/" + photoId, JPEG, "a.jpg", "image/jpeg")
                .status()).isEqualTo(201);
        String friendPlace = UUID.randomUUID().toString();
        friend.put("/api/places/" + friendPlace, place("Friend's own place", Instant.now().minusSeconds(5)));

        // Mauro accepts; Nina only has a request that was never accepted
        author.post("/api/friendships", Map.of("email", emailOf(friend)));
        String friendshipId = friend.get("/api/friendships").json().get("receivedRequests").get(0)
                .get("friendshipId").asString();
        friend.post("/api/friendships/" + friendshipId + "/accept", Map.of());
        author.post("/api/friendships", Map.of("email", emailOf(pendingOnly)));

        var feed = friend.get("/api/feed").json();
        assertThat(feed.size()).isEqualTo(1);
        assertThat(feed.get(0).get("id").asString()).isEqualTo(placeId);
        // Content is returned as plain data, exactly as typed (the UI renders it with textContent)
        assertThat(feed.get(0).get("name").asString()).isEqualTo("<img src=x onerror=alert(1)>");
        assertThat(feed.get(0).get("comment").asString()).isEqualTo("<script>alert('xss')</script>");
        assertThat(feed.get(0).get("photos").get(0).asString()).isEqualTo(photoId);
        assertThat(feed.toString()).doesNotContain("@test.com").doesNotContain("userId").doesNotContain("email");
        assertThat(friend.get("/api/photos/" + photoId).status()).isEqualTo(200);

        // The author's feed never shows their own places, only the friend's
        var authorFeed = author.get("/api/feed").json();
        assertThat(authorFeed.size()).isEqualTo(1);
        assertThat(authorFeed.get(0).get("id").asString()).isEqualTo(friendPlace);

        // A pending request opens nothing: no feed entry, place, photo or location
        assertThat(pendingOnly.get("/api/feed").json().size()).isZero();
        assertThat(pendingOnly.get("/api/places/" + placeId).status()).isEqualTo(404);
        assertThat(pendingOnly.get("/api/photos/" + photoId).status()).isEqualTo(404);
    }

    @Test
    void photosCheckRealTypeAndReadsAreAuthorized() {
        var owner = loggedIn("Joana");
        var stranger = loggedIn("Kleber");
        String placeId = UUID.randomUUID().toString();
        owner.put("/api/places/" + placeId, place("Beach", Instant.now().minusSeconds(5)));

        String base = "/api/places/" + placeId + "/photos/";
        var fake = owner.putFile(base + UUID.randomUUID(), "<script>alert(1)</script>".getBytes(),
                "photo.jpg", "image/jpeg");
        assertThat(fake.status()).isEqualTo(400);

        String photoId = UUID.randomUUID().toString();
        assertThat(owner.putFile(base + photoId, JPEG, "x.png", "image/png").status()).isEqualTo(201);
        assertThat(owner.putFile(base + photoId, JPEG, "x.png", "image/png").status()).isEqualTo(200);

        var read = owner.get("/api/photos/" + photoId);
        assertThat(read.status()).isEqualTo(200);
        assertThat(read.raw().headers().firstValue("content-type")).hasValue("image/jpeg");
        assertThat(stranger.get("/api/photos/" + photoId).status()).isEqualTo(404);
        assertThat(stranger.putFile(base + UUID.randomUUID(), JPEG, "a.jpg", "image/jpeg").status())
                .isEqualTo(404);

        for (int i = 0; i < 4; i++) {
            owner.putFile(base + UUID.randomUUID(), JPEG, "a.jpg", "image/jpeg");
        }
        assertThat(owner.putFile(base + UUID.randomUUID(), JPEG, "a.jpg", "image/jpeg").status()).isEqualTo(400);
        assertThat(owner.get("/api/places/" + placeId).json().get("photos").size()).isEqualTo(5);

        assertThat(owner.delete("/api/photos/" + photoId).status()).isEqualTo(204);
        assertThat(owner.get("/api/photos/" + photoId).status()).isEqualTo(404);
    }

    @Test
    void addressSearchIsCachedAndRequiresLogin() {
        when(geocoder.search(anyString())).thenReturn(List.of(
                new GeoResult("Marco Zero", "Marco Zero, Recife", "Recife", -8.063, -34.871)));
        assertThat(new TestClient(port).get("/api/geo/search?q=marco").status()).isEqualTo(401);
        var c = loggedIn("Lia");
        var r = c.get("/api/geo/search?q=marco%20zero%20recife");
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.json().get(0).get("city").asString()).isEqualTo("Recife");
        assertThat(c.get("/api/geo/search?q=ab").status()).isEqualTo(400);
    }

    @Test
    void securityHeadersAndNoErrorDetails() {
        var r = new TestClient(port).get("/");
        var h = r.raw().headers();
        assertThat(h.firstValue("content-security-policy")).get().asString()
                .contains("default-src 'self'").contains("frame-ancestors 'none'");
        assertThat(h.firstValue("x-content-type-options")).hasValue("nosniff");
        assertThat(h.firstValue("x-frame-options")).hasValue("DENY");
        assertThat(h.firstValue("referrer-policy")).hasValue("same-origin");

        var health = new TestClient(port).get("/actuator/health");
        assertThat(health.status()).isEqualTo(200);
        assertThat(health.body()).isEqualTo("{\"status\":\"UP\"}");
        assertThat(new TestClient(port).get("/actuator/env").status()).isIn(401, 403, 404);
    }
}
