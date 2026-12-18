package ru.mephi.team5.friendship;

public final class FriendshipException extends RuntimeException {
    private final int status;

    public FriendshipException(int status, String message) {
        super(message);
        this.status = status;
    }

    public FriendshipException(int status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public int status() {
        return status;
    }
}