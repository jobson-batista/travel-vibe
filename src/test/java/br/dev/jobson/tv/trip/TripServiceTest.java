package br.dev.jobson.tv.trip;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.dev.jobson.tv.common.BusinessException;
import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.friendship.FriendshipService;
import br.dev.jobson.tv.place.Place;
import br.dev.jobson.tv.place.PlaceRepository;
import br.dev.jobson.tv.place.PlaceService;
import br.dev.jobson.tv.place.PlaceType;
import br.dev.jobson.tv.user.User;
import br.dev.jobson.tv.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TripServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    private final TripRepository trips = mock(TripRepository.class);
    private final TripMemberStore members = mock(TripMemberStore.class);
    private final PlaceRepository places = mock(PlaceRepository.class);
    private final PlaceService placeService = mock(PlaceService.class);
    private final FriendshipService friendships = mock(FriendshipService.class);
    private final UserRepository users = mock(UserRepository.class);
    private final TripStopStore stops = mock(TripStopStore.class);
    private final TripService service = new TripService(trips, members, places, placeService, friendships, users,
            stops, Clock.fixed(NOW, ZoneOffset.UTC));

    private final User ana = new User("ana@x.com", "Ana", "ana", "h", NOW);
    private final User beto = new User("beto@x.com", "Beto", "beto", "h", NOW);
    private final User caio = new User("caio@x.com", "Caio", "caio", "h", NOW);
    private Trip serra;

    @BeforeEach
    void setUp() {
        serra = trip(ana, "Serra", LocalDate.of(2026, 1, 10));
        ana.changeAvatar(UUID.randomUUID(), "image/png");
        for (User u : List.of(ana, beto, caio)) {
            when(users.findById(u.getId())).thenReturn(Optional.of(u));
            when(users.findByUsername(u.getUsername())).thenReturn(Optional.of(u));
            when(users.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        }
        when(friendships.canView(ana.getId(), beto.getId())).thenReturn(true);
        when(friendships.friendIds(ana.getId())).thenReturn(List.of(beto.getId()));
    }

    private Trip trip(User owner, String name, LocalDate start) {
        Trip t = new Trip(owner.getId(), NOW);
        t.update(name, start, null);
        when(trips.findById(t.getId())).thenReturn(Optional.of(t));
        return t;
    }

    private static Place place(User author) {
        Place p = new Place(UUID.randomUUID(), author.getId(), NOW);
        p.update("Lugar", PlaceType.CAFE, 0, 0, null, null, 4, null, LocalDate.of(2026, 1, 11), NOW);
        return p;
    }

    @Test
    void listsMyTripsAndTheOnesImInNewestFirstWithTheOwnerOfSharedOnes() {
        Trip praia = trip(beto, "Praia", LocalDate.of(2026, 3, 1));
        when(trips.findByUserIdOrderByStartedOnDescCreatedAtDesc(ana.getId())).thenReturn(List.of(serra));
        when(members.tripsOf(ana.getId())).thenReturn(List.of(praia.getId()));
        when(trips.findAllById(List.of(praia.getId()))).thenReturn(List.of(praia));
        List<Object[]> counts = new ArrayList<>();
        counts.add(new Object[] {serra.getId(), 3L});
        when(places.countByTrip(anyList())).thenReturn(counts);
        when(users.findByIdIn(any())).thenReturn(List.of(ana, beto));

        var list = service.mine(ana.getId());
        assertThat(list).extracting(TripResponse::name).containsExactly("Praia", "Serra");
        assertThat(list.get(0).mine()).isFalse();
        assertThat(list.get(0).authorName()).isEqualTo("Beto");
        assertThat(list.get(0).placeCount()).isZero();
        assertThat(list.get(1).authorName()).isNull();
        assertThat(list.get(1).placeCount()).isEqualTo(3);
        assertThat(list).allMatch(TripResponse::canPost);
    }

    @Test
    void createsAndEditsATripCheckingTheDates() {
        var created = service.create(ana.getId(), new TripRequest("  Serra Gaúcha ", LocalDate.of(2026, 1, 10),
                LocalDate.of(2026, 1, 12)));
        assertThat(created.name()).isEqualTo("Serra Gaúcha");
        verify(trips).saveAndFlush(any());

        assertThatThrownBy(() -> service.create(ana.getId(), new TripRequest("X", LocalDate.of(2026, 1, 10),
                LocalDate.of(2026, 1, 9)))).hasMessage("A volta não pode ser antes da ida.");

        List<Object[]> counts = new ArrayList<>();
        counts.add(new Object[] {serra.getId(), 2L});
        when(places.countByTrip(List.of(serra.getId()))).thenReturn(counts);
        var updated = service.update(ana.getId(), serra.getId(), new TripRequest("Serra 2", LocalDate.of(2026, 1, 10), null));
        assertThat(updated.name()).isEqualTo("Serra 2");
        assertThat(updated.placeCount()).isEqualTo(2);
        assertThatThrownBy(() -> service.update(beto.getId(), serra.getId(),
                new TripRequest("Minha", LocalDate.of(2026, 1, 10), null))).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.update(ana.getId(), UUID.randomUUID(),
                new TripRequest("X", LocalDate.of(2026, 1, 10), null))).isInstanceOf(NotFoundException.class);
    }

    @Test
    void onlyTheOwnerDeletesAndDeletingTwiceIsFine() {
        assertThatThrownBy(() -> service.delete(beto.getId(), serra.getId())).isInstanceOf(NotFoundException.class);
        service.delete(ana.getId(), serra.getId());
        verify(trips).delete(serra);
        service.delete(ana.getId(), UUID.randomUUID());
    }

    @Test
    void theOwnerAddsAFriendByUsernameOrEmail() {
        when(members.members(serra.getId())).thenReturn(List.of());
        service.addMember(ana.getId(), serra.getId(), "@Beto");
        verify(members).add(serra.getId(), beto.getId(), NOW);

        when(members.isMember(serra.getId(), beto.getId())).thenReturn(true);
        service.addMember(ana.getId(), serra.getId(), "BETO@x.com");
        verify(members).add(eq(serra.getId()), eq(beto.getId()), any()); // still only once
    }

    @Test
    void addingAStrangerAnUnknownPersonOrNobodyGivesTheSameAnswer() {
        for (String login : new String[] {"caio", "ghost", "ghost@x.com", " ", null}) {
            assertThatThrownBy(() -> service.addMember(ana.getId(), serra.getId(), login))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Só dá para adicionar seus amigos. Confira o nome de usuário ou o e-mail.");
        }
        verify(members, never()).add(any(), any(), any());
    }

    @Test
    void theOwnerCannotAddThemselvesAndOthersCannotAddAnyone() {
        assertThatThrownBy(() -> service.addMember(ana.getId(), serra.getId(), "ana"))
                .hasMessage("Você já está na viagem: foi você que criou.");
        assertThatThrownBy(() -> service.addMember(beto.getId(), serra.getId(), "ana"))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void aTripHasAtMost20Participants() {
        when(members.count(serra.getId())).thenReturn((long) TripService.MAX_MEMBERS);
        assertThatThrownBy(() -> service.addMember(ana.getId(), serra.getId(), "beto"))
                .hasMessage("Uma viagem pode ter até 20 participantes.");
    }

    @Test
    void theOwnerRemovesAnyoneAndAParticipantLeaves() {
        service.removeMember(ana.getId(), serra.getId(), beto.getId());
        when(members.isMember(serra.getId(), beto.getId())).thenReturn(true);
        service.removeMember(beto.getId(), serra.getId(), beto.getId());
        verify(members, org.mockito.Mockito.times(2)).remove(serra.getId(), beto.getId());
    }

    @Test
    void nobodyElseRemovesAndTheOwnerNeverLeaves() {
        assertThatThrownBy(() -> service.removeMember(beto.getId(), serra.getId(), caio.getId()))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.removeMember(caio.getId(), serra.getId(), caio.getId()))
                .isInstanceOf(NotFoundException.class); // not a participant
        assertThatThrownBy(() -> service.removeMember(ana.getId(), serra.getId(), ana.getId()))
                .hasMessage("Quem criou a viagem não sai dela. Para encerrar, exclua a viagem.");
        assertThatThrownBy(() -> service.removeMember(ana.getId(), UUID.randomUUID(), beto.getId()))
                .isInstanceOf(NotFoundException.class);
        verify(members, never()).remove(any(), any());
    }

    @Test
    void showsTheTripWithItsPeopleAndOnlyThePlacesICanSee() {
        Place mine = place(ana);
        Place friends = place(beto);
        Place strangers = place(caio);
        when(members.members(serra.getId())).thenReturn(List.of(
                new TripMemberStore.MemberRow(beto.getId(), "Beto", null),
                new TripMemberStore.MemberRow(caio.getId(), "Caio", UUID.randomUUID())));
        when(places.findByTripIdOrderByVisitedOnAscCreatedAtAsc(serra.getId())).thenReturn(List.of(mine, friends, strangers));
        when(placeService.describe(anyList(), eq(ana.getId()))).thenReturn(List.of());

        var t = service.get(ana.getId(), serra.getId());
        assertThat(t.placeCount()).isEqualTo(2);
        verify(placeService).describe(List.of(mine, friends), ana.getId());
        assertThat(t.mine()).isTrue();
        assertThat(t.canPost()).isTrue();
        assertThat(t.members()).extracting(TripResponse.Member::name).containsExactly("Ana", "Beto", "Caio");
        assertThat(t.members().get(0).owner()).isTrue();
        assertThat(t.members().get(0).me()).isTrue();
        assertThat(t.members().get(0).avatarId()).isEqualTo(ana.getAvatarId().toString());
        assertThat(t.members().get(1).avatarId()).isNull();
    }

    @Test
    void whoSeesATrip() {
        UUID duda = UUID.randomUUID();
        UUID eva = UUID.randomUUID();
        when(members.members(serra.getId())).thenReturn(List.of(new TripMemberStore.MemberRow(beto.getId(), "Beto", null)));

        // a participant: sees and posts
        var asBeto = service.get(beto.getId(), serra.getId());
        assertThat(asBeto.mine()).isFalse();
        assertThat(asBeto.canPost()).isTrue();
        assertThat(asBeto.members().get(1).me()).isTrue();

        // a friend of the owner: sees, does not post
        when(friendships.friendIds(duda)).thenReturn(List.of(ana.getId()));
        assertThat(service.get(duda, serra.getId()).canPost()).isFalse();

        // a friend of a participant only: sees
        when(friendships.friendIds(eva)).thenReturn(List.of(beto.getId()));
        assertThat(service.get(eva, serra.getId()).canPost()).isFalse();

        // anyone else: as if it did not exist
        assertThatThrownBy(() -> service.get(UUID.randomUUID(), serra.getId())).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.get(ana.getId(), UUID.randomUUID())).isInstanceOf(NotFoundException.class);
    }
}
