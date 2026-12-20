//package ru.mephi.team5;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import org.junit.jupiter.api.BeforeAll;
//import org.junit.jupiter.api.Test;
//
//import java.net.URI;
//import java.net.http.HttpClient;
//import java.net.http.HttpRequest;
//import java.net.http.HttpResponse;
//import java.sql.Connection;
//import java.sql.DriverManager;
//import java.sql.Statement;
//
//import static org.junit.jupiter.api.Assertions.*;
//
//class ApiIntegrationTest {
//    static ApiServer server;
//    static HttpClient client;
//    static int port;
//    static final ObjectMapper JSON = new ObjectMapper();
//
//    @BeforeAll static void start() throws Exception {
//        String url = System.getenv().getOrDefault("TEST_DB_URL", "jdbc:postgresql://localhost:5432/referrals_test");
//        String user = System.getenv().getOrDefault("TEST_DB_USER", "referrals");
//        String password = System.getenv().getOrDefault("TEST_DB_PASSWORD", "referrals");
//        Database database = new Database(url, user, password);
//        try (Connection c = DriverManager.getConnection(url, user, password); Statement s = c.createStatement()) {
//            s.executeUpdate("DELETE FROM friendships");
//            s.executeUpdate("DELETE FROM friend_requests");
//            s.executeUpdate("DELETE FROM referrals");
//            s.executeUpdate("DELETE FROM users");
//        }
//        server = new ApiServer(database, 0);
//        server.start();
//        port = server.port();
//        client = HttpClient.newHttpClient();
//    }
//
//    private HttpResponse<String> call(String method, String path, String body, Long user) throws Exception {
//        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).header("Content-Type", "application/json");
//        if (user != null) b.header("X-User-Id", user.toString());
//        if (method.equals("GET")) b.GET();
//        else if (method.equals("DELETE")) b.DELETE();
//        else b.method(method, HttpRequest.BodyPublishers.ofString(body == null ? "" : body));
//        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
//    }
//
//    private long register(String login, String code) throws Exception {
//        String body = "{\"login\":\"" + login + "\"" + (code == null ? "" : ",\"referralCode\":\"" + code + "\"") + "}";
//        String response = call("POST", "/api/users", body, null).body();
//        return JSON.readTree(response).get("id").asLong();
//    }
//
//    @Test void referralAndFriendshipLifecycle() throws Exception {
//        long a = register("alice", null);
//        long b = register("bob", null);
//        String code = JSON.readTree(call("GET", "/api/users/me/referral-code", null, a).body()).get("referralCode").asText();
//        long c = register("carol", code);
//        assertEquals(200, call("GET", "/api/users/me/referrals", null, a).statusCode());
//        var sent = call("POST", "/api/friend-requests", "{\"recipientId\":" + b + "}", a);
//        assertEquals(200, sent.statusCode());
//        long request = JSON.readTree(sent.body()).get("id").asLong();
//        assertTrue(call("GET", "/api/friend-requests/incoming", null, b).body().contains("pending"));
//        assertEquals(200, call("POST", "/api/friend-requests/" + request + "/accept", "{}", b).statusCode());
//        assertTrue(call("GET", "/api/friends", null, a).body().contains("bob"));
//        assertEquals(204, call("DELETE", "/api/friends/" + b, null, a).statusCode());
//        assertFalse(call("GET", "/api/friends", null, a).body().contains("bob"));
//        assertTrue(call("GET", "/api/users/me/referrals", null, a).body().contains("carol"));
//        assertTrue(c > 0);
//    }
//
//    @Test void duplicateLoginAndInvalidReferralAreRejected() throws Exception {
//        register("unique-user", null);
//        assertEquals(409, call("POST", "/api/users", "{\"login\":\"unique-user\"}", null).statusCode());
//        assertEquals(400, call("POST", "/api/users", "{\"login\":\"no-invite\",\"referralCode\":\"ZZZZ9999\"}", null).statusCode());
//    }
//}
