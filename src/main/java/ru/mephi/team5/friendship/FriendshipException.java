package ru.mephi.team5.friendship;

/**
 * Ошибка модуля дружеских связей с готовым HTTP-статусом.
 * Участник 5 (REST API) превращает её в ответ {"error": "..."} со статусом {@link #status()}.
 */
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
