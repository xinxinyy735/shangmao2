package cn.tgu.shangmao2;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 学校 (江苏商贸职业学院) 融合门户接口层：纯 HTTP，不用 WebView / HTML 页面。
 *
 * 流程：CAS 登录（AES-128-CBC 加密密码）→ WebVPN 会话 → ehall SSO → 门户 JSON → 教务 jsxsd，
 * 与 H5 版 jsbc-client.mjs 同一套接口（见 docs/live-api-map.md）。
 */
final class PortalApi {

    static final String CLIENT = "https://client.casb.jsbc.edu.cn:5443";
    static final String CAS = "/https/webvpnf632aa79d797ca3e26392ad110ba91c1c5f45d96500c642f102d02b1dfa601fc";
    static final String PORTAL = "/https/webvpn867ff80c6a833af6ffd471764b0d4b7872725ffd1d963947cbdf8b64505b2832";
    static final String JXS = "/https/webvpn9adfeeb952e8d7c3a6ee625ba0dd528b6a598f17a6f60bec01d57a751c95dbdf";
    static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final PortalApi INSTANCE = new PortalApi();
    static PortalApi get() { return INSTANCE; }

    private final Map<String, String> jar = new LinkedHashMap<>();
    private boolean loggedIn = false;
    private boolean jsxsd = false;

    static final class Resp {
        int status;
        String text = "";
        final Map<String, String> headers = new LinkedHashMap<>();
        String header(String k) { return headers.get(k.toLowerCase()); }
    }

    private String cookieHeader() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : jar.entrySet()) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private void store(Resp r) {
        String sc = r.headers.get("set-cookie");
        if (sc == null) return;
        for (String line : sc.split("\u0001")) {
            String pair = line.split(";")[0];
            int i = pair.indexOf('=');
            if (i > 0) jar.put(pair.substring(0, i).trim(), pair.substring(i + 1).trim());
        }
    }

    Resp raq(String url, String method, Map<String, String> headers, String body) throws Exception {
        return requestBytes(url,method,headers,body == null ? null : body.getBytes("UTF-8"));
    }

    private Resp requestBytes(String url,String method,Map<String,String> headers,byte[] body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(15000);
        c.setReadTimeout(25000);
        c.setRequestMethod(method == null ? "GET" : method);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
        if (!jar.isEmpty()) c.setRequestProperty("Cookie", cookieHeader());
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        }
        if (body != null && !"GET".equals(method)) {
            c.setDoOutput(true);
            if (url.contains("/ssbxapp/modules/repairApply/repairApplyAdd.do") ||
                    url.contains("/ssbxapp/modules/wybx/upload.do")) c.setFixedLengthStreamingMode(body.length);
            OutputStream os = c.getOutputStream();
            os.write(body);
            os.close();
        }
        Resp r = new Resp();
        r.status = c.getResponseCode();
        Map<String, List<String>> hf = c.getHeaderFields();
        if (hf != null) {
            Map<String, List<String>> lower = new LinkedHashMap<>();
            for (Map.Entry<String, List<String>> e : hf.entrySet()) {
                if (e.getKey() == null) continue;
                String k = e.getKey().toLowerCase();
                List<String> cur = lower.get(k);
                if (cur == null) { cur = new ArrayList<>(); lower.put(k, cur); }
                cur.addAll(e.getValue());
            }
            for (Map.Entry<String, List<String>> e : lower.entrySet()) {
                StringBuilder sb = new StringBuilder();
                for (String v : e.getValue()) {
                    if (sb.length() > 0) sb.append('\u0001');
                    sb.append(v);
                }
                r.headers.put(e.getKey(), sb.toString());
            }
        }
        InputStream in = r.status >= 400 ? c.getErrorStream() : c.getInputStream();
        r.text = readAll(in);
        c.disconnect();
        store(r);
        return r;
    }

    private static String readAll(InputStream in) {
        if (in == null) return "";
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return new String(bo.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    private String rewrite(String u) {
        try {
            URL x = new URL(u);
            String host = x.getHost();
            String prefix = null;
            if ("authserver.jsbc.edu.cn".equals(host)) prefix = CAS;
            else if ("jwglqz.jsbc.edu.cn".equals(host)) prefix = JXS;
            else if ("ehall.jsbc.edu.cn".equals(host)) prefix = PORTAL;
            if (prefix == null) return u;
            String path = x.getPath();
            String q = x.getQuery();
            return CLIENT + prefix + path + (q == null ? "" : "?" + q);
        } catch (Throwable t) {
            return u;
        }
    }

    private Resp follow(String url, String method, Map<String, String> headers, String body, int max) throws Exception {
        Resp r = raq(url, method, headers, body);
        for (int i = 0; i < max; i++) {
            store(r);
            String loc = r.headers.get("location");
            int s = r.status;
            if (loc == null || !(s == 301 || s == 302 || s == 303 || s == 307 || s == 308)) break;
            String next;
            try { next = rewrite(new URL(new URL(url), loc).toString()); } catch (Throwable t) { next = rewrite(loc); }
            Map<String, String> h = new LinkedHashMap<>();
            if (headers != null) {
                for (Map.Entry<String, String> e : headers.entrySet()) {
                    if ("Content-Type".equalsIgnoreCase(e.getKey()) || "Content-Length".equalsIgnoreCase(e.getKey())) continue;
                    h.put(e.getKey(), e.getValue());
                }
            }
            url = next; method = "GET"; headers = h; body = null;
            r = raq(url, method, headers, body);
        }
        return r;
    }

    private static String pick(String html, String re) {
        Matcher m = Pattern.compile(re).matcher(html);
        return m.find() ? m.group(1) : "";
    }

    static String encryptPassword(String salt, String pwd) throws Exception {
        String chars = "ABCDEFGHJKMNPQRSTWXYZabcdefhijkmnprstwxyz2345678";
        java.util.Random rnd = new java.util.Random(System.nanoTime());
        StringBuilder iv = new StringBuilder();
        for (int i = 0; i < 16; i++) iv.append(chars.charAt(rnd.nextInt(chars.length())));
        StringBuilder pre = new StringBuilder();
        for (int i = 0; i < 64; i++) pre.append(chars.charAt(rnd.nextInt(chars.length())));
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.ENCRYPT_MODE,
                new SecretKeySpec(salt.getBytes("UTF-8"), "AES"),
                new IvParameterSpec(iv.toString().getBytes("UTF-8")));
        byte[] out = c.doFinal((pre.toString() + pwd).getBytes("UTF-8"));
        return android.util.Base64.encodeToString(out, android.util.Base64.NO_WRAP);
    }

    /** 纯 HTTP 登录：CAS → WebVPN → ehall SSO。成功后返回 /getLoginUser 的 data。 */
    JSONObject login(String user, String pass) throws Exception {
        jar.clear();
        jsxsd = false;
        String casUrl = CLIENT + CAS + "/authserver/login?service=" + URLEncoder.encode(CLIENT + "/enlink/api/client/callback/cas", "UTF-8");
        Resp first = follow(casUrl, "GET", null, null, 20);
        String html = first.text == null ? "" : first.text;
        String execution = pick(html, "name=\"execution\"[^>]*value=\"([^\"]*)\"");
        String lt = pick(html, "name=\"lt\"[^>]*value=\"([^\"]*)\"");
        String salt = pick(html, "id=\"pwdEncryptSalt\"[^>]*value=\"([^\"]+)\"");
        if (salt.isEmpty() || execution.isEmpty()) throw new Exception("CAS 登录页解析失败");
        String enc = encryptPassword(salt, pass);
        String body = "username=" + URLEncoder.encode(user, "UTF-8")
                + "&password=" + URLEncoder.encode(enc, "UTF-8")
                + "&captcha=&_eventId=submit&cllt=userNameLogin&lt=" + URLEncoder.encode(lt, "UTF-8")
                + "&execution=" + URLEncoder.encode(execution, "UTF-8") + "&rmShown=1";
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/x-www-form-urlencoded");
        h.put("Referer", casUrl);
        h.put("Origin", CLIENT);
        follow(casUrl, "POST", h, body, 20);
        follow(CLIENT + CAS + "/authserver/login?service=" + URLEncoder.encode("https://ehall.jsbc.edu.cn/login", "UTF-8"), "GET", null, null, 20);
        JSONObject me = portalJson("/getLoginUser", null, "GET", null);
        loggedIn = true;
        Log.i("PortalApi", "login ok len=" + me.length());
        return me;
    }

    JSONObject portalJson(String path, Map<String, String> query, String method, String body) throws Exception {
        StringBuilder qs = new StringBuilder();
        if (query != null) {
            for (Map.Entry<String, String> e : query.entrySet()) {
                qs.append(URLEncoder.encode(e.getKey(), "UTF-8")).append('=').append(URLEncoder.encode(e.getValue(), "UTF-8")).append('&');
            }
        }
        qs.append("enlink-vpn");
        String p = path.startsWith("/") ? path.substring(1) : path;
        String url = CLIENT + PORTAL + "/" + p + "?" + qs;
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Accept", "application/json, text/plain, */*");
        h.put("X-Requested-With", "XMLHttpRequest");
        h.put("localeLang", "zh_CN");
        h.put("Referer", CLIENT + PORTAL + "/index.html");
        if (body != null) h.put("Content-Type", "application/json");
        Resp r = raq(url, method == null ? "GET" : method, h, body);
        try { return new JSONObject(r.text); } catch (Throwable t) { return new JSONObject(); }
    }

    void ensureJsxsd() throws Exception {
        if (jsxsd) return;
        String target = "/xskb/xskb_list.do";
        Resp sso = follow(CLIENT + JXS + "/jsxsd/sso.jsp?jumpUrl=" + URLEncoder.encode(target, "UTF-8"), "GET", null, null, 20);
        String html = sso.text == null ? "" : sso.text;
        String svc = pick(html, "window\\.location\\.href\\s*=\\s*'([^']+)'");
        if (!svc.isEmpty()) {
            String svcParam = "";
            try {
                URL u = new URL(svc);
                String q = u.getQuery();
                if (q != null) {
                    for (String kv : q.split("&")) {
                        if (kv.startsWith("service=")) svcParam = URLEncoder.encode(java.net.URLDecoder.decode(kv.substring(8), "UTF-8"), "UTF-8");
                    }
                }
            } catch (Throwable ignored) { }
            if (!svcParam.isEmpty()) {
                follow(CLIENT + CAS + "/authserver/login?service=" + svcParam, "GET", null, null, 20);
            }
        }
        jsxsd = true;
        Log.i("PortalApi", "jsxsd sso done svc=" + svc.length());
    }

    String timetableHtml(String term) throws Exception {
        ensureJsxsd();
        String form = "xnxq01id=" + URLEncoder.encode(term, "UTF-8")
                + "&zc=&kbjcmsid=A86BE84C51154F1A871A5D3E80EF2AB2&sfFD=1&wkbkc=1";
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/x-www-form-urlencoded");
        h.put("Referer", CLIENT + JXS + "/jsxsd/framework/xsMainV.htmlx?jumpUrl=/xskb/xskb_list.do");
        h.put("Origin", CLIENT);
        Resp r = raq(CLIENT + JXS + "/jsxsd/xskb/xskb_list.do", "POST", h, form);
        String out = r.text == null ? "" : r.text;
        Log.i("PortalApi", "timetable status=" + r.status + " len=" + out.length() + " hasTable=" + out.contains("id=\"timetable\""));
        return out;
    }


    /** 教务成绩列表 HTML（jsxsd cjcx_list，页面内 iframe 用的同一个地址） */
    String gradesHtml(String term) throws Exception {
        ensureJsxsd();
        String url = CLIENT + JXS + "/jsxsd/kscj/cjcx_list?kksj="
                + URLEncoder.encode(term == null ? "" : term, "UTF-8") + "&zylx=0";
        Resp r = raq(url, "GET", null, null);
        String out = r.text == null ? "" : r.text;
        Log.i("PortalApi", "grades status=" + r.status + " len=" + out.length());
        return out;
    }

    /** 解析成绩表：按表头定位 课程名称 / 成绩 / 学分 / 绩点 列 */
    JSONArray parseGrades(String html) {
        JSONArray out = new JSONArray();
        if (html == null) return out;
        String[] rows = html.split("<tr");
        int iName = -1, iScore = -1, iCredit = -1, iGp = -1, iTerm = -1;
        for (String row : rows) {
            if (row.indexOf("<th") < 0 && row.indexOf("<td") < 0) continue;
            java.util.List<String> cells = new ArrayList<>();
            Matcher m = Pattern.compile("<t[dh][^>]*>(.*?)</t[dh]>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(row);
            while (m.find()) cells.add(m.group(1).replaceAll("<[^>]+>", "").replace("&nbsp;", " ").trim());
            if (cells.size() < 3) continue;
            if (iName < 0 && cells.contains("课程名称")) {
                for (int i = 0; i < cells.size(); i++) {
                    String t = cells.get(i);
                    if (t.contains("课程名称")) iName = i;
                    else if (t.contains("成绩")) iScore = i;
                    else if (t.contains("学分")) iCredit = i;
                    else if (t.contains("绩点")) iGp = i;
                    else if (t.contains("开课学期") || t.contains("学年学期")) iTerm = i;
                }
                continue;
            }
            if (iName < 0 || iName >= cells.size()) continue;
            String name = cells.get(iName);
            if (name.isEmpty() || name.contains("未查询到数据")) continue;
            double score = 0;
            String sv = iScore >= 0 && iScore < cells.size() ? cells.get(iScore) : "";
            try { score = Double.parseDouble(sv.replaceAll("[^0-9.]", "")); } catch (Throwable ignored) { }
            double credit = 0;
            try {
                if (iCredit >= 0 && iCredit < cells.size()) credit = Double.parseDouble(cells.get(iCredit).replaceAll("[^0-9.]", ""));
            } catch (Throwable ignored) { }
            JSONObject o = new JSONObject();
            try {
                o.put("name", name);
                o.put("score", score);
                o.put("credit", credit);
                if (iTerm >= 0 && iTerm < cells.size()) o.put("term", cells.get(iTerm));
                out.put(o);
            } catch (Throwable ignored) { }
        }
        Log.i("PortalApi", "parseGrades count=" + out.length());
        return out;
    }


    // ---------- 一卡通（校园e卡 / onecard） ----------

    static final String ONE = "/http/webvpn84ef69015eaa70f26c6848fef65ad0483e6a97292b9be52f7900d322e9bbe7c5";
    private String oneToken = "";

    private String oneMap(String u) {
        try {
            URL x = new URL(u);
            String q = x.getQuery() == null ? "" : "?" + x.getQuery();
            if ("authserver.jsbc.edu.cn".equals(x.getHost())) return CLIENT + CAS + x.getPath() + q;
            if ("onecard.jsbc.edu.cn".equals(x.getHost())) return CLIENT + ONE + x.getPath() + q;
            return u;
        } catch (Throwable t) { return u; }
    }

    String oneLogin() throws Exception {
        String url = CLIENT + ONE + "/berserker-auth/cas/login/wisedu";
        String ticket = "";
        for (int i = 0; i < 20; i++) {
            Resp r = raq(url, "GET", null, null);
            store(r);
            String loc = r.headers.get("location");
            if (loc == null || !redir(r.status)) break;
            String next = oneMap(absUrl(url, loc));
            int ti = next.indexOf("ticket=");
            if (ti >= 0) {
                int end = next.indexOf('&', ti);
                ticket = end > 0 ? next.substring(ti + 7, end) : next.substring(ti + 7);
            }
            url = next;
        }
        String body = "username=" + ticket + "&password=" + ticket
                + "&grant_type=password&scope=all&loginFrom=h5&logintype=sso&device_token=h5&synAccessSource=h5";
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/x-www-form-urlencoded");
        h.put("Authorization", "Basic bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm06bW9iaWxlX3NlcnZpY2VfcGxhdGZvcm1fc2VjcmV0");
        h.put("synAccessSource", "h5");
        Resp tr = raq(CLIENT + ONE + "/berserker-auth/oauth/token?enlink-vpn", "POST", h, body);
        JSONObject j = new JSONObject(tr.text == null ? "{}" : tr.text);
        oneToken = j.optString("access_token", "");
        Log.i("PortalApi", "onecard ticket=" + ticket.length() + " token=" + oneToken.length());
        return oneToken;
    }

    JSONObject oneGet(String path) throws Exception {
        if (oneToken.isEmpty()) oneLogin();
        Map<String, String> h = new LinkedHashMap<>();
        h.put("synjones-auth", "bearer " + oneToken);
        h.put("synAccessSource", "h5");
        h.put("X-Requested-With", "XMLHttpRequest");
        Resp r = raq(CLIENT + ONE + path, "GET", h, null);
        try { return new JSONObject(r.text == null ? "{}" : r.text); } catch (Throwable t) { return new JSONObject(); }
    }

    /** 一卡通付款码（20 位动态码）: batchGetBarCodeGet */
    JSONObject oneBarcode(String account, String payacc, String paytype) throws Exception {
        return oneGet("/berserker-app/ykt/tsm/batchGetBarCodeGet?account=" + account
                + "&payacc=" + payacc + "&paytype=" + paytype + "&synAccessSource=h5&enlink-vpn");
    }

    // ---------- 一卡通充值（卡片充值 feeitemid=410） ----------

    static final String CHARGE_SECRET = "0osTIhce7uPvDKHz6aa67bhCukaKoYl4";
    static final String CHARGE_APPID = "56321";

    private static String chargeSign(Map<String, String> params) throws Exception {
        List<String> keys = new ArrayList<>(params.keySet());
        java.util.Collections.sort(keys);
        StringBuilder raw = new StringBuilder();
        for (String k : keys) {
            if ("SIGN".equals(k) || "SECRET_KEY".equals(k)) continue;
            String v = params.get(k);
            if (v == null || v.isEmpty()) continue;
            raw.append(k).append('=').append(v).append('&');
        }
        raw.append("SECRET_KEY=").append(CHARGE_SECRET);
        java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(raw.toString().getBytes("UTF-8"));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) hex.append(String.format("%02X", b));
        return hex.toString();
    }

    private static Map<String, String> chargeSigned(Map<String, String> params) throws Exception {
        Map<String, String> p = new LinkedHashMap<>(params);
        p.put("APP_ID", CHARGE_APPID);
        p.put("TIMESTAMP", new java.text.SimpleDateFormat("yyyyMMddHHmmss", java.util.Locale.US).format(new java.util.Date()));
        p.put("SIGN_TYPE", "SHA256");
        String chars = "abcdefghijklmnopqrstuvwxyz0123456789";
        java.util.Random rnd = new java.util.Random();
        StringBuilder nonce = new StringBuilder();
        for (int i = 0; i < 32; i++) nonce.append(chars.charAt(rnd.nextInt(chars.length())));
        p.put("NONCE", nonce.toString());
        p.put("SIGN", chargeSign(p));
        return p;
    }

    private static String chargeFormEncode(Map<String, String> params) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (sb.length() > 0) sb.append('&');
            sb.append(URLEncoder.encode(e.getKey(), "UTF-8")).append('=')
              .append(URLEncoder.encode(e.getValue() == null ? "" : e.getValue(), "UTF-8"));
        }
        return sb.toString();
    }

    private Resp chargePost(String path, boolean vpnQuery, Map<String, String> params) throws Exception {
        if (oneToken.isEmpty()) oneLogin();
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        h.put("X-Requested-With", "XMLHttpRequest");
        h.put("synAccessSource", "h5");
        if (!oneToken.isEmpty()) h.put("synjones-auth", "bearer " + oneToken);
        String url = CLIENT + ONE + path + (vpnQuery ? "?enlink-vpn" : "");
        Resp r = raq(url, "POST", h, chargeFormEncode(chargeSigned(params)));
        if (r.status == 401) {
            oneToken = "";
            oneLogin();
            h.put("synjones-auth", "bearer " + oneToken);
            r = raq(url, "POST", h, chargeFormEncode(chargeSigned(params)));
        }
        return r;
    }

    /** 充值项目（金额档位 layout / appid chargeunit） */
    JSONObject oneFeeitem() throws Exception {
        return oneGet("/charge/feeitem/singleFeeitem?feeitemid=410&synAccessSource=h5&enlink-vpn");
    }

    /** 充值下单（yktcard=校园卡账号），返回 orderid（从 302 Location 解析） */
    String oneChargeOrder(String yktcard, int amount, String appid) throws Exception {
        if (oneToken.isEmpty()) oneLogin();
        Map<String, String> p = new LinkedHashMap<>();
        p.put("feeitemid", "410");
        p.put("appid", appid == null || appid.isEmpty() ? CHARGE_APPID : appid);
        p.put("tranamt", String.valueOf(amount));
        p.put("source", "app");
        p.put("yktcard", yktcard);
        p.put("synAccessSource", "h5");
        p.put("abstracts", "{\"type\":\"recharge\"}");
        p.put("synjones-auth", "bearer " + oneToken);
        Resp r = chargePost("/charge/order/thirdOrder", false, p);
        String loc = r.headers.get("location");
        String orderid = "";
        if (loc != null) {
            int i = loc.indexOf("orderid=");
            if (i >= 0) {
                String rest = loc.substring(i + 8);
                int amp = rest.indexOf('&');
                orderid = amp >= 0 ? rest.substring(0, amp) : rest;
            }
        }
        if (orderid.isEmpty()) {
            String msg = "";
            try { msg = new JSONObject(r.text == null ? "{}" : r.text).optString("msg", ""); } catch (Throwable ignored) { }
            throw new Exception(msg.isEmpty() ? "创建充值订单失败（HTTP " + r.status + "）" : msg);
        }
        return orderid;
    }

    JSONObject onePayInfo(String orderid) throws Exception {
        return oneGet("/charge/pay/getpayinfo?orderid=" + orderid + "&userAgent=h5&synAccessSource=h5&enlink-vpn");
    }

    /** 从微信 paysubmit 表单的 action 取 prepay_id / package / ct / sign，拼 weixin://wap/pay 深链 */
    static String weixinPayLink(String paysubmit) {
        if (paysubmit == null) return "";
        try {
            int a = paysubmit.indexOf("action=\"");
            if (a < 0) return "";
            int s = a + 8;
            int e = paysubmit.indexOf('"', s);
            if (e < 0) return "";
            String action = paysubmit.substring(s, e).replace("&amp;", "&");
            int qi = action.indexOf('?');
            if (qi < 0) return "";
            Map<String, String> q = new LinkedHashMap<>();
            for (String kv : action.substring(qi + 1).split("&")) {
                int eq = kv.indexOf('=');
                if (eq <= 0) continue;
                String k = java.net.URLDecoder.decode(kv.substring(0, eq), "UTF-8");
                if (!q.containsKey(k)) q.put(k, java.net.URLDecoder.decode(kv.substring(eq + 1), "UTF-8"));
            }
            String prepay = q.containsKey("prepay_id") ? q.get("prepay_id") : "";
            String pkg = q.containsKey("package") ? q.get("package") : "";
            String ct = q.containsKey("ct") ? q.get("ct") : "";
            String sign = q.containsKey("sign") ? q.get("sign") : "";
            if (prepay.isEmpty() || pkg.isEmpty() || ct.isEmpty() || sign.isEmpty()) return "";
            return "weixin://wap/pay?prepayid%3D" + URLEncoder.encode(prepay, "UTF-8")
                    + "&package=" + URLEncoder.encode(pkg, "UTF-8")
                    + "&noncestr=" + URLEncoder.encode(ct, "UTF-8")
                    + "&sign=" + URLEncoder.encode(sign, "UTF-8");
        } catch (Throwable t) { return ""; }
    }

    /**
     * 微信 H5 支付深链：checkmweb 页面会用自己重新生成的 sign 拼 weixin://wap/pay（与表单 action 的 sign 不同），
     * 直接用 action 的 sign 会被微信报「签名验证失败」。所以带校方 Referer POST 表单拿页面，从页面里提取深链；
     * 失败再退回用 action 拼（旧逻辑）。
     */
    String weixinPayFromPage(String paysubmit, String referer) {
        try {
            String action = "";
            int a = paysubmit == null ? -1 : paysubmit.indexOf("action=\"");
            if (a >= 0) {
                int s = a + 8;
                int e = paysubmit.indexOf('"', s);
                if (e > s) action = paysubmit.substring(s, e).replace("&amp;", "&");
            }
            if (!action.isEmpty()) {
                Map<String, String> h = new LinkedHashMap<>();
                h.put("Content-Type", "application/x-www-form-urlencoded");
                h.put("Referer", referer);
                h.put("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1");
                Resp r = raq(action, "POST", h, "=");
                String page = r.text == null ? "" : r.text;
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("weixin://wap/pay\\?[^\"'<>\\s]+").matcher(page);
                if (m.find()) return m.group().replace("&amp;", "&");
            }
        } catch (Throwable ignored) { }
        return weixinPayLink(paysubmit);
    }

    JSONObject oneBladePay(String orderid, String payid, String paytype) throws Exception {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("opAppId", "");
        p.put("paytypeid", payid);
        p.put("paytype", paytype == null || paytype.isEmpty() ? "CAMPUSCARD" : paytype);
        p.put("paystep", "2");
        p.put("orderid", orderid);
        p.put("redirect_url", "shangmao2://pay/result");
        p.put("userAgent", "h5");
        p.put("synAccessSource", "h5");
        Resp r = chargePost("/blade-pay/pay", true, p);
        try { return new JSONObject(r.text == null ? "{}" : r.text); } catch (Throwable t) { return new JSONObject(); }
    }

    /** 一卡通：最近消费 + 当月收支 */
    JSONObject onecardSummary(String monthFrom, String monthTo) throws Exception {
        JSONObject out = new JSONObject();
        JSONObject t = oneGet("/berserker-search/search/personal/turnover?size=8&current=1&synAccessSource=h5&enlink-vpn");
        JSONObject d = t.optJSONObject("data");
        JSONArray recs = d != null ? d.optJSONArray("records") : null;
        out.put("records", recs == null ? new JSONArray() : recs);
        JSONObject c = oneGet("/berserker-search/statistics/turnover/count?timeFrom=" + monthFrom
                + "&timeTo=" + monthTo + "&synAccessSource=h5&enlink-vpn");
        JSONObject cd = c.optJSONObject("data");
        if (cd != null) { out.put("income", cd.optDouble("income", 0)); out.put("expenses", cd.optDouble("expenses", 0)); }
        Log.i("PortalApi", "onecard records=" + (recs == null ? 0 : recs.length()));
        return out;
    }
    // ---------- 学工系统（xgxt）：宿舍卫生 ----------

    static final String XG = "/http/webvpn18c9366900fb94dc98ad5699dfc67f7769020123467be77462482dcb1f5ca4bb";
    private String xgApp = "";

    private static boolean redir(int s) { return s == 301 || s == 302 || s == 303 || s == 307 || s == 308; }

    private static String absUrl(String base, String loc) {
        try { return new URL(new URL(base), loc).toString(); } catch (Throwable t) { return loc; }
    }

    String xgLogin(String app) throws Exception {
        String svc = "http://xgxt.jsbc.edu.cn/xsfw/sys/" + app + "/*default/index.do";
        String casUrl = CLIENT + CAS + "/authserver/login?service=" + URLEncoder.encode(svc, "UTF-8");
        Resp r = raq(casUrl, "GET", null, null);
        int g = 0;
        while (redir(r.status) && g++ < 12) {
            store(r);
            String loc = r.headers.get("location");
            if (loc == null) break;
            String next = absUrl(casUrl, loc);
            int i = next.indexOf("xgxt.jsbc.edu.cn");
            if (i >= 0) next = CLIENT + XG + next.substring(i + "xgxt.jsbc.edu.cn".length());
            r = raq(next, "GET", null, null);
        }
        raq(CLIENT + "/webvpn/getcookie?domain=xgxt.jsbc.edu.cn", "POST", null, "");
        Resp sc = raq(CLIENT + "/webvpn/setcookie?domain=xgxt.jsbc.edu.cn&value=EMAP_LANG%3Dzh%3Bpath%3D%2Fxsfw%2F", "POST", null, "");
        try {
            JSONArray arr = new JSONArray(sc.text == null ? "[]" : sc.text);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && !o.optString("key").isEmpty()) jar.put(o.optString("key"), o.optString("value"));
            }
        } catch (Throwable ignored) { }
        xgApp = app;
        Log.i("PortalApi", "xgLogin " + app + " page=" + (r.text == null ? 0 : r.text.length()));
        return r.text == null ? "" : r.text;
    }

    JSONObject xgPost(String path, String body) throws Exception {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        h.put("X-Requested-With", "XMLHttpRequest");
        h.put("Accept", "application/json, text/javascript, */*; q=0.01");
        h.put("Origin", CLIENT);
        h.put("Referer", CLIENT + XG + "/xsfw/sys/" + xgApp + "/*default/index.do");
        Resp r = raq(CLIENT + XG + path, "POST", h, body == null ? "" : body);
        try { return new JSONObject(r.text == null ? "{}" : r.text); } catch (Throwable t) { return new JSONObject(); }
    }

    /** 宿舍卫生学生查询（xgxt sswsapp）: POST dorm_health_student/sswsxs_sswsxsbg.do */
    JSONArray dormList(int page, int size) throws Exception {
        if (!"sswsapp".equals(xgApp)) xgLogin("sswsapp");
        xgPost("/xsfw/sys/funauthapp/api/changeAppRole/sswsapp/ba18bbd2153f4a698f3095d95daa9043.do?enlink-vpn", "");
        xgPost("/xsfw/sys/swpubapp/indexmenu/getAppConfig.do?appId=4606888687682093&appName=sswsapp&enlink-vpn", "");
        JSONObject j = xgPost("/xsfw/sys/sswsapp/modules/dorm_health_student/sswsxs_sswsxsbg.do?enlink-vpn",
                "pageSize=" + size + "&pageNumber=" + page);
        JSONObject d = j.optJSONObject("datas");
        JSONObject m = d != null ? d.optJSONObject("sswsxs_sswsxsbg") : null;
        JSONArray rows = m != null ? m.optJSONArray("rows") : null;
        Log.i("PortalApi", "dormList rows=" + (rows == null ? 0 : rows.length()));
        if (rows == null) throw new Exception("宿舍卫生接口响应格式异常");
        return rows;
    }

    /** 我的报修（xgxt ssbxapp）: POST bxjl/bxjlcxbg.do BXR=学号 */
    void prepareRepair() throws Exception {
        if (!"ssbxapp".equals(xgApp)) xgLogin("ssbxapp");
        xgPost("/xsfw/sys/funauthapp/api/changeAppRole/ssbxapp/ba18bbd2153f4a698f3095d95daa9043.do?enlink-vpn", "");
        xgPost("/xsfw/sys/swpubapp/indexmenu/getAppConfig.do?appId=4800608052951664&appName=ssbxapp&enlink-vpn", "");
        xgPost("/xsfw/sys/swpubapp/userinfo/setXgCommonAppRole.do?enlink-vpn",
                "requestParamStr={\"ROLEID\":\"ba18bbd2153f4a698f3095d95daa9043\"}");
    }

    /** 报修照片上传：学工 emap 组件 cache-upload 链路（原来的 modules/wybx/upload.do 会 403）。
     *  1) POST /xsfw/sys/emapcomponent/file/uploadTempFile/{scope}/{token}.do（multipart，字段 files[]）
     *  2) POST /xsfw/sys/emapcomponent/file/saveAttachment/{scope}/{token}.do（attachmentParam JSON，orderMap 为顺序）
     *  返回 token（scope + "1"），就是表单 GZTP 字段的值。 */
    String uploadRepair(List<byte[]> pictures, String reference) throws Exception {
        if (pictures == null || pictures.isEmpty()) return "";
        String scope = java.util.UUID.randomUUID().toString().replace("-", "").toLowerCase(java.util.Locale.ROOT)
                + new java.util.Random().nextInt(100);
        String token = scope + "1";
        String base = CLIENT + XG + "/xsfw/sys/emapcomponent/file/";
        String referer = CLIENT + XG + "/xsfw/sys/ssbxapp/*default/index.do";
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < pictures.size(); i++) {
            String boundary = "----WebKitFormBoundary" + java.util.UUID.randomUUID().toString().replace("-", "");
            Map<String, String> fields = new LinkedHashMap<>();
            fields.put("scope", scope);
            fields.put("fileToken", token);
            fields.put("size", "0");
            fields.put("type", "jpg,jpeg,png");
            fields.put("storeId", "file");
            fields.put("isSingle", "0");
            fields.put("fileName", "repair" + i + ".jpg");
            byte[] body = emapMultipart(fields, "files[]", "repair" + i + ".jpg", "image/jpeg",
                    pictures.get(i), boundary);
            Map<String, String> h = new LinkedHashMap<>();
            h.put("Referer", referer);
            h.put("Origin", CLIENT);
            h.put("X-Requested-With", "XMLHttpRequest");
            h.put("Content-Type", "multipart/form-data; boundary=" + boundary);
            Resp r = requestBytes(base + "uploadTempFile/" + scope + "/" + token + ".do?enlink-vpn", "POST", h, body);
            if (r.status < 200 || r.status >= 300) return "";
            JSONObject json = new JSONObject(r.text == null ? "{}" : r.text);
            if (!json.optBoolean("success", false)) return "";
            String id = json.optString("id", "");
            if (id.isEmpty()) return "";
            ids.add(id);
        }
        JSONObject orderMap = new JSONObject();
        for (int i = 0; i < ids.size(); i++) orderMap.put(ids.get(i), i + 1);
        JSONObject attachment = new JSONObject();
        attachment.put("storeId", "file");
        attachment.put("scope", scope);
        attachment.put("fileToken", token);
        attachment.put("params", new JSONObject());
        attachment.put("orderMap", orderMap);
        String form = "attachmentParam=" + URLEncoder.encode(attachment.toString(), "UTF-8")
                + "&fileToken=" + URLEncoder.encode(token, "UTF-8")
                + "&scope=" + URLEncoder.encode(scope, "UTF-8");
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        h.put("X-Requested-With", "XMLHttpRequest");
        h.put("Accept", "application/json, text/javascript, */*; q=0.01");
        h.put("Origin", CLIENT);
        h.put("Referer", referer);
        Resp saved = raq(base + "saveAttachment/" + scope + "/" + token + ".do?enlink-vpn", "POST", h, form);
        if (saved.status < 200 || saved.status >= 300) return "";
        JSONObject s = new JSONObject(saved.text == null ? "{}" : saved.text);
        if (!s.optBoolean("success", false)) return "";
        return token;
    }

    private static byte[] emapMultipart(Map<String, String> fields, String fieldName, String filename,
                                        String mime, byte[] data, String boundary) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (Map.Entry<String, String> e : fields.entrySet()) {
            out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + e.getKey()
                    + "\"\r\n\r\n" + e.getValue() + "\r\n").getBytes("UTF-8"));
        }
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + fieldName
                + "\"; filename=\"" + filename + "\"\r\nContent-Type: " + mime + "\r\n\r\n").getBytes("UTF-8"));
        out.write(data);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes("UTF-8"));
        return out.toByteArray();
    }

    JSONArray repairList(String userId) throws Exception {
        prepareRepair();
        JSONObject j = xgPost("/xsfw/sys/ssbxapp/modules/bxjl/bxjlcxbg.do?enlink-vpn",
                "BXR=" + URLEncoder.encode(userId, "UTF-8") + "&pageSize=12&pageNumber=1");
        JSONObject d = j.optJSONObject("datas");
        JSONObject m = d != null ? d.optJSONObject("bxjlcxbg") : null;
        JSONArray rows = m != null ? m.optJSONArray("rows") : null;
        if (rows == null) throw new Exception("报修进度响应格式异常");
        return rows;
    }
    /** 解析教务课表 HTML（table#timetable）成 H5 同款 courses JSON 数组（对齐 extract.js parseZhengfang）。 */
    private static String ttStrip(String s) {
        if (s == null) return "";
        String t = s.replaceAll("<[^>]+>", " ");
        t = t.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">");
        return t.replaceAll("\\s+", " ").trim();
    }

    private static int ttDayOf(String s) {
        if (s == null) return 0;
        Matcher m = Pattern.compile("(?:星期|周)([一二三四五六日天])").matcher(s);
        if (!m.find()) return 0;
        char ch = m.group(1).charAt(0);
        if (ch == '天') ch = '日';
        int idx = "一二三四五六日".indexOf(ch);
        return idx + 1;
    }

    private static int[] ttPair(String s) {
        if (s == null) return null;
        Matcher m = Pattern.compile("(\\d{1,2})\\s*[-~－—]\\s*(\\d{1,2})").matcher(s);
        if (!m.find()) return null;
        int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2));
        if (a <= 0) return null;
        return new int[]{a, Math.max(a, b)};
    }

    private static int[] ttJieci(String wk) {
        if (wk == null) return null;
        Matcher m = Pattern.compile("\\[([0-9\\-]+)\\s*节\\]").matcher(wk);
        if (m.find()) {
            String[] ns = m.group(1).split("-");
            try {
                int a = Integer.parseInt(ns[0]), b = Integer.parseInt(ns[ns.length - 1]);
                if (a > 0) return new int[]{a, Math.max(a, b)};
            } catch (Throwable ignored) { }
        }
        Matcher m2 = Pattern.compile("(\\d{1,2}(?:\\s*[-~]\\s*\\d{1,2})+)\\s*节").matcher(wk);
        if (m2.find()) {
            int[] r = ttPair(m2.group(1));
            if (r != null) return r;
        }
        return null;
    }

    private static String ttAttr(String attrs, String key) {
        Matcher m = Pattern.compile(key + "=[\"']([^\"']*)[\"']").matcher(attrs);
        return m.find() ? m.group(1) : "";
    }

    JSONArray parseTimetable(String html) {
        JSONArray out = new JSONArray();
        if (html == null) return out;
        int ti = html.indexOf("id=\"timetable\"");
        if (ti < 0) ti = html.indexOf("id='timetable'");
        if (ti < 0) return out;
        int tEnd = html.indexOf("</table>", ti);
        if (tEnd < 0) tEnd = html.length();
        String table = html.substring(ti, tEnd);
        String[] rows = table.split("<tr");

        Map<Integer, Integer> dayCol = new LinkedHashMap<>();
        int headerRow = -1;
        for (int i = 0; i < Math.min(3, rows.length); i++) {
            String[] cs = rows[i].split("(?i)<t[hd]\\b[^>]*>");
            Map<Integer, Integer> map = new LinkedHashMap<>();
            for (int c = 1; c < cs.length; c++) {
                int d = ttDayOf(ttStrip(cs[c]));
                if (d > 0) map.put(c - 1, d);
            }
            if (map.size() >= 3) { dayCol = map; headerRow = i; break; }
        }
        if (headerRow < 0) return out;

        java.util.Set<String> seen = new java.util.HashSet<>();
        // Keep the old api0... IDs for existing notes. Append recovered variants separately.
        java.util.Set<String> legacySlots = new java.util.HashSet<>();
        JSONArray variants = new JSONArray();
        int lastStart = 0, lastEnd = 0;
        for (int r = headerRow + 1; r < rows.length; r++) {
            String row = rows[r];
            if (row.indexOf("<td") < 0) continue;
            String[] parts = row.split("(?i)<t[hd]\\b[^>]*>", -1);
            if (parts.length < 2) continue;
            String[] td = java.util.Arrays.copyOfRange(parts, 1, parts.length);
            String first = ttStrip(td[0]);
            int[] pr = ttPair(first);
            if (pr != null) { lastStart = pr[0]; lastEnd = pr[1]; }
            else if (first.matches("\\d{1,2}")) {
                int v = Integer.parseInt(first);
                lastStart = v; lastEnd = v;
            }
            int rowStart = lastStart, rowEnd = lastEnd;

            for (int j = 0; j < td.length; j++) {
                Integer dayI = dayCol.get(j);
                int day = dayI == null ? 0 : dayI;
                if (day <= 0) continue;
                String cell = td[j];

                List<int[]> pairs = new ArrayList<>();
                Matcher pm = Pattern.compile("(\\d{1,2}(?:\\s*[-~－—]\\s*\\d{1,2})+)\\s*节").matcher(ttStrip(cell));
                while (pm.find()) { int[] rr = ttPair(pm.group(1)); if (rr != null) pairs.add(rr); }

                List<String> blocks = new ArrayList<>();
                int bp = 0;
                while (true) {
                    int p1 = cell.indexOf("class=\"kbcontent\"", bp);
                    int p2 = cell.indexOf("class='kbcontent'", bp);
                    int p = -1;
                    if (p1 >= 0 && p2 >= 0) p = Math.min(p1, p2);
                    else if (p1 >= 0) p = p1;
                    else p = p2;
                    if (p < 0) break;
                    int open = cell.indexOf('>', p);
                    if (open < 0) break;
                    int start = open + 1, depth = 1, pos = start, end = cell.length();
                    while (pos < cell.length()) {
                        int nd = cell.indexOf("<div", pos);
                        int cd = cell.indexOf("</div>", pos);
                        if (cd < 0) break;
                        if (nd >= 0 && nd < cd) { depth++; pos = nd + 4; }
                        else { depth--; pos = cd + 6; if (depth == 0) { end = cd; break; } }
                    }
                    blocks.add(cell.substring(start, Math.min(end, cell.length())));
                    bp = p + 13;
                }
                boolean fallback = false;
                if (blocks.isEmpty()) {
                    int p1 = cell.indexOf("class=\"kbcontent1\"");
                    if (p1 >= 0) {
                        int open = cell.indexOf('>', p1);
                        if (open > 0) {
                            blocks.add(cell.substring(open + 1));
                            fallback = true;
                        }
                    }
                }
                int got = 0;
                for (int b = 0; b < blocks.size(); b++) {
                    String blk = blocks.get(b);
                    String[] segs = blk.split("-{6,}");
                    for (int si = 0; si < segs.length; si++) {
                    String segHtml = segs[si];
                    String name = "", teacher = "", wk = "", room = "", jxlmc = "";
                    Matcher fm = Pattern.compile("<font([^>]*)>([^<]*)</font>").matcher(segHtml);
                    while (fm.find()) {
                        String attrs = fm.group(1);
                        String val = ttStrip(fm.group(2));
                        if (val.isEmpty()) continue;
                        String title = ttAttr(attrs, "title").trim();
                        String nm = ttAttr(attrs, "name").trim();
                        if (title.startsWith("教师") || title.startsWith("老师")) { if (teacher.isEmpty()) teacher = val; continue; }
                        if (title.contains("周次")) { if (wk.isEmpty()) wk = val; continue; }
                        if (title.startsWith("教室")) { if (room.isEmpty()) room = val; continue; }
                        if (title.startsWith("教学楼") || "jxlmc".equals(nm)) { if (jxlmc.isEmpty()) jxlmc = val; continue; }
                        if (!title.isEmpty()) continue;
                        if (!nm.isEmpty() && !"jxlmc".equals(nm)) continue;
                        if (val.matches("^[（(]?\\s*(讲课|实验|上机|学时|理论).*")) continue;
                        if (name.isEmpty() && val.length() <= 30) name = val;
                    }
                    name = name.replaceAll("\\s+", " ").trim();
                    if (name.isEmpty()) continue;
                    if (name.matches("^(通知单|班级|备注|讲课|实验|上机).*")) continue;
                    name = name.replaceAll("\\s*[（(]\\s*\\d+\\s*[）)]\\s*$", "").trim();
                    if (name.isEmpty()) continue;

                    wk = wk.replace('（','(').replace('）',')').replace('，',',');
                    int[] jr = ttJieci(wk);
                    int[] fp = (jr != null) ? jr : (pairs.isEmpty() ? new int[]{rowStart, rowEnd}
                            : pairs.get(Math.min(b, pairs.size() - 1)));
                    int start = fp[0], end = fp[1];
                    if (start <= 0) continue;
                    if (end < start) end = start;

                    String room2 = room.isEmpty() ? jxlmc : room;
                    JSONArray ranges = new JSONArray();
                    Matcher wm = Pattern.compile("([0-9,\\-]+)\\s*\\(周\\)").matcher(wk);
                    if (wm.find()) {
                        for (String seg : wm.group(1).split(",")) {
                            String[] p2 = seg.split("-");
                            try {
                                JSONArray rr = new JSONArray();
                                rr.put(Integer.parseInt(p2[0]));
                                rr.put(Integer.parseInt(p2.length > 1 ? p2[1] : p2[0]));
                                ranges.put(rr);
                            } catch (Throwable ignored) { }
                        }
                    }
                    String slot = name + "|" + day + "|" + start + "|" + teacher;
                    String key = slot + "|" + end + "|" + room2 + "|" + ranges.toString();
                    if (seen.contains(key)) continue;
                    seen.add(key);
                    JSONObject c = new JSONObject();
                    try {
                        boolean primary = legacySlots.add(slot);
                        c.put("id", primary ? "api" + out.length() : "apiExtra" + variants.length());
                        c.put("name", name);
                        c.put("teacher", teacher);
                        c.put("room", room2);
                        c.put("day", day);
                        c.put("start", start);
                        c.put("end", end);
                        c.put("ranges", ranges);
                        JSONArray w = new JSONArray();
                        if (ranges.length() > 0) { w.put(ranges.getJSONArray(0).getInt(0)); w.put(ranges.getJSONArray(ranges.length() - 1).getInt(1)); }
                        else { w.put(1); w.put(18); }
                        c.put("weeks", w);
                        if (primary) out.put(c); else variants.put(c);
                    } catch (Throwable ignored) { }
                    got++;
                    }
                }
                if (got == 0 && fallback) { /* nothing */ }
            }
        }
        for (int i = 0; i < variants.length(); i++) out.put(variants.optJSONObject(i));
        Log.i("PortalApi", "parseTimetable courses=" + out.length());
        return out;
    }
}
