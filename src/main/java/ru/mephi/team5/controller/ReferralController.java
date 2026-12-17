package ru.mephi.team5.controller;

import ru.mephi.team5.service.ReferralService;
import ru.mephi.team5.service.UserService;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;

/**
 * HTTP endpoints реферальной структуры.
 */
public final class ReferralController {
    private final ReferralService referrals;
    private final UserService users;

    public ReferralController(ReferralService referrals, UserService users) {
        this.referrals = referrals;
        this.users = users;
    }

    public boolean handle(HttpExchange x, String method, String path) throws IOException {
        if ("GET".equals(method) && "/api/users/me/referrals".equals(path)) {
            long me = HttpSupport.currentUser(x, users);
            HttpSupport.send(x, 200, referrals.getInvitedUsers(me));
            return true;
        }
        return false;
    }
}
