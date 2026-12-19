package cn.tgu.shangmao2;

import android.app.Application;
import android.content.Context;

/** 极简的全局 Context 持有者，给 RunLog / 崩溃日志用（避免到处传 Context） */
public class TguApp extends Application {

    private static TguApp sInstance;

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        AppCtx.set(this);
        RunLog.i("app start v" + versionName());
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "?";
        }
    }

    static TguApp get() {
        return sInstance;
    }
}
