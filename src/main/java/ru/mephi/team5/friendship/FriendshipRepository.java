package ru.mephi.team5.friendship;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * SQL-доступ к таблице friendships. Только SQL, без бизнес-правил.
 *
 * Дружба хранится ОДНОЙ строкой на пару с упорядоченными колонками user_low &lt; user_high
 * (в схеме есть CHECK и UNIQUE). Поэтому «двусторонность» обеспечивается запросом по обеим колонкам,
 * а дубли A-B / B-A физически невозможны.
 *
 * Все методы принимают соединение вызывающего: так модуль заявок (участник 3) может создать дружбу
 * в той же транзакции, где меняет статус заявки на accepted.
 * Таблицы referrals и friend_requests здесь не затрагиваются никогда.
 */
public final class FriendshipRepository {

    /**
     * Создаёт дружбу, если её ещё нет. Возвращает true, если строка добавлена, false — если уже существовала.
     * ON CONFLICT DO NOTHING не прерывает транзакцию даже при гонке двух параллельных запросов
     * (PostgreSQL, SQLite 3.24+).
     */
    public boolean insertIfAbsent(Connection c, long a, long b) throws SQLException {
        String sql = "INSERT INTO friendships (user_low, user_high) VALUES (?, ?) "
                + "ON CONFLICT DO NOTHING";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, Math.min(a, b));
            ps.setLong(2, Math.max(a, b));
            return ps.executeUpdate() > 0;
        }
    }

    public boolean exists(Connection c, long a, long b) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT 1 FROM friendships WHERE user_low = ? AND user_high = ?")) {
            ps.setLong(1, Math.min(a, b));
            ps.setLong(2, Math.max(a, b));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Удаляет связь сразу для обоих участников (она одна). Возвращает число удалённых строк (0 или 1). */
    public int delete(Connection c, long a, long b) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "DELETE FROM friendships WHERE user_low = ? AND user_high = ?")) {
            ps.setLong(1, Math.min(a, b));
            ps.setLong(2, Math.max(a, b));
            return ps.executeUpdate();
        }
    }

    /** Друзья пользователя (ID и логин), по возрастанию ID. */
    public List<FriendDto> findFriends(Connection c, long userId) throws SQLException {
        String sql = "SELECT u.id, u.login FROM friendships f "
                + "JOIN users u ON u.id = CASE WHEN f.user_low = ? THEN f.user_high ELSE f.user_low END "
                + "WHERE f.user_low = ? OR f.user_high = ? ORDER BY u.id";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, userId);
            ps.setLong(2, userId);
            ps.setLong(3, userId);
            try (ResultSet rs = ps.executeQuery()) {
                List<FriendDto> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(new FriendDto(rs.getLong(1), rs.getString(2)));
                }
                return result;
            }
        }
    }

    public boolean userExists(Connection c, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM users WHERE id = ?")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }
}
