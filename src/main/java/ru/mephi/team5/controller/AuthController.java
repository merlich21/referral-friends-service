package ru.mephi.team5.controller;

import com.sun.net.httpserver.HttpExchange;
import ru.mephi.team5.service.AuthService;

import java.io.IOException;

public class AuthController {
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    public boolean handle(HttpExchange request, String method, String path) throws IOException {
        if ("POST".equals(method) && "/api/auth/register".equals(path)) {
            var body = HttpSupport.body(request);
            var result = authService.register(
                    HttpSupport.requiredText(body, "login"),
                    HttpSupport.requiredText(body, "password"),
                    HttpSupport.optionalText(body, "referralCode"));
            HttpSupport.send(request, 201, result);
            return true;
        }

        if ("POST".equals(method) && "/api/auth/login".equals(path)) {
            var body = HttpSupport.body(request);
            var result = authService.login(
                    HttpSupport.requiredText(body, "login"),
                    HttpSupport.requiredText(body, "password"));
            HttpSupport.send(request, 200, result);
            return true;
        }

        return false;
    }
}
