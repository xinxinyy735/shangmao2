package cn.tgu.shangmao2;

import org.json.JSONObject;
import java.io.*;
import java.net.*;
import javax.net.ssl.HttpsURLConnection;
import java.security.cert.Certificate;
import java.nio.charset.StandardCharsets;

public class StudyAITest {
    private static FakeConnection last;
    private static int status=200;
    private static final class FakeConnection extends HttpsURLConnection {
        final ByteArrayOutputStream body=new ByteArrayOutputStream();
        boolean closed;
        FakeConnection(URL url){super(url);}
        public void connect(){}
        public void disconnect(){closed=true;}
        public boolean usingProxy(){return false;}
        public String getCipherSuite(){return null;}
        public Certificate[] getLocalCertificates(){return null;}
        public Certificate[] getServerCertificates(){return null;}
        public OutputStream getOutputStream(){return body;}
        public int getResponseCode(){return status;}
        public InputStream getInputStream(){
            return new ByteArrayInputStream("{\"choices\":[{\"message\":{\"content\":\"解析\"}}]}".getBytes(StandardCharsets.UTF_8));
        }
    }
    private static void check(boolean ok) { if(!ok)throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        for(String address:new String[]{"https://example.org","https://example.org/v1/","https://example.org/v1/chat/completions"}){
            StudyAI config=new StudyAI(address,"demo","dummy-token");
            check(config.valid());
            check(config.endpoint().toString().equals("https://example.org/v1/chat/completions"));
            check(StudyAI.read(config.encode()).model.equals("demo"));
            String json=new String(config.payload("题目\nA 选项"),StandardCharsets.UTF_8);
            check(!json.contains("dummy-token"));
            JSONObject body=new JSONObject(json);
            check(body.getJSONArray("messages").getJSONObject(1).getString("content").equals("题目\nA 选项"));
        }
        for(String url:new String[]{"http://example.org","https://a@b.com","https://example.org?k=1","https://example.org#key"}){
            check(!new StudyAI(url,"demo","dummy-token").valid());
        }
        check(StudyAI.parse("{\"choices\":[{\"message\":{\"content\":\"解析\"}}]}").equals("解析"));
        try { StudyAI.parse("{\"choices\":[]}");throw new AssertionError(); } catch(Exception expected){}
        URL.setURLStreamHandlerFactory(protocol->"https".equals(protocol)?new URLStreamHandler(){
            @Override protected URLConnection openConnection(URL url){
                return last=new FakeConnection(url);
            }
        }:null);
        StudyAI ai=new StudyAI("https://example.org/custom","demo","dummy-token");
        check(ai.ask("题目").equals("解析"));
        check(last.getURL().getPath().equals("/custom/chat/completions"));
        check(last.closed && !last.getInstanceFollowRedirects() && !last.getUseCaches());
        check("POST".equals(last.getRequestMethod()));
        check("Bearer dummy-token".equals(last.getRequestProperty("Authorization")));
        check(last.body.toString("UTF-8").contains("题目"));
        status=302;
        check(ai.ask("题目").contains("302"));
        status=401;
        check(ai.ask("题目").contains("授权失败"));
        status=429;
        check(ai.ask("题目").contains("调用受限"));
        System.out.println("StudyAI endpoints, payload, mock HTTPS requests and responses passed");
    }
}