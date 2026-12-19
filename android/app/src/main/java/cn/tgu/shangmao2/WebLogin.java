package cn.tgu.shangmao2;

import android.app.Activity;
import android.content.Intent;

/** 统一的「打开门户抓取」入口 */
final class WebLogin {

    private WebLogin() { }

    static void portal(Activity a, String mode, String url, int req) {
        Intent i = new Intent(a, WebLoginActivity.class);
        i.putExtra(WebLoginActivity.EXTRA_MODE, mode == null ? "admin" : mode);
        if (url != null) i.putExtra(WebLoginActivity.EXTRA_URL, url);
        i.putExtra(WebLoginActivity.EXTRA_PREFILL,
                mode != null && mode.equals("cx") ? Creds.user(a, Creds.CX) : Creds.user(a, Creds.PORTAL));
        a.startActivityForResult(i, req);
    }
}
