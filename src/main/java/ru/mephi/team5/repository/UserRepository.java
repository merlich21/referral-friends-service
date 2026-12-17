package ru.mephi.team5.repository;

import ru.mephi.team5.entity.User;
import org.hibernate.Session;

import java.util.Optional;

/**
 * Репозиторий пользователей. Транзакцией управляет вызывающий слой.
 */
public class UserRepository {
    public Optional<User> findById(Session session, long id) {
        return Optional.ofNullable(session.get(User.class, id));
    }

    public Optional<User> findByLogin(Session session, String login) {
        return session.createQuery(
                        "from User u where lower(u.login) = :login", User.class)
                .setParameter("login", login.toLowerCase())
                .uniqueResultOptional();
    }

    public Optional<User> findByReferralCode(Session session, String code) {
        return session.createQuery(
                        "from User u where u.referralCode = :code", User.class)
                .setParameter("code", code)
                .uniqueResultOptional();
    }

    public boolean existsByLogin(Session session, String login) {
        return session.createQuery(
                        "select count(u) from User u where lower(u.login) = :login", Long.class)
                .setParameter("login", login.toLowerCase())
                .getSingleResult() > 0;
    }

    public boolean existsByReferralCode(Session session, String code) {
        return session.createQuery(
                        "select count(u) from User u where u.referralCode = :code", Long.class)
                .setParameter("code", code)
                .getSingleResult() > 0;
    }

    public User save(Session session, User user) {
        session.persist(user);
        return user;
    }
}
