package br.dev.jobson.tv.friendship;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.user.User;
import br.dev.jobson.tv.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FriendshipServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    private final FriendshipRepository friendships = mock(FriendshipRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final FriendshipService service =
            new FriendshipService(friendships, users, Clock.fixed(NOW, ZoneOffset.UTC));

    private final User ana = new User("ana@x.com", "Ana", "ana", "h", NOW);
    private final User beto = new User("beto@x.com", "Beto", "beto", "h", NOW);

    @Test
    void someoneSeesTheirOwnThingsAndThoseOfAcceptedFriendsOnly() {
        assertThat(service.canView(ana.getId(), ana.getId())).isTrue();

        when(friendships.findPair(ana.getId(), beto.getId())).thenReturn(Optional.empty());
        assertThat(service.canView(ana.getId(), beto.getId())).isFalse();

        Friendship f = new Friendship(ana.getId(), beto.getId(), NOW);
        when(friendships.findPair(ana.getId(), beto.getId())).thenReturn(Optional.of(f));
        assertThat(service.canView(ana.getId(), beto.getId())).isFalse(); // still pending
        f.accept();
        assertThat(service.canView(ana.getId(), beto.getId())).isTrue();
    }

    @Test
    void aRequestToAnUnknownEmailOrToMyselfSilentlyDoesNothing() {
        when(users.findByEmail("nobody@x.com")).thenReturn(Optional.empty());
        service.request(ana.getId(), " Nobody@X.com ");
        when(users.findByEmail("ana@x.com")).thenReturn(Optional.of(ana));
        service.request(ana.getId(), "ana@x.com");
        verify(friendships, never()).saveAndFlush(any());
    }

    @Test
    void aNewRequestIsSavedAsPending() {
        when(users.findByEmail("beto@x.com")).thenReturn(Optional.of(beto));
        when(friendships.findPair(ana.getId(), beto.getId())).thenReturn(Optional.empty());
        service.request(ana.getId(), "BETO@x.com");
        var saved = ArgumentCaptor.forClass(Friendship.class);
        verify(friendships).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getRequesterId()).isEqualTo(ana.getId());
        assertThat(saved.getValue().getAddresseeId()).isEqualTo(beto.getId());
        assertThat(saved.getValue().getStatus()).isEqualTo(Friendship.Status.PENDING);
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void aRequestByUsernameFindsTheAccountWithOrWithoutTheAtSign() {
        when(users.findByUsername("beto")).thenReturn(Optional.of(beto));
        when(friendships.findPair(ana.getId(), beto.getId())).thenReturn(Optional.empty());
        service.request(ana.getId(), " @Beto ");
        verify(friendships).saveAndFlush(any());
        verify(users, never()).findByEmail(any());

        when(users.findByUsername("ninguem")).thenReturn(Optional.empty());
        service.request(ana.getId(), "ninguem");
        when(users.findByUsername("ana")).thenReturn(Optional.of(ana));
        service.request(ana.getId(), "ana");
        verify(friendships).saveAndFlush(any()); // still only the first one
    }

    @Test
    void crossedRequestsBecomeAFriendship() {
        Friendship fromBeto = new Friendship(beto.getId(), ana.getId(), NOW);
        when(users.findByEmail("beto@x.com")).thenReturn(Optional.of(beto));
        when(friendships.findPair(ana.getId(), beto.getId())).thenReturn(Optional.of(fromBeto));
        service.request(ana.getId(), "beto@x.com");
        assertThat(fromBeto.getStatus()).isEqualTo(Friendship.Status.ACCEPTED);
    }

    @Test
    void askingAgainChangesNothing() {
        Friendship mine = new Friendship(ana.getId(), beto.getId(), NOW);
        when(users.findByEmail("beto@x.com")).thenReturn(Optional.of(beto));
        when(friendships.findPair(ana.getId(), beto.getId())).thenReturn(Optional.of(mine));
        service.request(ana.getId(), "beto@x.com");
        assertThat(mine.getStatus()).isEqualTo(Friendship.Status.PENDING);

        mine.accept();
        service.request(ana.getId(), "beto@x.com");
        verify(friendships, never()).saveAndFlush(any());
    }

    @Test
    void onlyTheAddresseeAcceptsAPendingRequest() {
        Friendship f = new Friendship(ana.getId(), beto.getId(), NOW);
        when(friendships.findById(f.getId())).thenReturn(Optional.of(f));
        assertThatThrownBy(() -> service.accept(ana.getId(), f.getId())).isInstanceOf(NotFoundException.class);
        service.accept(beto.getId(), f.getId());
        assertThat(f.getStatus()).isEqualTo(Friendship.Status.ACCEPTED);
        assertThatThrownBy(() -> service.accept(beto.getId(), f.getId())).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.accept(beto.getId(), UUID.randomUUID())).isInstanceOf(NotFoundException.class);
    }

    @Test
    void eitherSideRemovesAndOutsidersGetNotFound() {
        Friendship f = new Friendship(ana.getId(), beto.getId(), NOW);
        when(friendships.findById(f.getId())).thenReturn(Optional.of(f));
        assertThatThrownBy(() -> service.remove(UUID.randomUUID(), f.getId())).isInstanceOf(NotFoundException.class);
        service.remove(beto.getId(), f.getId());
        verify(friendships).delete(f);
        service.remove(ana.getId(), UUID.randomUUID()); // already gone: nothing happens
    }

    @Test
    void listsFriendsAndReceivedRequestsButNeverSentOnes() {
        User caio = new User("caio@x.com", "Caio", "caio", "h", NOW);
        User duda = new User("duda@x.com", "Duda", "duda", "h", NOW);
        duda.changeAvatar(UUID.randomUUID(), "image/jpeg");
        Friendship friend = new Friendship(beto.getId(), ana.getId(), NOW);
        friend.accept();
        Friendship received = new Friendship(duda.getId(), ana.getId(), NOW);
        Friendship sent = new Friendship(ana.getId(), caio.getId(), NOW);
        when(friendships.involving(ana.getId())).thenReturn(List.of(friend, received, sent));
        when(users.findByIdIn(any())).thenReturn(List.of(beto, caio, duda));
        when(friendships.friendIds(ana.getId())).thenReturn(List.of(beto.getId()));

        var list = service.list(ana.getId());
        assertThat(list.friends()).extracting(FriendshipService.Contact::name).containsExactly("Beto");
        assertThat(list.friends().getFirst().avatarId()).isNull();
        assertThat(list.receivedRequests()).extracting(FriendshipService.Contact::name).containsExactly("Duda");
        assertThat(list.receivedRequests().getFirst().avatarId()).isEqualTo(duda.getAvatarId().toString());
        assertThat(service.friendIds(ana.getId())).containsExactly(beto.getId());
    }

    @Test
    void friendshipKnowsBothSides() {
        Friendship f = new Friendship(ana.getId(), beto.getId(), NOW);
        assertThat(f.involves(ana.getId())).isTrue();
        assertThat(f.involves(beto.getId())).isTrue();
        assertThat(f.involves(UUID.randomUUID())).isFalse();
        assertThat(f.other(ana.getId())).isEqualTo(beto.getId());
        assertThat(f.other(beto.getId())).isEqualTo(ana.getId());
    }
}
