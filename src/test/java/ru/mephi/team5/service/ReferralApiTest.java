package ru.mephi.team5.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "FRIEND_REQUEST_TEST_PORT", matches = "[0-9]+")
class ReferralApiTest extends ApiTestSupport {
    private static final Pattern CODE_FORMAT = Pattern.compile("^[A-Z0-9]{8}$");

    @Test
    void referralCodeHasRequiredFormatIsStableAndUnique() throws Exception {
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < 5; i++) {
            Actor user = register(null);
            String code = codeOf(user);
            assertTrue(CODE_FORMAT.matcher(code).matches(), "неверный формат кода: " + code);
            assertEquals(code, codeOf(user), "повторный запрос должен вернуть тот же код");
            assertEquals(code, dbCode(user));
            assertTrue(codes.add(code), "коды должны быть уникальны");
        }
    }

    @Test
    void referralCodeDoesNotChangeAfterInvitingOthersOrLoggingIn() throws Exception {
        Actor inviter = register(null);
        String code = codeOf(inviter);
        register(code);
        register(code);
        String freshToken = call(200, request(null, "POST", LOGIN,
                credentials(inviter.login(), inviter.password(), null))).path("accessToken").asText();
        Actor sameUser = new Actor(inviter.id(), inviter.login(), inviter.password(), freshToken);
        assertEquals(code, codeOf(sameUser));
    }

    //  регистрация по приглашению 

    @Test
    void registrationByCodeSavesSingleReferralAndDoesNotCreateFriendship() throws Exception {
        Actor inviter = register(null);
        Actor stranger = register(null);
        Actor invitee = register(codeOf(inviter));

        assertEquals(1, count("SELECT count(*) FROM referrals WHERE inviter_user_id = ? AND invited_user_id = ?",
                inviter.id(), invitee.id()));
        assertEquals(1, count("SELECT count(*) FROM referrals WHERE invited_user_id = ?", invitee.id()));

        JsonNode list = invited(inviter);
        assertEquals(1, list.path("count").asInt());
        assertEquals(1, list.path("users").size());
        assertEquals(invitee.id(), list.path("users").get(0).path("id").asLong());
        assertEquals(invitee.login(), list.path("users").get(0).path("login").asText());

        // чужой и приглашённый списки пусты, приглашение не делает пользователей друзьями
        assertEquals(0, invited(stranger).path("count").asInt());
        assertEquals(0, invited(invitee).path("count").asInt());
        assertEquals(0, call(200, request(inviter, "GET", "/api/friends", "")).path("friends").size());
        assertEquals(0, call(200, request(invitee, "GET", "/api/friends", "")).path("friends").size());
        assertEquals(0, count("SELECT count(*) FROM friendships WHERE user_low = ? AND user_high = ?",
                Math.min(inviter.id(), invitee.id()), Math.max(inviter.id(), invitee.id())));
    }

    @Test
    void referralCodeIsCaseAndWhitespaceInsensitive() throws Exception {
        Actor inviter = register(null);
        String code = codeOf(inviter);
        register(code.toLowerCase());
        register("  " + code + "  ");
        assertEquals(2, invited(inviter).path("count").asInt());
    }

    @Test
    void oneCodeCanInviteManyAndInvitedUserCanInviteOthers() throws Exception {
        Actor a = register(null);
        Actor b = register(codeOf(a));
        Actor c = register(codeOf(a));
        Actor d = register(codeOf(b));   // цепочка A -> B -> D

        JsonNode listA = invited(a);
        assertEquals(2, listA.path("count").asInt());
        assertEquals(Set.of(b.id(), c.id()), ids(listA));
        JsonNode listB = invited(b);
        assertEquals(1, listB.path("count").asInt());
        assertEquals(Set.of(d.id()), ids(listB));
        assertEquals(0, invited(c).path("count").asInt());
        assertEquals(0, invited(d).path("count").asInt());
    }

    @Test
    void referralListIsPrivateToItsOwner() throws Exception {
        Actor a = register(null);
        Actor b = register(null);
        register(codeOf(a));
        assertEquals(1, invited(a).path("count").asInt());
        assertEquals(0, invited(b).path("count").asInt());
        assertNotEquals(codeOf(a), codeOf(b));
    }

    @Test
    void parallelRegistrationsByOneCodeAreAllCounted() throws Exception {
        Actor inviter = register(null);
        String code = codeOf(inviter);
        List<CompletableFuture<HttpResponse<String>>> futures = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            futures.add(HTTP.sendAsync(registerRequest(newLogin(), "secret-1", code),
                    HttpResponse.BodyHandlers.ofString()));
        }
        for (var future : futures) assertEquals(201, future.join().statusCode(), future.join().body());
        assertEquals(8, invited(inviter).path("count").asInt());
        assertEquals(8, count("SELECT count(*) FROM referrals WHERE inviter_user_id = ?", inviter.id()));
    }

    //  ошибки 

    @ParameterizedTest
    @ValueSource(strings = {"ZZZZ9999", "SHORT", "toolongcode123", "!!!!!!!!"})
    void unknownReferralCodeRejectsRegistrationCompletely(String badCode) throws Exception {
        Actor inviter = register(null);
        long usersBefore = count("SELECT count(*) FROM users");
        long referralsBefore = count("SELECT count(*) FROM referrals");
        String login = newLogin();

        call(400, registerRequest(login, "secret-1", badCode));

        assertEquals(0, count("SELECT count(*) FROM users WHERE login = ?", login), "пользователь не должен создаваться");
        assertEquals(usersBefore, count("SELECT count(*) FROM users"));
        assertEquals(referralsBefore, count("SELECT count(*) FROM referrals"));
        assertEquals(0, invited(inviter).path("count").asInt());
    }

    @Test
    void duplicateLoginWithValidCodeDoesNotCountAsInvitation() throws Exception {
        Actor inviter = register(null);
        Actor existing = register(null);

        call(409, registerRequest(existing.login(), "secret-1", codeOf(inviter)));
        // повторная регистрация существующего пользователя с его же кодом
        call(409, registerRequest(existing.login(), "secret-1", codeOf(existing)));

        assertEquals(0, invited(inviter).path("count").asInt());
        assertEquals(0, invited(existing).path("count").asInt());
        assertEquals(0, count("SELECT count(*) FROM referrals WHERE invited_user_id = ?", existing.id()),
                "уже существующему пользователю нельзя добавить пригласившего");
        assertEquals(1, count("SELECT count(*) FROM users WHERE lower(login) = lower(?)", existing.login()));
    }

    private String dbCode(Actor user) throws SQLException {
        try (var query = db.prepareStatement("SELECT referral_code FROM users WHERE id = ?")) {
            query.setLong(1, user.id());
            try (var rows = query.executeQuery()) {
                assertTrue(rows.next());
                return rows.getString(1);
            }
        }
    }
}