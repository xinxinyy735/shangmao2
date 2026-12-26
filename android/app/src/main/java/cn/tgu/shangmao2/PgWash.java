package cn.tgu.shangmao2;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 胖乖生活（qiekj）洗衣机状态查询，纯接口。
 * 参考 1.x 版 PgWash.java（Night-stars-1/wash 的签名方式）。
 */
final class PgWash {

    private PgWash() { }

    private static final String BASE = "https://userapi.qiekj.com";
    private static final String APP_SECRET = "nFU9pbG8YQoAe1kFh+E7eyrdlSLglwEJeA0wwHB1j5o=";
    private static final String CHANNEL = "android_app";
    private static final String VERSION = "1.151.1";
    private static final String CATEGORY = "wash";
    private static final String UA =
            "QEUser/" + VERSION + " (com.qiekj.user; build:402; Android 13; userChannel:android_app; version:"
                    + VERSION + ") OkHttp/4.12.0";
    private static final String LAT = "39.903179";
    private static final String LNG = "116.397755";

    private static String token = "guest";

    static void setToken(String t) {
        if (t != null && !t.trim().isEmpty()) token = t.trim();
    }

    static void loadToken(android.content.Context ctx) {
        try {
            String t = ctx.getSharedPreferences("tgu_pg", android.content.Context.MODE_PRIVATE).getString("token", "");
            if (t != null && !t.trim().isEmpty()) token = t.trim();
        } catch (Throwable ignored) { }
    }

    static void saveToken(android.content.Context ctx, String t) {
        if (t == null) return;
        token = t.trim();
        try {
            ctx.getSharedPreferences("tgu_pg", android.content.Context.MODE_PRIVATE)
                    .edit().putString("token", token).apply();
        } catch (Throwable ignored) { }
    }

    static boolean loggedIn() {
        return token != null && !token.trim().isEmpty() && !"guest".equals(token.trim());
    }

    static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static JSONObject call(String path, Map<String, String> fields) throws Exception {
        String ts = String.valueOf(System.currentTimeMillis());
        String sign = sha256("appSecret=" + APP_SECRET + "&channel=" + CHANNEL
                + "&timestamp=" + ts + "&token=" + token + "&version=" + VERSION + "&" + path);

        StringBuilder body = new StringBuilder();
        boolean hasToken = false;
        if (fields != null) {
            for (Map.Entry<String, String> e : fields.entrySet()) {
                if (body.length() > 0) body.append('&');
                if ("token".equals(e.getKey())) hasToken = true;
                body.append(URLEncoder.encode(e.getKey(), "UTF-8")).append('=')
                        .append(URLEncoder.encode(e.getValue() == null ? "" : e.getValue(), "UTF-8"));
            }
        }
        if (!hasToken) {
            if (body.length() > 0) body.append('&');
            body.append("token=").append(URLEncoder.encode(token, "UTF-8"));
        }
        byte[] bytes = body.toString().getBytes("UTF-8");

        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(12000);
        c.setReadTimeout(20000);
        c.setDoOutput(true);
        c.setRequestProperty("Authorization", token);
        c.setRequestProperty("Version", VERSION);
        c.setRequestProperty("channel", CHANNEL);
        c.setRequestProperty("timestamp", ts);
        c.setRequestProperty("sign", sign);
        c.setRequestProperty("phoneBrand", "Xiaomi");
        c.setRequestProperty("deviceId", "tgu-" + Math.abs((token + path).hashCode()));
        c.setRequestProperty("imei", "tgu-imei");
        c.setRequestProperty("categoryCode", CATEGORY);
        c.setRequestProperty("lat", LAT);
        c.setRequestProperty("lng", LNG);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=UTF-8");
        c.setFixedLengthStreamingMode(bytes.length);
        OutputStream os = c.getOutputStream();
        os.write(bytes);
        os.close();
        InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
        if (in == null) return null;
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        c.disconnect();
        String text = new String(bo.toByteArray(), "UTF-8");
        try {
            return new JSONObject(text);
        } catch (Throwable t) {
            return null;
        }
    }

    static String normalizeCode(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        int i = s.indexOf("NQT=");
        if (i >= 0) {
            String t = s.substring(i + 4);
            int amp = t.indexOf('&');
            if (amp >= 0) t = t.substring(0, amp);
            return t;
        }
        i = s.indexOf("SN=");
        if (i >= 0) {
            String t = s.substring(i + 3);
            int amp = t.indexOf('&');
            if (amp >= 0) t = t.substring(0, amp);
            return t;
        }
        return s;
    }

    static JSONObject sendCode(String phone) {
        JSONObject out = new JSONObject();
        try {
            Map<String, String> f = new LinkedHashMap<>();
            f.put("phone", phone);
            f.put("template", "1");
            JSONObject r = call("/common/sms/sendCode", f);
            boolean ok = r != null && r.optInt("code", -1) == 0;
            out.put("ok", ok);
            out.put("msg", r == null ? "没返回" : r.optString("msg", ok ? "已发送" : "发送失败"));
        } catch (Throwable t) {
            try { out.put("ok", false); out.put("msg", "发送失败：" + t); } catch (Throwable ignored) { }
        }
        return out;
    }

    static JSONObject login(String phone, String verify) {
        JSONObject out = new JSONObject();
        try {
            Map<String, String> f = new LinkedHashMap<>();
            f.put("channel", CHANNEL);
            f.put("phone", phone);
            f.put("verify", verify);
            JSONObject r = call("/user/reg", f);
            JSONObject d = r == null ? null : r.optJSONObject("data");
            String tok = d == null ? "" : d.optString("token", "");
            if (r != null && r.optInt("code", -1) == 0 && !tok.isEmpty()) {
                setToken(tok);
                out.put("ok", true);
                out.put("msg", "登录成功");
                out.put("token", tok);
            } else {
                out.put("ok", false);
                out.put("msg", r == null ? "没返回" : r.optString("msg", "登录失败"));
            }
        } catch (Throwable t) {
            try { out.put("ok", false); out.put("msg", "登录失败：" + t); } catch (Throwable ignored) { }
        }
        return out;
    }

    static WashOrderState detail(String number, String goods) {
        return detail(number,goods,false);
    }
    static WashOrderState detail(String number, String goods, boolean byNumber) {
        if(number.isEmpty()) return null;
        try {
            Map<String,String> f=new LinkedHashMap<>();
            f.put(byNumber?"orderNo":"orderId",number);
            JSONObject r=call("/order/detail",f);
            if(r==null || r.optInt("code",-1)!=0) return null;
            return WashOrderState.parse(r.optJSONObject("data"),number,goods,System.currentTimeMillis());
        } catch(Exception ignored){return null;}
    }

    private static WashOrderState runningOrder(String goods,String name) {
        try {
            Map<String,String> f=new LinkedHashMap<>();
            f.put("page","1"); f.put("pageSize","10"); f.put("orderStatus","");
            JSONObject r=call("/order/list",f);
            if(r==null || r.optInt("code",-1)!=0) return null;
            JSONObject data=r.optJSONObject("data");
            JSONArray rows=data==null?r.optJSONArray("data"):data.optJSONArray("items");
            if(rows==null) return null;
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.optJSONObject(i);
                if(!"2".equals(WashOrderState.text(row,"orderStatus")))continue;
                WashOrderState linked=WashOrderState.parse(row,"",goods,System.currentTimeMillis());
                if(linked==null && (name.isEmpty() || !name.equals(WashOrderState.text(row,"machineName"))))continue;
                String id=WashOrderState.text(row,"id");
                if(id.isEmpty()) id=WashOrderState.text(row,"orderId");
                if(id.isEmpty()) id=WashOrderState.text(row,"orderNo");
                WashOrderState d=detail(id,goods);
                if(d!=null && "2".equals(d.status) && (linked!=null || d.hasDevice))return d;
                if(linked!=null)return linked;
            }
        } catch(Exception ignored){}
        return null;
    }

    static JSONObject details(String goodsId, JSONObject sd) { return details(goodsId,sd,""); }
    static JSONObject details(String goodsId, JSONObject sd, String orderID) {
        JSONObject out = new JSONObject();
        try {
            Map<String,String> fields = new LinkedHashMap<>();
            fields.put("goodsId", goodsId);
            JSONObject reply = call("/goods/normal/details", fields);
            JSONObject dd = reply == null ? null : reply.optJSONObject("data");
            if (dd == null || dd.length() == 0 || reply.optInt("code", -1) != 0)
                throw new IllegalStateException();
            String errCode = dd.optString("deviceErrorCode", "");
            out.put("measured",System.currentTimeMillis());
            double minutes = dd.optDouble("remainTime",0);
            if(minutes<=0 && sd!=null) minutes=sd.optDouble("remainTime",0);
            int remain = minutes > 0 && minutes <= 1440 ? (int)Math.ceil(minutes) : 0;
            String kind;
            if ((errCode.isEmpty() || "0".equals(errCode)) && remain == 0) kind = "idle";
            else if ("2".equals(errCode) || remain > 0) kind = "running";
            else if ("7".equals(errCode)) kind = "reserved";
            else if ("4111".equals(errCode)) kind = "disabled";
            else if ("4204".equals(errCode) || "99".equals(errCode)) kind = "offline";
            else if ("-100".equals(errCode) || "4000".equals(errCode)
                    || "4107".equals(errCode) || "5023".equals(errCode)) kind = "fault";
            else kind = "unknown";

            out.put("ok", true);
            out.put("goodsId", goodsId);
            out.put("name", dd.optString("name", ""));
            out.put("orgName", dd.optString("orgName", ""));
            out.put("orgId", dd.optString("orgId", sd == null ? "" : sd.optString("orgId", "")));
            out.put("category", sd == null ? "" : sd.optString("categoryName", "洗衣机"));
            out.put("status", kind);
            out.put("remain", remain);
            out.put("tel", dd.optString("tel", ""));
            out.put("errMsg", dd.optString("deviceErrorMsg", ""));
            WashOrderState order=!orderID.isEmpty()?detail(orderID,goodsId):
                    "running".equals(kind)?runningOrder(goodsId,WashOrderState.text(dd,"name")):null;
            if(order!=null){
                out.put("orderNo",order.id);
                long end=order.estimatedEnd(remain,out.optLong("measured"));
                if(end>0)out.put("end",end);
                // An absent remainTime is unknown, even when the order reports completion.
                kind=order.resolveStatus(kind,dd.optDouble("remainTime",Double.NaN)==0);
            }
            if(!orderID.isEmpty() && "idle".equals(kind))kind="verifying";
            out.put("status",kind);
        } catch (Exception e) {
            try { out.put("ok", false).put("msg", "暂时无法获取设备状态，请刷新重试"); }
            catch (Exception ignored) {}
        }
        return out;
    }

    static JSONObject query(String raw) {
        JSONObject out = new JSONObject();
        try {
            String code = normalizeCode(raw);
            if (code.isEmpty()) {
                out.put("ok", false);
                out.put("msg", "先扫码或粘贴机器码");
                return out;
            }
            Map<String, String> f1 = new LinkedHashMap<>();
            f1.put("NQT", code);
            JSONObject scan = call("/goods/scan/v2", f1);
            if (scan == null) { out.put("ok", false); out.put("msg", "扫码接口没返回"); return out; }
            if (scan.optInt("code", -1) != 0) {
                out.put("ok", false);
                out.put("msg", scan.optString("msg", "扫码失败"));
                return out;
            }
            JSONObject sd = scan.optJSONObject("data");
            String goodsId = sd == null ? "" : sd.optString("id", "");
            if (goodsId.isEmpty()) {
                out.put("ok", false);
                out.put("msg", "这台机器没绑定商家");
                return out;
            }
            out = details(goodsId, sd);
            if (!"idle".equals(out.optString("status"))) return out;
            Map<String, String> f3 = new LinkedHashMap<>();
            f3.put("goodsId", goodsId);
            JSONObject sku = call("/goods/normal/skus", f3);
            JSONArray skus = sku == null ? null : sku.optJSONArray("data");
            out.put("skus", skus == null ? new JSONArray() : skus);
        } catch (Throwable t) {
            try { out.put("ok", false); out.put("msg", "查询失败：" + t); } catch (Throwable ignored) { }
        }
        return out;
    }

    // ---------- 下单 / 支付 / 订单 ----------

    static JSONObject createTrade(android.content.Context ctx, String goodsId, String skuId, String orgId) {
        JSONObject out = new JSONObject();
        try {
            String promotions = "[{\"assetId\":\"0\",\"oldPromotionId\":\"3482\",\"orgId\":\"" + orgId
                    + "\",\"promotionId\":\"0\",\"promotionType\":\"4\"}]";
            String items = "[{\"amount\":\"1\",\"goodsId\":\"" + goodsId + "\",\"num\":\"1\",\"skuId\":\""
                    + skuId + "\",\"soldType\":\"1\"}]";
            Map<String, String> f = new LinkedHashMap<>();
            f.put("promotions", promotions);
            f.put("items", items);
            JSONObject r = call("/trade/create", f);
            boolean ok = r != null && r.optInt("code", -1) == 0;
            out.put("ok", ok);
            out.put("msg", r == null ? "没返回" : r.optString("msg", ok ? "下单成功" : "下单失败"));
            if (ok) {
                JSONObject d = r.optJSONObject("data");
                String number=WashOrderState.paymentNumber(d);
                out.put("orderId",WashOrderState.text(d,"orderId"));
                if(number.isEmpty())out.put("ok",false).put("msg","未收到订单号，请先在胖乖核对订单。");
                else out.put("orderNo",number);
            } else if (r != null) {
                JSONObject d = r.optJSONObject("data");
                if (d != null) out.put("incompleteOrderId", d.optString("incompleteOrderId", ""));
                out.put("code", r.optInt("code", -1));
            }
        } catch (Throwable t) {
            try { out.put("ok", false); out.put("msg", "下单失败：" + t); } catch (Throwable ignored) { }
        }
        return out;
    }

    /** 取支付串：payType 13=支付宝，32=微信，2=钱包 */
    static JSONObject prePay(android.content.Context ctx, String orderNo, int payType,boolean again) {
        JSONObject out = new JSONObject();
        try {
            Map<String, String> f = new LinkedHashMap<>();
            f.put("orderNo", orderNo);
            f.put("payType", String.valueOf(payType));
            f.put("againFlag",again?"1":"0");
            JSONObject r = call("/pay/unify/prePay", f);
            boolean ok = r != null && r.optInt("code", -1) == 0;
            JSONObject d = r == null ? null : r.optJSONObject("data");
            String param = d == null ? "" : d.optString("prepayParam", "");
            out.put("ok", ok);
            out.put("msg", r == null ? "没返回" : r.optString("msg", ok ? "ok" : "取支付串失败"));
            out.put("prepayParam", param);
        } catch (Throwable t) {
            try { out.put("ok", false); out.put("msg", "支付失败：" + t); } catch (Throwable ignored) { }
        }
        return out;
    }

    /** 钱包余额支付（payType 恒为 2） */
    static JSONObject walletPay(android.content.Context ctx, String orderNo) {
        JSONObject out = new JSONObject();
        try {
            Map<String, String> f = new LinkedHashMap<>();
            f.put("orderNo", orderNo);
            f.put("payType", "2");
            JSONObject r = call("/pay/unify/pay", f);
            boolean ok = r != null && r.optInt("code", -1) == 0;
            out.put("ok", ok);
            out.put("msg", r == null ? "没返回" : r.optString("msg", ok ? "支付成功" : "余额支付失败"));
        } catch (Throwable t) {
            try { out.put("ok", false); out.put("msg", "余额支付失败：" + t); } catch (Throwable ignored) { }
        }
        return out;
    }

    static boolean syncPaid(String number,int method){
        try {
            Map<String,String> f=new LinkedHashMap<>();
            f.put("orderNo",number);
            f.put("payType",String.valueOf(method));
            JSONObject r=call("/order/sync",f);
            return r!=null && r.optInt("code",-1)==0;
        }catch(Exception ignored){return false;}
    }

    static JSONObject payStatus(android.content.Context ctx, String orderNo, int payType) {
        JSONObject out = new JSONObject();
        try {
            Map<String, String> f = new LinkedHashMap<>();
            f.put("orderNo", orderNo);
            f.put("payType", String.valueOf(payType));
            JSONObject r = call("/order/pay_status", f);
            String flag=WashOrderState.text(r,"data");
            boolean paid = r!=null && r.optInt("code",-1)==0 && ("true".equalsIgnoreCase(flag)||"1".equals(flag));
            out.put("known",paid || "false".equalsIgnoreCase(flag) || "0".equals(flag));
            out.put("ok", r != null && r.optInt("code", -1) == 0);
            out.put("paid", paid);
            out.put("msg", r == null ? "没返回" : r.optString("msg", paid ? "已支付" : "未支付"));
        } catch (Throwable t) {
            try { out.put("ok", false); out.put("msg", "查询失败：" + t); } catch (Throwable ignored) { }
        }
        return out;
    }
}
