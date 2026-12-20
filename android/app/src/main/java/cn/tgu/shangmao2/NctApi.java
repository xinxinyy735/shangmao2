package cn.tgu.shangmao2;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.util.Iterator;

/**
 * nct 校园生活服务（宿舍淋浴 / 浴室预约 / 水控 电控 / 海乐洗浴）接口客户端。
 *
 * 接口来自用户提供的 nct-shower-interface-pack：
 *   BASE = https://nct.jsbc.edu.cn
 *   头：Authorization: Bearer <JWT>、Captcha(16位随机HEX)、Signdata = SM3(hex(captcha[8:]+"300248"+captcha[:8]+Custcode)).toUpperCase()
 *   body/query：hostFlag / hostAngent / aliUid + 业务参数
 * 所有业务接口都要 JWT（没有时返回 code=401 "cookie 中的 JWT Token 为空"）。
 */
final class NctApi {

    private NctApi() { }

    static final String BASE = "https://nct.jsbc.edu.cn";
    private static String token = "";
    private static boolean loaded = false;

    private static void ensure(Context c) {
        if (loaded || c == null) return;
        token = c.getApplicationContext().getSharedPreferences("tgu_nct", Context.MODE_PRIVATE)
                .getString("token", "");
        loaded = true;
    }

    static String token(Context c) {
        ensure(c);
        return token;
    }

    /** 允许粘贴整串 "jwt=…; path=/"、"Authorization: Bearer …" 或裸 JWT */
    static String normalizeToken(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        int b = s.indexOf("Bearer ");
        if (b >= 0) s = s.substring(b + 7).trim();
        int j = s.indexOf("jwt=");
        if (j >= 0) {
            String t = s.substring(j + 4);
            int semi = t.indexOf(';');
            if (semi >= 0) t = t.substring(0, semi);
            s = t.trim();
        }
        int k = s.indexOf("eyJ");
        if (k > 0) s = s.substring(k);
        int sp = s.indexOf(' ');
        if (sp > 0) s = s.substring(0, sp);
        return s.trim();
    }

    static void setToken(Context c, String t) {
        ensure(c);
        token = normalizeToken(t);
        if (c != null) {
            c.getApplicationContext().getSharedPreferences("tgu_nct", Context.MODE_PRIVATE)
                    .edit().putString("token", token).apply();
            scheduleRefresh(c);
        }
    }

    private static final int NRQ = 42001;

    /** 每 20 分钟自动续期一次（wakeup 闹钟 → NctRefreshReceiver → refresh_token） */
    static void scheduleRefresh(Context c) {
        try {
            if (c == null) return;
            ensure(c);
            android.app.AlarmManager am = (android.app.AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            android.content.Intent it = new android.content.Intent(c, NctRefreshReceiver.class);
            int flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT;
            if (android.os.Build.VERSION.SDK_INT >= 23) flags |= android.app.PendingIntent.FLAG_IMMUTABLE;
            android.app.PendingIntent pi = android.app.PendingIntent.getBroadcast(c, NRQ, it, flags);
            if (token.isEmpty()) { am.cancel(pi); return; }
            long at = System.currentTimeMillis() + 20 * 60 * 1000L;
            if (android.os.Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi);
            else am.set(android.app.AlarmManager.RTC_WAKEUP, at, pi);
        } catch (Throwable ignored) { }
    }

    // ---------- 签名 ----------

    private static String rnd16() {
        String chars = "0123456789ABCDEF";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 16; i++) sb.append(chars.charAt(r.nextInt(16)));
        return sb.toString();
    }

    private static byte[] hexBytes(String s) {
        if ((s.length() & 1) == 1) s = "0" + s;
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static String hex(byte[] b) {
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString().toUpperCase();
    }

    /** SM3（GM/T 0004-2012），nct 的 Signdata 就是 SM3 摘要的大写 HEX */
    static byte[] sm3(byte[] msg) {
        int[] v = {0x7380166f, 0x4914b2b9, 0x172442d7, 0xda8a0600,
                0xa96f30bc, 0x163138aa, 0xe38dee4d, 0xb0fb0e4e};
        int len = msg.length;
        int padLen = ((len + 8) / 64 + 1) * 64;
        byte[] buf = new byte[padLen];
        System.arraycopy(msg, 0, buf, 0, len);
        buf[len] = (byte) 0x80;
        long bitLen = (long) len * 8;
        for (int i = 0; i < 8; i++) {
            buf[padLen - 1 - i] = (byte) ((bitLen >>> (8 * i)) & 0xff);
        }
        int[] w = new int[68];
        int[] w1 = new int[64];
        for (int off = 0; off < padLen; off += 64) {
            for (int i = 0; i < 16; i++) {
                w[i] = ((buf[off + i * 4] & 0xff) << 24) | ((buf[off + i * 4 + 1] & 0xff) << 16)
                        | ((buf[off + i * 4 + 2] & 0xff) << 8) | (buf[off + i * 4 + 3] & 0xff);
            }
            for (int i = 16; i < 68; i++) {
                int x = w[i - 16] ^ w[i - 9] ^ rotl(w[i - 3], 15);
                w[i] = p1(x) ^ rotl(w[i - 13], 7) ^ w[i - 6];
            }
            for (int i = 0; i < 64; i++) w1[i] = w[i] ^ w[i + 4];
            int a = v[0], b = v[1], c = v[2], d = v[3], e = v[4], f = v[5], g = v[6], h = v[7];
            for (int j = 0; j < 64; j++) {
                int tj = j < 16 ? 0x79cc4519 : 0x7a879d8a;
                int ss1 = rotl((rotl(a, 12) + e + rotl(tj, j % 32)) & 0xffffffff, 7);
                int ss2 = ss1 ^ rotl(a, 12);
                int ff = j < 16 ? (a ^ b ^ c) : ((a & b) | (a & c) | (b & c));
                int gg = j < 16 ? (e ^ f ^ g) : ((e & f) | ((~e) & g));
                int tt1 = (ff + d + ss2 + w1[j]) & 0xffffffff;
                int tt2 = (gg + h + ss1 + w[j]) & 0xffffffff;
                d = c;
                c = rotl(b, 9);
                b = a;
                a = tt1;
                h = g;
                g = rotl(f, 19);
                f = e;
                e = p0(tt2);
            }
            v[0] ^= a; v[1] ^= b; v[2] ^= c; v[3] ^= d;
            v[4] ^= e; v[5] ^= f; v[6] ^= g; v[7] ^= h;
        }
        byte[] out = new byte[32];
        for (int i = 0; i < 8; i++) {
            out[i * 4] = (byte) (v[i] >>> 24);
            out[i * 4 + 1] = (byte) (v[i] >>> 16);
            out[i * 4 + 2] = (byte) (v[i] >>> 8);
            out[i * 4 + 3] = (byte) v[i];
        }
        return out;
    }

    private static int rotl(int x, int n) { return (x << n) | (x >>> (32 - n)); }
    private static int p0(int x) { return x ^ rotl(x, 9) ^ rotl(x, 17); }
    private static int p1(int x) { return x ^ rotl(x, 15) ^ rotl(x, 23); }

    // ---------- HTTP ----------

    private static JSONObject call(Context ctx, String path, String method, JSONObject params) {
        JSONObject out = new JSONObject();
        try {
            ensure(ctx);
            String captcha = rnd16();
            String pre = captcha.substring(8) + "300248" + captcha.substring(0, 8);
            String sign = hex(sm3(hexBytes(pre)));

            JSONObject all = new JSONObject();
            all.put("hostFlag", "weCom");
            all.put("hostAngent", "");
            all.put("aliUid", "");
            if (params != null) {
                Iterator<String> it = params.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    all.put(k, params.opt(k));
                }
            }

            String url = BASE + path;
            String jsonBody = null;
            if ("GET".equalsIgnoreCase(method)) {
                StringBuilder q = new StringBuilder();
                Iterator<String> it = all.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    Object v = all.opt(k);
                    if (v == null || JSONObject.NULL.equals(v)) continue;
                    if (q.length() > 0) q.append('&');
                    q.append(URLEncoder.encode(k, "UTF-8")).append('=')
                            .append(URLEncoder.encode(String.valueOf(v), "UTF-8"));
                }
                if (q.length() > 0) url += "?" + q;
            } else {
                jsonBody = all.toString();
            }

            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("GET".equalsIgnoreCase(method) ? "GET" : "POST");
            c.setConnectTimeout(12000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Captcha", captcha);
            c.setRequestProperty("Signdata", sign);
            c.setRequestProperty("dpCode", "");
            if (!token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Accept", "application/json");
            if (jsonBody != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json;charset=UTF-8");
                OutputStream os = c.getOutputStream();
                os.write(jsonBody.getBytes("UTF-8"));
                os.close();
            }
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = "";
            if (in != null) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                text = new String(bo.toByteArray(), "UTF-8");
            }
            c.disconnect();
            try {
                JSONObject res = new JSONObject(text);
                if (res.optInt("code", -1) == 200) {
                    String nt = res.optString("token", "");
                    if (nt.isEmpty()) {
                        JSONObject d = res.optJSONObject("data");
                        if (d != null) nt = d.optString("token", "");
                    }
                    if (!nt.isEmpty()) setToken(ctx, nt);
                }
                return res;
            } catch (Throwable t) {
                out.put("code", -1);
                out.put("msg", "HTTP " + code + "：" + (text.length() > 120 ? text.substring(0, 120) : text));
                return out;
            }
        } catch (Throwable t) {
            try { out.put("code", -2); out.put("msg", "请求失败：" + t); } catch (Throwable ignored) { }
            return out;
        }
    }

    // ---------- 业务接口 ----------

    static JSONObject bathRooms(Context c) { return call(c, "/api/v1/app/base-bath-room", "GET", null); }

    static JSONObject bookTime(Context c, String roomId) {
        JSONObject p = new JSONObject();
        try { p.put("roomId", roomId); } catch (Throwable ignored) { }
        return call(c, "/api/v1/app/base-bath-room/bookTime", "POST", p);
    }

    static JSONObject roomDevList(Context c, String roomId) {
        JSONObject p = new JSONObject();
        try { p.put("roomId", roomId); } catch (Throwable ignored) { }
        return call(c, "/api/v1/app/base-bath-room/getBathRoomDevList", "POST", p);
    }

    static JSONObject applyWaterCode(Context c) {
        return call(c, "/api/v1/app/base-bath-room/applyWaterCode", "POST", null);
    }

    static JSONObject resetCode(Context c) {
        return call(c, "/api/v1/app/base-bath-room/resetCode", "POST", null);
    }

    static JSONObject todayRecord(Context c) {
        return call(c, "/api/v1/app/base-bath-room/todayRecord", "POST", null);
    }

    static JSONObject bathRecords(Context c) {
        JSONObject p = new JSONObject();
        try {
            p.put("queryType", 0);
            p.put("pageSize", 10);
            p.put("pageIndex", 1);
        } catch (Throwable ignored) { }
        return call(c, "/api/v1/app/base-bath-room/allRecord", "POST", p);
    }

    static JSONObject book(Context c, String roomId, String verifyId, String startTime, String endTime, String timeId) {
        JSONObject p = new JSONObject();
        try {
            p.put("roomId", roomId);
            p.put("verifyId", verifyId);
            p.put("startTime", startTime);
            p.put("endTime", endTime);
            p.put("timeId", timeId);
        } catch (Throwable ignored) { }
        return call(c, "/api/v1/app/base-bath-room/book", "POST", p);
    }

    static JSONObject cancelBook(Context c, String bookId) {
        JSONObject p = new JSONObject();
        try { p.put("bookId", bookId); } catch (Throwable ignored) { }
        return call(c, "/api/v1/app/base-bath-room/cancelBook", "POST", p);
    }

    static JSONObject userData(Context c) {
        return call(c, "/api/v1/app/base-user/getUserData", "GET", null);
    }

    static JSONObject refreshToken(Context c) {
        JSONObject p = new JSONObject();
        try { p.put("token", token(c)); } catch (Throwable ignored) { }
        return call(c, "/api/v1/refresh_token", "GET", p);
    }
}
