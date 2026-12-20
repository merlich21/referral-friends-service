package ru.mephi.team5.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "FRIEND_REQUEST_TEST_PORT", matches = "[0-9]+")
class AuthApiTest extends ApiTestSupport {

    @Test
    void loginReturnsWorkingTokenAndIsCaseInsensitiveByLogin() throws Exception {
        Actor user = register(null);
        for (String login : new String[]{user.login(), user.login().toUpperCase()}) {
            String token = call(200, request(null, "POST", LOGIN, credentials(login, user.password(), null)))
                    .path("accessToken").asText();
            assertFalse(token.isBlank());
            Actor viaLogin = new Actor(user.id(), user.login(), user.password(), token);
            assertEquals(codeOf(user), codeOf(viaLogin));
        }
    }

    @Test
    void loginWithWrongCredentialsIsUnauthorizedAndMissingFieldsAreBadRequest() throws Exception {
        Actor user = register(null);
        call(401, request(null, "POST", LOGIN, credentials(user.login(), "wrong-password", null)));
        call(401, request(null, "POST", LOGIN, credentials(newLogin(), "secret-1", null)));
        call(400, request(null, "POST", LOGIN, "{\"password\":\"secret-1\"}"));
        call(400, request(null, "POST", LOGIN, "{\"login\":\"" + user.login() + "\"}"));
        call(400, request(null, "POST", LOGIN, "{"));
    }

    @Test
    void protectedEndpointsRequireValidBearerToken() throws Exception {
        Actor user = register(null);
        String valid = user.token();
        String tampered = valid.substring(0, valid.length() - 1) + (valid.endsWith("A") ? "B" : "A");
        String[] parts = valid.split("\\.");
        String foreignSignature = register(null).token().split("\\.")[2];
        String swappedSignature = parts[0] + "." + parts[1] + "." + foreignSignature;

        for (String path : new String[]{MY_CODE, MY_REFERRALS, "/api/friends", "/api/friend-requests/incoming"}) {
            call(401, request(null, "GET", path, ""));
            for (String header : new String[]{"Basic abc", "Bearer", "Bearer ", "Bearer garbage", "Bearer a.b.c",
                    "Bearer " + tampered, "Bearer " + swappedSignature, valid}) {
                call(401, requestWithAuthorization(header, "GET", path, ""));
            }
        }
        call(200, requestWithAuthorization("Bearer " + valid, "GET", MY_CODE, ""));
    }

    @Test
    void healthIsPublicAndUnknownRouteIsNotFound() throws Exception {
        assertEquals("ok", call(200, request(null, "GET", "/health", "")).path("status").asText());
        Actor user = register(null);
        call(404, request(user, "GET", "/api/unknown", ""));
        call(404, request(null, "POST", "/api/auth/unknown", "{}"));
    }
}