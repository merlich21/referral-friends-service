package com.example.referrals;

import org.junit.jupiter.api.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class ApiIntegrationTest {
    static ApiServer server; static HttpClient client; static String dbFile; static int port;
    @BeforeAll static void start() throws Exception {
        Path db=Files.createTempFile("referral-test", ".db"); dbFile=db.toString();
        server=new ApiServer(new Database("jdbc:sqlite:"+dbFile),0); server.start(); port=server.port(); client=HttpClient.newHttpClient();
    }
    @AfterAll static void stop() throws Exception { Files.deleteIfExists(Path.of(dbFile)); }
    private HttpResponse<String> call(String method,String path,String body,Long user) throws Exception {
        HttpRequest.Builder b=HttpRequest.newBuilder(URI.create("http://localhost:"+port+path)).header("Content-Type","application/json");
        if(user!=null)b.header("X-User-Id",user.toString());
        if(method.equals("GET"))b.GET(); else if(method.equals("DELETE"))b.DELETE(); else b.method(method,HttpRequest.BodyPublishers.ofString(body==null?"":body));
        return client.send(b.build(),HttpResponse.BodyHandlers.ofString());
    }
    private long register(String login,String code)throws Exception {String body="{\"login\":\""+login+"\""+(code==null?"":",\"referralCode\":\""+code+"\"")+"}";String response=call("POST","/api/users",body,null).body();return Long.parseLong(response.replaceAll(".*\\\"id\\\":(\\d+).*","$1"));}
    @Test void referralAndFriendshipLifecycle() throws Exception {
        long a=register("alice",null); long b=register("bob",null);
        String code=call("GET","/api/users/me/referral-code",null,a).body().replaceAll(".*\\\"referralCode\\\":\\\"([^\\\"]+)\\\".*","$1");
        long c=register("carol",code);
        assertEquals(200,call("GET","/api/users/me/referrals",null,a).statusCode());
        var sent=call("POST","/api/friend-requests","{\"recipientId\":"+b+"}",a); assertEquals(200,sent.statusCode());
        long request=Long.parseLong(sent.body().replaceAll(".*\\\"id\\\":(\\d+).*","$1"));
        assertTrue(call("GET","/api/friend-requests/incoming",null,b).body().contains("pending"));
        assertEquals(200,call("POST","/api/friend-requests/"+request+"/accept","{}",b).statusCode());
        assertTrue(call("GET","/api/friends",null,a).body().contains("bob"));
        assertEquals(204,call("DELETE","/api/friends/"+b,null,a).statusCode());
        assertFalse(call("GET","/api/friends",null,a).body().contains("bob"));
        assertTrue(call("GET","/api/users/me/referrals",null,a).body().contains("carol"));
        assertTrue(c>0);
    }
    @Test void duplicateLoginAndInvalidReferralAreRejected() throws Exception {
        register("unique-user",null);
        assertEquals(409,call("POST","/api/users","{\"login\":\"unique-user\"}",null).statusCode());
        assertEquals(400,call("POST","/api/users","{\"login\":\"no-invite\",\"referralCode\":\"ZZZZ9999\"}",null).statusCode());
    }
}
