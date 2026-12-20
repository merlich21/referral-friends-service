package ru.mephi.team5.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

abstract class ApiTestSupport {
    static final String REGISTER = "/api/auth/register";
    static final String LOGIN = "/api/auth/login";
    static final String MY_CODE = "/api/users/me/referral-code";
    static final String MY_REFERRALS = "/api/users/me/referrals";
    static final ObjectMapper JSON = new ObjectMapper();
    static final HttpClient HTTP = HttpClient.newHttpClient();

    final String base = "http://127.0.0.1:" + System.getenv("FRIEND_REQUEST_TEST_PORT");
    Connection db;

    record Actor(long id, String login, String password, String token) {}

    @BeforeEach
    void connect() throws Exception {
        String url = System.getenv("TEST_DB_URL");
        assertNotNull(url, "Укажите TEST_DB_URL тестового приложения");
        db = DriverManager.getConnection(url, System.getenv("TEST_DB_USER"), System.getenv("TEST_DB_PASSWORD"));
        db.setReadOnly(true);
    }

    @AfterEach
    void disconnect() throws SQLException {
        if (db != null) db.close();
    }

    //  пользователи 

    static String newLogin() {
        return "reg_" + UUID.randomUUID();
    }

    Actor register(String referralCode) throws Exception {
        String login = newLogin();
        String password = "pw-" + UUID.randomUUID();
        String token = call(201, request(null, "POST", REGISTER, credentials(login, password, referralCode)))
                .path("accessToken").asText();
        assertFalse(token.isBlank());
        return new Actor(userId(login), login, password, token);
    }

    static String credentials(String login, String password, String referralCode) {
        ObjectNode body = JSON.createObjectNode();
        if (login != null) body.put("login", login);
        if (password != null) body.put("password", password);
        if (referralCode != null) body.put("referralCode", referralCode);
        return body.toString();
    }

    String codeOf(Actor user) throws Exception {
        return call(200, request(user, "GET", MY_CODE, "")).path("referralCode").asText();
    }

    JsonNode invited(Actor user) throws Exception {
        return call(200, request(user, "GET", MY_REFERRALS, ""));
    }

    static Set<Long> ids(JsonNode list) {
        Set<Long> result = new HashSet<>();
        for (JsonNode row : list.path("users")) result.add(row.path("id").asLong());
        return result;
    }

    //  HTTP 

    HttpRequest request(Actor user, String method, String path, String body) {
        return requestWithAuthorization(user == null ? null : "Bearer " + user.token(), method, path, body);
    }

    HttpRequest requestWithAuthorization(String authorization, String method, String path, String body) {
        var builder = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json");
        if (authorization != null) builder.header("Authorization", authorization);
        return builder.method(method, HttpRequest.BodyPublishers.ofString(body)).build();
    }

    HttpRequest registerRequest(String login, String password, String referralCode) {
        return request(null, "POST", REGISTER, credentials(login, password, referralCode));
    }

    JsonNode call(int expected, HttpRequest request) throws Exception {
        HttpResponse<String> reply = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, reply.statusCode(), reply.body());
        JsonNode json = JSON.readTree(reply.body());
        if (expected >= 400) assertFalse(json.path("error").asText().isBlank(), "ошибка должна содержать описание");
        return json;
    }

    //  БД 

    long userId(String login) throws SQLException {
        try (var query = db.prepareStatement("SELECT id FROM users WHERE login = ?")) {
            query.setString(1, login);
            try (var rows = query.executeQuery()) {
                assertTrue(rows.next(), "TEST_DB_URL должен указывать на БД запущенного тестового приложения");
                return rows.getLong(1);
            }
        }
    }

    long count(String sql, Object... params) throws SQLException {
        try (var query = db.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) query.setObject(i + 1, params[i]);
            try (var rows = query.executeQuery()) {
                rows.next();
                return rows.getLong(1);
            }
        }
    }
}