package ru.mephi.team5.controller;

import ru.mephi.team5.service.UserService;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;

/**
 * HTTP endpoints регистрации и данных текущего пользователя.
 */
public final class UserController {
    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    public boolean handle(HttpExchange x, String method, String path) throws IOException {
        if ("POST".equals(method) && "/api/users".equals(path)) {
            var body = HttpSupport.body(x);
            HttpSupport.send(x, 200, users.register(HttpSupport.requiredText(body, "login"), HttpSupport.requiredText(body, "password"), HttpSupport.optionalText(body, "referralCode")));
            return true;
        }
        if ("GET".equals(method) && "/api/users/me/referral-code".equals(path)) {
            long me = HttpSupport.currentUser(x, users);
            HttpSupport.send(x, 200, java.util.Map.of("referralCode", users.getReferralCode(me)));
            return true;
        }
        return false;
    }
}
