package br.dev.jobson.tv.friendship;

import br.dev.jobson.tv.common.NotFoundException;
import br.dev.jobson.tv.user.User;
import br.dev.jobson.tv.user.UserRepository;
import br.dev.jobson.tv.user.Usernames;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FriendshipService {

    private static final Logger log = LoggerFactory.getLogger(FriendshipService.class);

    public record Contact(String friendshipId, String userId, String name, String avatarId) {}

    public record Friendships(List<Contact> friends, List<Contact> receivedRequests) {}

    private final FriendshipRepository friendships;
    private final UserRepository users;
    private final Clock clock;

    public FriendshipService(FriendshipRepository friendships, UserRepository users, Clock clock) {
        this.friendships = friendships;
        this.users = users;
        this.clock = clock;
    }

    /** true if {@code viewer} is the {@code owner} or an accepted friend of theirs. */
    @Transactional(readOnly = true)
    public boolean canView(UUID viewer, UUID owner) {
        if (viewer.equals(owner)) {
            return true;
        }
        return friendships.findPair(viewer, owner).map(f -> f.getStatus() == Friendship.Status.ACCEPTED).orElse(false);
    }

    @Transactional(readOnly = true)
    public List<UUID> friendIds(UUID userId) {
        return friendships.friendIds(userId);
    }

    /**
     * Sends a friend request by email or username (an "@" after the first character means email; "@ana" is the
     * username "ana"). Never tells whether the account exists (prevents finding out who has one).
     * If the other person had already asked me, the friendship is accepted.
     */
    @Transactional
    public void request(UUID me, String login) {
        String l = login.strip().toLowerCase(Locale.ROOT);
        var target = l.indexOf('@') > 0 ? users.findByEmail(l) : users.findByUsername(Usernames.normalize(l));
        if (target.isEmpty() || target.get().getId().equals(me)) {
            return;
        }
        UUID other = target.get().getId();
        var existing = friendships.findPair(me, other);
        if (existing.isPresent()) {
            Friendship f = existing.get();
            if (f.getStatus() == Friendship.Status.PENDING && f.getAddresseeId().equals(me)) {
                f.accept();
                log.info("Friendship accepted (crossed requests): friendshipId={}", f.getId());
            }
            return;
        }
        // A simultaneous request from the other side violates the pair's unique index and becomes a 409.
        friendships.saveAndFlush(new Friendship(me, other, clock.instant()));
    }

    @Transactional
    public void accept(UUID me, UUID friendshipId) {
        Friendship f = friendships.findById(friendshipId).orElseThrow(NotFoundException::new);
        if (!f.getAddresseeId().equals(me) || f.getStatus() != Friendship.Status.PENDING) {
            throw new NotFoundException();
        }
        f.accept();
        log.info("Friendship accepted: friendshipId={} userId={}", f.getId(), me);
    }

    /** Declines a received request, cancels a sent one or ends a friendship. Idempotent. */
    @Transactional
    public void remove(UUID me, UUID friendshipId) {
        friendships.findById(friendshipId).ifPresent(f -> {
            if (!f.involves(me)) {
                throw new NotFoundException();
            }
            friendships.delete(f);
            log.info("Friendship removed: friendshipId={} userId={}", f.getId(), me);
        });
    }

    /** Accepted friends and received requests. Sent requests are not listed, so they never reveal whether an account exists. */
    @Transactional(readOnly = true)
    public Friendships list(UUID me) {
        List<Friendship> all = friendships.involving(me);
        Map<UUID, User> people = users.findByIdIn(all.stream().map(f -> f.other(me)).toList())
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));
        Function<Friendship, Contact> toContact = f -> {
            UUID other = f.other(me);
            User u = people.get(other);
            return new Contact(f.getId().toString(), other.toString(), u.getName(),
                    u.getAvatarId() == null ? null : u.getAvatarId().toString());
        };
        List<Contact> friends = all.stream().filter(f -> f.getStatus() == Friendship.Status.ACCEPTED)
                .map(toContact).toList();
        List<Contact> received = all.stream()
                .filter(f -> f.getStatus() == Friendship.Status.PENDING && f.getAddresseeId().equals(me))
                .map(toContact).toList();
        return new Friendships(friends, received);
    }
}
