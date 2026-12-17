package ru.mephi.team5.controller;

import ru.mephi.team5.service.FriendService;
import ru.mephi.team5.service.UserService;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;

/**
 * HTTP endpoints отправки и обработки заявок в друзья.
 */
public final class FriendRequestController {
    private final FriendService requests;
    private final UserService users;

    public FriendRequestController(FriendService requests, UserService users) {
        this.requests = requests;
        this.users = users;
    }

    public boolean handle(HttpExchange x, String method, String path) throws IOException {
        if ("POST".equals(method) && "/api/friend-requests".equals(path)) {
            long me = HttpSupport.currentUser(x, users);
            HttpSupport.send(x, 200, requests.sendRequest(me, HttpSupport.requiredLong(HttpSupport.body(x), "recipientId")));
            return true;
        }
        if ("GET".equals(method) && "/api/friend-requests/incoming".equals(path)) {
            HttpSupport.send(x, 200, requests.getRequests(HttpSupport.currentUser(x, users), true));
            return true;
        }
        if ("GET".equals(method) && "/api/friend-requests/outgoing".equals(path)) {
            HttpSupport.send(x, 200, requests.getRequests(HttpSupport.currentUser(x, users), false));
            return true;
        }
        if ("POST".equals(method) && path.matches("/api/friend-requests/\\d+/(accept|reject|cancel)")) {
            long me = HttpSupport.currentUser(x, users);
            String[] parts = path.split("/");
            HttpSupport.send(x, 200, requests.decideRequest(me, Long.parseLong(parts[3]), parts[4]));
            return true;
        }
        return false;
    }
}
