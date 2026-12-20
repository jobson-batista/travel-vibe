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

    // ---------- Trips, tips, "Quero ir", comments, recommendations ----------

    /** Makes {@code a} and {@code b} accepted friends. */
    void befriend(TestClient a, TestClient b) {
        assertThat(a.post("/api/friendships", Map.of("email", emailOf(b))).status()).isEqualTo(202);
        String id = b.get("/api/friendships").json().get("receivedRequests").get(0).get("friendshipId").asString();
        assertThat(b.post("/api/friendships/" + id + "/accept", Map.of()).status()).isEqualTo(204);
    }

    String newPlace(TestClient c, String name) {
        String id = UUID.randomUUID().toString();
        assertThat(c.put("/api/places/" + id, place(name, Instant.now().minusSeconds(5))).status()).isEqualTo(201);
        return id;
    }

    @Test
    void tipsAndTripsAreSavedAndATripOfSomeoneElseIsIgnored() {
        var ana = loggedIn("Olga");
        var beto = loggedIn("Pedro");
        var stranger = loggedIn("Quim");
        befriend(ana, beto);

        var trip = ana.post("/api/trips", Map.of("name", "Serra Gaúcha", "startedOn", "2026-01-10", "endedOn", "2026-01-15"));
        assertThat(trip.status()).isEqualTo(201);
        String tripId = trip.json().get("id").asString();
        var otherTrip = stranger.post("/api/trips", Map.of("name", "Outra", "startedOn", "2026-01-10")).json().get("id").asString();
        assertThat(ana.post("/api/trips", Map.of("name", "Ruim", "startedOn", "2026-01-10", "endedOn", "2026-01-01")).status())
                .isEqualTo(400);

        var body = place("Cantina", Instant.now().minusSeconds(5));
        body.put("tipOrder", "Peça a sopa de capeletti");
        body.put("tipAvoid", "Fim de semana lota");
        body.put("priceLevel", 2);
        body.put("bestTime", "Almoço");
        body.put("tripId", tripId);
        String id = UUID.randomUUID().toString();
        var saved = ana.put("/api/places/" + id, body).json();
        assertThat(saved.get("tipOrder").asString()).isEqualTo("Peça a sopa de capeletti");
        assertThat(saved.get("priceLevel").asInt()).isEqualTo(2);
        assertThat(saved.get("tripName").asString()).isEqualTo("Serra Gaúcha");

        body.put("tripId", otherTrip);
        body.put("updatedAt", Instant.now().toString());
        var edited = ana.put("/api/places/" + id, body);
        assertThat(edited.status()).isEqualTo(200);
        assertThat(edited.json().get("tripId").isNull()).isTrue();
        body.put("priceLevel", 9);
        assertThat(ana.put("/api/places/" + id, body).status()).isEqualTo(400);

        body.put("priceLevel", 2);
        body.put("tripId", tripId);
        body.put("updatedAt", Instant.now().plusMillis(1).toString());
        ana.put("/api/places/" + id, body);
        assertThat(ana.get("/api/trips").json().get(0).get("placeCount").asInt()).isEqualTo(1);
        var seenByFriend = beto.get("/api/trips/" + tripId);
        assertThat(seenByFriend.status()).isEqualTo(200);
        assertThat(seenByFriend.json().get("places").get(0).get("name").asString()).isEqualTo("Cantina");
        assertThat(seenByFriend.json().get("mine").asBoolean()).isFalse();
        assertThat(stranger.get("/api/trips/" + tripId).status()).isEqualTo(404);
        assertThat(beto.put("/api/trips/" + tripId, Map.of("name", "X", "startedOn", "2026-01-10")).status()).isEqualTo(404);
        assertThat(beto.delete("/api/trips/" + tripId).status()).isEqualTo(404);

        assertThat(ana.delete("/api/trips/" + tripId).status()).isEqualTo(204);
        var after = ana.get("/api/places/" + id).json();
        assertThat(after.get("tripId").isNull()).isTrue();
        assertThat(after.get("tipAvoid").asString()).isEqualTo("Fim de semana lota");
    }

    @Test
    void savedPlacesFollowTheFriendship() {
        var ana = loggedIn("Rita");
        var beto = loggedIn("Saulo");
        var stranger = loggedIn("Tito");
        String id = newPlace(ana, "Pousada");
        assertThat(stranger.put("/api/saved/" + id, Map.of()).status()).isEqualTo(404);
        befriend(ana, beto);

        assertThat(beto.put("/api/saved/" + id, Map.of()).status()).isEqualTo(204);
        assertThat(beto.put("/api/saved/" + id, Map.of()).status()).isEqualTo(204); // idempotent
        var list = beto.get("/api/saved").json();
        assertThat(list.size()).isEqualTo(1);
        assertThat(list.get(0).get("saved").asBoolean()).isTrue();
        assertThat(beto.get("/api/places/" + id).json().get("saved").asBoolean()).isTrue();
        assertThat(ana.get("/api/places/" + id).json().get("saved").asBoolean()).isFalse();

        var all = beto.get("/api/friends/places").json();
        assertThat(all.size()).isEqualTo(1);
        assertThat(all.get(0).get("authorName").asString()).isEqualTo("Rita");
        assertThat(ana.get("/api/friends/places").json().size()).isZero();
        assertThat(stranger.get("/api/friends/places").json().size()).isZero();

        String friendshipId = beto.get("/api/friendships").json().get("friends").get(0).get("friendshipId").asString();
        beto.delete("/api/friendships/" + friendshipId);
        assertThat(beto.get("/api/saved").json().size()).isZero();
        assertThat(beto.delete("/api/saved/" + id).status()).isEqualTo(204);
    }

    @Test
    void commentsAreForFriendsAndDeletedByAuthorOrOwner() {
        var ana = loggedIn("Ursula");
        var beto = loggedIn("Vitor");
        var carla = loggedIn("Wanda");
        var stranger = loggedIn("Xavier");
        befriend(ana, beto);
        befriend(ana, carla);
        String id = newPlace(ana, "Mirante");

        assertThat(stranger.get("/api/places/" + id + "/comments").status()).isEqualTo(404);
        assertThat(stranger.post("/api/places/" + id + "/comments", Map.of("text", "oi")).status()).isEqualTo(404);
        assertThat(beto.post("/api/places/" + id + "/comments", Map.of("text", "  ")).status()).isEqualTo(400);
        assertThat(beto.post("/api/places/" + id + "/comments", Map.of("text", "x".repeat(501))).status()).isEqualTo(400);

        var c1 = beto.post("/api/places/" + id + "/comments", Map.of("text", "<b>Vista linda</b>"));
        assertThat(c1.status()).isEqualTo(201);
        String c1Id = c1.json().get("id").asString();
        String c2Id = carla.post("/api/places/" + id + "/comments", Map.of("text", "Fui também")).json().get("id").asString();

        var seenByCarla = carla.get("/api/places/" + id + "/comments").json();
        assertThat(seenByCarla.size()).isEqualTo(2);
        assertThat(seenByCarla.get(0).get("text").asString()).isEqualTo("<b>Vista linda</b>");
        assertThat(seenByCarla.get(0).get("authorName").asString()).isEqualTo("Vitor");
        assertThat(seenByCarla.get(0).get("canDelete").asBoolean()).isFalse();
        assertThat(seenByCarla.toString()).doesNotContain("@test.com");
        assertThat(ana.get("/api/places/" + id).json().get("commentCount").asInt()).isEqualTo(2);

        assertThat(carla.delete("/api/comments/" + c1Id).status()).isEqualTo(404);
        assertThat(stranger.delete("/api/comments/" + c1Id).status()).isEqualTo(404);
        assertThat(beto.delete("/api/comments/" + c1Id).status()).isEqualTo(204);
        assertThat(ana.delete("/api/comments/" + c2Id).status()).isEqualTo(204); // the place owner may remove any
        assertThat(ana.get("/api/places/" + id + "/comments").json().size()).isZero();
    }

    @Test
    void recommendationsNeverReachSomeoneWhoCannotSeeThePlace() {
        var ana = loggedIn("Yara");
        var beto = loggedIn("Zeca");
        var carla = loggedIn("Alice");
        befriend(ana, beto);
        befriend(beto, carla); // Carla is not Ana's friend
        String id = newPlace(ana, "Restaurante da Ana");

        var recipients = beto.get("/api/places/" + id + "/recipients").json();
        assertThat(recipients.size()).isZero(); // Carla cannot see Ana's place; Ana is the owner
        var refused = beto.post("/api/recommendations", Map.of("placeId", id, "recipientIds", List.of(
                carla.get("/api/me").json().get("id").asString())));
        assertThat(refused.status()).isEqualTo(400);
        assertThat(carla.get("/api/recommendations").json().size()).isZero();

        String betoId = beto.get("/api/me").json().get("id").asString();
        assertThat(ana.get("/api/places/" + id + "/recipients").json().get(0).get("userId").asString()).isEqualTo(betoId);
        var sent = ana.post("/api/recommendations", Map.of("placeId", id, "recipientIds", List.of(betoId),
                "message", "Quando passar em Recife, vai aqui"));
        assertThat(sent.status()).isEqualTo(201);
        ana.post("/api/recommendations", Map.of("placeId", id, "recipientIds", List.of(betoId), "message", "De novo"));

        var inbox = beto.get("/api/recommendations").json();
        assertThat(inbox.size()).isEqualTo(1);
        assertThat(inbox.get(0).get("senderName").asString()).isEqualTo("Yara");
        assertThat(inbox.get(0).get("message").asString()).isEqualTo("De novo");
        assertThat(inbox.get(0).get("place").get("name").asString()).isEqualTo("Restaurante da Ana");
        String recId = inbox.get(0).get("id").asString();
        assertThat(carla.delete("/api/recommendations/" + recId).status()).isEqualTo(404);
        assertThat(beto.delete("/api/recommendations/" + recId).status()).isEqualTo(204);
        assertThat(beto.get("/api/recommendations").json().size()).isZero();
    }

    // ---------- Profile photo ----------

    @Test
    void profilePhotoIsSeenOnlyByWhoAlreadySeesTheName() {
        var ana = loggedIn("Yara");
        var beto = loggedIn("Zeca");
        var carla = loggedIn("Alba");
        var eva = loggedIn("Bia");
        var stranger = loggedIn("Caio");
        befriend(beto, ana);
        befriend(beto, carla); // carla is not ana's friend
        String place = newPlace(beto, "Cachoeira");

        var fake = ana.putFile("/api/me/avatar", "<svg onload=alert(1)>".getBytes(), "a.png", "image/png");
        assertThat(fake.status()).isEqualTo(400);
        assertThat(ana.putFile("/api/me/avatar", new byte[2 * 1024 * 1024 + 1], "a.jpg", "image/jpeg").status())
                .isEqualTo(400);

        var up = ana.putFile("/api/me/avatar", JPEG, "eu.jpg", "image/jpeg");
        assertThat(up.status()).isEqualTo(200);
        String avatar = up.json().get("avatarId").asString();
        assertThat(ana.get("/api/me").json().get("avatarId").asString()).isEqualTo(avatar);
        String url = "/api/avatars/" + avatar;

        var mine = ana.get(url);
        assertThat(mine.status()).isEqualTo(200);
        assertThat(mine.raw().headers().firstValue("Content-Type")).hasValue("image/jpeg");
        assertThat(beto.get(url).status()).isEqualTo(200); // friend
        assertThat(beto.get("/api/friendships").json().get("friends").toString()).contains(avatar);
        assertThat(stranger.get(url).status()).isEqualTo(404);
        assertThat(carla.get(url).status()).isEqualTo(404);

        // A received friend request shows the name, so it shows the photo too; the sender learns nothing.
        assertThat(ana.post("/api/friendships", Map.of("email", emailOf(eva))).status()).isEqualTo(202);
        assertThat(eva.get(url).status()).isEqualTo(200);

        // A comment shows the name to the place owner's friends.
        ana.post("/api/places/" + place + "/comments", Map.of("text", "Água gelada"));
        assertThat(carla.get("/api/places/" + place + "/comments").json().get(0).get("authorAvatar").asString())
                .isEqualTo(avatar);
        assertThat(carla.get(url).status()).isEqualTo(200);
        assertThat(stranger.get(url).status()).isEqualTo(404);

        String replaced = ana.putFile("/api/me/avatar", JPEG, "eu2.jpg", "image/jpeg").json().get("avatarId").asString();
        assertThat(replaced).isNotEqualTo(avatar);
        assertThat(ana.get(url).status()).isEqualTo(404);
        assertThat(beto.get("/api/places").json().toString()).doesNotContain(avatar);
        String anaPlace = newPlace(ana, "Mirante");
        assertThat(beto.get("/api/places/" + anaPlace).json().get("authorAvatar").asString()).isEqualTo(replaced);

        var removed = ana.delete("/api/me/avatar");
        assertThat(removed.status()).isEqualTo(200);
        assertThat(removed.json().get("avatarId").isNull()).isTrue();
        assertThat(ana.get("/api/avatars/" + replaced).status()).isEqualTo(404);
        assertThat(ana.delete("/api/me/avatar").status()).isEqualTo(200);
    }
}
