package cn.tgu.shangmao2;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

import org.json.JSONObject;

/**
 * 桌面小组件「下一节课」：读取 H5 推过来的 JSON（prefs: widget_json），
 * 渲染成 2×2 卡片，点一下打开 App。
 *
 * 状态：live（上课中）/ soon（还有 N 分钟）/ idle（今天没课或已上完）。
 */
public class WidgetProvider extends AppWidgetProvider {

    static final String PREFS = "tgu";
    static final String KEY = "widget_json";
    static final String ACTION_REFRESH = "cn.tgu.shangmao2.WIDGET_REFRESH";

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, build(ctx));
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (ACTION_REFRESH.equals(intent.getAction())) {
            refresh(ctx);
        }
    }

    /** 供 MainActivity 调用：把 JSON 存下来并刷新所有小组件 */
    static void push(Context ctx, String json) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            sp.edit().putString(KEY, json).apply();
        } catch (Throwable ignored) { }
        refresh(ctx);
    }

    static void refresh(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            ComponentName cn = new ComponentName(ctx, WidgetProvider.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            for (int id : ids) mgr.updateAppWidget(id, build(ctx));
        } catch (Throwable ignored) { }
    }

    private static RemoteViews build(Context ctx) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_next);

        String title = "商贸助手", room = "", time = "", left = "打开看看今天的课", tag = "课程";
        int accent = 0xFF2F6BDD;

        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String raw = sp.getString(KEY, "");
            if (raw != null && !raw.isEmpty()) {
                JSONObject o = new JSONObject(raw);
                String state = o.optString("state", "idle");
                title = o.optString("title", title);
                room = o.optString("room", "");
                time = o.optString("time", "");
                left = o.optString("left", left);
                if ("live".equals(state)) { tag = "上课中"; accent = 0xFFE0574A; }
                else if ("soon".equals(state)) { tag = "下一节课"; accent = 0xFF2F6BDD; }
                else { tag = "今天"; accent = 0xFF6B7280; }
            }
        } catch (Throwable ignored) { }

        rv.setTextViewText(R.id.w_tag, tag);
        rv.setTextColor(R.id.w_tag, accent);
        rv.setTextViewText(R.id.w_title, title);
        rv.setTextViewText(R.id.w_sub, join(room, time));
        rv.setTextViewText(R.id.w_left, left);

        Intent open = new Intent(ctx, NativeMain.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 0, open, pendingFlags());
        rv.setOnClickPendingIntent(R.id.w_root, pi);
        return rv;
    }

    private static int pendingFlags() {
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            return PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        }
        return PendingIntent.FLAG_UPDATE_CURRENT;
    }

    private static String join(String a, String b) {
        if (a == null || a.isEmpty()) return b == null ? "" : b;
        if (b == null || b.isEmpty()) return a;
        return a + " · " + b;
    }
}
