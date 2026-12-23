package cn.tgu.shangmao2;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * 校方支付页（支付宝收银台 / 微信 H5 支付）：
 * 加载充值接口返回的 webUrl 或 paysubmit 自动提交表单；
 * 遇到 alipays:// / weixin:// 等第三方 scheme 时交给系统打开对应 App。
 */
public class PayWebActivity extends Activity {

    /** 支付页被回跳（校方结果页 / shangmao2://）截获后置位，主界面 onResume 刷新余额 */
    static volatile boolean returned = false;
    private WebView web;
    private boolean loaded = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final String url = getIntent().getStringExtra("url");
        final String html = getIntent().getStringExtra("html");
        final String base = getIntent().getStringExtra("base");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFFF4F4F7);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(16), dp(12), dp(16), dp(12));
        TextView title = new TextView(this);
        title.setText("支付");
        title.setTextSize(17);
        title.getPaint().setFakeBoldText(true);
        title.setTextColor(0xFF17171B);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = new TextView(this);
        close.setText("关闭");
        close.setTextSize(15);
        close.setTextColor(0xFF2F6BDD);
        close.setPadding(dp(12), dp(6), dp(12), dp(6));
        close.setOnClickListener(v -> finish());
        bar.addView(close);
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setUserAgentString("Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (u == null) return false;
                if (isPayReturn(u)) return true;
                return openExternal(u);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String link) {
                if (link == null) return false;
                Uri u = Uri.parse(link);
                if (isPayReturn(u)) return true;
                return openExternal(u);
            }

            @Override
            public void onPageFinished(WebView view, String u) { loaded = true; }

            @Override
            public void onPageStarted(WebView view, String u, Bitmap f) { }
        });
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        if (html != null && !html.isEmpty()) {
            // 微信 paysubmit：以校方支付结果页作为来源页，表单提交时 Referer 属于学校域名，
            // 否则微信会报「商家存在未配置的参数，请联系商家解决」（errcode 268443816）
            web.loadDataWithBaseURL(base != null && !base.isEmpty() ? base : "https://wx.tenpay.com/",
                    html, "text/html", "utf-8", null);
        } else if (url != null && !url.isEmpty()) {
            if (base != null && !base.isEmpty()) {
                String page = "<html><head><meta name=\"referrer\" content=\"origin\"></head><body>"
                        + "<script>location.replace('" + url + "')</script></body></html>";
                web.loadDataWithBaseURL(base, page, "text/html", "utf-8", null);
            } else {
                web.loadUrl(url);
            }
        }
    }

    /** 校方支付结果页 / App scheme 回跳：视为支付走完，直接回助手界面 */
    private boolean isPayReturn(Uri u) {
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
        boolean app = scheme.equals("shangmao2");
        boolean result = loaded && "onecard.jsbc.edu.cn".equalsIgnoreCase(u.getHost())
                && u.getPath() != null && u.getPath().contains("/payment");
        if (app || result) {
            returned = true;
            finish();
            return true;
        }
        return false;
    }

    private boolean openExternal(Uri u) {
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
        if (scheme.equals("http") || scheme.equals("https") || scheme.equals("about")
                || scheme.equals("data") || scheme.equals("blob")) {
            return false;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Throwable ignored) { }
        return true;
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.stopLoading();
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
