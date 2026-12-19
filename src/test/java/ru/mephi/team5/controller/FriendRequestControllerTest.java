package ru.mephi.team5.controller;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ru.mephi.team5.ApiError;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FriendRequestControllerTest {
    @ParameterizedTest
    @ValueSource(longs = {1, 2147483648L, Long.MAX_VALUE})
    void acceptsPositiveBigintWithoutLosingPrecision(long id) throws IOException {
        assertEquals(id, recipientId("{\"recipientId\":" + id + "}"));
        assertEquals(id, FriendRequestController.requestId(Long.toString(id)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "{", "null", "[]", "{}", "{\"recipientId\":null}", "{\"recipientId\":true}",
            "{\"recipientId\":\"2\"}", "{\"recipientId\":2.9}", "{\"recipientId\":2e0}",
            "{\"recipientId\":0}", "{\"recipientId\":-1}", "{\"recipientId\":9223372036854775808}",
            "{\"recipientId\":2,\"recipientId\":3}", "{\"recipientId\":2} {}"
    })
    void invalidBodyCannotSelectAnotherRecipient(String body) {
        assertEquals(400, assertThrows(ApiError.class, () -> recipientId(body)).status);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "+1", "1.5", "abc", "9223372036854775808"})
    void invalidRequestIdIsAClientError(String id) {
        assertEquals(400, assertThrows(ApiError.class, () -> FriendRequestController.requestId(id)).status);
    }

    private long recipientId(String body) throws IOException {
        return FriendRequestController.recipientId(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
    }
}
