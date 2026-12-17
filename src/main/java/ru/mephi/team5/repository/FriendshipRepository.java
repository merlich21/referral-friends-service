package ru.mephi.team5.repository;

import ru.mephi.team5.entity.Friendship;
import org.hibernate.Session;

import java.util.List;

public class FriendshipRepository {
    public boolean existsBetween(Session session, long firstId, long secondId) {
        long low = Math.min(firstId, secondId);
        long high = Math.max(firstId, secondId);
        return session.createQuery(
                        "select count(f) from Friendship f where f.userLow.id = :low and f.userHigh.id = :high",
                        Long.class)
                .setParameter("low", low)
                .setParameter("high", high)
                .getSingleResult() > 0;
    }

    public Friendship save(Session session, Friendship friendship) {
        session.persist(friendship);
        return friendship;
    }

    public List<Friendship> findAllForUser(Session session, long userId) {
        return session.createQuery(
                        "from Friendship f where f.userLow.id = :id or f.userHigh.id = :id order by f.id",
                        Friendship.class)
                .setParameter("id", userId)
                .getResultList();
    }

    public int deleteBetween(Session session, long firstId, long secondId) {
        long low = Math.min(firstId, secondId);
        long high = Math.max(firstId, secondId);
        return session.createMutationQuery(
                        "delete from Friendship f where f.userLow.id = :low and f.userHigh.id = :high")
                .setParameter("low", low)
                .setParameter("high", high)
                .executeUpdate();
    }
}
