package cn.tgu.shangmao2;

import android.content.Context;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.X509EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 「向开发者报告问题」：把设备信息 + 账号状态 + 运行日志 + 崩溃日志打成加密文件。
 *
 * 安全模型：**只放公钥**。App 端用 RSA-2048 公钥加密，私钥不在安装包里，
 * 所以这个包本身解不开任何一份报告——只有开发者手上的 TguDecrypt.exe 能解。
 *
 * 文件格式（TguReport v2）：
 *   magic  "TGURPT2"      8 字节
 *   rsaLen 2 字节（大端） RSA 密文长度
 *   rsa                    RSA/PKCS#1 v1.5 加密的 32 字节 AES 密钥
 *   iv     16 字节
 *   mac    32 字节        HMAC-SHA256(iv||ciphertext)，密钥 = SHA256(aesKey||"mac")
 *   ct                    AES-256-CBC / PKCS7 的正文
 */
final class Report {

    private static final String MAGIC = "TGURPT2";

    /** 开发者公钥（对应私钥只在 tools/decrypt 的 exe 里） */
    private static final String PUB_B64 =
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAuGmbPd1P/6OmEYUO1OLCjN6B0nlRnZ8CzQlI10D7x0GZ"
            + "4e5yNruIf2MHjjA+eQcbNNhxs2K1hqY6mmkXZeR/sdQh4kvL+gPG4TbVpqmg3hGC19lG2Z8etQ9Mwq6CVT1zAX"
            + "9h0asylYcvMpWUQ/ItXQt6bbHcotOFaUtycqQAMHIgRXzICuK1FPim1ekKPpxvLzBYubG+aVbjmM7s5Q5O2avjR"
            + "/4tqgrkETDqn8Oqd8dq/i2zA/jJwtiSAmq/Qe7XvGSddRoI7Sl5j9It7+qKluylzfcbAoukH1Q6A08g1I/WwVqdi"
            + "8a95V4MF4pju0YmIsHoZt/Swe9rZ6lPEcNobQIDAQAB";

    private Report() { }

    static File build(Context ctx, String h5State) {
        try {
            byte[] plain = collect(ctx, h5State).getBytes("UTF-8");

            SecureRandom rnd = new SecureRandom();
            byte[] aesKey = new byte[32];
            byte[] iv = new byte[16];
            rnd.nextBytes(aesKey);
            rnd.nextBytes(iv);

            Cipher aes = Cipher.getInstance("AES/CBC/PKCS5Padding");
            aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new IvParameterSpec(iv));
            byte[] ct = aes.doFinal(plain);

            byte[] macKey = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(concat(aesKey, "mac".getBytes("UTF-8")));
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(macKey, "HmacSHA256"));
            mac.update(iv);
            mac.update(ct);
            byte[] tag = mac.doFinal();

            PublicKey pub = KeyFactory.getInstance("RSA").generatePublic(
                    new X509EncodedKeySpec(Base64.decode(PUB_B64, Base64.DEFAULT)));
            Cipher rsa = Cipher.getInstance("RSA/ECB/PKCS1Padding");
            rsa.init(Cipher.ENCRYPT_MODE, pub);
            byte[] rsaCt = rsa.doFinal(aesKey);
            if (rsaCt.length > 65535) return null;

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(MAGIC.getBytes("UTF-8"));
            out.write((rsaCt.length >> 8) & 0xFF);
            out.write(rsaCt.length & 0xFF);
            out.write(rsaCt);
            out.write(iv);
            out.write(tag);
            out.write(ct);

            File dir = Storage.reportDir(ctx);
            if (!dir.exists()) dir.mkdirs();
            String name = "report-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA)
                    .format(new Date()) + ".tgu";
            File f = new File(dir, name);
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(out.toByteArray());
            fos.close();
            return f;
        } catch (Throwable t) {
            android.util.Log.w("tgu", "report build failed: " + t);
            return null;
        }
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] r = new byte[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    private static String collect(Context ctx, String h5State) {
        JSONObject o = new JSONObject();
        try {
            o.put("kind", "tgu-report");
            o.put("version", 2);
            o.put("time", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date()));
            o.put("timezone", java.util.TimeZone.getDefault().getID());

            String verName = "";
            long verCode = 0;
            try {
                android.content.pm.PackageInfo pi = ctx.getPackageManager()
                        .getPackageInfo(ctx.getPackageName(), 0);
                verName = pi.versionName;
                verCode = android.os.Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            } catch (Throwable ignored) { }
            o.put("package", ctx.getPackageName());
            o.put("versionName", verName);
            o.put("versionCode", verCode);

            o.put("manufacturer", android.os.Build.MANUFACTURER);
            o.put("model", android.os.Build.MODEL);
            o.put("androidRelease", android.os.Build.VERSION.RELEASE);
            o.put("sdk", android.os.Build.VERSION.SDK_INT);
            android.util.DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
            o.put("screen", dm.widthPixels + "x" + dm.heightPixels + "@" + dm.density);
            o.put("locale", Locale.getDefault().toString());

            boolean exempt = false;
            try {
                android.os.PowerManager pm =
                        (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                exempt = pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
            } catch (Throwable ignored) { }
            o.put("batteryExempt", exempt);

            // 账号数据（报告只有开发者能解，所以带上真实账号便于复现登录问题）
            JSONObject acc = new JSONObject();
            acc.put("portalUser", Creds.user(ctx, Creds.PORTAL));
            acc.put("portalPass", Creds.pass(ctx, Creds.PORTAL));
            acc.put("cxUser", Creds.user(ctx, Creds.CX));
            acc.put("cxPass", Creds.pass(ctx, Creds.CX));
            o.put("account", acc);

            JSONObject app = new JSONObject();
            android.content.SharedPreferences sp = ctx.getSharedPreferences("tgu", Context.MODE_PRIVATE);
            app.put("nick", sp.getString("nick_name", ""));
            app.put("welcomeDone", sp.getBoolean("welcome_done", false));
            app.put("customLogo", LogoStore.has(ctx));
            o.put("app", app);

            if (h5State != null && !h5State.isEmpty()) {
                try { o.put("h5", new JSONObject(h5State)); }
                catch (Throwable t) { o.put("h5Raw", h5State.length() > 6000 ? h5State.substring(0, 6000) : h5State); }
            }

            // 运行日志（保留 3 天）+ 崩溃日志
            o.put("runLogs", RunLog.dump(ctx, 3));
            o.put("crash", crashTail(ctx));
        } catch (Throwable t) {
            try { o.put("collectError", String.valueOf(t)); } catch (Throwable ignored) { }
        }
        return o.toString();
    }

    /** 崩溃日志：/Yxin助手/日志存放/crash-*.log 全部带上（最多 32KB） */
    private static String crashTail(Context ctx) {
        StringBuilder sb = new StringBuilder();
        try {
            File dir = Storage.logDir(ctx);
            File[] fs = dir.listFiles();
            if (fs == null) return "";
            java.util.Arrays.sort(fs, new java.util.Comparator<File>() {
                @Override
                public int compare(File a, File b) { return a.getName().compareTo(b.getName()); }
            });
            for (File f : fs) {
                if (!f.getName().startsWith("crash-")) continue;
                sb.append("===== ").append(f.getName()).append(" =====\n");
                sb.append(readTail(f, 32768 - Math.min(sb.length(), 30000)));
                if (sb.length() > 32000) break;
            }
        } catch (Throwable t) {
            return sb.toString();
        }
        return sb.toString();
    }

    private static String readTail(File f, int max) {
        try {
            if (max <= 0) return "";
            java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "r");
            long len = raf.length();
            long from = Math.max(0, len - max);
            raf.seek(from);
            byte[] buf = new byte[(int) (len - from)];
            raf.readFully(buf);
            raf.close();
            return new String(buf, "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }
}
