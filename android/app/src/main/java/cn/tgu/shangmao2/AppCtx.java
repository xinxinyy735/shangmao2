package cn.tgu.shangmao2;

import android.content.Context;

/** 保存一个全局 Context，供没有任何 Context 参数的静态工具类使用 */
final class AppCtx {

    private static Context sCtx;

    private AppCtx() { }

    static void set(Context c) {
        if (c != null) sCtx = c.getApplicationContext();
    }

    static Context get() {
        return sCtx;
    }
}
