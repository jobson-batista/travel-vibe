package br.com.travelvibe.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.travelvibe.common.BusinessException;
import br.com.travelvibe.common.NotFoundException;
import br.com.travelvibe.friendship.FriendshipService;
import br.com.travelvibe.friendship.FriendshipService.Contact;
import br.com.travelvibe.place.Place;
import br.com.travelvibe.place.PlaceRepository;
import br.com.travelvibe.place.PlaceResponse;
import br.com.travelvibe.place.PlaceService;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;

class RecommendationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    private final JdbcClient jdbc = mock(JdbcClient.class);
    private final JdbcClient.StatementSpec statement = mock(JdbcClient.StatementSpec.class, RETURNS_SELF);
    private final PlaceService places = mock(PlaceService.class);
    private final PlaceRepository placeRepository = mock(PlaceRepository.class);
    private final FriendshipService friendships = mock(FriendshipService.class);
    private final RecommendationService service = new RecommendationService(jdbc, places, placeRepository, friendships,
            Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID ana = UUID.randomUUID();
    private final UUID beto = UUID.randomUUID();
    private final UUID caio = UUID.randomUUID();
    private final UUID duda = UUID.randomUUID();
    /** Beto's place: Ana (friend of Beto) recommends it. */
    private final Place place = new Place(UUID.randomUUID(), beto, NOW);

    @BeforeEach
    void setUp() {
        when(jdbc.sql(anyString())).thenReturn(statement);
        when(places.visible(ana, place.getId())).thenReturn(place);
        when(friendships.friendIds(ana)).thenReturn(List.of(beto, caio, duda));
        when(friendships.canView(caio, beto)).thenReturn(true); // Caio is also Beto's friend
        when(friendships.list(ana)).thenReturn(new FriendshipService.Friendships(List.of(
                new Contact("f1", beto.toString(), "Beto", null),
                new Contact("f2", caio.toString(), "Caio", null),
                new Contact("f3", duda.toString(), "Duda", null)), List.of()));
    }

    @Test
    void recipientsAreFriendsWhoSeeThePlaceExceptItsOwner() {
        assertThat(service.recipients(ana, place.getId())).extracting(RecommendationService.Recipient::name)
                .containsExactly("Caio");
    }

    @Test
    void sendsOncePerFriendWithACleanMessage() {
        assertThat(service.send(ana, place.getId(), List.of(caio, caio), "  Vai lá!  ")).isEqualTo(1);
        var message = ArgumentCaptor.forClass(Object.class);
        verify(statement).param(eq("m"), message.capture());
        assertThat(message.getValue()).isEqualTo("Vai lá!");
        verify(statement).param("now", Timestamp.from(NOW));
        verify(statement).update();

        service.send(ana, place.getId(), List.of(caio), "   ");
        verify(statement).param("m", null);
    }

    @Test
    void neverWidensWhoSeesThePlace() {
        for (UUID wrong : new UUID[] {duda, beto, ana, UUID.randomUUID()}) {
            assertThatThrownBy(() -> service.send(ana, place.getId(), List.of(caio, wrong), null))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Só dá para recomendar para amigos que também veem os lugares de quem registrou.");
        }
        verify(statement, never()).update();
    }

    @Test
    @SuppressWarnings("unchecked")
    void theInboxShowsOnlyPlacesIStillSee() throws Exception {
        Place gone = new Place(UUID.randomUUID(), UUID.randomUUID(), NOW);
        JdbcClient.MappedQuerySpec<Object> rows = mock(JdbcClient.MappedQuerySpec.class);
        var mapper = ArgumentCaptor.forClass(RowMapper.class);
        when(statement.query(mapper.capture())).thenReturn(rows);
        UUID r1 = UUID.randomUUID();
        UUID r2 = UUID.randomUUID();
        when(rows.list()).thenAnswer(i -> List.of(
                row(mapper.getValue(), r1, place.getId(), "Caio", "Olha!"),
                row(mapper.getValue(), r2, gone.getId(), "Duda", null)));
        when(friendships.friendIds(caio)).thenReturn(List.of(beto));
        when(placeRepository.findAllById(any())).thenReturn(List.of(place, gone));
        PlaceResponse described = mock(PlaceResponse.class);
        when(described.id()).thenReturn(place.getId().toString());
        when(places.describe(anyList(), eq(caio))).thenReturn(List.of(described));

        var inbox = service.inbox(caio);
        assertThat(inbox).singleElement().satisfies(r -> {
            assertThat(r.id()).isEqualTo(r1.toString());
            assertThat(r.senderName()).isEqualTo("Caio");
            assertThat(r.message()).isEqualTo("Olha!");
            assertThat(r.createdAt()).isEqualTo(NOW);
        });
        verify(places).describe(List.of(place), caio);
    }

    @Test
    @SuppressWarnings("unchecked")
    void anEmptyInboxNeedsNoMoreQueries() {
        JdbcClient.MappedQuerySpec<Object> rows = mock(JdbcClient.MappedQuerySpec.class);
        when(statement.query(any(RowMapper.class))).thenReturn(rows);
        when(rows.list()).thenReturn(List.of());
        assertThat(service.inbox(caio)).isEmpty();
        verify(placeRepository, never()).findAllById(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void theSenderOrTheRecipientDeletes() {
        JdbcClient.MappedQuerySpec<UUID[]> pair = mock(JdbcClient.MappedQuerySpec.class);
        when(statement.query(any(RowMapper.class))).thenReturn(pair);
        UUID id = UUID.randomUUID();
        when(pair.optional()).thenReturn(Optional.of(new UUID[] {ana, caio}));
        assertThatThrownBy(() -> service.delete(beto, id)).isInstanceOf(NotFoundException.class);
        service.delete(ana, id);
        service.delete(caio, id);
        verify(statement, times(2)).update();
        when(pair.optional()).thenReturn(Optional.empty());
        service.delete(ana, id);
        verify(statement, times(2)).update();
    }

    private static Object row(RowMapper<?> mapper, UUID id, UUID placeId, String sender, String message) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject(1, UUID.class)).thenReturn(id);
        when(rs.getObject(2, UUID.class)).thenReturn(placeId);
        when(rs.getString(3)).thenReturn(sender);
        when(rs.getString(4)).thenReturn(message);
        when(rs.getTimestamp(5)).thenReturn(Timestamp.from(NOW));
        return mapper.mapRow(rs, 0);
    }
}
