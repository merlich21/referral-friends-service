package com.example.referrals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.sql.*;
import java.util.*;
import java.util.concurrent.Executors;

public class Main {
    public static void main(String[] args) throws Exception {
        String db = System.getenv().getOrDefault("DB_URL", "jdbc:sqlite:referrals.db");
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        Database database = new Database(db);
        ApiServer server = new ApiServer(database, port);
        server.start();
        System.out.println("Referral service started on http://localhost:" + port);
    }
}

final class Database {
    private final String url;
    Database(String url) throws SQLException {
        this.url = url;
        try (Connection c = get(); Statement s = c.createStatement()) {
            s.execute("PRAGMA foreign_keys = ON");
            s.execute("PRAGMA journal_mode = WAL");
            s.execute("CREATE TABLE IF NOT EXISTS users (id INTEGER PRIMARY KEY AUTOINCREMENT, login TEXT NOT NULL COLLATE NOCASE UNIQUE, referral_code TEXT NOT NULL UNIQUE CHECK(length(referral_code)=8), created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP)");
            s.execute("CREATE TABLE IF NOT EXISTS referrals (invited_user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE, inviter_user_id INTEGER NOT NULL REFERENCES users(id), created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, CHECK(invited_user_id <> inviter_user_id))");
            s.execute("CREATE INDEX IF NOT EXISTS idx_referrals_inviter ON referrals(inviter_user_id)");
            s.execute("CREATE TABLE IF NOT EXISTS friend_requests (id INTEGER PRIMARY KEY AUTOINCREMENT, sender_id INTEGER NOT NULL REFERENCES users(id), recipient_id INTEGER NOT NULL REFERENCES users(id), status TEXT NOT NULL CHECK(status IN ('pending','accepted','rejected','cancelled')), created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, CHECK(sender_id <> recipient_id))");
            s.execute("CREATE INDEX IF NOT EXISTS idx_requests_recipient_status ON friend_requests(recipient_id,status)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_requests_sender_status ON friend_requests(sender_id,status)");
            s.execute("CREATE TABLE IF NOT EXISTS friendships (user_low INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE, user_high INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE, created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(user_low,user_high), CHECK(user_low < user_high))");
        }
    }
    Connection get() throws SQLException { Connection c = DriverManager.getConnection(url); try (Statement s = c.createStatement()) { s.execute("PRAGMA foreign_keys = ON"); } return c; }
}

final class ApiServer {
    private final Database db; private final HttpServer server; private final ObjectMapper json = new ObjectMapper();
    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();
    ApiServer(Database db, int port) throws IOException { this.db=db; server=HttpServer.create(new InetSocketAddress(port),0); server.createContext("/", this::handle); server.setExecutor(Executors.newFixedThreadPool(12)); }
    void start(){server.start();}
    int port(){return server.getAddress().getPort();}

    private void handle(HttpExchange x) throws IOException {
        try {
            String method=x.getRequestMethod(); String path=x.getRequestURI().getPath();
            if ("GET".equals(method) && "/health".equals(path)) { send(x,200,Map.of("status","ok")); return; }
            if ("POST".equals(method) && "/api/users".equals(path)) { register(x); return; }
            long me = currentUser(x);
            if ("GET".equals(method) && "/api/users/me/referral-code".equals(path)) { send(x,200,Map.of("referralCode", referralCode(me))); return; }
            if ("GET".equals(method) && "/api/users/me/referrals".equals(path)) { referrals(x,me); return; }
            if ("POST".equals(method) && "/api/friend-requests".equals(path)) { createRequest(x,me); return; }
            if ("GET".equals(method) && "/api/friend-requests/incoming".equals(path)) { requestList(x,me,true); return; }
            if ("GET".equals(method) && "/api/friend-requests/outgoing".equals(path)) { requestList(x,me,false); return; }
            if (path.matches("/api/friend-requests/\\d+/(accept|reject|cancel)") && "POST".equals(method)) { decideRequest(x,me,path); return; }
            if ("GET".equals(method) && "/api/friends".equals(path)) { friends(x,me); return; }
            if ("DELETE".equals(method) && path.matches("/api/friends/\\d+")) { removeFriend(x,me,Long.parseLong(path.substring(path.lastIndexOf('/')+1))); return; }
            throw new ApiError(404,"Endpoint not found");
        } catch (ApiError e) { send(x,e.status,Map.of("error",e.getMessage())); }
        catch (Exception e) { e.printStackTrace(); send(x,500,Map.of("error","Internal server error")); }
        finally { x.close(); }
    }

    private void register(HttpExchange x) throws Exception {
        JsonNode body=body(x); String login=requiredText(body,"login"); String code=body.hasNonNull("referralCode")?body.get("referralCode").asText().trim().toUpperCase(Locale.ROOT):null;
        if(login.length()>64) throw new ApiError(400,"login must be at most 64 characters");
        try(Connection c=db.get()) { c.setAutoCommit(false); try {
            Long inviter=null;
            if(code!=null && !code.isBlank()) { try(PreparedStatement p=c.prepareStatement("SELECT id FROM users WHERE referral_code=?")){p.setString(1,code);try(ResultSet r=p.executeQuery()){if(!r.next())throw new ApiError(400,"Unknown referral code"); inviter=r.getLong(1);}} }
            String generated=generateCode(c); long id;
            try(PreparedStatement p=c.prepareStatement("INSERT INTO users(login,referral_code) VALUES(?,?)",Statement.RETURN_GENERATED_KEYS)){p.setString(1,login);p.setString(2,generated);p.executeUpdate();try(ResultSet r=p.getGeneratedKeys()){if(!r.next())throw new SQLException("No generated user ID");id=r.getLong(1);}}
            if(inviter!=null){if(inviter==id)throw new ApiError(409,"Self-referral is not allowed");try(PreparedStatement p=c.prepareStatement("INSERT INTO referrals(invited_user_id,inviter_user_id) VALUES(?,?)")){p.setLong(1,id);p.setLong(2,inviter);p.executeUpdate();}}
            c.commit(); Map<String,Object> out=new LinkedHashMap<>();out.put("id",id);out.put("login",login);out.put("referralCode",generated);out.put("inviterId",inviter);send(x,200,out);
        } catch(Exception e){c.rollback(); if(e instanceof ApiError)throw e; if(e instanceof SQLException && String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT).contains("unique"))throw new ApiError(409,"Login already exists"); throw e;} }
    }
    private String generateCode(Connection c)throws SQLException { for(int attempt=0;attempt<100;attempt++){StringBuilder b=new StringBuilder(8);for(int i=0;i<8;i++)b.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));String code=b.toString();try(PreparedStatement p=c.prepareStatement("SELECT 1 FROM users WHERE referral_code=?")){p.setString(1,code);try(ResultSet r=p.executeQuery()){if(!r.next())return code;}}}throw new SQLException("Unable to generate unique referral code"); }
    private String referralCode(long id)throws Exception {try(Connection c=db.get();PreparedStatement p=c.prepareStatement("SELECT referral_code FROM users WHERE id=?")){p.setLong(1,id);try(ResultSet r=p.executeQuery()){if(!r.next())throw new ApiError(404,"User not found");return r.getString(1);}}}
    private void referrals(HttpExchange x,long me)throws Exception {List<Map<String,Object>> list=new ArrayList<>();try(Connection c=db.get();PreparedStatement p=c.prepareStatement("SELECT u.id,u.login FROM referrals r JOIN users u ON u.id=r.invited_user_id WHERE r.inviter_user_id=? ORDER BY u.id")){p.setLong(1,me);try(ResultSet r=p.executeQuery()){while(r.next())list.add(Map.of("id",r.getLong("id"),"login",r.getString("login")));}}send(x,200,Map.of("count",list.size(),"users",list));}
    private void createRequest(HttpExchange x,long me)throws Exception {long recipient=requiredLong(body(x),"recipientId");if(me==recipient)throw new ApiError(400,"Cannot send a friend request to yourself");if(!userExists(recipient))throw new ApiError(404,"Recipient not found");long low=Math.min(me,recipient),high=Math.max(me,recipient);try(Connection c=db.get()){
        try(PreparedStatement p=c.prepareStatement("SELECT 1 FROM friendships WHERE user_low=? AND user_high=?")){p.setLong(1,low);p.setLong(2,high);try(ResultSet r=p.executeQuery()){if(r.next())throw new ApiError(409,"Users are already friends");}}
        try(PreparedStatement p=c.prepareStatement("SELECT id,sender_id,recipient_id FROM friend_requests WHERE status='pending' AND ((sender_id=? AND recipient_id=?) OR (sender_id=? AND recipient_id=?)) ORDER BY id DESC LIMIT 1")){p.setLong(1,me);p.setLong(2,recipient);p.setLong(3,recipient);p.setLong(4,me);try(ResultSet r=p.executeQuery()){if(r.next()){if(r.getLong("sender_id")==me){send(x,200,Map.of("id",r.getLong("id"),"status","pending"));return;}throw new ApiError(409,"An opposite pending request already exists");}}}
        try(PreparedStatement p=c.prepareStatement("INSERT INTO friend_requests(sender_id,recipient_id,status) VALUES(?,?,'pending')",Statement.RETURN_GENERATED_KEYS)){p.setLong(1,me);p.setLong(2,recipient);p.executeUpdate();try(ResultSet r=p.getGeneratedKeys()){r.next();send(x,200,Map.of("id",r.getLong(1),"status","pending"));}}
    }}
    private void requestList(HttpExchange x,long me,boolean incoming)throws Exception {String sql=incoming?"SELECT id,sender_id AS other_id,status FROM friend_requests WHERE recipient_id=? AND status='pending' ORDER BY id":"SELECT id,recipient_id AS other_id,status FROM friend_requests WHERE sender_id=? ORDER BY id";List<Map<String,Object>> a=new ArrayList<>();try(Connection c=db.get();PreparedStatement p=c.prepareStatement(sql)){p.setLong(1,me);try(ResultSet r=p.executeQuery()){while(r.next())a.add(Map.of("id",r.getLong("id"),incoming?"senderId":"recipientId",r.getLong("other_id"),"status",r.getString("status")));}}send(x,200,Map.of("requests",a));}
    private void decideRequest(HttpExchange x,long me,String path)throws Exception {String[] parts=path.split("/");long id=Long.parseLong(parts[3]);String action=parts[4];try(Connection c=db.get()){c.setAutoCommit(false);try{long sender,recipient;String status;try(PreparedStatement p=c.prepareStatement("SELECT sender_id,recipient_id,status FROM friend_requests WHERE id=?")){p.setLong(1,id);try(ResultSet r=p.executeQuery()){if(!r.next())throw new ApiError(404,"Request not found");sender=r.getLong(1);recipient=r.getLong(2);status=r.getString(3);}}
        if(action.equals("cancel")){if(me!=sender)throw new ApiError(403,"Only sender can cancel request");if(status.equals("cancelled")){send(x,200,Map.of("id",id,"status",status));return;}if(!status.equals("pending"))throw new ApiError(409,"Only pending requests can be cancelled");}
        else {if(me!=recipient)throw new ApiError(403,"Only recipient can decide this request");String target=action.equals("accept")?"accepted":"rejected";if(status.equals(target)){send(x,200,Map.of("id",id,"status",status));return;}if(!status.equals("pending"))throw new ApiError(409,"Request has already been decided");status=target;}
        String next=action.equals("cancel")?"cancelled":action.equals("accept")?"accepted":"rejected";try(PreparedStatement p=c.prepareStatement("UPDATE friend_requests SET status=?,updated_at=CURRENT_TIMESTAMP WHERE id=?")){p.setString(1,next);p.setLong(2,id);p.executeUpdate();}
        if(next.equals("accepted")){long low=Math.min(sender,recipient),high=Math.max(sender,recipient);try(PreparedStatement p=c.prepareStatement("INSERT OR IGNORE INTO friendships(user_low,user_high) VALUES(?,?)")){p.setLong(1,low);p.setLong(2,high);p.executeUpdate();}}
        c.commit();send(x,200,Map.of("id",id,"status",next));
    }catch(Exception e){c.rollback();throw e;}}}
    private void friends(HttpExchange x,long me)throws Exception {List<Map<String,Object>> a=new ArrayList<>();try(Connection c=db.get();PreparedStatement p=c.prepareStatement("SELECT u.id,u.login FROM friendships f JOIN users u ON u.id=CASE WHEN f.user_low=? THEN f.user_high ELSE f.user_low END WHERE f.user_low=? OR f.user_high=? ORDER BY u.id")){p.setLong(1,me);p.setLong(2,me);p.setLong(3,me);try(ResultSet r=p.executeQuery()){while(r.next())a.add(Map.of("id",r.getLong(1),"login",r.getString(2)));}}send(x,200,Map.of("friends",a));}
    private void removeFriend(HttpExchange x,long me,long friend)throws Exception {long low=Math.min(me,friend),high=Math.max(me,friend);try(Connection c=db.get();PreparedStatement p=c.prepareStatement("DELETE FROM friendships WHERE user_low=? AND user_high=?")){p.setLong(1,low);p.setLong(2,high);p.executeUpdate();}x.sendResponseHeaders(204,-1);}
    private long currentUser(HttpExchange x)throws Exception {String h=x.getRequestHeaders().getFirst("X-User-Id");if(h==null||h.isBlank())throw new ApiError(401,"X-User-Id header is required");long id;try{id=Long.parseLong(h);}catch(NumberFormatException e){throw new ApiError(401,"Invalid X-User-Id header");}if(!userExists(id))throw new ApiError(401,"Unknown user in X-User-Id header");return id;}
    private boolean userExists(long id)throws SQLException {try(Connection c=db.get();PreparedStatement p=c.prepareStatement("SELECT 1 FROM users WHERE id=?")){p.setLong(1,id);try(ResultSet r=p.executeQuery()){return r.next();}}}
    private JsonNode body(HttpExchange x)throws IOException {try { JsonNode n=json.readTree(x.getRequestBody()); if(n==null) throw new ApiError(400,"Request body must be valid JSON"); return n; } catch(com.fasterxml.jackson.core.JsonProcessingException e){ throw new ApiError(400,"Malformed JSON request body"); }}
    private String requiredText(JsonNode n,String field){if(n==null||!n.hasNonNull(field)||n.get(field).asText().trim().isEmpty())throw new ApiError(400,"Field '"+field+"' is required");return n.get(field).asText().trim();}
    private long requiredLong(JsonNode n,String field){if(n==null||!n.hasNonNull(field)||!n.get(field).canConvertToLong())throw new ApiError(400,"Field '"+field+"' must be an integer");return n.get(field).asLong();}
    private void send(HttpExchange x,int status,Object data)throws IOException {byte[] bytes=json.writeValueAsBytes(data);x.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");x.sendResponseHeaders(status,bytes.length);x.getResponseBody().write(bytes);}
}
final class ApiError extends RuntimeException {final int status;ApiError(int status,String message){super(message);this.status=status;}}
