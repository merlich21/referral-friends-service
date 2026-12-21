package ru.mephi.team5.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Запускается только для явно указанного тестового экземпляра приложения и его БД. */
@EnabledIfEnvironmentVariable(named = "FRIEND_REQUEST_TEST_PORT", matches = "[0-9]+")
class FriendRequestApiTest {
    private static final String REQUESTS = "/api/friend-requests";
    private static final ObjectMapper JSON = new ObjectMapper();
//    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .build();
    private final String base = "http://127.0.0.1:" + System.getenv("FRIEND_REQUEST_TEST_PORT");
    private Connection db;
    private Actor sender;
    private Actor recipient;

    private record Actor(long id, String token) {}

    @BeforeEach
    void setUp() throws Exception {
        String url = System.getenv("TEST_DB_URL");
        assertNotNull(url, "Укажите TEST_DB_URL тестового приложения");
        db = DriverManager.getConnection(url, System.getenv("TEST_DB_USER"), System.getenv("TEST_DB_PASSWORD"));
        db.setReadOnly(true);
        sender = register();
        recipient = register();
    }

    @AfterEach
    void tearDown() throws SQLException {
        if (db != null) db.close();
    }

    @Test
    void invalidRequestsDoNotCreateRows() throws Exception {
        call(401, request(null, "GET", REQUESTS + "/incoming", ""));
        call(400, send(sender, sender));
        call(400, request(sender, "POST", REQUESTS, "{\"recipientId\":" + recipient.id + ".9}"));
        call(400, request(recipient, "POST", REQUESTS + "/9223372036854775808/accept", ""));
        call(404, request(sender, "POST", REQUESTS, "{\"recipientId\":9223372036854775807}"));
        call(404, decide(recipient, Long.MAX_VALUE, "accept"));
        assertEquals(0, count("SELECT count(*) FROM friend_requests WHERE sender_id = ?", sender.id));
    }

    @Test
    void repeatedSendAndForbiddenActionsKeepOnePrivatePendingRequest() throws Exception {
        Actor other = register();
        long id = createRequest();
        assertEquals(id, createRequest());
        call(409, send(recipient, sender));
        call(403, decide(sender, id, "accept"));
        call(403, decide(other, id, "reject"));
        call(403, decide(other, id, "accept"));
        call(403, decide(recipient, id, "cancel"));

        assertTrue(list(sender, "incoming").isEmpty());
        assertTrue(list(other, "incoming").isEmpty());
        assertTrue(list(other, "outgoing").isEmpty());
        JsonNode incoming = list(recipient, "incoming");
        assertEquals(1, incoming.size());
        assertDecision(incoming.get(0), id, "pending");
        assertEquals(sender.id, incoming.get(0).path("senderId").asLong());
        assertEquals(1, pendingCount());
        assertEquals(0, friendshipCount());
    }

    @Test
    void acceptingAgainDoesNotDuplicateOrRestoreDeletedFriendship() throws Exception {
        long id = createRequest();
        assertDecision(call(200, decide(recipient, id, "accept")), id, "accepted");
        assertDecision(call(200, decide(recipient, id, "accept")), id, "accepted");
        call(403, decide(sender, id, "accept"));
        call(409, decide(recipient, id, "reject"));
        call(409, send(recipient, sender));
        assertTrue(list(recipient, "incoming").isEmpty());
        assertDecision(list(sender, "outgoing").get(0), id, "accepted");
        assertEquals(1, friendshipCount());
        assertOnlyFriend(sender, recipient);
        assertOnlyFriend(recipient, sender);

        call(204, request(sender, "DELETE", "/api/friends/" + recipient.id, ""));
        assertDecision(call(200, decide(recipient, id, "accept")), id, "accepted");
        assertEquals(0, friendshipCount());
        assertEquals(1, count("SELECT count(*) FROM friend_requests WHERE id = ? AND status = 'ACCEPTED'", id));
    }

    @Test
    void rejectionAndCancellationAllowNewRequestsAndKeepOutgoingHistory() throws Exception {
        long rejected = createRequest();
        assertDecision(call(200, decide(recipient, rejected, "reject")), rejected, "rejected");
        call(200, decide(recipient, rejected, "reject"));
        call(409, decide(recipient, rejected, "accept"));
        long cancelled = createRequest();
        assertNotEquals(rejected, cancelled);
        assertDecision(call(200, decide(sender, cancelled, "cancel")), cancelled, "cancelled");
        call(200, decide(sender, cancelled, "cancel"));
        call(409, decide(recipient, cancelled, "accept"));
        assertTrue(list(recipient, "incoming").isEmpty());

        long pending = createRequest();
        assertNotEquals(cancelled, pending);
        JsonNode outgoing = list(sender, "outgoing");
        assertEquals(3, outgoing.size());
        Map<Long, String> history = new HashMap<>();
        for (JsonNode row : outgoing) {
            assertEquals(recipient.id, row.path("recipientId").asLong());
            history.put(row.path("id").asLong(), row.path("status").asText());
        }
        assertEquals(Map.of(rejected, "rejected", cancelled, "cancelled", pending, "pending"), history);
        assertEquals(1, pendingCount());
        assertEquals(0, friendshipCount());
    }

    @Test
    void simultaneousOppositeSendsLeaveOnePendingRequest() throws Exception {
        var responses = parallel(send(sender, recipient), send(recipient, sender));
        assertEquals(List.of(200, 409), responses.stream().map(HttpResponse::statusCode).sorted().toList());
        assertEquals(1, pendingCount());
        assertEquals(0, friendshipCount());
    }

    @Test
    void simultaneousRetriesReturnOneIdAndCreateOneFriendship() throws Exception {
        var sent = parallel(send(sender, recipient), send(sender, recipient));
        long id = response(200, sent.get(0)).path("id").asLong();
        assertTrue(id > 0);
        assertDecision(response(200, sent.get(1)), id, "pending");
        assertEquals(1, pendingCount());
        for (var reply : parallel(decide(recipient, id, "accept"), decide(recipient, id, "accept"))) {
            assertDecision(response(200, reply), id, "accepted");
        }
        assertEquals(0, pendingCount());
        assertEquals(1, friendshipCount());
    }

    @Test
    void simultaneousAcceptAndRejectPersistOnlyTheWinningDecision() throws Exception {
        long id = createRequest();
        var replies = parallel(decide(recipient, id, "accept"), decide(recipient, id, "reject"));
        boolean accepted = replies.get(0).statusCode() == 200;
        String status = accepted ? "accepted" : "rejected";
        assertDecision(response(200, replies.get(accepted ? 0 : 1)), id, status);
        response(409, replies.get(accepted ? 1 : 0));
        assertDecision(list(sender, "outgoing").get(0), id, status);
        assertEquals(0, pendingCount());
        assertEquals(accepted ? 1 : 0, friendshipCount());
    }

    private Actor register() throws Exception {
        String login = "requests_" + UUID.randomUUID();
        String body = "{\"login\":\"" + login + "\",\"password\":\"" + UUID.randomUUID() + "\"}";
        String token = call(201, request(null, "POST", "/api/auth/register", body)).path("accessToken").asText();
        assertFalse(token.isBlank());
        try (var query = db.prepareStatement("SELECT id FROM users WHERE login = ?")) {
            query.setString(1, login);
            try (var rows = query.executeQuery()) {
                assertTrue(rows.next(), "TEST_DB_URL должен указывать на БД запущенного тестового приложения");
                return new Actor(rows.getLong(1), token);
            }
        }
    }

    private long createRequest() throws Exception {
        JsonNode sent = call(200, send(sender, recipient));
        assertEquals("pending", sent.path("status").asText());
        long id = sent.path("id").asLong();
        assertTrue(id > 0);
        return id;
    }

    private JsonNode list(Actor user, String direction) throws Exception {
        JsonNode rows = call(200, request(user, "GET", REQUESTS + "/" + direction, "")).path("requests");
        assertTrue(rows.isArray());
        return rows;
    }

    private void assertOnlyFriend(Actor user, Actor friend) throws Exception {
        var friends = call(200, request(user, "GET", "/api/friends", "")).path("friends");
        assertEquals(1, friends.size());
        assertEquals(friend.id, friends.get(0).path("id").asLong());
    }

    private void assertDecision(JsonNode row, long id, String status) {
        assertEquals(id, row.path("id").asLong());
        assertEquals(status, row.path("status").asText());
    }

    private HttpRequest send(Actor from, Actor to) {
        return request(from, "POST", REQUESTS, "{\"recipientId\":" + to.id + "}");
    }

    private HttpRequest decide(Actor user, long id, String action) {
        return request(user, "POST", REQUESTS + "/" + id + "/" + action, "");
    }

    private HttpRequest request(Actor user, String method, String path, String body) {
        var builder = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json");
        if (user != null) builder.header("Authorization", "Bearer " + user.token);
        return builder.method(method, HttpRequest.BodyPublishers.ofString(body)).build();
    }

    private List<HttpResponse<String>> parallel(HttpRequest first, HttpRequest second) {
        var a = HTTP.sendAsync(first, HttpResponse.BodyHandlers.ofString());
        var b = HTTP.sendAsync(second, HttpResponse.BodyHandlers.ofString());
        return List.of(a.join(), b.join());
    }

    private JsonNode call(int expected, HttpRequest request) throws Exception {
        return response(expected, HTTP.send(request, HttpResponse.BodyHandlers.ofString()));
    }

    private JsonNode response(int expected, HttpResponse<String> reply) throws Exception {
        assertEquals(expected, reply.statusCode(), reply.body());
        if (expected == 204) {
            assertTrue(reply.body().isEmpty());
            return JSON.nullNode();
        }
        JsonNode json = JSON.readTree(reply.body());
        if (expected >= 400) assertFalse(json.path("error").asText().isBlank());
        return json;
    }

    private long pendingCount() throws SQLException {
        return count("SELECT count(*) FROM friend_requests WHERE status = 'PENDING' "
                + "AND least(sender_id, recipient_id) = ? AND greatest(sender_id, recipient_id) = ?",
                Math.min(sender.id, recipient.id), Math.max(sender.id, recipient.id));
    }

    private long friendshipCount() throws SQLException {
        return count("SELECT count(*) FROM friendships WHERE user_low = ? AND user_high = ?",
                Math.min(sender.id, recipient.id), Math.max(sender.id, recipient.id));
    }

    private long count(String sql, long... ids) throws SQLException {
        try (var query = db.prepareStatement(sql)) {
            for (int i = 0; i < ids.length; i++) query.setLong(i + 1, ids[i]);
            try (var rows = query.executeQuery()) {
                rows.next();
                return rows.getLong(1);
            }
        }
    }
}
