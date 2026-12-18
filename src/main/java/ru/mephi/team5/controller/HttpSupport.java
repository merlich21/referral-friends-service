package ru.mephi.team5.controller;

import ru.mephi.team5.ApiError;
import ru.mephi.team5.service.JwtService;
import ru.mephi.team5.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;

/**
 * Общие HTTP-утилиты: JSON, заголовок тестовой идентификации и ответы.
 */
public final class HttpSupport {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String USER_ID_ATTRIBUTE = "X-User-Id";
    private final String ReferralCodeAttribute = "referralCode";

    private HttpSupport() {
    }

    static JsonNode body(HttpExchange x) throws IOException {
        try {
            JsonNode node = JSON.readTree(x.getRequestBody());
            if (node == null) throw new ApiError(400, "Request body must be valid JSON");
            return node;
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new ApiError(400, "Malformed JSON request body");
        }
    }

    static String requiredText(JsonNode node, String field) {
        String value = optionalText(node, field);
        if (value == null || value.isBlank()) throw new ApiError(400, "Field '" + field + "' is required");
        return value;
    }

    static String optionalText(JsonNode node, String field) {
        return node != null && node.hasNonNull(field) ? node.get(field).asText().trim() : null;
    }

    static long requiredLong(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field) || !node.get(field).canConvertToLong())
            throw new ApiError(400, "Field '" + field + "' must be an integer");
        return node.get(field).asLong();
    }

    public static long authenticate(HttpExchange x) {
        String auth = x.getRequestHeaders().getFirst("Authorization");
        if (auth == null || auth.isBlank())
            throw new ApiError(401, "Authorization header is required");
        if (!auth.startsWith("Bearer "))
            throw new ApiError(401, "Authorization header must be 'Bearer <token>'");
        String token = auth.substring("Bearer ".length()).trim();
        if (token.isEmpty())
            throw new ApiError(401, "Access token is empty");

        long userId = JwtService.verifyAndGetUserId(token);

        x.setAttribute(USER_ID_ATTRIBUTE, userId);

        return userId;
    }

    static long currentUser(HttpExchange x, UserService users) {
        Object attr = x.getAttribute(USER_ID_ATTRIBUTE);
        if (attr == null)
            throw new ApiError(401, "Not authenticated");
        long id = (Long) attr;
        if (users != null && !users.userExists(id))
            throw new ApiError(401, "User from token does not exist");
        return id;
    }

    static void send(HttpExchange x, int status, Object data) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(data);
        x.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        x.sendResponseHeaders(status, bytes.length);
        x.getResponseBody().write(bytes);
    }

    static void noContent(HttpExchange x) throws IOException {
        x.sendResponseHeaders(204, -1);
    }
}
