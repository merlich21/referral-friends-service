package ru.mephi.team5;

/** Исключение бизнес/API-уровня с HTTP-статусом для преобразования в ответ REST. */
public class ApiError extends RuntimeException {
    public final int status;
    public ApiError(int status, String message) {
        super(message);
        this.status = status;
    }
}
