package com.unifilm;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

/**
 * Friend requests and friend lists.
 *
 * States between "me" and someone else:
 *   none     - no request either way
 *   outgoing - I asked, they haven't answered
 *   incoming - they asked, I haven't answered
 *   friends  - accepted
 *   self     - it's me
 */
@Service
public class FriendService {

    public static final String NONE = "none";
    public static final String OUTGOING = "outgoing";
    public static final String INCOMING = "incoming";
    public static final String FRIENDS = "friends";
    public static final String SELF = "self";

    private final FriendshipRepository friendships;

    public FriendService(FriendshipRepository friendships) {
        this.friendships = friendships;
    }

    public String state(User me, User other) {
        if (me == null || other == null) return NONE;
        if (me.getId().equals(other.getId())) return SELF;
        Friendship f = between(me, other);
        if (f == null) return NONE;
        if (f.isAccepted()) return FRIENDS;
        return f.getRequester().getId().equals(me.getId()) ? OUTGOING : INCOMING;
    }

    /** Send a request. If they already asked me, this accepts theirs instead. */
    @Transactional
    public String request(User me, User other) {
        String state = state(me, other);
        switch (state) {
            case NONE -> friendships.save(new Friendship(me, other));
            case INCOMING -> {
                return accept(me, other);
            }
            default -> {
                return state;
            }
        }
        return OUTGOING;
    }

    @Transactional
    public String accept(User me, User requester) {
        return friendships.findByRequesterIdAndAddresseeId(requester.getId(), me.getId())
                .map(f -> {
                    f.accept();
                    friendships.save(f);
                    return FRIENDS;
                })
                .orElse(state(me, requester));
    }

    /** Decline a request, cancel my own request, or unfriend: all of them remove the row. */
    @Transactional
    public String remove(User me, User other) {
        Friendship f = between(me, other);
        if (f != null) friendships.delete(f);
        return NONE;
    }

    public List<User> friendsOf(User me) {
        return friendships.findAccepted(me.getId()).stream()
                .map(f -> f.other(me.getId()))
                .filter(u -> u.getPasswordHash() != null)
                .sorted(Comparator.comparing(User::getUsername, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public List<User> incoming(User me) {
        return friendships.findByAddresseeIdAndAcceptedFalseOrderByCreatedAtDesc(me.getId()).stream()
                .map(Friendship::getRequester).toList();
    }

    public List<User> outgoing(User me) {
        return friendships.findByRequesterIdAndAcceptedFalseOrderByCreatedAtDesc(me.getId()).stream()
                .map(Friendship::getAddressee).toList();
    }

    public long incomingCount(User me) {
        return me == null ? 0 : friendships.countByAddresseeIdAndAcceptedFalse(me.getId());
    }

    private Friendship between(User a, User b) {
        List<Friendship> rows = friendships.findBetween(a.getId(), b.getId());
        // Prefer an accepted row if, somehow, both people sent a request.
        return rows.stream().filter(Friendship::isAccepted).findFirst()
                .orElse(rows.isEmpty() ? null : rows.get(0));
    }
}
