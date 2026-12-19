package cn.tgu.shangmao2;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 上课提醒的定时器。
 *
 * H5 每次同步/打开时会把「接下来 7 天里每节课的开课时刻」算好传进来（[{at,title,body}]），
 * 这里用 AlarmManager 逐条排上，App 退到后台也能响。
 * 用 setAndAllowWhileIdle 而不是 setExact：不用申请精确闹钟权限，误差几分钟对上课提醒够用。
 */
public final class Alarms {

    private static final int BASE = 41000;
    private static final int MAX = 80;

    private Alarms() { }

    public static void schedule(Context ctx, String json) {
        if (ctx == null) return;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        // 先把旧的都撤掉，避免重复响
        for (int i = 0; i < MAX; i++) {
            Intent it = new Intent(ctx, AlarmReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(ctx, BASE + i, it, flags);
            if (pi != null) am.cancel(pi);
        }

        JSONArray list;
        try {
            list = new JSONArray(json == null ? "[]" : json);
        } catch (Exception e) {
            return;
        }
        long now = System.currentTimeMillis();
        int n = 0;
        for (int i = 0; i < list.length() && n < MAX; i++) {
            JSONObject o = list.optJSONObject(i);
            if (o == null) continue;
            long at = o.optLong("at", 0);
            if (at <= now + 5000) continue;                 // 已经过点的不排
            if (at > now + 8L * 24 * 3600 * 1000) continue; // 太远的不排
            Intent it = new Intent(ctx, AlarmReceiver.class);
            it.putExtra("title", o.optString("title", "上课提醒"));
            it.putExtra("body", o.optString("body", ""));
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(ctx, BASE + n, it, flags);
            try {
                if (Build.VERSION.SDK_INT >= 23) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, at, pi);
                }
                n++;
            } catch (Exception ignored) { }
        }
        android.util.Log.i("tgu", "alarms scheduled=" + n);
    }

    public static void cancelAll(Context ctx) {
        schedule(ctx, "[]");
    }
}
