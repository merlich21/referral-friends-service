package ru.mephi.team5.repository;

import ru.mephi.team5.entity.Referral;
import ru.mephi.team5.entity.User;
import org.hibernate.Session;

import java.util.List;

public class ReferralRepository {
    public Referral save(Session session, Referral referral) {
        session.persist(referral);
        return referral;
    }

    public List<User> findInvitedUsers(Session session, long inviterId) {
        return session.createQuery(
                        "select r.invitedUser from Referral r where r.inviterUser.id = :id order by r.invitedUser.id",
                        User.class)
                .setParameter("id", inviterId)
                .getResultList();
    }

    public long countByInviter(Session session, long inviterId) {
        return session.createQuery(
                        "select count(r) from Referral r where r.inviterUser.id = :id", Long.class)
                .setParameter("id", inviterId)
                .getSingleResult();
    }
}
