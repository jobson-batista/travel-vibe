package br.dev.jobson.tv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.dev.jobson.tv.geo.GeoResult;
import br.dev.jobson.tv.geo.Geocoder;
import br.dev.jobson.tv.push.PushTestKeys;
import br.dev.jobson.tv.push.PushTransport;
import br.dev.jobson.tv.support.SupportCategory;
import br.dev.jobson.tv.support.SupportMessageRepository;
import br.dev.jobson.tv.user.User;
import br.dev.jobson.tv.user.UserRepository;
import java.net.URI;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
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

    @Autowired
    SupportMessageRepository supportMessages;

    @Autowired
    br.dev.jobson.tv.thanks.ThanksService thanks;

    @MockitoBean
    Geocoder geocoder;

    @MockitoBean
    PushTransport pushTransport;

    @MockitoBean
    br.dev.jobson.tv.route.Router router;

    static final PushTestKeys.Vapid VAPID = PushTestKeys.vapid();

    @DynamicPropertySource
    static void pushKeys(DynamicPropertyRegistry registry) {
        registry.add("travel.push.public-key", VAPID::publicKey);
        registry.add("travel.push.private-key", VAPID::privateKey);
    }

    /** Creates the user straight in the database and returns a client that is already logged in. */
    TestClient loggedIn(String name) {
        String email = name.toLowerCase() + "-" + UUID.randomUUID() + "@test.com";
        users.save(new User(email, name, uniqueUsername(name), passwordEncoder.encode(PASSWORD), Instant.now()));
        TestClient c = new TestClient(port);
        c.fetchCsrf();
        var r = c.post("/api/auth/login", Map.of("login", email, "password", PASSWORD));
        assertThat(r.status()).isEqualTo(200);
        return c;
    }

    static String uniqueUsername(String name) {
        return (name.toLowerCase().replaceAll("[^a-z]", "") + "_" + UUID.randomUUID().toString().substring(0, 8));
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
        var signup = c.post("/api/auth/signup", Map.of("name", "Ana", "username", uniqueUsername("Ana"), "email", email, "password", PASSWORD));
        assertThat(signup.status()).isEqualTo(201);
        assertThat(signup.body()).doesNotContain("password").doesNotContain("argon");
        var cookie = String.join(";", signup.raw().headers().allValues("set-cookie"));
        assertThat(cookie).contains("SESSION=").containsIgnoringCase("HttpOnly").containsIgnoringCase("SameSite=Lax");

        assertThat(c.get("/api/me").json().get("name").asString()).isEqualTo("Ana");
        assertThat(c.post("/api/auth/signup", Map.of("name", "Ana", "username", uniqueUsername("Ana"), "email", email, "password", PASSWORD)).status())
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
            assertThat(c.post("/api/auth/login", Map.of("login", email, "password", "wrong-wrong")).status())
                    .isEqualTo(401);
        }
        // Stays locked even with the right password
        assertThat(c.post("/api/auth/login", Map.of("login", email, "password", PASSWORD)).status()).isEqualTo(429);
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
    void friendRequestByUsername() {
        var ana = loggedIn("Paula");
        var beto = loggedIn("Quim");
        String username = beto.get("/api/me").json().get("username").asString();

        var request = ana.post("/api/friendships", Map.of("login", "@" + username.toUpperCase()));
        assertThat(request.status()).isEqualTo(202);
        assertThat(beto.get("/api/friendships").json().get("receivedRequests").get(0).get("name").asString())
                .isEqualTo("Paula");
        // An unknown username gets the same answer; a request with nothing in it is a 400
        var unknown = ana.post("/api/friendships", Map.of("login", "ninguem_" + UUID.randomUUID().toString().substring(0, 8)));
        assertThat(unknown.status()).isEqualTo(202);
        assertThat(unknown.body()).isEqualTo(request.body());
        assertThat(ana.post("/api/friendships", Map.of("login", "  ")).status()).isEqualTo(400);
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
    @Test
    void welcomeScreensAreMarkedOnceForTheAccount() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        var c = new TestClient(port);
        c.fetchCsrf();
        var created = c.post("/api/auth/signup", Map.of("name", "Eva", "username", "eva_" + suffix,
                "email", "eva-" + suffix + "@test.com", "password", PASSWORD));
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.json().get("onboarded").asBoolean()).isFalse();

        var done = c.put("/api/me/onboarding", Map.of());
        assertThat(done.status()).isEqualTo(200);
        assertThat(done.json().get("onboarded").asBoolean()).isTrue();
        assertThat(c.put("/api/me/onboarding", Map.of()).status()).isEqualTo(200);
        // Another device signs in to the same account: the screens are not shown again.
        assertThat(loginAs("eva_" + suffix, PASSWORD, 200).get("/api/me").json().get("onboarded").asBoolean())
                .isTrue();

        var anonymous = new TestClient(port);
        anonymous.fetchCsrf();
        assertThat(anonymous.put("/api/me/onboarding", Map.of()).status()).isEqualTo(401);
    }

    @Test
    void supportMessagesAreSavedForTheSignedInUser() {
        var ana = loggedIn("Ana");
        String id = ana.get("/api/me").json().get("id").asString();

        var sent = ana.post("/api/support-messages", Map.of("category", "PROBLEM",
                "message", "O mapa não abre no celular", "appVersion", "abc1234-20-12-2026"));
        assertThat(sent.status()).isEqualTo(201);
        var saved = supportMessages.findById(UUID.fromString(sent.json().get("id").asString())).orElseThrow();
        assertThat(saved.getUserId()).hasToString(id);
        assertThat(saved.getCategory()).isEqualTo(SupportCategory.PROBLEM);
        assertThat(saved.getMessage()).isEqualTo("O mapa não abre no celular");
        assertThat(saved.getAppVersion()).isEqualTo("abc1234-20-12-2026");

        assertThat(ana.post("/api/support-messages", Map.of("category", "COMPLAINT",
                "message", "Tipo que não existe")).status()).isEqualTo(400);
        assertThat(ana.post("/api/support-messages", Map.of("message", "Sem tipo nenhum aqui")).status())
                .isEqualTo(400);
        assertThat(ana.post("/api/support-messages", Map.of("category", "QUESTION", "message", "curta"))
                .json().get("error").asString()).contains("pelo menos 10");

        var anonymous = new TestClient(port);
        anonymous.fetchCsrf();
        assertThat(anonymous.post("/api/support-messages", Map.of("category", "QUESTION",
                "message", "Mensagem sem login")).status()).isEqualTo(401);
        ana.dropCsrf();
        assertThat(ana.post("/api/support-messages", Map.of("category", "QUESTION",
                "message", "Mensagem sem o token CSRF")).status()).isEqualTo(403);
        assertThat(supportMessages.findByUserId(UUID.fromString(id))).hasSize(1);
    }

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
        body.put("otherNotes", "n".repeat(2000));
        body.put("tripId", tripId);
        String id = UUID.randomUUID().toString();
        var saved = ana.put("/api/places/" + id, body).json();
        assertThat(saved.get("tipOrder").asString()).isEqualTo("Peça a sopa de capeletti");
        assertThat(saved.get("priceLevel").asInt()).isEqualTo(2);
        assertThat(saved.get("otherNotes").asString()).hasSize(2000);
        assertThat(saved.get("tripName").asString()).isEqualTo("Serra Gaúcha");

        body.put("tripId", otherTrip);
        body.put("updatedAt", Instant.now().toString());
        var edited = ana.put("/api/places/" + id, body);
        assertThat(edited.status()).isEqualTo(200);
        assertThat(edited.json().get("tripId").isNull()).isTrue();
        body.put("priceLevel", 9);
        assertThat(ana.put("/api/places/" + id, body).status()).isEqualTo(400);

        body.put("priceLevel", 2);
        body.put("otherNotes", "n".repeat(2001));
        assertThat(ana.put("/api/places/" + id, body).status()).isEqualTo(400);

        body.put("otherNotes", "Leve casaco\nEstacionamento grátis");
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
        assertThat(after.get("otherNotes").asString()).isEqualTo("Leve casaco\nEstacionamento grátis");
    }

    @Test
    void friendsTabCountsRequestsAndNewPlacesUntilSeen() {
        var ana = loggedIn("Una");
        var beto = loggedIn("Vera");
        var stranger = loggedIn("Wagner");
        assertNews(ana, 0, 0);
        newPlace(stranger, "Não é amigo");
        stranger.post("/api/friendships", Map.of("login", emailOf(ana)));
        assertNews(ana, 1, 0);
        assertNews(stranger, 0, 0); // the sender is not notified

        befriend(ana, beto);
        String first = newPlace(beto, "Primeiro");
        newPlace(ana, "Meu");
        assertNews(ana, 1, 1);
        String firstAt = ana.get("/api/feed").json().get(0).get("createdAt").asString();
        newPlace(beto, "Segundo"); // published while the feed was open: still counts
        assertThat(ana.put("/api/feed/seen", Map.of("until", firstAt)).json().get("places").asInt()).isEqualTo(1);

        var edit = place("Primeiro editado", Instant.now());
        assertThat(beto.put("/api/places/" + first, edit).status()).isEqualTo(200);
        assertNews(ana, 1, 1); // an edit is not a new place

        // A date in the future does not hide the next places, and an older one does not bring seen places back.
        ana.put("/api/feed/seen", Map.of("until", "2999-01-01T00:00:00Z"));
        assertNews(ana, 1, 0);
        ana.put("/api/feed/seen", Map.of("until", firstAt));
        assertNews(ana, 1, 0);
        newPlace(beto, "Terceiro");
        assertNews(ana, 1, 1);

        String request = ana.get("/api/friendships").json().get("receivedRequests").get(0).get("friendshipId").asString();
        assertThat(ana.delete("/api/friendships/" + request).status()).isEqualTo(204);
        assertNews(ana, 0, 1);

        assertThat(ana.put("/api/feed/seen", Map.of()).status()).isEqualTo(400);
        assertThat(new TestClient(port).get("/api/friends/news").status()).isEqualTo(401);
    }

    @Test
    @SuppressWarnings("unchecked")
    void friendsGetNotifiedOfNewPlacesAndCommentsOnTheirPlaces() throws Exception {
        when(pushTransport.send(any(), any(), any())).thenReturn(201);
        var ana = loggedIn("Xenia");
        var beto = loggedIn("Yuri");
        befriend(ana, beto);
        assertThat(beto.get("/api/push/key").json().get("publicKey").asString()).isEqualTo(VAPID.publicKey());

        var betoPhone = PushTestKeys.browser();
        String betoEndpoint = "https://web.push.apple.com/" + UUID.randomUUID();
        assertThat(beto.put("/api/push/subscription", subscription(betoEndpoint, betoPhone)).status()).isEqualTo(204);
        // Not a known push service, broken keys or missing fields: refused (protection against SSRF).
        assertThat(beto.put("/api/push/subscription", subscription("https://localhost:8080/x", betoPhone)).status())
                .isEqualTo(400);
        assertThat(beto.put("/api/push/subscription", subscription("http://web.push.apple.com/x", betoPhone)).status())
                .isEqualTo(400);
        assertThat(beto.put("/api/push/subscription", Map.of("endpoint", betoEndpoint,
                "keys", Map.of("p256dh", "AAAA", "auth", betoPhone.authB64()))).status()).isEqualTo(400);
        assertThat(beto.put("/api/push/subscription", Map.of("endpoint", betoEndpoint)).status()).isEqualTo(400);

        String placeId = newPlace(ana, "Cantina da Serra");
        var body = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(pushTransport, timeout(5000)).send(eq(URI.create(betoEndpoint)), any(), body.capture());
        var message = TestClient.JSON.readTree(betoPhone.decrypt(body.getValue()));
        assertThat(message.get("title").asString()).isEqualTo("Xenia registrou um lugar");
        assertThat(message.get("body").asString()).isEqualTo("Cantina da Serra em Recife");
        assertThat(message.get("url").asString()).isEqualTo("/place/" + placeId);

        var anaPhone = PushTestKeys.browser();
        String anaEndpoint = "https://fcm.googleapis.com/fcm/send/" + UUID.randomUUID();
        assertThat(ana.put("/api/push/subscription", subscription(anaEndpoint, anaPhone)).status()).isEqualTo(204);
        assertThat(beto.post("/api/places/" + placeId + "/comments", Map.of("text", "Que lugar lindo!")).status())
                .isEqualTo(201);
        verify(pushTransport, timeout(5000)).send(eq(URI.create(anaEndpoint)), any(), body.capture());
        message = TestClient.JSON.readTree(anaPhone.decrypt(body.getValue()));
        assertThat(message.get("title").asString()).isEqualTo("Yuri comentou em Cantina da Serra");
        assertThat(message.get("body").asString()).isEqualTo("Que lugar lindo!");

        // The owner's own comment and an edit notify nobody; after turning it off, the device gets nothing.
        ana.post("/api/places/" + placeId + "/comments", Map.of("text", "Obrigada"));
        assertThat(ana.put("/api/places/" + placeId, place("Cantina editada", Instant.now())).status()).isEqualTo(200);
        assertThat(beto.post("/api/push/unsubscribe", Map.of("endpoint", betoEndpoint)).status()).isEqualTo(204);
        newPlace(ana, "Outro lugar");
        verify(pushTransport, after(500).times(1)).send(eq(URI.create(betoEndpoint)), any(), any());
        verify(pushTransport, times(1)).send(eq(URI.create(anaEndpoint)), any(), any());

        // The same device signed in with another account now notifies that account only.
        assertThat(beto.put("/api/push/subscription", subscription(anaEndpoint, anaPhone)).status()).isEqualTo(204);
        newPlace(ana, "Mais um");
        verify(pushTransport, timeout(5000).times(2)).send(eq(URI.create(anaEndpoint)), any(), any());

        assertThat(new TestClient(port).get("/api/push/key").status()).isEqualTo(401);
    }

    @Test
    void achievementsAreWorkedOutForTheOwnerAndAnnouncedOnce() {
        when(pushTransport.send(any(), any(), any())).thenReturn(201);
        var ana = loggedIn("Zelia");
        var beto = loggedIn("Abel");
        befriend(ana, beto);

        // Earned before the first check: recorded as already seen, no celebration and no notification.
        String old = newPlace(ana, "Antigo");
        var first = ana.get("/api/me/progress").json();
        assertThat(first.get("collection").get("places").asInt()).isEqualTo(1);
        assertThat(first.get("collection").get("typesTotal").asInt()).isEqualTo(10);
        var firstPlace = achievement(first, "FIRST_PLACE");
        assertThat(firstPlace.get("unlocked").asBoolean()).isTrue();
        assertThat(firstPlace.get("fresh").asBoolean()).isFalse();
        var cities = achievement(first, "CITIES_5");
        assertThat(cities.get("unlocked").asBoolean()).isFalse();
        assertThat(cities.get("progress").asInt()).isEqualTo(1);
        assertThat(cities.get("remaining").asString()).isEqualTo("Faltam 4 cidades");

        // "Fui por indicação": a friend's place on "Quero ir", then a place of mine 50 m away.
        String betoPlace = newPlace(beto, "Cantina do Beto");
        assertThat(ana.put("/api/saved/" + betoPlace, Map.of()).status()).isIn(200, 204);
        var near = place("Cantina", Instant.now().minusSeconds(5));
        near.put("type", "CAFE");
        near.put("latitude", -8.0505);
        assertThat(ana.put("/api/places/" + UUID.randomUUID(), near).status()).isEqualTo(201);

        var after = ana.get("/api/me/progress").json();
        var referral = achievement(after, "REFERRAL");
        assertThat(referral.get("unlocked").asBoolean()).isTrue();
        assertThat(referral.get("fresh").asBoolean()).isTrue();
        assertThat(ana.put("/api/me/achievements/seen", Map.of()).status()).isEqualTo(204);
        assertThat(achievement(ana.get("/api/me/progress").json(), "REFERRAL").get("fresh").asBoolean()).isFalse();

        // Recalculating after the place is deleted keeps what was unlocked.
        assertThat(ana.delete("/api/places/" + old).status()).isEqualTo(204);
        assertThat(achievement(ana.get("/api/me/progress").json(), "FIRST_PLACE").get("unlocked").asBoolean()).isTrue();

        assertThat(new TestClient(port).get("/api/me/progress").status()).isEqualTo(401);
    }

    @Test
    void theRecapIsTheOwnersAndNamesOnlyFriendsAsTravelCompanions() {
        var ana = loggedIn("Ines");
        var beto = loggedIn("Bruno");
        var carla = loggedIn("Clara");
        befriend(ana, beto);
        befriend(ana, carla);
        String trip = ana.post("/api/trips", Map.of("name", "Sertão", "startedOn", "2026-02-01")).json().get("id").asString();
        String base = "/api/trips/" + trip + "/members";
        assertThat(ana.post(base, Map.of("login", emailOf(beto))).status()).isEqualTo(200);
        assertThat(ana.post(base, Map.of("login", emailOf(carla))).status()).isEqualTo(200);
        int year = LocalDate.now().getYear();

        var empty = carla.get("/api/me/recap?year=" + year).json();
        assertThat(empty.get("ready").asBoolean()).isFalse();
        assertThat(empty.get("places").asInt()).isZero();
        assertThat(empty.get("minPlaces").asInt()).isEqualTo(3);

        for (String name : List.of("Bode Assado", "Feira", "Açude")) {
            var p = place(name, Instant.now().minusSeconds(5));
            p.put("tripId", trip);
            assertThat(carla.put("/api/places/" + UUID.randomUUID(), p).status()).isEqualTo(201);
        }
        var recap = carla.get("/api/me/recap?year=" + year).json();
        assertThat(recap.get("ready").asBoolean()).isTrue();
        assertThat(recap.get("places").asInt()).isEqualTo(3);
        assertThat(recap.get("trips").asInt()).isEqualTo(1);
        assertThat(recap.get("topCities").get(0).get("name").asString()).isEqualTo("Recife");
        assertThat(recap.get("favoriteType").get("type").asString()).isEqualTo("RESTAURANT");
        // Ana owns the trip and is Clara's friend; Bruno is on it too, but is not Clara's friend.
        assertThat(recap.get("travelFriend").get("name").asString()).isEqualTo("Ines");
        assertThat(recap.toString()).doesNotContain("Bruno").doesNotContain("@test.com");

        assertThat(carla.get("/api/me/recap?year=2019").status()).isEqualTo(400);
        assertThat(carla.get("/api/me/recap?year=" + (year + 1)).status()).isEqualTo(400);
        assertThat(new TestClient(port).get("/api/me/recap").status()).isEqualTo(401);
    }

    @Test
    void aGroupChallengeIsSharedOnlyByMembersAndItsGoalIsCelebratedOnce() throws Exception {
        when(pushTransport.send(any(), any(), any())).thenReturn(201);
        var ana = loggedIn("Gilda");
        var beto = loggedIn("Heitor");
        var carla = loggedIn("Iara");
        var dani = loggedIn("Joel");
        befriend(ana, beto);
        befriend(ana, carla);
        var betoPhone = PushTestKeys.browser();
        String betoEndpoint = "https://web.push.apple.com/" + UUID.randomUUID();
        assertThat(beto.put("/api/push/subscription", subscription(betoEndpoint, betoPhone)).status()).isEqualTo(204);
        String betoId = beto.get("/api/me").json().get("id").asString();
        String daniId = dani.get("/api/me").json().get("id").asString();
        var period = new HashMap<String, Object>(Map.of("title", "Janeiro na estrada", "target", 3,
                "startsOn", LocalDate.now().minusDays(1).toString(), "endsOn", LocalDate.now().plusDays(30).toString()));

        period.put("people", List.of(daniId));
        assertThat(ana.post("/api/challenges", period).status()).isEqualTo(400); // not a friend
        period.put("people", List.of());
        assertThat(ana.post("/api/challenges", period).status()).isEqualTo(400); // nobody to share it with
        period.put("people", List.of(betoId));
        var created = ana.post("/api/challenges", period);
        assertThat(created.status()).isEqualTo(201);
        String id = created.json().get("id").asString();
        assertThat(created.json().get("progress").asInt()).isZero();
        assertThat(created.json().get("state").asString()).isEqualTo("ACTIVE");

        // Only members (invited included) see it.
        assertThat(beto.get("/api/challenges/" + id).json().get("joined").asBoolean()).isFalse();
        assertThat(carla.get("/api/challenges/" + id).status()).isEqualTo(404);
        assertThat(dani.get("/api/challenges").json().size()).isZero();
        assertThat(carla.post("/api/challenges/" + id + "/join", Map.of()).status()).isEqualTo(404);

        newPlace(ana, "Cantina");
        // Beto's place counts only after joining, and the same spot and type as Ana's counts once for the group.
        assertThat(beto.put("/api/places/" + UUID.randomUUID(), place("Cantina de novo", Instant.now())).status())
                .isEqualTo(201);
        assertThat(ana.get("/api/challenges/" + id).json().get("progress").asInt()).isEqualTo(1);
        assertThat(beto.post("/api/challenges/" + id + "/join", Map.of()).json().get("progress").asInt()).isEqualTo(1);
        var bar = place("Bar", Instant.now());
        bar.put("type", "BAR");
        bar.put("latitude", -8.1);
        assertThat(beto.put("/api/places/" + UUID.randomUUID(), bar).status()).isEqualTo(201);
        assertThat(ana.get("/api/challenges/" + id).json().get("progress").asInt()).isEqualTo(2);

        // Leaving keeps what was registered; the challenge disappears for whoever left.
        assertThat(beto.post("/api/challenges/" + id + "/leave", Map.of()).status()).isEqualTo(204);
        assertThat(beto.get("/api/challenges/" + id).status()).isEqualTo(404);
        var seenByAna = ana.get("/api/challenges/" + id).json();
        assertThat(seenByAna.get("progress").asInt()).isEqualTo(2);
        assertThat(seenByAna.get("members").size()).isEqualTo(1);
        assertThat(beto.post("/api/challenges/" + id + "/join", Map.of()).status()).isEqualTo(200);
        // No one's own count is exposed: members carry only who they are and whether they joined.
        var member = ana.get("/api/challenges/" + id).json().get("members").get(1);
        assertThat(member.propertyNames()).containsExactlyInAnyOrder("name", "username", "avatarId", "joined");

        var museum = place("Museu", Instant.now());
        museum.put("type", "MUSEUM");
        museum.put("latitude", -8.2);
        assertThat(ana.put("/api/places/" + UUID.randomUUID(), museum).status()).isEqualTo(201);
        var done = beto.get("/api/challenges/" + id).json();
        assertThat(done.get("state").asString()).isEqualTo("COMPLETED");
        assertThat(done.get("progress").asInt()).isEqualTo(3);
        var park = place("Parque", Instant.now());
        park.put("type", "PARK");
        park.put("latitude", -8.3);
        assertThat(ana.put("/api/places/" + UUID.randomUUID(), park).status()).isEqualTo(201);
        assertThat(beto.get("/api/challenges/" + id).json().get("progress").asInt()).isEqualTo(3);

        // Beto got the invitation, the goal once, and the friend notices for Ana's three places.
        var body = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(pushTransport, timeout(5000).times(5)).send(eq(URI.create(betoEndpoint)), any(), body.capture());
        var titles = body.getAllValues().stream().map(b -> {
            try {
                return TestClient.JSON.readTree(betoPhone.decrypt(b)).get("title").asString();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).toList();
        assertThat(titles).filteredOn(t -> t.startsWith("Meta batida")).containsExactly("Meta batida: Janeiro na estrada");
        assertThat(titles).filteredOn(t -> t.contains("chamou você para um desafio")).hasSize(1);

        // Declining an invitation removes it.
        period.put("people", List.of(carla.get("/api/me").json().get("id").asString()));
        String second = ana.post("/api/challenges", period).json().get("id").asString();
        assertThat(carla.post("/api/challenges/" + second + "/decline", Map.of()).status()).isEqualTo(204);
        assertThat(carla.get("/api/challenges/" + second).status()).isEqualTo(404);
        assertThat(new TestClient(port).get("/api/challenges").status()).isEqualTo(401);
    }

    @Test
    void friendsWhoUsedATipThankItPrivatelyAndTheOwnerGetsOneSummary() throws Exception {
        when(pushTransport.send(any(), any(), any())).thenReturn(201);
        var ana = loggedIn("Kátia");
        var beto = loggedIn("Lauro");
        var carla = loggedIn("Mirela");
        var dani = loggedIn("Nestor");
        befriend(ana, beto);
        befriend(ana, carla);
        befriend(beto, carla);
        var anaPhone = PushTestKeys.browser();
        String anaEndpoint = "https://web.push.apple.com/" + UUID.randomUUID();
        assertThat(ana.put("/api/push/subscription", subscription(anaEndpoint, anaPhone)).status()).isEqualTo(204);
        String id = newPlace(ana, "Cantina da Kátia");
        String thanksUrl = "/api/places/" + id + "/thanks";

        // Nothing done with the tip yet, not a friend, or the owner: no thanks.
        assertThat(beto.get(thanksUrl).json().get("canThank").asBoolean()).isFalse();
        assertThat(beto.post(thanksUrl, Map.of()).status()).isEqualTo(400);
        assertThat(dani.post(thanksUrl, Map.of()).status()).isEqualTo(404);
        assertThat(dani.get(thanksUrl).json().get("canThank").asBoolean()).isFalse();
        assertThat(ana.post(thanksUrl, Map.of()).status()).isEqualTo(404);

        // Beto recommended it; Carla saved it and then went (a place of hers 55 m away).
        String carlaId = carla.get("/api/me").json().get("id").asString();
        assertThat(beto.post("/api/recommendations", Map.of("placeId", id, "recipientIds", List.of(carlaId))).status())
                .isIn(200, 201, 204);
        assertThat(beto.get(thanksUrl).json().get("canThank").asBoolean()).isTrue();
        assertThat(beto.post(thanksUrl, Map.of()).status()).isEqualTo(204);
        assertThat(beto.post(thanksUrl, Map.of()).status()).isEqualTo(204); // twice is once
        var state = beto.get(thanksUrl).json();
        assertThat(state.get("thanked").asBoolean()).isTrue();
        assertThat(state.get("canThank").asBoolean()).isFalse();
        assertThat(carla.put("/api/saved/" + id, Map.of()).status()).isIn(200, 204);
        var near = place("Café ao lado", Instant.now());
        near.put("type", "CAFE");
        near.put("latitude", -8.0505);
        assertThat(carla.put("/api/places/" + UUID.randomUUID(), near).status()).isEqualTo(201);
        assertThat(carla.post(thanksUrl, Map.of()).status()).isEqualTo(204);

        var received = ana.get("/api/me/thanks").json();
        assertThat(received.size()).isEqualTo(2);
        assertThat(received.get(0).get("reason").asString()).isEqualTo("REFERRAL");
        assertThat(received.get(1).get("reason").asString()).isEqualTo("RECOMMENDED");
        assertThat(received.get(0).get("fresh").asBoolean()).isTrue();
        assertThat(beto.get("/api/me/thanks").json().size()).isZero();
        assertThat(ana.put("/api/me/thanks/seen", Map.of()).status()).isEqualTo(204);
        assertThat(ana.get("/api/me/thanks").json().get(0).get("fresh").asBoolean()).isFalse();

        // One summary for both, and nothing more on the next run.
        thanks.sendDailySummary();
        thanks.sendDailySummary();
        Thread.sleep(500);
        var body = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(pushTransport, timeout(5000).atLeastOnce()).send(eq(URI.create(anaEndpoint)), any(), body.capture());
        var summaries = body.getAllValues().stream().map(b -> {
            try {
                return TestClient.JSON.readTree(anaPhone.decrypt(b));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).filter(m -> m.get("title").asString().equals("Valeu a dica!")).toList();
        assertThat(summaries).singleElement()
                .satisfies(m -> assertThat(m.get("body").asString()).isEqualTo("2 amigos agradeceram suas dicas."));

        // After the friendship ends, the thanks no longer show and cannot be sent.
        String betoUser = beto.get("/api/me").json().get("id").asString();
        String friendship = null;
        for (var f : ana.get("/api/friendships").json().get("friends")) {
            if (f.get("userId").asString().equals(betoUser)) {
                friendship = f.get("friendshipId").asString();
            }
        }
        assertThat(ana.delete("/api/friendships/" + friendship).status()).isEqualTo(204);
        assertThat(ana.get("/api/me/thanks").json().size()).isEqualTo(1);
        assertThat(beto.post(thanksUrl, Map.of()).status()).isEqualTo(404);
        assertThat(new TestClient(port).get("/api/me/thanks").status()).isEqualTo(401);
    }

    private static tools.jackson.databind.JsonNode achievement(tools.jackson.databind.JsonNode progress, String code) {
        for (var a : progress.get("achievements")) {
            if (a.get("code").asString().equals(code)) {
                return a;
            }
        }
        throw new AssertionError("missing " + code);
    }

    private static Map<String, Object> subscription(String endpoint, PushTestKeys.Browser phone) {
        return Map.of("endpoint", endpoint, "keys", Map.of("p256dh", phone.p256dh(), "auth", phone.authB64()));
    }

    private void assertNews(TestClient who, int requests, int places) {
        var news = who.get("/api/friends/news").json();
        assertThat(news.get("requests").asInt()).isEqualTo(requests);
        assertThat(news.get("places").asInt()).isEqualTo(places);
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

    // ---------- Username, profile and password ----------

    TestClient loginAs(String login, String password, int expectedStatus) {
        TestClient c = new TestClient(port);
        c.fetchCsrf();
        assertThat(c.post("/api/auth/login", Map.of("login", login, "password", password)).status())
                .isEqualTo(expectedStatus);
        return c;
    }

    @Test
    void usernameIsUniqueAndWorksForLogin() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "dora-" + suffix + "@test.com";
        var c = new TestClient(port);
        c.fetchCsrf();
        assertThat(c.post("/api/auth/signup", Map.of("name", "Dora", "username", "ab", "email", email,
                "password", PASSWORD)).status()).isEqualTo(400);
        assertThat(c.post("/api/auth/signup", Map.of("name", "Dora", "username", "do@ra", "email", email,
                "password", PASSWORD)).status()).isEqualTo(400);
        var ok = c.post("/api/auth/signup", Map.of("name", "Dora", "username", "@Dora.Viaja_" + suffix, "email", email,
                "password", PASSWORD));
        assertThat(ok.status()).isEqualTo(201);
        String username = ok.json().get("username").asString();
        assertThat(username).isEqualTo("dora.viaja_" + suffix);

        var other = new TestClient(port);
        other.fetchCsrf();
        assertThat(other.post("/api/auth/signup", Map.of("name", "Outra", "username", username.toUpperCase(),
                "email", "outra-" + suffix + "@test.com", "password", PASSWORD)).status()).isEqualTo(409);

        assertThat(loginAs(username, PASSWORD, 200).get("/api/me").json().get("email").asString()).isEqualTo(email);
        loginAs("@" + username.toUpperCase(), PASSWORD, 200);
        loginAs(email.toUpperCase(), PASSWORD, 200);
        loginAs(username, "wrong-password", 401);
        // An older app version cached on the phone still sends "email".
        var legacy = new TestClient(port);
        legacy.fetchCsrf();
        assertThat(legacy.post("/api/auth/login", Map.of("email", email, "password", PASSWORD)).status()).isEqualTo(200);
        assertThat(legacy.post("/api/auth/login", Map.of("password", PASSWORD)).status()).isEqualTo(400);
        loginAs("nobody_" + suffix, PASSWORD, 401);
    }

    @Test
    void profileEditAsksThePasswordOnlyToChangeTheEmail() {
        var ana = loggedIn("Elisa");
        var beto = loggedIn("Fabio");
        var betoMe = beto.get("/api/me").json();
        String newUsername = "elisa_nova_" + UUID.randomUUID().toString().substring(0, 6);
        String email = emailOf(ana);

        var renamed = ana.put("/api/me", Map.of("name", "  Elisa Souza ", "username", newUsername, "email", email));
        assertThat(renamed.status()).isEqualTo(200);
        assertThat(renamed.json().get("name").asString()).isEqualTo("Elisa Souza");
        assertThat(ana.get("/api/me").json().get("username").asString()).isEqualTo(newUsername);
        loginAs(newUsername, PASSWORD, 200);

        assertThat(ana.put("/api/me", Map.of("name", "Elisa", "username", betoMe.get("username").asString(),
                "email", email)).status()).isEqualTo(409);
        assertThat(ana.put("/api/me", Map.of("name", "Elisa", "username", "x", "email", email)).status())
                .isEqualTo(400);

        String newEmail = "elisa-" + UUID.randomUUID() + "@test.com";
        assertThat(ana.put("/api/me", Map.of("name", "Elisa", "username", newUsername, "email", newEmail)).status())
                .isEqualTo(400);
        assertThat(ana.put("/api/me", Map.of("name", "Elisa", "username", newUsername, "email", newEmail,
                "currentPassword", "wrong-password")).status()).isEqualTo(400);
        assertThat(ana.put("/api/me", Map.of("name", "Elisa", "username", newUsername,
                "email", betoMe.get("email").asString(), "currentPassword", PASSWORD)).status()).isEqualTo(409);
        var moved = ana.put("/api/me", Map.of("name", "Elisa", "username", newUsername, "email", newEmail.toUpperCase(),
                "currentPassword", PASSWORD));
        assertThat(moved.status()).isEqualTo(200);
        assertThat(moved.json().get("email").asString()).isEqualTo(newEmail);
        loginAs(newEmail, PASSWORD, 200);
        loginAs(email, PASSWORD, 401);
        assertThat(ana.get("/api/me").status()).isEqualTo(200); // the session survives the change
    }

    @Test
    void changingThePasswordEndsTheOtherSessions() {
        var phone = loggedIn("Gabi");
        String username = phone.get("/api/me").json().get("username").asString();
        var laptop = loginAs(username, PASSWORD, 200);
        String newPassword = "outra-senha-" + UUID.randomUUID();

        assertThat(phone.put("/api/me/password", Map.of("currentPassword", "wrong-password", "newPassword", newPassword))
                .status()).isEqualTo(400);
        assertThat(phone.put("/api/me/password", Map.of("currentPassword", PASSWORD, "newPassword", "curta"))
                .status()).isEqualTo(400);
        assertThat(laptop.get("/api/me").status()).isEqualTo(200);

        assertThat(phone.put("/api/me/password", Map.of("currentPassword", PASSWORD, "newPassword", newPassword))
                .status()).isEqualTo(204);
        assertThat(phone.get("/api/me").status()).isEqualTo(200);
        assertThat(laptop.get("/api/me").status()).isEqualTo(401);
        loginAs(username, PASSWORD, 401);
        loginAs(username, newPassword, 200);
    }

    // ---------- Trip participants ----------

    String placeInTrip(TestClient c, String name, String tripId) {
        String id = UUID.randomUUID().toString();
        var body = place(name, Instant.now().minusSeconds(5));
        body.put("tripId", tripId);
        assertThat(c.put("/api/places/" + id, body).status()).isEqualTo(201);
        return id;
    }

    @Test
    void tripParticipantsAreFriendsOfTheOwnerAndPostTheirOwnPlaces() {
        var ana = loggedIn("Helena");
        var beto = loggedIn("Igor");
        var carla = loggedIn("Joana");   // Ana's friend, not Beto's
        var dani = loggedIn("Kaique");   // Beto's friend, not Ana's
        var stranger = loggedIn("Lucas");
        befriend(ana, beto);
        befriend(ana, carla);
        befriend(beto, dani);
        var betoMe = beto.get("/api/me").json();
        String betoId = betoMe.get("id").asString();
        String carlaId = carla.get("/api/me").json().get("id").asString();
        String trip = ana.post("/api/trips", Map.of("name", "Litoral", "startedOn", "2026-02-01")).json().get("id").asString();
        String base = "/api/trips/" + trip + "/members";

        assertThat(dani.get("/api/trips/" + trip).status()).isEqualTo(404);
        assertThat(beto.post(base, Map.of("login", emailOf(carla))).status()).isEqualTo(404); // only the owner adds
        var notFriend = ana.post(base, Map.of("login", emailOf(stranger)));
        var unknown = ana.post(base, Map.of("login", "ninguem_" + UUID.randomUUID().toString().substring(0, 8)));
        assertThat(notFriend.status()).isEqualTo(400);
        assertThat(unknown.status()).isEqualTo(400);
        assertThat(unknown.json().get("error").asString()).isEqualTo(notFriend.json().get("error").asString());
        assertThat(ana.post(base, Map.of("login", emailOf(ana))).status()).isEqualTo(400);

        var added = ana.post(base, Map.of("login", "@" + betoMe.get("username").asString().toUpperCase()));
        assertThat(added.status()).isEqualTo(200);
        assertThat(ana.post(base, Map.of("login", emailOf(carla))).json().get("members").size()).isEqualTo(3);
        assertThat(added.json().toString()).doesNotContain("@test.com").doesNotContain("username");

        var betoTrips = beto.get("/api/trips").json();
        assertThat(betoTrips.size()).isEqualTo(1);
        assertThat(betoTrips.get(0).get("canPost").asBoolean()).isTrue();
        assertThat(betoTrips.get(0).get("mine").asBoolean()).isFalse();
        assertThat(betoTrips.get(0).get("authorName").asString()).isEqualTo("Helena");

        String betoPlace = placeInTrip(beto, "Quiosque", trip);
        placeInTrip(ana, "Farol", trip);
        assertThat(beto.get("/api/places/" + betoPlace).json().get("tripId").asString()).isEqualTo(trip);

        // Each place inside still follows its author's friendships.
        var seenByDani = dani.get("/api/trips/" + trip).json();
        assertThat(seenByDani.get("places").toString()).contains("Quiosque").doesNotContain("Farol");
        var seenByCarla = carla.get("/api/trips/" + trip).json();
        assertThat(seenByCarla.get("places").toString()).contains("Farol").doesNotContain("Quiosque");
        assertThat(seenByCarla.get("canPost").asBoolean()).isTrue();
        assertThat(stranger.get("/api/trips/" + trip).status()).isEqualTo(404);

        String anaId = ana.get("/api/me").json().get("id").asString();
        assertThat(carla.delete(base + "/" + anaId).status()).isEqualTo(404);
        assertThat(ana.delete(base + "/" + anaId).status()).isEqualTo(400); // the owner deletes the trip instead
        assertThat(carla.delete(base + "/" + betoId).status()).isEqualTo(404); // a participant only leaves
        assertThat(stranger.delete(base + "/" + betoId).status()).isEqualTo(404);

        assertThat(beto.delete(base + "/" + betoId).status()).isEqualTo(204); // Beto leaves
        assertThat(beto.get("/api/places/" + betoPlace).json().get("tripId").isNull()).isTrue();
        String later = placeInTrip(beto, "Depois", trip);
        assertThat(beto.get("/api/places/" + later).json().get("tripId").isNull()).isTrue();
        assertThat(ana.delete(base + "/" + carlaId).status()).isEqualTo(204);
        assertThat(ana.delete(base + "/" + carlaId).status()).isEqualTo(204);
        assertThat(ana.get("/api/trips/" + trip).json().get("members").size()).isEqualTo(1);
    }

    @Test
    void tripStopsArePlannedByOwnerAndParticipantsAndTheRouteIsKeptWhileTheyMatch() {
        var ana = loggedIn("Marta");
        var beto = loggedIn("Nuno");
        var carla = loggedIn("Olga");     // Ana's friend, not in the trip
        var stranger = loggedIn("Pedro");
        befriend(ana, beto);
        befriend(ana, carla);
        String trip = ana.post("/api/trips", Map.of("name", "Costa", "startedOn", "2027-01-10", "endedOn", "2027-01-12"))
                .json().get("id").asString();
        ana.post("/api/trips/" + trip + "/members", Map.of("login", emailOf(beto)));
        String base = "/api/trips/" + trip + "/stops";
        String strangerPlace = placeInTrip(stranger, "Segredo", null);
        String betoPlace = placeInTrip(beto, "Pastel do Beto", null);

        var first = ana.post(base, Map.of("name", "Saída", "latitude", -3.73, "longitude", -38.52, "day", "2027-01-10"));
        assertThat(first.status()).isEqualTo(201);
        // From a friend's place: the server copies its name and position.
        var fromPlace = beto.post(base, Map.of("name", "x", "latitude", 0, "longitude", 0, "sourcePlaceId", betoPlace));
        assertThat(fromPlace.status()).isEqualTo(201);
        var stops = fromPlace.json().get("stops");
        assertThat(stops.size()).isEqualTo(2);
        assertThat(stops.get(1).get("name").asString()).isEqualTo("Pastel do Beto");
        assertThat(stops.get(1).get("latitude").asDouble()).isEqualTo(-8.05);

        // Nobody else plans; a place I may not see is never copied; days stay within the trip.
        assertThat(carla.post(base, Map.of("name", "X", "latitude", 1, "longitude", 1)).status()).isEqualTo(404);
        assertThat(stranger.post(base, Map.of("name", "X", "latitude", 1, "longitude", 1)).status()).isEqualTo(404);
        assertThat(ana.post(base, Map.of("name", "X", "latitude", 1, "longitude", 1, "sourcePlaceId", strangerPlace))
                .status()).isEqualTo(404);
        assertThat(ana.post(base, Map.of("name", "X", "latitude", 1, "longitude", 1, "day", "2027-02-01")).status())
                .isEqualTo(400);
        assertThat(ana.post(base, Map.of("name", "X", "latitude", 91, "longitude", 1)).status()).isEqualTo(400);

        // Carla sees the plan, but the link to Beto's place only if she may open it (she is not Beto's friend).
        var seenByCarla = carla.get("/api/trips/" + trip).json().get("stops");
        assertThat(seenByCarla.size()).isEqualTo(2);
        assertThat(seenByCarla.get(1).get("sourcePlaceId").isNull()).isTrue();
        assertThat(ana.get("/api/trips/" + trip).json().get("stops").get(1).get("sourcePlaceId").asString())
                .isEqualTo(betoPlace);

        // Route: computed once, kept while the stops match, dropped when they change.
        when(router.route(org.mockito.ArgumentMatchers.anyList()))
                .thenReturn(new br.dev.jobson.tv.route.Router.Route("_p~iF~ps|U_ulLnnqC", new int[] {650000},
                        new int[] {30000}));
        assertThat(carla.post("/api/trips/" + trip + "/route", Map.of()).status()).isEqualTo(404);
        var routed = ana.post("/api/trips/" + trip + "/route", Map.of()).json();
        assertThat(routed.get("route").get("legMeters").get(0).asInt()).isEqualTo(650000);
        ana.post("/api/trips/" + trip + "/route", Map.of());
        org.mockito.Mockito.verify(router, org.mockito.Mockito.times(1)).route(org.mockito.ArgumentMatchers.anyList());
        assertThat(carla.get("/api/trips/" + trip).json().get("route").isNull()).isFalse();

        String a = stops.get(0).get("id").asString();
        String b = stops.get(1).get("id").asString();
        assertThat(ana.put(base, Map.of("ids", List.of(a))).status()).isEqualTo(409);
        var reordered = ana.put(base, Map.of("ids", List.of(b, a))).json();
        assertThat(reordered.get("stops").get(0).get("id").asString()).isEqualTo(b);
        assertThat(reordered.get("route").isNull()).isTrue(); // order changed: the old route no longer applies

        assertThat(beto.put(base + "/" + a, Map.of("name", "Casa", "note", "abastecer")).json()
                .get("stops").get(1).get("note").asString()).isEqualTo("abastecer");
        assertThat(stranger.delete(base + "/" + a).status()).isEqualTo(404);

        // A place registered in the trip near a stop marks it visited.
        var arrived = new HashMap<>(place("Cheguei", Instant.now().minusSeconds(5)));
        arrived.put("latitude", -3.7305);
        arrived.put("longitude", -38.5205);
        arrived.put("tripId", trip);
        String arrivedId = UUID.randomUUID().toString();
        assertThat(ana.put("/api/places/" + arrivedId, arrived).status()).isEqualTo(201);
        var visited = ana.get("/api/trips/" + trip).json().get("stops").get(1);
        assertThat(visited.get("visitedPlaceId").asString()).isEqualTo(arrivedId);

        assertThat(ana.delete(base + "/" + a).json().get("stops").size()).isEqualTo(1);
    }
}
