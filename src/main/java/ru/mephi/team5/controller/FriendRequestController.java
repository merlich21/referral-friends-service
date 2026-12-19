package ru.mephi.team5.controller;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.sun.net.httpserver.HttpExchange;
import ru.mephi.team5.ApiError;
import ru.mephi.team5.service.FriendService;
import ru.mephi.team5.service.UserService;

import java.io.IOException;
import java.io.InputStream;
import java.util.regex.Pattern;

/**
 * HTTP endpoints отправки и обработки заявок в друзья.
 */
public final class FriendRequestController {
    private static final Pattern DECISION = Pattern.compile("/api/friend-requests/([^/]+)/(accept|reject|cancel)");
    private static final ObjectReader REQUEST_BODY = new ObjectMapper().readerFor(JsonNode.class)
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    private final FriendService requests;
    private final UserService users;

    public FriendRequestController(FriendService requests, UserService users) {
        this.requests = requests;
        this.users = users;
    }

    public boolean handle(HttpExchange x, String method, String path) throws IOException {
        if ("POST".equals(method) && "/api/friend-requests".equals(path)) {
            long me = HttpSupport.currentUser(x, users);
            HttpSupport.send(x, 200, requests.sendRequest(me, recipientId(x.getRequestBody())));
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
        var decision = DECISION.matcher(path);
        if ("POST".equals(method) && decision.matches()) {
            long me = HttpSupport.currentUser(x, users);
            HttpSupport.send(x, 200, requests.decideRequest(me, requestId(decision.group(1)), decision.group(2)));
            return true;
        }
        return false;
    }

    static long recipientId(InputStream body) throws IOException {
        JsonNode json;
        try {
            json = REQUEST_BODY.readValue(body);
        } catch (JsonProcessingException e) {
            throw new ApiError(400, "Request body must be valid JSON");
        }
        if (json == null || !json.isObject()) throw new ApiError(400, "Expected a JSON object");
        JsonNode id = json.path("recipientId");
        if (!id.isIntegralNumber() || !id.canConvertToLong() || id.longValue() <= 0)
            throw new ApiError(400, "Field 'recipientId' must be a positive integer");
        return id.longValue();
    }

    static long requestId(String value) {
        if (value.matches("[0-9]+")) {
            try {
                long id = Long.parseLong(value);
                if (id > 0) return id;
            } catch (NumberFormatException ignored) {
                // Число не помещается в BIGINT.
            }
        }
        throw new ApiError(400, "Request ID must be a positive integer");
    }
}
