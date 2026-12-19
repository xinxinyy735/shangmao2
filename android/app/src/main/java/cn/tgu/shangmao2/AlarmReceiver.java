package cn.tgu.shangmao2;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 到点了就把提醒发成系统通知（App 在后台也能收到） */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String title = intent.getStringExtra("title");
        String body = intent.getStringExtra("body");
        Notifier.ensureChannel(context);
        Notifier.show(context, title == null || title.isEmpty() ? "上课提醒" : title,
                body == null ? "" : body);
    }
}
