package ru.mephi.team5.repository;

import ru.mephi.team5.entity.FriendRequest;
import ru.mephi.team5.entity.FriendRequestStatus;
import org.hibernate.Session;
import org.hibernate.LockMode;

import java.util.List;
import java.util.Optional;

public class FriendRequestRepository {
    public FriendRequest save(Session session, FriendRequest request) {
        session.persist(request);
        return request;
    }

    public Optional<FriendRequest> findById(Session session, long id) {
        return Optional.ofNullable(session.get(FriendRequest.class, id));
    }

    public Optional<FriendRequest> findByIdForUpdate(Session session, long id) {
        return Optional.ofNullable(session.find(FriendRequest.class, id, LockMode.PESSIMISTIC_WRITE));
    }

    public List<Long> lockUsers(Session session, long firstId, long secondId) {
        return session.createNativeQuery(
                "select id from users where id in (:firstId, :secondId) order by id for update",
                Long.class)
                .setParameter("firstId", firstId)
                .setParameter("secondId", secondId)
                .getResultList();
    }

    public Optional<FriendRequest> findPendingBetween(Session session, long firstId, long secondId) {
        return session.createQuery(
                "from FriendRequest r where r.status = :status and " +
                        "((r.sender.id = :firstId and r.recipient.id = :secondId) or " +
                        "(r.sender.id = :secondId and r.recipient.id = :firstId)) order by r.id desc",
                FriendRequest.class)
                .setParameter("status", FriendRequestStatus.PENDING)
                .setParameter("firstId", firstId)
                .setParameter("secondId", secondId)
                .setMaxResults(1)
                .uniqueResultOptional();
    }

    public List<FriendRequest> findIncomingPending(Session session, long recipientId) {
        return session.createQuery(
                "from FriendRequest r where r.recipient.id = :id and r.status = :status order by r.id",
                FriendRequest.class)
                .setParameter("id", recipientId)
                .setParameter("status", FriendRequestStatus.PENDING)
                .getResultList();
    }

    public List<FriendRequest> findOutgoing(Session session, long senderId) {
        return session.createQuery(
                "from FriendRequest r where r.sender.id = :id order by r.id",
                FriendRequest.class)
                .setParameter("id", senderId)
                .getResultList();
    }
}
