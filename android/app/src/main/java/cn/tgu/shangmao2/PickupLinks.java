package cn.tgu.shangmao2;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

/**
 * 取件码直达：唤起淘宝 / 拼多多 App，直接落到「身份码」页。
 *
 * 参考 xianhe51920/handycode（2026-12）的打开方式：
 *  - 淘宝：用官方 https 入口页面 + setPackage（淘宝 App 自己的 App Links 会直接接管，
 *    落在「身份码」），老的 taobao://m.taobao.com/tbopen/index.html?h5Url= 外壳现在会白屏，
 *    只作为第二候选。
 *  - 拼多多：只用最简 pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE
 *    （带 entry_source/refer_page_name 的长参数会打开但页面不显示）。
 *
 * 参考 EidenLiu/pickup-code-launcher v2.1（MIT）：先逐个试 appUri（带 setPackage），
 * 试不通再退回 HTTPS 页面，最后才交给系统浏览器。
 */
final class PickupLinks {

    static final class Target {
        final String key;
        final String title;
        final String packageName;
        final String[] appLinks;   // https 入口，带 setPackage 交给目标 App 的 App Links
        final String[] appUris;    // 自定义 scheme 深链
        final String webUri;       // 兜底网页

        Target(String key, String title, String packageName,
               String[] appLinks, String[] appUris, String webUri) {
            this.key = key;
            this.title = title;
            this.packageName = packageName;
            this.appLinks = appLinks;
            this.appUris = appUris;
            this.webUri = webUri;
        }
    }

    /** 淘宝「身份码」实际页面：菜鸟 xn-h5 的 combined-pickup-code-relink（淘宝里 我的快递 → 身份码 的地址，含驿站 stationCode） */
    static final String TAOBAO_IDENTITY =
            "https://page.cainiao.com/xiniao-web/xn-h5-earningsTab/#/combined-pickup-code-relink?_ariver_appid=3000000091151181&from=XY&stationCode=531263";

    /** 旧版淘宝身份码入口（备用候选） */
    static final String TAOBAO_IDENTITY_LEGACY =
            "https://pages-fast.m.taobao.com/wow/z/uniapp/1011717/last-mile-fe/end-collect-platform/identity-code";

    private static final Target[] ALL = new Target[] {
            new Target("taobao", "淘宝身份码", "com.taobao.taobao",
                    new String[] { TAOBAO_IDENTITY, TAOBAO_IDENTITY_LEGACY },
                    new String[] {
                            "taobao://m.taobao.com/tbopen/index.html?h5Url=" + enc(TAOBAO_IDENTITY),
                            "tbopen://m.taobao.com/tbopen/index.html?h5Url=" + enc(TAOBAO_IDENTITY),
                            "taobao://m.taobao.com/tbopen/index.html?h5Url=" + enc(TAOBAO_IDENTITY_LEGACY),
                            "tbopen://m.taobao.com/tbopen/index.html?h5Url=" + enc(TAOBAO_IDENTITY_LEGACY)
                    },
                    TAOBAO_IDENTITY),

            new Target("pinduoduo", "拼多多身份码", "com.xunmeng.pinduoduo",
                    new String[] {},
                    new String[] {
                            "pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE",
                            "pinduoduo://com.xunmeng.pinduoduo/mdkd/package"
                    },
                    "https://m.pinduoduo.net/mdkd/package?entry_source=18&extra_params=from_wx_jump%3D1&p_channel=0")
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
        for (String link : t.appLinks) {
            if (tryOpen(ctx, link, t.packageName)) {
                android.util.Log.i("tgu", "pickup " + t.key + " -> applink " + link);
                return;
            }
        }
        for (String uri : t.appUris) {
            if (tryOpen(ctx, uri, t.packageName)) {
                android.util.Log.i("tgu", "pickup " + t.key + " -> " + uri);
                return;
            }
        }
        if (tryOpen(ctx, t.webUri, null)) {
            android.util.Log.i("tgu", "pickup " + t.key + " -> web " + t.webUri);
            return;
        }
        Toast.makeText(ctx, "暂时无法打开" + t.title + "，请确认已安装对应 App", Toast.LENGTH_LONG).show();
    }

    private static boolean tryOpen(Context ctx, String uri, String pkg) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
        i.addCategory(Intent.CATEGORY_BROWSABLE);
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
