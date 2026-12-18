package ru.mephi.team5;

import ru.mephi.team5.controller.*;
import ru.mephi.team5.service.AuthService;
import ru.mephi.team5.service.FriendService;
import ru.mephi.team5.service.ReferralService;
import ru.mephi.team5.service.UserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * HTTP-сервер: создание контроллеров, маршрутизация и единая обработка ошибок.
 */
public final class ApiServer {
    private final HttpServer server;
    private final ObjectMapper json = new ObjectMapper();
    private final UserController userController;
    private final ReferralController referralController;
    private final FriendRequestController friendRequestController;
    private final FriendshipController friendshipController;
    private final AuthController authController;

    public ApiServer(int port) throws IOException {
        UserService userService = new UserService();
        ReferralService referralService = new ReferralService();
        FriendService friendService = new FriendService();
        userController = new UserController(userService);
        referralController = new ReferralController(referralService, userService);
        friendRequestController = new FriendRequestController(friendService, userService);
        friendshipController = new FriendshipController(friendService, userService);
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newFixedThreadPool(12));
        AuthService authService = new AuthService();
        authController = new AuthController(authService);
    }

    public void start() {
        server.start();
    }

    private void handle(HttpExchange x) throws IOException {
        try {
            String method = x.getRequestMethod(), path = x.getRequestURI().getPath();
            if ("GET".equals(method) && "/health".equals(path)) {
                send(x, 200, Map.of("status", "ok"));
                return;
            }
            if (path.startsWith("/api/auth/")) {
                if (authController.handle(x, method, path)) return;
                throw new ApiError(404, "Endpoint not found");
            }
            HttpSupport.authenticate(x);
            if (userController.handle(x, method, path)) return;
            if (referralController.handle(x, method, path)) return;
            if (friendRequestController.handle(x, method, path)) return;
            if (friendshipController.handle(x, method, path)) return;
            throw new ApiError(404, "Endpoint not found");
        } catch (ApiError e) {
            send(x, e.status, Map.of("error", e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
            send(x, 500, Map.of("error", "Internal server error"));
        } finally {
            x.close();
        }
    }

    private void send(HttpExchange x, int status, Object data) throws IOException {
        byte[] bytes = json.writeValueAsBytes(data);
        x.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        x.sendResponseHeaders(status, bytes.length);
        x.getResponseBody().write(bytes);
    }
}
