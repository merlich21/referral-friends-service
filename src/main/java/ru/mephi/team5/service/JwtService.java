package ru.mephi.team5.service;

import ru.mephi.team5.ApiError;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

public final class JwtService {
    private static final String HEADER_B64 =
            Base64.getUrlEncoder().withoutPadding()
                    .encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
    private static final long TTL_SECONDS = 15 * 60; // 15 минут

    private static final byte[] SECRET = resolveSecret();

    private JwtService() {
    }

    private static byte[] resolveSecret() {
        String env = System.getenv("JWT_SECRET");
        if (env != null && !env.isBlank()) return env.getBytes(StandardCharsets.UTF_8);

        byte[] random = new byte[32];
        new java.security.SecureRandom().nextBytes(random);

        return random;
    }

//    Создаёт access_token для пользователя.
    public static String issue(long userId, String login) {
        long now = Instant.now().getEpochSecond();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sub", String.valueOf(userId));
        payload.put("login", login);
        payload.put("iat", now);
        payload.put("exp", now + TTL_SECONDS);

        String payloadJson = toJson(payload);
        String payloadB64 = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signingInput = HEADER_B64 + "." + payloadB64;
        String signature = sign(signingInput);
        return signingInput + "." + signature;
    }

//    Проверяет подпись и срок действия. Возвращает userId или бросает ApiError(401).
    public static long verifyAndGetUserId(String token) {
        if (token == null || token.isBlank()) throw new ApiError(401, "Missing access token");
        String[] parts = token.split("\\.");
        if (parts.length != 3) throw new ApiError(401, "Malformed access token");
        String signingInput = parts[0] + "." + parts[1];
        String expectedSig = sign(signingInput);
        if (!constantTimeEquals(expectedSig, parts[2]))
            throw new ApiError(401, "Invalid access token signature");

        Map<String, Object> payload = parseJson(
                new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));
        long exp = ((Number) payload.get("exp")).longValue();
        if (Instant.now().getEpochSecond() > exp) throw new ApiError(401, "Access token expired");
        return Long.parseLong(String.valueOf(payload.get("sub")));
    }

    private static String sign(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET, "HmacSHA256"));
            byte[] sig = mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(sig);
        } catch (Exception e) {
            throw new IllegalStateException("JWT signing failure", e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) return false;
        int diff = 0;
        for (int i = 0; i < a.length(); i++) diff |= a.charAt(i) ^ b.charAt(i);
        return diff == 0;
    }

    // --- Простейший JSON (только плоские объекты, без вложенности) ---
    private static String toJson(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(e.getKey()).append("\":");
            Object v = e.getValue();
            if (v instanceof Number) sb.append(v);
            else sb.append('"').append(v.toString().replace("\"", "\\\"")).append('"');
        }
        return sb.append('}').toString();
    }

    private static Map<String, Object> parseJson(String json) {
        Map<String, Object> result = new LinkedHashMap<>();
        String body = json.trim();
        if (body.startsWith("{")) body = body.substring(1);
        if (body.endsWith("}")) body = body.substring(0, body.length() - 1);
        for (String pair : body.split(",")) {
            String[] kv = pair.split(":", 2);
            if (kv.length != 2) continue;
            String key = kv[0].trim().replace("\"", "");
            String raw = kv[1].trim();
            if (raw.startsWith("\"")) result.put(key, raw.substring(1, raw.length() - 1));
            else result.put(key, Long.parseLong(raw));
        }
        return result;
    }
}