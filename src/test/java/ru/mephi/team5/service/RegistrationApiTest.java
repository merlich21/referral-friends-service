package ru.mephi.team5.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "FRIEND_REQUEST_TEST_PORT", matches = "[0-9]+")
class RegistrationApiTest extends ApiTestSupport {

    @Test
    void registrationWithoutInviteReturnsTokenAndCreatesUserWithoutInviter() throws Exception {
        String login = newLogin();
        HttpResponse<String> reply = HTTP.send(registerRequest(login, "secret-1", null),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(201, reply.statusCode(), reply.body());
        JsonNode json = JSON.readTree(reply.body());
        assertFalse(json.path("accessToken").asText().isBlank());
        assertFalse(reply.body().contains("secret-1"), "пароль не должен возвращаться");
        assertFalse(json.has("password") || json.has("passwordHash"));

        assertEquals(1, count("SELECT count(*) FROM users WHERE login = ?", login));
        long id = userId(login);
        assertEquals(0, count("SELECT count(*) FROM referrals WHERE invited_user_id = ?", id),
                "без кода пригласившего быть не должно");
        Actor me = new Actor(id, login, "secret-1", json.path("accessToken").asText());
        assertEquals(0, invited(me).path("count").asInt());
        assertEquals(0, invited(me).path("users").size());
    }

    @Test
    void blankReferralCodeIsTreatedAsNoInvitation() throws Exception {
        for (String blank : new String[]{"", "   "}) {
            String login = newLogin();
            call(201, registerRequest(login, "secret-1", blank));
            assertEquals(0, count("SELECT count(*) FROM referrals WHERE invited_user_id = ?", userId(login)));
        }
    }

    @Test
    void loginIsTrimmedOnRegistration() throws Exception {
        String login = newLogin();
        call(201, registerRequest("  " + login + "  ", "secret-1", null));
        assertEquals(1, count("SELECT count(*) FROM users WHERE login = ?", login));
        call(409, registerRequest(login, "secret-1", null));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "{", "null", "[]", "\"text\"", "{}",
            "{\"password\":\"secret-1\"}",
            "{\"login\":\"\",\"password\":\"secret-1\"}",
            "{\"login\":\"   \",\"password\":\"secret-1\"}",
            "{\"login\":\"valid_login_x\"}",
            "{\"login\":\"valid_login_x\",\"password\":\"\"}",
            "{\"login\":\"valid_login_x\",\"password\":\"   \"}"
    })
    void invalidRegistrationBodiesAreClientErrors(String body) throws Exception {
        long usersBefore = count("SELECT count(*) FROM users");
        call(400, request(null, "POST", REGISTER, body));
        assertEquals(usersBefore, count("SELECT count(*) FROM users"));
    }

    @Test
    void passwordLengthBoundary() throws Exception {
        String shortPasswordLogin = newLogin();
        call(400, registerRequest(shortPasswordLogin, "12345", null));
        assertEquals(0, count("SELECT count(*) FROM users WHERE login = ?", shortPasswordLogin));
        call(201, registerRequest(newLogin(), "123456", null));   // ровно 6 символов
    }

    @Test
    void loginLengthBoundary() throws Exception {
        String login64 = "x".repeat(32) + UUID.randomUUID().toString().replace("-", "");
        assertEquals(64, login64.length());
        call(201, registerRequest(login64, "secret-1", null));
        assertEquals(1, count("SELECT count(*) FROM users WHERE login = ?", login64));

        String login65 = "y" + login64;
        call(400, registerRequest(login65, "secret-1", null));
        assertEquals(0, count("SELECT count(*) FROM users WHERE login = ?", login65));
    }

    @Test
    void duplicateLoginIsConflictIncludingCaseInsensitiveMatch() throws Exception {
        Actor existing = register(null);
        call(409, registerRequest(existing.login(), "other-secret", null));
        call(409, registerRequest(existing.login().toUpperCase(), "other-secret", null));
        assertEquals(1, count("SELECT count(*) FROM users WHERE lower(login) = lower(?)", existing.login()));
    }

    @Test
    void parallelRegistrationsWithSameLoginCreateOneUser() throws Exception {
        String login = newLogin();
        var first = HTTP.sendAsync(registerRequest(login, "secret-1", null), HttpResponse.BodyHandlers.ofString());
        var second = HTTP.sendAsync(registerRequest(login, "secret-1", null), HttpResponse.BodyHandlers.ofString());
        List<Integer> statuses = List.of(first.join().statusCode(), second.join().statusCode()).stream().sorted().toList();
        assertEquals(List.of(201, 409), statuses);
        assertEquals(1, count("SELECT count(*) FROM users WHERE login = ?", login));
    }
}