package cn.tgu.shangmao2;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 定时续期 nct JWT：每 20 分钟调一次 refresh_token，避免登录过期 */
public class NctRefreshReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                if (!NctApi.token(app).isEmpty()) NctApi.refreshToken(app);
            } catch (Throwable ignored) { }
            NctApi.scheduleRefresh(app);
        }).start();
    }
}
