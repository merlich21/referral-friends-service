package ru.mephi.team5;

/** Точка входа приложения. */
public class Main {
    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        ApiServer server = new ApiServer(port);
        server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(HibernateUtil::shutdown));
        System.out.println("Referral service started on http://localhost:" + port);
    }
}
