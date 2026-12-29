package cn.tgu.shangmao2;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Handler;
import android.os.Bundle;
import android.os.IBinder;
import android.text.InputType;
import android.util.Base64;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import javax.crypto.Cipher;
import javax.crypto.spec.*;

final class CampusHub {
    private static final String SCHOOL = "https://fdm.jsbc.edu.cn/wec-counselor-leave-new-apps/stu/";
    private final Activity activity;
    private final SharedPreferences prefs;
    private final Handler handler = new Handler(android.os.Looper.getMainLooper());
    private boolean active, fetching;
    private AlertDialog showing;
    CampusHub(Activity a) {
        activity = a;
        prefs = a.getSharedPreferences("campus", Context.MODE_PRIVATE);
    }
    private final Runnable tick = new Runnable() {
        public void run() {
            if (!active) return;
            fetch(false);
            handler.postDelayed(this,60000);
        }
    };
    void resume() { active = true; handler.removeCallbacks(tick); handler.postDelayed(tick,1500); }
    void pause() { active = false; handler.removeCallbacks(tick); }
    private void toast(String s) { Toast.makeText(activity,s,Toast.LENGTH_LONG).show(); }
    private void open(String url) {
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))); }
        catch (Exception e) { toast("未找到浏览器"); }
    }
    private void openConsole(String url) {
        // A browser Custom Tab preserves TLS warnings, file pickers and browser permissions.
        // Use the platform protocol directly in this project, which builds without AndroidX.
        Intent page = new Intent(Intent.ACTION_VIEW,Uri.parse(url));
        Bundle options = new Bundle();
        options.putBinder("android.support.customtabs.extra.SESSION",(IBinder)null);
        page.putExtras(options);
        page.putExtra("android.support.customtabs.extra.TITLE_VISIBILITY",1);
        try { activity.startActivity(page); }
        catch (ActivityNotFoundException e) { toast("未找到浏览器"); }
    }
    void leave() {
        new AlertDialog.Builder(activity).setTitle("今日校园请假 · 辅导猫")
            .setItems(new String[]{"申请请假与查询记录","查看分享的假条","学校服务大厅"},(d,i)-> {
                if (i == 0) {
                    new AlertDialog.Builder(activity).setTitle("前往学校办理")
                        .setMessage("在学校页面登录、申请和查询进度。若提示仅限客户端，请在今日校园内搜索“请假”。以校方审批记录为准。")
                        .setPositiveButton("打开",(x,y)->open(SCHOOL+"home/index.html")).setNegativeButton("取消",null).show();
                } else if (i == 2) open("https://ehall.jsbc.edu.cn/");
                else input(true);
            }).show();
    }
    private String code() { return prefs.getString("code",""); }
    void hub() {
        if (code().isEmpty()) { input(false); return; }
        String base = code().split("#")[0];
        new AlertDialog.Builder(activity).setTitle(Uri.parse(base).getHost())
            .setItems(new String[]{"上传反馈与日志","手机控制台 · 发布公告与审查日志","检查公告","修改连接码","断开服务"},(d,i)-> {
                if (i == 0) openConsole(base+"/feedback");
                if (i == 1) openConsole(base+"/admin");
                if (i == 2) fetch(true);
                if (i == 3) input(false);
                if (i == 4) { prefs.edit().remove("code").apply(); toast("已断开"); }
            }).show();
    }
    private void input(boolean detail) {
        EditText field = new EditText(activity);
        field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_TEXT | (detail ? InputType.TYPE_TEXT_VARIATION_URI : InputType.TYPE_TEXT_VARIATION_PASSWORD));
        field.setHint(detail ? "粘贴请假分享链接" : "https://域名#连接密钥");
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(detail ? "查看分享的假条" : "连接公告与反馈服务")
            .setMessage(detail ? "只在本校网站打开，本应用不保存链接。" : "只使用可信管理员提供的连接码。连接后将定期获取公告，提交反馈前可自行选择日志。")
            .setView(field).setNegativeButton("取消",null).setPositiveButton(detail ? "打开详情" : "保存并检查",null).show();
        dialog.getButton(-1).setOnClickListener(v->{
            String value = field.getText().toString().trim();
            try {
                if (detail) {
                    Uri uri = Uri.parse(value);
                    String id = uri.getQueryParameter("leaveId"), type = uri.getQueryParameter("typeWid");
                    if (!value.startsWith(SCHOOL+"share/index.html?") || id == null || !id.matches("[0-9A-Fa-f]{32}") || type == null || !type.matches("[0-9]{1,16}")) throw new IllegalArgumentException();
                    open(SCHOOL+"share/index.html?typeWid="+type+"&leaveId="+id+"&channel=#/leaveDetail");
                } else {
                    String[] parts = value.split("#",-1);
                    if (parts.length != 2 || !parts[0].matches("https://[A-Za-z0-9.-]+(:[0-9]{1,5})?/?") || Base64.decode(parts[1],Base64.NO_WRAP).length != 32) throw new IllegalArgumentException();
                    prefs.edit().putString("code",parts[0].replaceFirst("/$","")+"#"+parts[1]).apply();
                    fetch(true);
                }
                dialog.dismiss();
            } catch (Exception e) { field.setError(detail ? "请检查学校域名和请假编号" : "连接码格式错误"); }
        });
    }
    private void fetch(boolean manual) {
        String connection = code();
        if (connection.isEmpty() || fetching || (showing != null && showing.isShowing())) return;
        fetching = true;
        new Thread(()-> {
            JSONObject result = null;
            String message = "暂无公告";
            HttpsURLConnection c = null;
            try {
                String[] parts = connection.split("#");
                int version = activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionCode;
                c = (HttpsURLConnection)new URL(parts[0]+"/notice?platform=android&version="+version).openConnection();
                c.setInstanceFollowRedirects(false); c.setConnectTimeout(8000); c.setReadTimeout(8000); c.setUseCaches(false);
                if (c.getResponseCode() == 200) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    try (InputStream in = c.getInputStream()) {
                        byte[] block = new byte[2048]; int n;
                        while ((n = in.read(block)) != -1) {
                            if (out.size()+n > 32768) throw new IOException();
                            out.write(block,0,n);
                        }
                    }
                    byte[] data = out.toByteArray();
                    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                    cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(Base64.decode(parts[1],Base64.NO_WRAP),"AES"),new GCMParameterSpec(128,data,0,12));
                    result = new JSONObject(new String(cipher.doFinal(data,12,data.length-12),"UTF-8"));
                } else if (c.getResponseCode() != 204) throw new IOException();
            } catch (Exception e) { message = "请检查网络、域名或连接密钥"; }
            finally { if (c != null) c.disconnect(); }
            final JSONObject notice = result;
            final String status = message;
            handler.post(()-> {
                fetching = false;
                if (!active || activity.isFinishing() || activity.isDestroyed() || !connection.equals(code())) return;
                if (notice == null) { if (manual) toast(status); return; }
                long now = System.currentTimeMillis()/1000;
                String stamp = notice.optString("id")+("daily".equals(notice.optString("frequency")) ? "-"+((now+28800)/86400) : "");
                if (now >= notice.optLong("until") || (!manual && (stamp.equals(prefs.getString("seen","")) || !activity.hasWindowFocus()))) return;
                AlertDialog.Builder b = new AlertDialog.Builder(activity).setTitle(notice.optString("title")).setMessage(notice.optString("body")).setNegativeButton("知道了",null);
                String link = notice.optString("link");
                if (link.startsWith("https://") && Uri.parse(link).getHost() != null)
                    b.setPositiveButton(notice.optString("button")+" · "+Uri.parse(link).getHost(),(d,i)->open(link));
                showing = b.show();
                prefs.edit().putString("seen",stamp).apply();
            });
        },"CampusNotice").start();
    }
}
