package ru.mephi.team5.service;

import ru.mephi.team5.ApiError;
import ru.mephi.team5.HibernateUtil;
import ru.mephi.team5.entity.User;
import ru.mephi.team5.repository.UserRepository;
import ru.mephi.team5.service.JwtService;
import ru.mephi.team5.security.PasswordHasher;
import org.hibernate.Session;

import java.util.LinkedHashMap;
import java.util.Map;

public class AuthService {
    private final UserService userService = new UserService();
    private final UserRepository users = new UserRepository();

    public AuthService() {}

    public Map<String, Object> register(String login, String password, String referralCode) {
        if (login == null || login.isBlank()) throw new ApiError(400, "Field 'login' is required");
        login = login.trim();
        if (login.length() > 64) throw new ApiError(400, "login must be at most 64 characters");
        if (password == null || password.isBlank()) throw new ApiError(400, "Field 'password' is required");
        if (password.length() < 6) throw new ApiError(400, "password must be at least 6 characters");

        String passwordHash = PasswordHasher.hash(password);

        Map<String, Object> created = userService.register(login, passwordHash, referralCode);

        long userId = ((Number) created.get("id")).longValue();
        String accessToken = JwtService.issue(userId, login);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accessToken", accessToken);
        return result;
    }

    public Map<String, Object> login(String login, String password) {
        if (login == null || login.isBlank()) throw new ApiError(400, "Field 'login' is required");
        if (password == null || password.isBlank()) throw new ApiError(400, "Field 'password' is required");
        login = login.trim();

        try (Session session = HibernateUtil.getSessionFactory().openSession()) {
            User user = users.findByLogin(session, login)
                    .orElseThrow(() -> new ApiError(401, "Invalid login or password"));
            if (!PasswordHasher.matches(password, user.getPasswordHash()))
                throw new ApiError(401, "Invalid login or password");

            String accessToken = JwtService.issue(user.getId(), user.getLogin());
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("accessToken", accessToken);
            return result;
        }
    }
}