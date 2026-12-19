package ru.mephi.team5.service;

import org.junit.jupiter.api.Test;
import ru.mephi.team5.ApiError;
import ru.mephi.team5.entity.FriendRequestStatus;

import static org.junit.jupiter.api.Assertions.*;

class FriendRequestPolicyTest {
    @Test
    void pendingRequestCanBeAcceptedRejectedOrCancelled() {
        assertEquals(FriendRequestStatus.ACCEPTED,
                FriendRequestPolicy.transition(FriendRequestStatus.PENDING, "accept"));
        assertEquals(FriendRequestStatus.REJECTED,
                FriendRequestPolicy.transition(FriendRequestStatus.PENDING, "reject"));
        assertEquals(FriendRequestStatus.CANCELLED,
                FriendRequestPolicy.transition(FriendRequestStatus.PENDING, "cancel"));
    }

    @Test
    void repeatingSameDecisionIsIdempotent() {
        assertEquals(FriendRequestStatus.ACCEPTED,
                FriendRequestPolicy.transition(FriendRequestStatus.ACCEPTED, "accept"));
        assertEquals(FriendRequestStatus.REJECTED,
                FriendRequestPolicy.transition(FriendRequestStatus.REJECTED, "reject"));
        assertEquals(FriendRequestStatus.CANCELLED,
                FriendRequestPolicy.transition(FriendRequestStatus.CANCELLED, "cancel"));
    }

    @Test
    void cannotChangeAnyFinalDecision() {
        assertConflict(FriendRequestStatus.ACCEPTED, "reject");
        assertConflict(FriendRequestStatus.REJECTED, "accept");
        assertConflict(FriendRequestStatus.ACCEPTED, "cancel");
        assertConflict(FriendRequestStatus.REJECTED, "cancel");
        assertConflict(FriendRequestStatus.CANCELLED, "accept");
        assertConflict(FriendRequestStatus.CANCELLED, "reject");
    }

    @Test
    void unsupportedActionIsBadRequest() {
        ApiError error = assertThrows(ApiError.class,
                () -> FriendRequestPolicy.transition(FriendRequestStatus.PENDING, "delete"));
        assertEquals(400, error.status);
    }

    @Test
    void onlyExpectedParticipantCanAct() {
        assertDoesNotThrow(() -> FriendRequestPolicy.requireActor(2, 2, "forbidden"));
        ApiError error = assertThrows(ApiError.class,
                () -> FriendRequestPolicy.requireActor(3, 2, "forbidden"));
        assertEquals(403, error.status);
    }

    private static void assertConflict(FriendRequestStatus status, String action) {
        ApiError error = assertThrows(ApiError.class,
                () -> FriendRequestPolicy.transition(status, action));
        assertEquals(409, error.status);
    }
}
