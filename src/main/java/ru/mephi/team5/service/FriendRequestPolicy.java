package ru.mephi.team5.service;

import ru.mephi.team5.ApiError;
import ru.mephi.team5.entity.FriendRequestStatus;

final class FriendRequestPolicy {
    private FriendRequestPolicy() {
    }

    static void requireActor(long actualUserId, long requiredUserId, String message) {
        if (actualUserId != requiredUserId)
            throw new ApiError(403, message);
    }

    static FriendRequestStatus transition(FriendRequestStatus current, String action) {
        FriendRequestStatus target = switch (action) {
            case "accept" -> FriendRequestStatus.ACCEPTED;
            case "reject" -> FriendRequestStatus.REJECTED;
            case "cancel" -> FriendRequestStatus.CANCELLED;
            default -> throw new ApiError(400, "Unsupported request action");
        };
        if (current == target)
            return current;
        if (current != FriendRequestStatus.PENDING) {
            throw new ApiError(409, "Request has already been decided");
        }
        return target;
    }
}
