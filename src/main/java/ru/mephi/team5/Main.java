package ru.mephi.team5;

import com.example.referrals.entity.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.hibernate.Session;
import org.hibernate.Transaction;
import org.hibernate.exception.ConstraintViolationException;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.Executors;

public class Main {
    public static void main(String[] args) throws Exception {
        int port=Integer.parseInt(System.getenv().getOrDefault("PORT","8080"));
        ApiServer server=new ApiServer(port);server.start();
        Runtime.getRuntime().addShutdownHook(new Thread(HibernateUtil::shutdown));
        System.out.println("Referral service started on http://localhost:"+port);
    }
}

final class ApiServer {
    private final HttpServer server; private final ObjectMapper json=new ObjectMapper();
    private static final String ALPHABET="ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM=new SecureRandom();
    ApiServer(int port)throws IOException{server=HttpServer.create(new InetSocketAddress(port),0);server.createContext("/",this::handle);server.setExecutor(Executors.newFixedThreadPool(12));}
    void start(){server.start();} int port(){return server.getAddress().getPort();}

    private void handle(HttpExchange x)throws IOException{
        try{
            String method=x.getRequestMethod(),path=x.getRequestURI().getPath();
            if("GET".equals(method)&&"/health".equals(path)){send(x,200,Map.of("status","ok"));return;}
            if("POST".equals(method)&&"/api/users".equals(path)){register(x);return;}
            long me=currentUser(x);
            if("GET".equals(method)&&"/api/users/me/referral-code".equals(path)){referralCode(x,me);return;}
            if("GET".equals(method)&&"/api/users/me/referrals".equals(path)){referrals(x,me);return;}
            if("POST".equals(method)&&"/api/friend-requests".equals(path)){createRequest(x,me);return;}
            if("GET".equals(method)&&"/api/friend-requests/incoming".equals(path)){requestList(x,me,true);return;}
            if("GET".equals(method)&&"/api/friend-requests/outgoing".equals(path)){requestList(x,me,false);return;}
            if("POST".equals(method)&&path.matches("/api/friend-requests/\\d+/(accept|reject|cancel)")){decideRequest(x,me,path);return;}
            if("GET".equals(method)&&"/api/friends".equals(path)){friends(x,me);return;}
            if("DELETE".equals(method)&&path.matches("/api/friends/\\d+")){removeFriend(x,me,Long.parseLong(path.substring(path.lastIndexOf('/')+1)));return;}
            throw new ApiError(404,"Endpoint not found");
        }catch(ApiError e){send(x,e.status,Map.of("error",e.getMessage()));}
        catch(Exception e){e.printStackTrace();send(x,500,Map.of("error","Internal server error"));}
        finally{x.close();}
    }

    private void register(HttpExchange x)throws Exception{
        JsonNode body=body(x);String login=requiredText(body,"login");
        if(login.length()>64)throw new ApiError(400,"login must be at most 64 characters");
        String code=body.hasNonNull("referralCode")?body.get("referralCode").asText().trim().toUpperCase(Locale.ROOT):null;
        try(Session s=HibernateUtil.getSessionFactory().openSession()){
            Transaction tx=s.beginTransaction();
            try{
                if(s.createQuery("select count(u) from User u where lower(u.login)=:login",Long.class).setParameter("login",login.toLowerCase(Locale.ROOT)).getSingleResult()>0)
                    throw new ApiError(409,"Login already exists");
                User inviter=null;
                if(code!=null&&!code.isBlank()){
                    inviter=s.createQuery("from User u where u.referralCode=:code",User.class).setParameter("code",code).uniqueResult();
                    if(inviter==null)throw new ApiError(400,"Unknown referral code");
                }
                User user=new User(login,generateCode(s));s.persist(user);s.flush();
                if(inviter!=null){if(inviter.getId().equals(user.getId()))throw new ApiError(409,"Self-referral is not allowed");s.persist(new Referral(inviter,user));}
                tx.commit();Map<String,Object> out=new LinkedHashMap<>();out.put("id",user.getId());out.put("login",login);out.put("referralCode",user.getReferralCode());out.put("inviterId",inviter==null?null:inviter.getId());send(x,200,out);
            }catch(Exception e){if(tx.isActive())tx.rollback();if(e instanceof ApiError)throw e;if(e instanceof ConstraintViolationException)throw new ApiError(409,"Login or referral code already exists");throw e;}
        }
    }
    private String generateCode(Session s){for(int a=0;a<100;a++){StringBuilder b=new StringBuilder(8);for(int i=0;i<8;i++)b.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));String code=b.toString();if(s.createQuery("select count(u) from User u where u.referralCode=:code",Long.class).setParameter("code",code).getSingleResult()==0)return code;}throw new IllegalStateException("Unable to generate unique referral code");}
    private void referralCode(HttpExchange x,long me)throws Exception{try(Session s=HibernateUtil.getSessionFactory().openSession()){User u=s.get(User.class,me);if(u==null)throw new ApiError(404,"User not found");send(x,200,Map.of("referralCode",u.getReferralCode()));}}
    private void referrals(HttpExchange x,long me)throws Exception{try(Session s=HibernateUtil.getSessionFactory().openSession()){List<User> users=s.createQuery("select r.invitedUser from Referral r where r.inviterUser.id=:id order by r.invitedUser.id",User.class).setParameter("id",me).list();List<Map<String,Object>> out=new ArrayList<>();for(User u:users)out.add(Map.of("id",u.getId(),"login",u.getLogin()));send(x,200,Map.of("count",out.size(),"users",out));}}

    private void createRequest(HttpExchange x,long me)throws Exception{
        long recipient=requiredLong(body(x),"recipientId");if(me==recipient)throw new ApiError(400,"Cannot send a friend request to yourself");
        try(Session s=HibernateUtil.getSessionFactory().openSession()){
            User sender=s.get(User.class,me),target=s.get(User.class,recipient);if(target==null)throw new ApiError(404,"Recipient not found");
            long low=Math.min(me,recipient),high=Math.max(me,recipient);
            if(s.createQuery("select count(f) from Friendship f where f.userLow.id=:low and f.userHigh.id=:high",Long.class).setParameter("low",low).setParameter("high",high).getSingleResult()>0)throw new ApiError(409,"Users are already friends");
            FriendRequest pending=s.createQuery("from FriendRequest r where r.status=:status and ((r.sender.id=:me and r.recipient.id=:other) or (r.sender.id=:other and r.recipient.id=:me)) order by r.id desc",FriendRequest.class).setParameter("status",FriendRequestStatus.PENDING).setParameter("me",me).setParameter("other",recipient).setMaxResults(1).uniqueResult();
            if(pending!=null){if(pending.getSender().getId()==me){send(x,200,Map.of("id",pending.getId(),"status","pending"));return;}throw new ApiError(409,"An opposite pending request already exists");}
            Transaction tx=s.beginTransaction();try{FriendRequest r=new FriendRequest(sender,target);s.persist(r);tx.commit();send(x,200,Map.of("id",r.getId(),"status","pending"));}catch(Exception e){if(tx.isActive())tx.rollback();throw e;}
        }
    }
    private void requestList(HttpExchange x,long me,boolean incoming)throws Exception{
        try(Session s=HibernateUtil.getSessionFactory().openSession()){
            String hql=incoming?"from FriendRequest r where r.recipient.id=:id and r.status=:status order by r.id":"from FriendRequest r where r.sender.id=:id order by r.id";
            var q=s.createQuery(hql,FriendRequest.class).setParameter("id",me);if(incoming)q.setParameter("status",FriendRequestStatus.PENDING);
            List<Map<String,Object>> out=new ArrayList<>();for(FriendRequest r:q.list())out.add(Map.of("id",r.getId(),incoming?"senderId":"recipientId",incoming?r.getSender().getId():r.getRecipient().getId(),"status",r.getStatus().name().toLowerCase(Locale.ROOT)));send(x,200,Map.of("requests",out));
        }
    }
    private void decideRequest(HttpExchange x,long me,String path)throws Exception{
        String[] p=path.split("/");long id=Long.parseLong(p[3]);String action=p[4];
        try(Session s=HibernateUtil.getSessionFactory().openSession()){
            Transaction tx=s.beginTransaction();try{
                FriendRequest r=s.get(FriendRequest.class,id);if(r==null)throw new ApiError(404,"Request not found");
                if(action.equals("cancel")){
                    if(!r.getSender().getId().equals(me))throw new ApiError(403,"Only sender can cancel request");
                    if(r.getStatus()==FriendRequestStatus.CANCELLED){tx.commit();send(x,200,Map.of("id",id,"status","cancelled"));return;}
                    if(r.getStatus()!=FriendRequestStatus.PENDING)throw new ApiError(409,"Only pending requests can be cancelled");r.setStatus(FriendRequestStatus.CANCELLED);
                }else{
                    if(!r.getRecipient().getId().equals(me))throw new ApiError(403,"Only recipient can decide this request");
                    FriendRequestStatus target=action.equals("accept")?FriendRequestStatus.ACCEPTED:FriendRequestStatus.REJECTED;
                    if(r.getStatus()==target){tx.commit();send(x,200,Map.of("id",id,"status",target.name().toLowerCase(Locale.ROOT)));return;}
                    if(r.getStatus()!=FriendRequestStatus.PENDING)throw new ApiError(409,"Request has already been decided");r.setStatus(target);
                    if(target==FriendRequestStatus.ACCEPTED){User a=r.getSender(),b=r.getRecipient();User low=a.getId()<b.getId()?a:b,high=a.getId()<b.getId()?b:a;long count=s.createQuery("select count(f) from Friendship f where f.userLow.id=:low and f.userHigh.id=:high",Long.class).setParameter("low",low.getId()).setParameter("high",high.getId()).getSingleResult();if(count==0)s.persist(new Friendship(low,high));}
                }
                tx.commit();send(x,200,Map.of("id",id,"status",r.getStatus().name().toLowerCase(Locale.ROOT)));
            }catch(Exception e){if(tx.isActive())tx.rollback();throw e;}
        }
    }
    private void friends(HttpExchange x,long me)throws Exception{
        try(Session s=HibernateUtil.getSessionFactory().openSession()){
            List<Friendship> links=s.createQuery("from Friendship f where f.userLow.id=:id or f.userHigh.id=:id order by f.id",Friendship.class).setParameter("id",me).list();List<Map<String,Object>> out=new ArrayList<>();
            for(Friendship f:links){User other=f.getUserLow().getId()==me?f.getUserHigh():f.getUserLow();out.add(Map.of("id",other.getId(),"login",other.getLogin()));}send(x,200,Map.of("friends",out));
        }
    }
    private void removeFriend(HttpExchange x,long me,long friend)throws Exception{
        if(me==friend)throw new ApiError(400,"Cannot remove yourself");long low=Math.min(me,friend),high=Math.max(me,friend);
        try(Session s=HibernateUtil.getSessionFactory().openSession()){Transaction tx=s.beginTransaction();try{s.createMutationQuery("delete from Friendship f where f.userLow.id=:low and f.userHigh.id=:high").setParameter("low",low).setParameter("high",high).executeUpdate();tx.commit();x.sendResponseHeaders(204,-1);}catch(Exception e){if(tx.isActive())tx.rollback();throw e;}}
    }
    private long currentUser(HttpExchange x)throws Exception{String h=x.getRequestHeaders().getFirst("X-User-Id");if(h==null||h.isBlank())throw new ApiError(401,"X-User-Id header is required");long id;try{id=Long.parseLong(h);}catch(NumberFormatException e){throw new ApiError(401,"Invalid X-User-Id header");}try(Session s=HibernateUtil.getSessionFactory().openSession()){if(s.get(User.class,id)==null)throw new ApiError(401,"Unknown user in X-User-Id header");}return id;}
    private JsonNode body(HttpExchange x)throws IOException{try{JsonNode n=json.readTree(x.getRequestBody());if(n==null)throw new ApiError(400,"Request body must be valid JSON");return n;}catch(com.fasterxml.jackson.core.JsonProcessingException e){throw new ApiError(400,"Malformed JSON request body");}}
    private String requiredText(JsonNode n,String f){if(n==null||!n.hasNonNull(f)||n.get(f).asText().trim().isEmpty())throw new ApiError(400,"Field '"+f+"' is required");return n.get(f).asText().trim();}
    private long requiredLong(JsonNode n,String f){if(n==null||!n.hasNonNull(f)||!n.get(f).canConvertToLong())throw new ApiError(400,"Field '"+f+"' must be an integer");return n.get(f).asLong();}
    private void send(HttpExchange x,int status,Object data)throws IOException{byte[] b=json.writeValueAsBytes(data);x.getResponseHeaders().set("Content-Type","application/json; charset=utf-8");x.sendResponseHeaders(status,b.length);x.getResponseBody().write(b);}
}
final class ApiError extends RuntimeException{final int status;ApiError(int status,String message){super(message);this.status=status;}}
