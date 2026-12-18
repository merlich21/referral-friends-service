package ru.mephi.team5.service;

import ru.mephi.team5.ApiError;
import ru.mephi.team5.HibernateUtil;
import ru.mephi.team5.entity.Referral;
import ru.mephi.team5.entity.User;
import ru.mephi.team5.repository.ReferralRepository;
import ru.mephi.team5.repository.UserRepository;
import org.hibernate.Session;
import org.hibernate.Transaction;
import org.hibernate.exception.ConstraintViolationException;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Бизнес-операции регистрации и управления реферальным кодом.
 */
public class UserService {
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final UserRepository users = new UserRepository();
    private final ReferralRepository referrals = new ReferralRepository();

    public Map<String, Object> register(String login, String passwordHash,  String referralCode) {
        if (login == null || login.isBlank()) throw new ApiError(400, "Field 'login' is required");
        login = login.trim();
        if (login.length() > 64) throw new ApiError(400, "login must be at most 64 characters");
        String code = referralCode == null || referralCode.isBlank() ? null : referralCode.trim().toUpperCase(Locale.ROOT);
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            Transaction tx = session.beginTransaction();
            try {
                if (users.existsByLogin(session, login)) throw new ApiError(409, "Login already exists");
                User inviter = null;
                if (code != null) {
                    inviter = users.findByReferralCode(session, code).orElse(null);
                    if (inviter == null) throw new ApiError(400, "Unknown referral code");
                }
                User user = new User(login, passwordHash, generateCode(session));
                users.save(session, user);
                session.flush();
                if (inviter != null) {
                    if (inviter.getId().equals(user.getId())) throw new ApiError(409, "Self-referral is not allowed");
                    referrals.save(session, new Referral(inviter, user));
                }
                tx.commit();
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("id", user.getId());
                result.put("login", user.getLogin());
                result.put("referralCode", user.getReferralCode());
                result.put("inviterId", inviter == null ? null : inviter.getId());
                return result;
            } catch (Exception e) {
                if (tx.isActive()) tx.rollback();
                if (e instanceof ApiError) throw (ApiError) e;
                if (e instanceof ConstraintViolationException)
                    throw new ApiError(409, "Login or referral code already exists");
                throw e instanceof RuntimeException ? (RuntimeException) e : new IllegalStateException(e);
            }
        }
    }

    public String getReferralCode(long userId) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            User user = users.findById(session, userId).orElseThrow(() -> new ApiError(404, "User not found"));
            return user.getReferralCode();
        }
    }

    public boolean userExists(long userId) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            return users.findById(session, userId).isPresent();
        }
    }

    public boolean existsByLogin(String login) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            return users.existsByLogin(session, login);
        }
    }

    private String generateCode(Session session) {
        for (int attempt = 0; attempt < 100; attempt++) {
            StringBuilder code = new StringBuilder(8);
            for (int i = 0; i < 8; i++) code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            if (!users.existsByReferralCode(session, code.toString())) return code.toString();
        }
        throw new IllegalStateException("Unable to generate unique referral code");
    }
}
