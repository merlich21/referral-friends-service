package ru.mephi.team5.service;

import ru.mephi.team5.HibernateUtil;
import ru.mephi.team5.entity.User;
import ru.mephi.team5.repository.ReferralRepository;
import org.hibernate.Session;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Бизнес-операции чтения реферальной структуры.
 */
public class ReferralService {
    private final ReferralRepository referrals = new ReferralRepository();

    public Map<String, Object> getInvitedUsers(long inviterId) {
        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            List<User> invited = referrals.findInvitedUsers(session, inviterId);
            List<Map<String, Object>> result = new ArrayList<>();
            for (User user : invited) result.add(Map.of("id", user.getId(), "login", user.getLogin()));
            return Map.of("count", result.size(), "users", result);
        }
    }
}
