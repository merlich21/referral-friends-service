package ru.mephi.team5;

import ru.mephi.team5.entity.*;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;

public final class HibernateUtil {
    private static final SessionFactory FACTORY = build();

    private HibernateUtil() {
    }

    private static SessionFactory build() {
        Configuration c = new Configuration();
        c.setProperty("hibernate.connection.driver_class", "org.postgresql.Driver");
        c.setProperty("hibernate.connection.url", setting("DB_URL", "jdbc:postgresql://localhost:5432/referrals"));
        c.setProperty("hibernate.connection.username", setting("DB_USER", "postgres"));
        c.setProperty("hibernate.connection.password", setting("DB_PASSWORD", "postgres"));
        c.setProperty("hibernate.dialect", "org.hibernate.dialect.PostgreSQLDialect");
        c.setProperty("hibernate.hbm2ddl.auto", setting("HIBERNATE_DDL", "update"));
        c.setProperty("hibernate.show_sql", setting("HIBERNATE_SHOW_SQL", "false"));
        c.setProperty("hibernate.format_sql", "true");
        c.addAnnotatedClass(User.class);
        c.addAnnotatedClass(Referral.class);
        c.addAnnotatedClass(FriendRequest.class);
        c.addAnnotatedClass(Friendship.class);
        SessionFactory factory = c.buildSessionFactory();
        // Case-insensitive login uniqueness is enforced by PostgreSQL itself.
        try (org.hibernate.Session session = factory.openSession()) {
            session.doWork(connection -> {
                try (java.sql.Statement st = connection.createStatement()) {
                    st.execute("CREATE UNIQUE INDEX IF NOT EXISTS uq_users_login_lower ON users (LOWER(login))");
                }
            });
        } catch (Exception e) {
            factory.close();
            throw new ExceptionInInitializerError(e);
        }
        return factory;
    }

    private static String setting(String key, String fallback) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }

    public static SessionFactory getSessionFactory() {
        return FACTORY;
    }

    public static void shutdown() {
        FACTORY.close();
    }
}
