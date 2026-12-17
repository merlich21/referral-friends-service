package ru.mephi.team5.controller;

import ru.mephi.team5.service.FriendService;
import ru.mephi.team5.service.UserService;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;

/**
 * HTTP endpoints списка друзей и удаления дружбы.
 */
public final class FriendshipController {
    private final FriendService friendships;
    private final UserService users;

    public FriendshipController(FriendService friendships, UserService users) {
        this.friendships = friendships;
        this.users = users;
    }

    public boolean handle(HttpExchange x, String method, String path) throws IOException {
        if ("GET".equals(method) && "/api/friends".equals(path)) {
            HttpSupport.send(x, 200, friendships.getFriends(HttpSupport.currentUser(x, users)));
            return true;
        }
        if ("DELETE".equals(method) && path.matches("/api/friends/\\d+")) {
            long me = HttpSupport.currentUser(x, users);
            friendships.removeFriend(me, Long.parseLong(path.substring(path.lastIndexOf('/') + 1)));
            HttpSupport.noContent(x);
            return true;
        }
        return false;
    }
}
