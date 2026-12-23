package br.dev.jobson.tv.place;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.friendship.FriendshipService;
import br.dev.jobson.tv.photo.Photo;
import br.dev.jobson.tv.photo.PhotoRepository;
import br.dev.jobson.tv.photo.PhotoStorage;
import br.dev.jobson.tv.push.PushNotifier;
import br.dev.jobson.tv.trip.Trip;
import br.dev.jobson.tv.trip.TripMemberStore;
import br.dev.jobson.tv.trip.TripRepository;
import br.dev.jobson.tv.user.User;
import br.dev.jobson.tv.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class PlaceServiceTest {

    private final br.dev.jobson.tv.achievement.AchievementService achievements =
            org.mockito.Mockito.mock(br.dev.jobson.tv.achievement.AchievementService.class);

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    private final PlaceRepository places = mock(PlaceRepository.class);
    private final PhotoRepository photos = mock(PhotoRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final FriendshipService friendships = mock(FriendshipService.class);
    private final PhotoStorage storage = mock(PhotoStorage.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final TripMemberStore tripMembers = mock(TripMemberStore.class);
    private final PlaceSocialStore social = mock(PlaceSocialStore.class);
    private final PushNotifier push = mock(PushNotifier.class);
    private final br.dev.jobson.tv.trip.TripStopStore tripStops = mock(br.dev.jobson.tv.trip.TripStopStore.class);
    private final PlaceService service = new PlaceService(places, photos, users, friendships, storage, trips,
            tripMembers, tripStops, social, push, achievements,
            org.mockito.Mockito.mock(br.dev.jobson.tv.challenge.ChallengeService.class), Clock.fixed(NOW, ZoneOffset.UTC));

    private final User ana = new User("ana@x.com", "Ana", "ana", "h", NOW);
    private final User beto = new User("beto@x.com", "Beto", "beto", "h", NOW);

    @BeforeEach
    void setUp() {
        when(users.findByIdIn(any())).thenReturn(List.of(ana, beto));
        when(users.findById(ana.getId())).thenReturn(Optional.of(ana));
        when(friendships.canView(any(), any())).thenAnswer(i -> i.getArgument(0).equals(i.getArgument(1)));
        when(friendships.canView(ana.getId(), beto.getId())).thenReturn(true);
        when(friendships.canView(beto.getId(), ana.getId())).thenReturn(true);
    }

    @AfterEach
    void clearSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private static PlaceRequest request(Instant updatedAt, UUID tripId) {
        return new PlaceRequest(" Cantina ", PlaceType.RESTAURANT, -29.3, -50.8, "  ", " Gramado ", 5, "Boa",
                LocalDate.of(2026, 12, 19), updatedAt, " Sopa ", "", 2, null, " Leve casaco ", tripId);
    }

    private Place stored(User owner, Instant updatedAt) {
        Place p = new Place(UUID.randomUUID(), owner.getId(), NOW.minusSeconds(3600));
        p.update("Antigo", PlaceType.BAR, 0, 0, null, null, 3, null, LocalDate.of(2026, 12, 1), updatedAt);
        when(places.findById(p.getId())).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    void createsAPlaceCleaningTheText() {
        UUID id = UUID.randomUUID();
        when(friendships.friendIds(ana.getId())).thenReturn(List.of(beto.getId()));
        var r = service.save(ana.getId(), id, request(NOW.minusSeconds(10), null));
        verify(push).notify(List.of(beto.getId()), new PushNotifier.Message("Ana registrou um lugar",
                "Cantina em Gramado", "/place/" + id, "place-" + id));
        assertThat(r.created()).isTrue();
        assertThat(r.place()).satisfies(p -> {
            assertThat(p.name()).isEqualTo("Cantina");
            assertThat(p.address()).isNull();
            assertThat(p.city()).isEqualTo("Gramado");
            assertThat(p.tipOrder()).isEqualTo("Sopa");
            assertThat(p.tipAvoid()).isNull();
            assertThat(p.otherNotes()).isEqualTo("Leve casaco");
            assertThat(p.priceLevel()).isEqualTo(2);
            assertThat(p.mine()).isTrue();
            assertThat(p.authorName()).isEqualTo("Ana");
        });
        verify(places).saveAndFlush(any());
    }

    @Test
    void editsOwnCommentsAndPlacesWithoutFriendsNotifyNobody() {
        service.save(ana.getId(), UUID.randomUUID(), request(NOW.minusSeconds(10), null)); // no friends yet
        Place p = stored(ana, NOW.minusSeconds(60));
        when(friendships.friendIds(ana.getId())).thenReturn(List.of(beto.getId()));
        service.save(ana.getId(), p.getId(), request(NOW.minusSeconds(10), null)); // an edit
        var row = new PlaceSocialStore.CommentRow(UUID.randomUUID(), p.getId(), ana.getId(), "Ana", null, "Eu", NOW);
        when(social.addComment(p.getId(), ana.getId(), "Ana", null, "Eu", NOW)).thenReturn(row);
        service.addComment(ana.getId(), p.getId(), "Eu"); // on my own place
        verify(push, never()).notify(any(), any());
    }

    @Test
    void aVisitInTheFutureIsRefusedButTomorrowIsAllowedForTimeZones() {
        var future = new PlaceRequest("X", PlaceType.BAR, 0d, 0d, null, null, 3, null, LocalDate.of(2026, 12, 22), NOW,
                null, null, null, null, null, null);
        assertThatThrownBy(() -> service.save(ana.getId(), UUID.randomUUID(), future))
                .isInstanceOf(BusinessException.class).hasMessage("A data da visita não pode estar no futuro.");
        var tomorrow = new PlaceRequest("X", PlaceType.BAR, 0d, 0d, null, null, 3, null, LocalDate.of(2026, 12, 21), NOW,
                null, null, null, null, null, null);
        assertThat(service.save(ana.getId(), UUID.randomUUID(), tomorrow).created()).isTrue();
    }

    @Test
    void theNewestEditWinsAndAClockAheadDoesNot() {
        Place p = stored(ana, NOW.minusSeconds(60));
        var older = service.save(ana.getId(), p.getId(), request(NOW.minusSeconds(120), null));
        assertThat(older.created()).isFalse();
        assertThat(p.getName()).isEqualTo("Antigo");

        service.save(ana.getId(), p.getId(), request(NOW.plusSeconds(3600), null)); // phone clock ahead
        assertThat(p.getName()).isEqualTo("Cantina");
        assertThat(p.getUpdatedAt()).isEqualTo(NOW);
    }

    @Test
    void onlyTheOwnerChangesAPlace() {
        Place p = stored(beto, NOW.minusSeconds(60));
        assertThatThrownBy(() -> service.save(ana.getId(), p.getId(), request(NOW, null)))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void aPlaceGoesOnlyIntoATripIOwnOrTakePartIn() {
        Trip mine = new Trip(ana.getId(), NOW);
        mine.update("Serra", LocalDate.of(2026, 12, 1), null);
        Trip betos = new Trip(beto.getId(), NOW);
        betos.update("Praia", LocalDate.of(2026, 12, 1), null);
        Trip shared = new Trip(beto.getId(), NOW);
        shared.update("Juntos", LocalDate.of(2026, 12, 1), null);
        for (Trip t : List.of(mine, betos, shared)) {
            when(trips.findById(t.getId())).thenReturn(Optional.of(t));
        }
        when(tripMembers.isMember(shared.getId(), ana.getId())).thenReturn(true);
        when(trips.findAllById(any())).thenReturn(List.of(mine, shared));

        assertThat(service.save(ana.getId(), UUID.randomUUID(), request(NOW, mine.getId())).place().tripName()).isEqualTo("Serra");
        assertThat(service.save(ana.getId(), UUID.randomUUID(), request(NOW, shared.getId())).place().tripId())
                .isEqualTo(shared.getId().toString());
        assertThat(service.save(ana.getId(), UUID.randomUUID(), request(NOW, betos.getId())).place().tripId()).isNull();
        assertThat(service.save(ana.getId(), UUID.randomUUID(), request(NOW, UUID.randomUUID())).place().tripId()).isNull();
    }

    @Test
    void deletingAPlaceRemovesItsPhotoFilesAfterTheCommit() {
        Place p = stored(ana, NOW);
        Photo f = new Photo(UUID.randomUUID(), p.getId(), "image/jpeg", 10, NOW);
        when(photos.findByPlaceId(p.getId())).thenReturn(List.of(f));

        TransactionSynchronizationManager.initSynchronization();
        service.delete(ana.getId(), p.getId());
        verify(places).delete(p);
        verify(storage, never()).delete(any());
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
        verify(storage).delete(f.getId());
        TransactionSynchronizationManager.clearSynchronization();

        PlaceService.afterCommit(() -> storage.delete(p.getId())); // no transaction: runs at once
        verify(storage).delete(p.getId());
    }

    @Test
    void onlyTheOwnerDeletesAndAMissingPlaceIsFine() {
        Place p = stored(beto, NOW);
        assertThatThrownBy(() -> service.delete(ana.getId(), p.getId())).isInstanceOf(NotFoundException.class);
        service.delete(ana.getId(), UUID.randomUUID());
        verify(places, never()).delete(any());
    }

    @Test
    void placesAreSeenByTheOwnerAndFriendsOnly() {
        Place p = stored(beto, NOW);
        assertThat(service.get(ana.getId(), p.getId()).authorName()).isEqualTo("Beto");
        assertThatThrownBy(() -> service.get(UUID.randomUUID(), p.getId())).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.visible(ana.getId(), UUID.randomUUID())).isInstanceOf(NotFoundException.class);
    }

    @Test
    void listsAreEmptyWithoutFriendsAndFilledWithThem() {
        assertThat(service.feed(ana.getId(), NOW, 20)).isEmpty();
        assertThat(service.friendsPlaces(ana.getId())).isEmpty();
        assertThat(service.mine(ana.getId())).isEmpty();
        assertThat(service.describe(List.of(), ana.getId())).isEmpty();

        Place p = stored(beto, NOW);
        when(friendships.friendIds(ana.getId())).thenReturn(List.of(beto.getId()));
        when(places.feed(any(), any(), any())).thenReturn(List.of(p));
        when(places.byAuthors(any(), any())).thenReturn(List.of(p));
        when(photos.findByPlaceIdInOrderByCreatedAt(anyCollection()))
                .thenReturn(List.of(new Photo(UUID.randomUUID(), p.getId(), "image/jpeg", 1, NOW)));
        when(social.savedAmong(any(), anyCollection())).thenReturn(Set.of(p.getId()));
        when(social.commentCounts(anyCollection())).thenReturn(Map.of(p.getId(), 4));
        beto.changeAvatar(UUID.randomUUID(), "image/png");

        var feed = service.feed(ana.getId(), NOW, 20);
        assertThat(feed).singleElement().satisfies(r -> {
            assertThat(r.mine()).isFalse();
            assertThat(r.photos()).hasSize(1);
            assertThat(r.saved()).isTrue();
            assertThat(r.commentCount()).isEqualTo(4);
            assertThat(r.authorAvatar()).isEqualTo(beto.getAvatarId().toString());
        });
        assertThat(service.friendsPlaces(ana.getId())).hasSize(1);
    }

    @Test
    void quero_irKeepsOnlyPlacesIStillSee() {
        Place friends = stored(beto, NOW);
        Place mine = stored(ana, NOW);
        Place exFriend = new Place(UUID.randomUUID(), UUID.randomUUID(), NOW);
        when(social.savedIds(ana.getId())).thenReturn(List.of(friends.getId(), exFriend.getId(), mine.getId(), UUID.randomUUID()));
        when(friendships.friendIds(ana.getId())).thenReturn(List.of(beto.getId()));
        when(places.findAllById(any())).thenReturn(List.of(friends, exFriend, mine));

        assertThat(service.saved(ana.getId())).extracting(PlaceResponse::id)
                .containsExactly(friends.getId().toString(), mine.getId().toString());

        when(social.savedIds(beto.getId())).thenReturn(List.of());
        assertThat(service.saved(beto.getId())).isEmpty();

        service.savePlace(ana.getId(), friends.getId());
        verify(social).save(ana.getId(), friends.getId(), NOW);
        assertThatThrownBy(() -> service.savePlace(UUID.randomUUID(), friends.getId())).isInstanceOf(NotFoundException.class);
        service.unsavePlace(ana.getId(), friends.getId());
        verify(social).unsave(ana.getId(), friends.getId());
    }

    @Test
    void commentsNeedTextAndShowWhoCanDelete() {
        Place p = stored(beto, NOW);
        assertThatThrownBy(() -> service.addComment(ana.getId(), p.getId(), "   "))
                .hasMessage("Escreva o comentário.");
        assertThatThrownBy(() -> service.addComment(ana.getId(), p.getId(), null))
                .hasMessage("Escreva o comentário.");

        var row = new PlaceSocialStore.CommentRow(UUID.randomUUID(), p.getId(), ana.getId(), "Ana", null, "Ótimo", NOW);
        when(social.addComment(p.getId(), ana.getId(), "Ana", null, "Ótimo", NOW)).thenReturn(row);
        var c = service.addComment(ana.getId(), p.getId(), "  Ótimo ");
        verify(push).notify(List.of(beto.getId()), new PushNotifier.Message("Ana comentou em Antigo", "Ótimo",
                "/place/" + p.getId(), "comment-" + p.getId()));
        assertThat(c.mine()).isTrue();
        assertThat(c.canDelete()).isTrue();
        assertThat(c.authorAvatar()).isNull();

        UUID avatar = UUID.randomUUID();
        var byBeto = new PlaceSocialStore.CommentRow(UUID.randomUUID(), p.getId(), beto.getId(), "Beto", avatar, "Obrigado", NOW);
        when(social.comments(p.getId())).thenReturn(List.of(row, byBeto));
        var asAna = service.comments(ana.getId(), p.getId());
        assertThat(asAna.get(1).canDelete()).isFalse();
        assertThat(asAna.get(1).authorAvatar()).isEqualTo(avatar.toString());
        var asOwner = service.comments(beto.getId(), p.getId());
        assertThat(asOwner.get(0).mine()).isFalse();
        assertThat(asOwner.get(0).canDelete()).isTrue(); // place owner moderates
    }

    @Test
    void theAuthorOrThePlaceOwnerDeletesAComment() {
        UUID comment = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        when(social.commentOwners(comment)).thenReturn(Optional.of(new UUID[] {ana.getId(), owner}));
        assertThatThrownBy(() -> service.deleteComment(beto.getId(), comment)).isInstanceOf(NotFoundException.class);
        service.deleteComment(owner, comment);
        service.deleteComment(ana.getId(), comment);
        verify(social, org.mockito.Mockito.times(2)).deleteComment(comment);
        service.deleteComment(ana.getId(), UUID.randomUUID()); // already gone
    }
}
