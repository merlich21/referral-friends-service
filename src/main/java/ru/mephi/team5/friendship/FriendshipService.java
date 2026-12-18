package ru.mephi.team5.friendship;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * Модуль управления дружескими связями (роль 4).
 *
 * <ul>
 *   <li>{@link #createFriendship(Connection, long, long)} — создание дружбы при принятии заявки
 *       (вызывает модуль заявок внутри своей транзакции);</li>
 *   <li>{@link #listFriends(long)} — список друзей пользователя;</li>
 *   <li>{@link #removeFriend(long, long)} — удаление друга у обоих участников;</li>
 *   <li>{@link #areFriends(Connection, long, long)} — проверка «уже друзья» для отправки заявки (409).</li>
 * </ul>
 *
 * Удаление дружбы трогает только таблицу friendships: реферальные связи (referrals) и история заявок
 * (friend_requests) остаются нетронутыми.
 */
public final class FriendshipService {
    private final ConnectionFactory connections;
    private final FriendshipRepository friendships;

    public FriendshipService(ConnectionFactory connections) {
        this(connections, new FriendshipRepository());
    }

    public FriendshipService(ConnectionFactory connections, FriendshipRepository friendships) {
        this.connections = connections;
        this.friendships = friendships;
    }

    // ---------- вызывается из транзакции модуля заявок ----------

    /**
     * Создаёт двустороннюю дружбу между пользователями в переданном соединении (транзакцией управляет вызывающий).
     * Идемпотентно: если связь уже есть, ничего не меняется и возвращается false.
     *
     * @return true — связь создана, false — уже существовала
     */
    public boolean createFriendship(Connection c, long userA, long userB) throws SQLException {
        if (userA == userB) {
            throw new FriendshipException(400, "Нельзя подружить пользователя с самим собой");
        }
        return friendships.insertIfAbsent(c, userA, userB);
    }

    /** Для проверки «пользователи уже друзья» при отправке заявки. */
    public boolean areFriends(Connection c, long userA, long userB) throws SQLException {
        return friendships.exists(c, userA, userB);
    }

    // ---------- операции API ----------

    /** Список друзей текущего пользователя. Только актуальные связи; удалённые друзья в нём не появляются. */
    public List<FriendDto> listFriends(long currentUserId) {
        return inTransaction(c -> friendships.findFriends(c, currentUserId));
    }

    /**
     * Удаляет друга. Любой из двух участников может удалить другого; связь исчезает у обоих.
     * Повторное удаление (дружбы уже нет) — тоже успех: метод просто завершается без ошибки (HTTP 204).
     *
     * @throws FriendshipException 400 — попытка удалить самого себя; 404 — такого пользователя нет
     */
    public void removeFriend(long currentUserId, long friendId) {
        if (currentUserId == friendId) {
            throw new FriendshipException(400, "Нельзя удалить из друзей самого себя");
        }
        inTransaction(c -> {
            if (!friendships.userExists(c, friendId)) {
                throw new FriendshipException(404, "Пользователь не найден");
            }
            friendships.delete(c, currentUserId, friendId);
            return null;
        });
    }

    // ---------- транзакция ----------

    @FunctionalInterface
    private interface Work<T> {
        T run(Connection c) throws SQLException;
    }

    private <T> T inTransaction(Work<T> work) {
        try (Connection c = connections.open()) {
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new FriendshipException(500, "Ошибка базы данных", e);
        }
    }
}
