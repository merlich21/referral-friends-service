package ru.mephi.team5.friendship;

import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HTTP-обёртка над {@link FriendshipService} для JDK HttpServer (без фреймворков и без Jackson).
 *
 * Участник 5 вызывает {@link #handle} из общего обработчика ПОСЛЕ проверки X-User-Id:
 * <pre>
 *   if (friendshipEndpoints.handle(exchange, method, path, currentUserId)) return;
 * </pre>
 * Маршруты:
 * <ul>
 *   <li>GET /api/friends — список друзей текущего пользователя, 200;</li>
 *   <li>DELETE /api/friends/{friendId} — удалить друга у обоих, 204 (повтор тоже 204).</li>
 * </ul>
 * Ошибки: {"error":"описание"} с кодом из {@link FriendshipException#status()}.
 */
public final class FriendshipEndpoints {
    private static final Pattern DELETE_PATH = Pattern.compile("/api/friends/(\\d{1,18})");

    private final FriendshipService service;

    public FriendshipEndpoints(FriendshipService service) {
        this.service = service;
    }

    /** @return true, если маршрут относится к друзьям и ответ уже отправлен */
    public boolean handle(HttpExchange x, String method, String path, long currentUserId) throws IOException {
        String normalized = path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        try {
            if ("GET".equals(method) && "/api/friends".equals(normalized)) {
                send(x, 200, friendsJson(service.listFriends(currentUserId)));
                return true;
            }
            Matcher m = DELETE_PATH.matcher(normalized);
            if ("DELETE".equals(method) && m.matches()) {
                service.removeFriend(currentUserId, Long.parseLong(m.group(1)));
                x.sendResponseHeaders(204, -1);
                return true;
            }
            return false;
        } catch (FriendshipException e) {
            send(x, e.status(), "{\"error\":" + quote(e.getMessage()) + "}");
            return true;
        }
    }

    static String friendsJson(List<FriendDto> friends) {
        StringBuilder sb = new StringBuilder("{\"count\":").append(friends.size()).append(",\"friends\":[");
        for (int i = 0; i < friends.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            FriendDto f = friends.get(i);
            sb.append("{\"id\":").append(f.id()).append(",\"login\":").append(quote(f.login())).append('}');
        }
        return sb.append("]}").toString();
    }

    /** Минимальное экранирование строки для JSON. */
    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        sb.append(String.format("\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }

    private static void send(HttpExchange x, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        x.sendResponseHeaders(status, bytes.length);
        x.getResponseBody().write(bytes);
    }
}
