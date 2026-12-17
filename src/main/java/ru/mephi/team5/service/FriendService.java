package ru.mephi.team5.service;

import ru.mephi.team5.ApiError;
import ru.mephi.team5.HibernateUtil;
import ru.mephi.team5.entity.FriendRequest;
import ru.mephi.team5.entity.FriendRequestStatus;
import ru.mephi.team5.entity.Friendship;
import ru.mephi.team5.entity.User;
import ru.mephi.team5.repository.FriendRequestRepository;
import ru.mephi.team5.repository.FriendshipRepository;
import ru.mephi.team5.repository.UserRepository;
import org.hibernate.Session;
import org.hibernate.Transaction;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Бизнес-правила отправки, просмотра и обработки заявок в друзья.
 */
public class FriendService {
    private final UserRepository users = new UserRepository();
    private final FriendRequestRepository requests = new FriendRequestRepository();
    private final FriendshipRepository friendships = new FriendshipRepository();

    public Map<String, Object> sendRequest(long senderId, long recipientId) {
        if (senderId == recipientId) throw new ApiError(400, "Cannot send a friend request to yourself");
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            User sender = users.findById(session, senderId)
                    .orElseThrow(() -> new ApiError(401, "Unknown user in X-User-Id header"));
            User recipient = users.findById(session, recipientId)
                    .orElseThrow(() -> new ApiError(404, "Recipient not found"));
            if (friendships.existsBetween(session, senderId, recipientId))
                throw new ApiError(409, "Users are already friends");

            FriendRequest pending = requests.findPendingBetween(session, senderId, recipientId).orElse(null);
            if (pending != null) {
                if (pending.getSender().getId().equals(senderId))
                    return Map.of("id", pending.getId(), "status", "pending");
                throw new ApiError(409, "An opposite pending request already exists");
            }

            Transaction tx = session.beginTransaction();
            try {
                FriendRequest request = new FriendRequest(sender, recipient);
                requests.save(session, request);
                tx.commit();
                return Map.of("id", request.getId(), "status", "pending");
            } catch (Exception e) {
                if (tx.isActive()) tx.rollback();
                throw e instanceof RuntimeException ? (RuntimeException) e : new IllegalStateException(e);
            }
        }
    }

    public Map<String, Object> getRequests(long userId, boolean incoming) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            List<FriendRequest> rows = incoming
                    ? requests.findIncomingPending(session, userId)
                    : requests.findOutgoing(session, userId);
            List<Map<String, Object>> result = new ArrayList<>();
            for (FriendRequest request : rows) {
                result.add(Map.of("id", request.getId(), incoming ? "senderId" : "recipientId",
                        incoming ? request.getSender().getId() : request.getRecipient().getId(),
                        "status", request.getStatus().name().toLowerCase(Locale.ROOT)));
            }
            return Map.of("requests", result);
        }
    }

    public Map<String, Object> decideRequest(long userId, long requestId, String action) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            Transaction tx = session.beginTransaction();
            try {
                FriendRequest request = requests.findById(session, requestId)
                        .orElseThrow(() -> new ApiError(404, "Request not found"));
                if ("cancel".equals(action)) {
                    if (!request.getSender().getId().equals(userId))
                        throw new ApiError(403, "Only sender can cancel request");
                    if (request.getStatus() == FriendRequestStatus.CANCELLED) {
                        tx.commit();
                        return Map.of("id", requestId, "status", "cancelled");
                    }
                    if (request.getStatus() != FriendRequestStatus.PENDING)
                        throw new ApiError(409, "Only pending requests can be cancelled");
                    request.setStatus(FriendRequestStatus.CANCELLED);
                } else {
                    if (!request.getRecipient().getId().equals(userId))
                        throw new ApiError(403, "Only recipient can decide this request");
                    FriendRequestStatus target = "accept".equals(action)
                            ? FriendRequestStatus.ACCEPTED : FriendRequestStatus.REJECTED;
                    if (request.getStatus() == target) {
                        tx.commit();
                        return Map.of("id", requestId, "status", target.name().toLowerCase(Locale.ROOT));
                    }
                    if (request.getStatus() != FriendRequestStatus.PENDING)
                        throw new ApiError(409, "Request has already been decided");
                    request.setStatus(target);
                    if (target == FriendRequestStatus.ACCEPTED)
                        ensureFriendship(session, request.getSender(), request.getRecipient());
                }
                tx.commit();
                return Map.of("id", requestId, "status", request.getStatus().name().toLowerCase(Locale.ROOT));
            } catch (Exception e) {
                if (tx.isActive()) tx.rollback();
                throw e instanceof RuntimeException ? (RuntimeException) e : new IllegalStateException(e);
            }
        }
    }

    public Map<String, Object> getFriends(long userId) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            List<Friendship> rows = friendships.findAllForUser(session, userId);
            List<Map<String, Object>> result = new ArrayList<>();
            for (Friendship friendship : rows) {
                User other = friendship.getUserLow().getId().equals(userId)
                        ? friendship.getUserHigh() : friendship.getUserLow();
                result.add(Map.of("id", other.getId(), "login", other.getLogin()));
            }
            return Map.of("friends", result);
        }
    }

    public void removeFriend(long userId, long friendId) {
        if (userId == friendId) throw new ApiError(400, "Cannot remove yourself");
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            Transaction tx = session.beginTransaction();
            try {
                friendships.deleteBetween(session, userId, friendId);
                tx.commit();
            } catch (Exception e) {
                if (tx.isActive()) tx.rollback();
                throw e instanceof RuntimeException ? (RuntimeException) e : new IllegalStateException(e);
            }
        }
    }

    private void ensureFriendship(Session session, User first, User second) {
        long firstId = first.getId();
        long secondId = second.getId();
        if (!friendships.existsBetween(session, firstId, secondId)) {
            User low = firstId < secondId ? first : second;
            User high = firstId < secondId ? second : first;
            friendships.save(session, new Friendship(low, high));
        }
    }
}
