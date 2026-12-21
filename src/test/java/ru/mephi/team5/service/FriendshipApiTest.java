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
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Тесты дружеских связей: список друзей, удаление, независимость от рефералов.
 * Переменные окружения: FRIEND_REQUEST_TEST_PORT, TEST_DB_URL, TEST_DB_USER, TEST_DB_PASSWORD.
 */
@EnabledIfEnvironmentVariable(named = "FRIEND_REQUEST_TEST_PORT", matches = "[0-9]+")
class FriendshipApiTest {
    private static final String REQUESTS = "/api/friend-requests";
    private static final String FRIENDS = "/api/friends";
    private static final ObjectMapper JSON = new ObjectMapper();
//    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .build();
    private final String base = "http://127.0.0.1:" + System.getenv("FRIEND_REQUEST_TEST_PORT");
    private Connection db;

    private record Actor(long id, String login, String token) {}

    @BeforeEach
    void setUp() throws Exception {
        String url = System.getenv("TEST_DB_URL");
        assertNotNull(url, "Укажите TEST_DB_URL тестового приложения");
        db = DriverManager.getConnection(url, System.getenv("TEST_DB_USER"), System.getenv("TEST_DB_PASSWORD"));
        db.setReadOnly(true);
    }

    @AfterEach
    void tearDown() throws SQLException {
        if (db != null) db.close();
    }

    // ---------- список друзей ----------

    @Test
    void friendsEndpointsRequireAuthentication() throws Exception {
        call(401, request(null, "GET", FRIENDS, ""));
        call(401, request(null, "DELETE", FRIENDS + "/1", ""));
    }

    @Test
    void newUserHasEmptyFriendList() throws Exception {
        Actor user = register(null);
        assertTrue(friends(user).isEmpty());
    }

    @Test
    void acceptedRequestMakesBothUsersFriendsExactlyOnce() throws Exception {
        Actor a = register(null);
        Actor b = register(null);
        befriend(a, b);

        assertEquals(Set.of(b.id), friendIds(a));
        assertEquals(Set.of(a.id), friendIds(b));
        assertEquals(1, friends(a).size());
        assertEquals(b.login, friends(a).get(0).path("login").asText());
        assertEquals(a.login, friends(b).get(0).path("login").asText());
        assertEquals(1, friendshipCount(a, b));
        // повторное получение списка возвращает те же данные
        assertEquals(friends(a), friends(a));
    }

    @Test
    void listContainsOnlyOwnFriends() throws Exception {
        Actor a = register(null);
        Actor b = register(null);
        Actor c = register(null);
        Actor outsider = register(null);
        befriend(a, b);
        befriend(a, c);

        assertEquals(Set.of(b.id, c.id), friendIds(a));
        assertEquals(Set.of(a.id), friendIds(b));
        assertEquals(Set.of(a.id), friendIds(c));
        assertTrue(friends(outsider).isEmpty());
    }

    // ---------- удаление ----------

    @Test
    void eitherSideCanRemoveAndRepeatedRemovalIsSuccessful() throws Exception {
        Actor a = register(null);
        Actor b = register(null);
        befriend(a, b);

        call(204, delete(b, friendPath(a)));   // удаляет получатель заявки
        call(204, delete(b, friendPath(a)));   // повтор
        call(204, delete(a, friendPath(b)));   // со стороны отправителя, дружбы уже нет
        assertTrue(friends(a).isEmpty());
        assertTrue(friends(b).isEmpty());
        assertEquals(0, friendshipCount(a, b));

        befriend(a, b);                             // и в обратную сторону
        call(204, delete(a, friendPath(b)));
        assertTrue(friends(a).isEmpty());
        assertTrue(friends(b).isEmpty());
    }

    @Test
    void removingAffectsOnlyThatFriend() throws Exception {
        Actor a = register(null);
        Actor b = register(null);
        Actor c = register(null);
        befriend(a, b);
        befriend(a, c);

        call(204, delete(a, friendPath(b)));
        assertEquals(Set.of(c.id), friendIds(a));
        assertEquals(Set.of(a.id), friendIds(c));
        assertTrue(friends(b).isEmpty());
    }

    @Test
    void cannotRemoveYourselfAndBadPathIsNotFound() throws Exception {
        Actor a = register(null);
        call(400, request(a, "DELETE", FRIENDS + "/" + a.id, ""));
        call(404, request(a, "DELETE", FRIENDS + "/abc", ""));
    }

    @Test
    void concurrentRemovalsAreBothSuccessful() throws Exception {
        Actor a = register(null);
        Actor b = register(null);
        befriend(a, b);

        var first = HTTP.sendAsync(delete(a, friendPath(b)), HttpResponse.BodyHandlers.ofString());
        var second = HTTP.sendAsync(delete(b, friendPath(a)), HttpResponse.BodyHandlers.ofString());
    //        assertEquals(204, first.join().statusCode());
    //        assertEquals(204, second.join().statusCode());
        var firstReply = first.join();
        var secondReply = second.join();
        assertEquals(204, firstReply.statusCode(), firstReply.body());
        assertEquals(204, secondReply.statusCode(), secondReply.body());
        assertEquals(0, friendshipCount(a, b));
    }

    @Test
    void usersCanBecomeFriendsAgainAfterRemoval() throws Exception {
        Actor a = register(null);
        Actor b = register(null);
        befriend(a, b);
        call(204, delete(a, friendPath(b)));

        befriend(a, b);
        assertEquals(Set.of(b.id), friendIds(a));
        assertEquals(1, friendshipCount(a, b));
    }

    // ---------- независимость от реферальной системы ----------

    @Test
    void removingFriendKeepsReferralAndRequestHistory() throws Exception {
        Actor inviter = register(null);
        String code = call(200, request(inviter, "GET", "/api/users/me/referral-code", "")).path("referralCode").asText();
        assertFalse(code.isBlank());
        Actor invited = register(code);

        // приглашение само по себе дружбу не создаёт
        assertEquals(1, referralCount(inviter, invited));
        assertTrue(friends(inviter).isEmpty());
        assertTrue(friends(invited).isEmpty());

        befriend(invited, inviter);
        call(204, delete(invited, friendPath(inviter)));
        call(204, delete(invited, friendPath(inviter)));

        assertTrue(friends(inviter).isEmpty());
        assertTrue(friends(invited).isEmpty());
        assertEquals(1, referralCount(inviter, invited), "реферальная связь должна сохраниться");
        JsonNode invitedList = call(200, request(inviter, "GET", "/api/users/me/referrals", ""));
        assertEquals(1, invitedList.path("count").asInt());
        assertEquals(invited.id, invitedList.path("users").get(0).path("id").asLong());
        assertEquals(1, count("SELECT count(*) FROM friend_requests WHERE sender_id = ? AND recipient_id = ? "
                + "AND status = 'ACCEPTED'", invited.id, inviter.id), "история заявки должна сохраниться");
    }

    // ---------- вспомогательные методы ----------

    /** Отправитель шлёт заявку, получатель принимает: итог — дружба. */
    private void befriend(Actor sender, Actor recipient) throws Exception {
        JsonNode sent = call(200, request(sender, "POST", REQUESTS, "{\"recipientId\":" + recipient.id + "}"));
        long requestId = sent.path("id").asLong();
        assertTrue(requestId > 0);
        JsonNode accepted = call(200, request(recipient, "POST", REQUESTS + "/" + requestId + "/accept", ""));
        assertEquals("accepted", accepted.path("status").asText());
    }

    private static String friendPath(Actor friend) {
        return FRIENDS + "/" + friend.id;
    }

    private HttpRequest delete(Actor user, String path) {
        return request(user, "DELETE", path, "");
    }

    private List<JsonNode> friends(Actor user) throws Exception {
        JsonNode rows = call(200, request(user, "GET", FRIENDS, "")).path("friends");
        assertTrue(rows.isArray());
        return StreamSupport.stream(rows.spliterator(), false).toList();
    }

    private Set<Long> friendIds(Actor user) throws Exception {
        return friends(user).stream().map(n -> n.path("id").asLong()).collect(Collectors.toSet());
    }

    /** Регистрация нового пользователя (опционально по реферальному коду). Единственное место, зависящее от способа входа. */
    private Actor register(String referralCode) throws Exception {
        String login = "friends_" + UUID.randomUUID();
        String body = "{\"login\":\"" + login + "\",\"password\":\"" + UUID.randomUUID() + "\""
                + (referralCode == null ? "" : ",\"referralCode\":\"" + referralCode + "\"") + "}";
        String token = call(201, request(null, "POST", "/api/auth/register", body)).path("accessToken").asText();
        assertFalse(token.isBlank());
        try (var query = db.prepareStatement("SELECT id FROM users WHERE login = ?")) {
            query.setString(1, login);
            try (var rows = query.executeQuery()) {
                assertTrue(rows.next(), "TEST_DB_URL должен указывать на БД запущенного тестового приложения");
                return new Actor(rows.getLong(1), login, token);
            }
        }
    }

    /** Единственное место, где формируется заголовок идентификации пользователя. */
    private HttpRequest request(Actor user, String method, String path, String body) {
        var builder = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json");
        if (user != null) builder.header("Authorization", "Bearer " + user.token);
        return builder.method(method, HttpRequest.BodyPublishers.ofString(body)).build();
    }

    private JsonNode call(int expected, HttpRequest request) throws Exception {
        HttpResponse<String> reply = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, reply.statusCode(), reply.body());
        if (expected == 204) {
            assertTrue(reply.body().isEmpty());
            return JSON.nullNode();
        }
        JsonNode json = JSON.readTree(reply.body());
        if (expected >= 400) assertFalse(json.path("error").asText().isBlank());
        return json;
    }

    private long friendshipCount(Actor a, Actor b) throws SQLException {
        return count("SELECT count(*) FROM friendships WHERE user_low = ? AND user_high = ?",
                Math.min(a.id, b.id), Math.max(a.id, b.id));
    }

    private long referralCount(Actor inviter, Actor invited) throws SQLException {
        return count("SELECT count(*) FROM referrals WHERE inviter_user_id = ? AND invited_user_id = ?",
                inviter.id, invited.id);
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