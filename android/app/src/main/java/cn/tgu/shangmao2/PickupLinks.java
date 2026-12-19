package cn.tgu.shangmao2;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/**
 * 取件码直达：按 App 自己的 URL scheme 唤起对应客户端，落在「身份码」页。
 *
 * 移植自 EidenLiu/pickup-code-launcher v1.1.3（Apache-2.0）的 Destination + DeepLinkLauncher，
 * 思路照搬：先逐个试 appUri（带 setPackage，确保是冲到目标 App），
 * 试不通再退回它自带的 HTTPS 页面，最后才交给系统浏览器。
 *
 * 为什么不直接用网页：拼多多那条 https://mdkd.pinduoduo.com/weixin/package 会 302 到
 * open.weixin.qq.com 做微信 OAuth，外部浏览器根本走不完；scheme 才绕开授权直接进 App。
 */
final class PickupLinks {

    static final class Target {
        final String key;
        final String title;
        final String packageName;
        final String[] appUris;
        final String webUri;
        final boolean openAppIfNoDeepLink;

        Target(String key, String title, String packageName,
               String[] appUris, String webUri, boolean openAppIfNoDeepLink) {
            this.key = key;
            this.title = title;
            this.packageName = packageName;
            this.appUris = appUris;
            this.webUri = webUri;
            this.openAppIfNoDeepLink = openAppIfNoDeepLink;
        }
    }

    private static final String TAOBAO_IDENTITY =
            "https://pages-fast.m.taobao.com/wow/z/uniapp/1011717/last-mile-fe/end-collect-platform/identity-code?x-ssr=true";
    private static final String TAOBAO_PENDING =
            "https://pages-fast.m.taobao.com/wow/z/uniapp/1100333/last-mile-fe/m-end-school-tab/home";

    private static final Target[] ALL = new Target[] {
            new Target("taobao", "淘宝身份码", "com.taobao.taobao",
                    new String[] {
                            "taobao://m.taobao.com/tbopen/index.html?h5Url=" + enc(TAOBAO_IDENTITY),
                            "tbopen://m.taobao.com/tbopen/index.html?h5Url=" + enc(TAOBAO_IDENTITY)
                    },
                    TAOBAO_IDENTITY, false),

            new Target("taobao_pending", "淘宝待取快递", "com.taobao.taobao",
                    new String[] {
                            "taobao://m.taobao.com/tbopen/index.html?h5Url=" + enc(TAOBAO_PENDING),
                            "tbopen://m.taobao.com/tbopen/index.html?h5Url=" + enc(TAOBAO_PENDING)
                    },
                    TAOBAO_PENDING, false),

            new Target("pinduoduo", "拼多多身份码", "com.xunmeng.pinduoduo",
                    new String[] {
                            "pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE&entry_source=11&refer_page_name=login&refer_page_sn=10169",
                            "pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE&entry_source=11",
                            "pinduoduo://com.xunmeng.pinduoduo/mdkd/package"
                    },
                    "https://m.pinduoduo.net/mdkd/package?entry_source=18&extra_params=from_wx_jump%3D1&p_channel=0",
                    false),

            new Target("pinduoduo_pending", "拼多多待取快递", "com.xunmeng.pinduoduo",
                    new String[] {
                            "pinduoduo://com.xunmeng.pinduoduo/mdkd/package"
                    },
                    "https://m.pinduoduo.net/mdkd/package?entry_source=18&extra_params=from_wx_jump%3D1&p_channel=0",
                    false),
            new Target("cainiao", "菜鸟身份码", "com.cainiao.wireless",
                    new String[] { "cainiao://desktop/station_code" },
                    "https://market.m.taobao.com/app/cn-yz/multi-activity/authCode.html?bizEntry=ALIPAY_GUOGUO",
                    true),

            new Target("jd", "京东待取快递", "com.jingdong.app.mall",
                    new String[] {
                            "openjd://virtual?params=%7B%22category%22%3A%22jump%22%2C%22des%22%3A%22orderlist%22%7D"
                    },
                    "https://order.jd.com/center/list.action", false),

            new Target("xhs", "小红书待取快递", "com.xingin.xhs",
                    new String[] { "xhsdiscover://rn/lancer-order/order/list" },
                    "https://www.xiaohongshu.com/", false)
    };

    private PickupLinks() { }

    private static String enc(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    static Target find(String key) {
        if (key == null) return null;
        for (Target t : ALL) {
            if (t.key.equalsIgnoreCase(key)) return t;
        }
        return null;
    }

    static void open(Context ctx, String key) {
        Target t = find(key);
        if (t == null) {
            Toast.makeText(ctx, "不认识的取件码来源：" + key, Toast.LENGTH_SHORT).show();
            return;
        }
        for (String uri : t.appUris) {
            if (tryOpen(ctx, uri, t.packageName)) {
                android.util.Log.i("tgu", "pickup " + t.key + " -> " + uri);
                return;
            }
        }
        if (t.openAppIfNoDeepLink && openApp(ctx, t.packageName)) {
            Toast.makeText(ctx, t.title + "没有公开直达链接，已打开 App，请在里面找取件码",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (tryOpen(ctx, t.webUri, t.packageName)) {
            android.util.Log.i("tgu", "pickup " + t.key + " -> web(app) " + t.webUri);
            return;
        }
        if (!tryOpen(ctx, t.webUri, null)) {
            Toast.makeText(ctx, "暂时无法打开" + t.title + "，可能是没装 App", Toast.LENGTH_LONG).show();
        }
    }

    private static boolean openApp(Context ctx, String pkg) {
        Intent i = ctx.getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) return false;
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean tryOpen(Context ctx, String uri, String pkg) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
        if (pkg != null) i.setPackage(pkg);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ComponentName c = i.resolveActivity(ctx.getPackageManager());
            if (c == null) {
                android.util.Log.i("tgu", "pickup no resolver: " + uri + " pkg=" + pkg);
                return false;
            }
            ctx.startActivity(i);
            return true;
        } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException e) {
            android.util.Log.w("tgu", "pickup failed: " + uri + " pkg=" + pkg + " " + e);
            return false;
        }
    }
}
