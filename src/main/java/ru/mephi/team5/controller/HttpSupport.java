package ru.mephi.team5.controller;

import ru.mephi.team5.ApiError;
import ru.mephi.team5.service.UserService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;

/**
 * Общие HTTP-утилиты: JSON, заголовок тестовой идентификации и ответы.
 */
final class HttpSupport {
    private static final ObjectMapper JSON = new ObjectMapper();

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

    static long currentUser(HttpExchange x, UserService users) {
        String header = x.getRequestHeaders().getFirst("X-User-Id");
        if (header == null || header.isBlank()) throw new ApiError(401, "X-User-Id header is required");
        try {
            long id = Long.parseLong(header);
            if (!users.userExists(id)) throw new ApiError(401, "Unknown user in X-User-Id header");
            return id;
        } catch (NumberFormatException e) {
            throw new ApiError(401, "Invalid X-User-Id header");
        }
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
