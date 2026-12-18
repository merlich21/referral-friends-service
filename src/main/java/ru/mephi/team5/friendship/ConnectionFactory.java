package ru.mephi.team5.friendship;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Источник JDBC-соединений. Позволяет не зависеть от того, как приложение подключается к БД:
 * {@code () -> DriverManager.getConnection(url, user, password)} или {@code dataSource::getConnection}.
 */
@FunctionalInterface
public interface ConnectionFactory {
    Connection open() throws SQLException;
}
