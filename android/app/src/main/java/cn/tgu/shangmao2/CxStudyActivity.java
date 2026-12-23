package cn.tgu.shangmao2;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import org.json.*;

public final class CxStudyActivity extends CampusScreen {
    private static final String HOME = "https://v8.chaoxing.com/";
    private static final String LIST = "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1";
    private static final String NOTICE = "https://notice.chaoxing.com/pc/notice/myNotice";
    private WebView web;
    private LinearLayout cards, tools;
    private ScrollView scroll;
    private TextView status, refresh;
    private boolean browsing, failed;
    private int generation;
    private static final int FULL = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private int dp(int n) { return Ui.dp(this,n); }
    private TextView action(LinearLayout row, String text, Runnable click) {
        TextView b = Ui.lifeAction(this,text,false);
        b.setOnClickListener(v -> click.run());
        row.addView(b,Ui.margin(Ui.lp(0,dp(46),1),dp(3),dp(6),dp(3),dp(6)));
        return b;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.bg(this));
        root.setPadding(dp(10),dp(10),dp(10),dp(6));
        LinearLayout header = Ui.row(this);
        TextView title = Ui.text(this,23,Ui.text(this),true);
        title.setText("学习通");
        header.addView(title,Ui.lp(0,WRAP,2));
        action(header,"关闭",this::finish);
        root.addView(header);
        LinearLayout nav = Ui.row(this);
        action(nav,"登录 / 首页",() -> load(HOME));
        refresh = action(nav,"刷新课程",() -> load(LIST));
        action(nav,"通知",() -> load(NOTICE));
        root.addView(nav);
        status = Ui.text(this,14,Ui.sub(this),false);
        status.setPadding(dp(6),dp(8),dp(6),dp(8));
        root.addView(status);
        scroll = new ScrollView(this);
        cards = Ui.col(this);
        scroll.addView(cards);
        root.addView(scroll,Ui.lp(FULL,0,1));
        web = new WebView(this);
        root.addView(web,Ui.lp(FULL,0,1));
        tools = Ui.row(this);
        action(tools,"返回",this::onBackPressed);
        action(tools,"章节进度",() -> {
            int ticket = generation;
            web.evaluateJavascript(script("cx-chapters"),raw -> {
                if (ticket != generation) return;
                String value = "";
                try {
                    Object decoded = new JSONTokener(raw).nextValue();
                    if (decoded instanceof String) value = (String)decoded;
                } catch (JSONException ignored) {}
                status.setText(value.isEmpty() ? "当前页面未提供章节状态" : value);
            });
        });
        action(tools,"重新加载",web::reload);
        root.addView(tools);
        setContentView(root);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return !url.startsWith("https://");
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                generation++;
                failed = false;
                status.setText("正在加载…");
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError error) {
                if (req.isForMainFrame()) {
                    generation++;
                    failed = true;
                    status.setText("学习通加载失败，请检查网络后重试。");
                }
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (failed || url == null || !url.equals(view.getUrl())) return;
                if (browsing && !LIST.equals(url)) {
                    status.setText(url.startsWith(HOME) || url.startsWith("https://passport2.chaoxing.com/")
                            ? "登录完成后点「我的课程」" : "学习通 · "+android.net.Uri.parse(url).getHost());
                    return;
                }
                if (browsing) { load(LIST); return; }
                final int ticket = generation;
                view.evaluateJavascript(script("cx-list"),raw -> {
                    if (ticket != generation || browsing || isDestroyed()) return;
                    try { display(new JSONArray(raw)); }
                    catch (Exception e) { status.setText("未取得课程，请先在学习通登录，完成验证后点「我的课程」。"); }
                });
            }
        });
        load(LIST);
    }

    private String script(String name) {
        try (BufferedReader source = new BufferedReader(new InputStreamReader(getAssets().open(name+".txt"),"UTF-8"))) {
            StringBuilder text = new StringBuilder();
            String line;
            while ((line=source.readLine())!=null) text.append(line).append('\n');
            return text.toString();
        } catch (IOException e) { return "null"; }
    }

    private void load(String url) {
        generation++;
        browsing = !LIST.equals(url);
        web.stopLoading();
        web.getSettings().setCacheMode(browsing ? WebSettings.LOAD_DEFAULT : WebSettings.LOAD_NO_CACHE);
        cards.removeAllViews();
        refresh.setText(browsing ? "我的课程" : "刷新课程");
        web.setVisibility(browsing ? View.VISIBLE : View.INVISIBLE);
        web.setLayoutParams(Ui.lp(FULL,browsing ? 0 : 1,browsing ? 1 : 0));
        tools.setVisibility(browsing ? View.VISIBLE : View.GONE);
        scroll.setVisibility(browsing ? View.GONE : View.VISIBLE);
        status.setText("正在加载…");
        web.loadUrl(url);
    }

    private void display(JSONArray rows) throws JSONException {
        cards.removeAllViews();
        status.setText(rows.length()==0 ? "暂未找到课程，请确认已登录正确的学习通账号。" : "我的课程 · "+rows.length()+" 门");
        for (int i=0;i<rows.length();i++) {
            JSONObject row = rows.getJSONObject(i);
            String url = row.getString("url");
            LinearLayout card = Ui.card(this);
            TextView name = Ui.text(this,17,Ui.text(this),true);
            name.setText(row.getString("name"));
            card.addView(name);
            String teacher = row.optString("teacher");
            if (!teacher.isEmpty()) {
                TextView by = Ui.text(this,14,Ui.sub(this),false);
                by.setText(teacher);
                card.addView(by);
            }
            JSONObject p = row.optJSONObject("progress");
            TextView label = Ui.text(this,13,Ui.sub(this),false);
            label.setPadding(0,dp(6),0,0);
            if (p!=null) {
                ProgressBar bar = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
                bar.setMax(p.getInt("total"));
                bar.setProgress(p.getInt("done"));
                card.addView(bar,Ui.lp(FULL,dp(10)));
                label.setText("任务点 "+bar.getProgress()+" / "+bar.getMax());
            } else label.setText(HOME.equals(url) ? "在学习通首页选择此课程" : "未返回任务点 · 打开课程查看章节");
            card.addView(label);
            card.setOnClickListener(v -> load(url));
            cards.addView(card,Ui.margin(Ui.lp(FULL,WRAP),0,0,0,dp(12)));
        }
        scroll.scrollTo(0,0);
    }

    @Override public void onBackPressed() {
        if (!browsing) { finish(); return; }
        WebBackForwardList history = web.copyBackForwardList();
        int prev = history.getCurrentIndex()-1;
        if (prev>=0 && !LIST.equals(history.getItemAtIndex(prev).getUrl())) web.goBack();
        else load(LIST);
    }
    @Override protected void onDestroy() {
        generation++;
        web.stopLoading();
        ((ViewGroup)web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
