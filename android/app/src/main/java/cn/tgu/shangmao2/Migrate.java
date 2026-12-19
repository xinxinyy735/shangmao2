package cn.tgu.shangmao2;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

/**
 * 从旧版（H5）迁移数据。
 *
 * 旧版的课表放在 WebView 的 localStorage（键 `tgu.h5.state.v1`），同一包名的 WebView 数据目录是共用的，
 * 所以只要在本 App 里加载一个 file:// 页面，就能把那份 JSON 读出来并并进原生数据层。
 * 只做一次（prefs: migrated_v2）。
 */
final class Migrate {

    private static final String H5_KEY = "tgu.h5.state.v1";
    private static final String FLAG = "migrated_v2";

    private Migrate() { }

    interface Done { void run(boolean ok); }

    static boolean needed(Context c) {
        SharedPreferences sp = c.getSharedPreferences("tgu", Context.MODE_PRIVATE);
        if (sp.getBoolean(FLAG, false)) return false;
        Data d = Data.load(c);
        return d.allCourses().isEmpty();
    }

    static void run(final android.app.Activity act, final Data data, final Done done) {
        try {
            final WebView wv = new WebView(act);
            wv.getSettings().setJavaScriptEnabled(true);
            wv.getSettings().setDomStorageEnabled(true);
            wv.getSettings().setAllowFileAccess(true);
            wv.getSettings().setAllowFileAccessFromFileURLs(true);
            wv.getSettings().setAllowUniversalAccessFromFileURLs(true);
            wv.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageFinished(WebView view, String url) {
                    view.evaluateJavascript("localStorage.getItem('" + H5_KEY + "')", value -> {
                        boolean ok = merge(value, data);
                        SharedPreferences sp = act.getSharedPreferences("tgu", Context.MODE_PRIVATE);
                        sp.edit().putBoolean(FLAG, true).apply();
                        try { wv.loadUrl("about:blank"); wv.destroy(); } catch (Throwable ignored) { }
                        RunLog.i("migrate h5 -> native ok=" + ok);
                        if (done != null) done.run(ok);
                    });
                }
            });
            wv.loadUrl("file:///android_asset/www/index.html");
        } catch (Throwable t) {
            RunLog.w("migrate failed: " + t);
            if (done != null) done.run(false);
        }
    }

    /** evaluateJavascript 返回的是「带引号的 JSON 字符串」 */
    private static boolean merge(String raw, Data data) {
        try {
            if (raw == null || raw.equals("null") || raw.isEmpty()) return false;
            String json = raw;
            if (json.startsWith("\"") && json.endsWith("\"")) {
                json = new JSONObject("{\"v\":" + json + "}").getString("v");
            }
            JSONObject o = new JSONObject(json);
            boolean changed = false;
            for (String key : new String[]{"courses", "dorm", "scores", "unscheduled", "exams", "homework"}) {
                if (o.has(key) && o.opt(key) != null) {
                    data.root.put(key, o.opt(key));
                    changed = true;
                }
            }
            for (String key : new String[]{"profile", "semester", "settings", "lastSync", "courseNotes"}) {
                if (o.has(key) && o.opt(key) != null) {
                    data.root.put(key, o.opt(key));
                    changed = true;
                }
            }
            if (changed) data.save(AppCtx.get());
            return changed;
        } catch (Throwable t) {
            RunLog.w("migrate parse: " + t);
            return false;
        }
    }
}
