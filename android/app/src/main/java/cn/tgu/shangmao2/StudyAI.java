package cn.tgu.shangmao2;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

final class StudyAI {
    static final String INVALID="请填写 HTTPS 接口地址、模型名和 API Key。地址不能含用户名、查询参数或片段。";
    final String address, model, key;
    private volatile HttpsURLConnection active;
    private volatile boolean cancelled;

    StudyAI(String address,String model,String key) {
        this.address=address.trim();
        this.model=model.trim();
        this.key=key.trim();
    }

    static StudyAI read(String raw) {
        try {
            JSONObject o=new JSONObject(raw);
            return new StudyAI(o.getString("address"),o.getString("model"),o.getString("key"));
        } catch (Exception e) { return new StudyAI("","",""); }
    }

    String encode() throws Exception {
        return new JSONObject().put("address",address).put("model",model).put("key",key).toString();
    }

    URL endpoint() {
        try {
            URI url=new URI(address);
            if (!"https".equalsIgnoreCase(url.getScheme()) || url.getHost()==null || url.getUserInfo()!=null
                    || url.getQuery()!=null || url.getFragment()!=null || url.getPort()==0 || url.getPort()>65535) return null;
            String value=address.replaceAll("/+$","");
            if (url.getPath().replace("/","").isEmpty()) value+="/v1";
            if (!value.endsWith("/chat/completions")) value+="/chat/completions";
            return new URL(value);
        } catch (Exception ignored) { return null; }
    }

    boolean valid() {
        return endpoint()!=null && !model.isEmpty() && key.matches("[!-~]+");
    }

    byte[] payload(String input) throws Exception {
        String question=input.trim();
        if (question.isEmpty() || question.length()>12000) throw new IllegalArgumentException("请输入题目和选项，最多 12000 个字符。");
        JSONArray messages=new JSONArray()
                .put(new JSONObject().put("role","system").put("content","你是学习辅导老师。用中文给出参考答案和分步解析，选择题逐项说明。信息不完整时说明缺少的条件，不要编造。"))
                .put(new JSONObject().put("role","user").put("content",question));
        return new JSONObject().put("model",model).put("stream",false).put("messages",messages)
                .toString().getBytes(StandardCharsets.UTF_8);
    }

    static String parse(String json) throws Exception {
        Object value=new JSONObject(json).getJSONArray("choices").getJSONObject(0).getJSONObject("message").get("content");
        if (!(value instanceof String) || value.toString().trim().isEmpty()) throw new IOException();
        return (String)value;
    }

    void cancel() {
        cancelled=true;
        HttpsURLConnection c=active;
        if(c!=null)new Thread(c::disconnect).start();
    }

    String ask(String input) {
        if(!valid()) return INVALID;
        try {
            byte[] body=payload(input);
            HttpsURLConnection c=(HttpsURLConnection)endpoint().openConnection();
            active=c;
            if(cancelled) return "";
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(60000);
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type","application/json; charset=UTF-8");
            c.setRequestProperty("Authorization","Bearer "+key);
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(body.length);
            try(OutputStream os=c.getOutputStream()) { os.write(body); }
            int status=c.getResponseCode();
            if(status==401 || status==403) return "授权失败，请检查密钥与模型权限。";
            if(status==429) return "调用受限，请检查账户额度或稍后再试。";
            if(status<200 || status>=300) return "模型服务返回 HTTP "+status+"，请检查接口地址与模型。";
            try(InputStream in=c.getInputStream(); ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                byte[] block=new byte[8192];
                int n;
                while((n=in.read(block))!=-1) {
                    if(cancelled) return "";
                    if(bytes.size()+n>4*1024*1024) return "响应太长，请缩短题目后重试。";
                    bytes.write(block,0,n);
                }
                try { return parse(bytes.toString("UTF-8")); }
                catch(Exception invalid) { return "模型未返回文本，请检查 Chat Completions 兼容性。"; }
            }
        } catch(Exception e) { return "连接失败，请检查网络和接口地址后重试。"; }
        finally { if(active!=null) active.disconnect(); active=null; }
    }
}