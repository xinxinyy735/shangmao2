package cn.tgu.shangmao2;

import android.text.Editable;
import android.text.TextWatcher;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;
import android.webkit.JavascriptInterface;
import android.app.AlertDialog;

public final class CxStudyActivity extends CampusScreen {
    private static final String HOME = "https://v8.chaoxing.com/";
    private static final String LOGIN = "https://passport2.chaoxing.com/mlogin?fid=&newversion=true&refer=https%3A%2F%2Fv8.chaoxing.com%2F";
    private static final String LIST = "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1";
    private static final String NOTICE = "https://notice.chaoxing.com/pc/notice/myNotice";
    private WebView web, reader;
    private JSONObject attendance;
    private LinearLayout courseActions, activityActions;
    private TextView enterClass;
    private boolean resetHistory;
    private final Runnable readTimeout = () -> {
        if (reader != null) finishRead(null,"学习通响应超时，请刷新重试。");
    };
    private LinearLayout cards, tools, nav;
    private TextView browserStatus, listStatus;
    private EditText search;
    private TextView noMatches;
    private ScrollView scroll;
    private TextView status, refresh;
    private boolean browsing, failed, routePending;
    private int module;
    // ===== 脚本任务引擎（cx-engine.js，参考用户提供的浏览器脚本算法） =====
    private JSONObject engineOptions = new JSONObject();
    private final java.util.List<String> engineLogs = new java.util.ArrayList<>();
    private boolean engineRunning;
    private int enginePercent;
    private TextView engineStatus, engineLogView;
    private ProgressBar engineBar;
    private LinearLayout engineProgressRow;
    private ProgressBar engineBarTop;
    private TextView enginePercentText;
    private String pendingEngineStart = null;
    private LinearLayout engineCardRef;
    private boolean ai(){return module==2 || module==3;}
    private void answer(String text){
        startActivity(new android.content.Intent(this,StudyAIActivity.class).putExtra("question",text));
    }
    private void readMenu(String mode, boolean selection, int attempt) {
        int ticket=generation;
        String source=script("cx-menu").replace("__MODE__",JSONObject.quote(mode));
        web.evaluateJavascript(source,raw->{
            if(ticket!=generation || isDestroyed())return;
            String value="";
            try {
                Object item=new JSONTokener(raw).nextValue();
                if(item instanceof String)value=(String)item;
            }catch(Exception ignored){}
            if(selection) {
                if(value.isEmpty()) status.setText("请先选中题目，或打开 AI 答题手动输入。");
                else answer(value);
            } else if("handled".equals(value)) return;
            else if("chapters".equals(value)) checkChapters();
            else if(value.startsWith("https://")) load(value);
            else if(attempt < 3) web.postDelayed(()->{
                if(ticket==generation && !isDestroyed())readMenu(mode,false,attempt+1);
            },650);
            else status.setText("请在课程页选择「"+(module==4?"活动":module==0?"章节":mode)+"」。");
        });
    }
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
        module=getIntent().getIntExtra("module",0);
        if(module<0 || module>=CxPanel.NAMES.length)module=0;
        title.setText("学习通 · "+CxPanel.NAMES[module]);
        title.setTextSize(20);
        header.addView(title,Ui.lp(0,WRAP,2));
        action(header,"关闭",this::finish);
        root.addView(header);
        nav = Ui.row(this);
        action(nav,"登录",() -> load(LOGIN));
        refresh=action(nav,module==1?"通知中心":"刷新课程",()->load(module==1?NOTICE:LIST));
        if(module==0)action(nav,"计分请用学习通",this::launchCx);
        if(ai())action(nav,"AI 答题",()->answer(""));

        root.addView(nav);
        status = Ui.text(this,14,Ui.sub(this),false);
        status.setPadding(dp(6),dp(8),dp(6),dp(8));
        browserStatus=status;
        root.addView(browserStatus);
        // 浏览课程页面时的脚本进度条（只显示进度）
        engineProgressRow = Ui.row(this);
        engineProgressRow.setVisibility(View.GONE);
        engineBarTop = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        engineBarTop.setMax(100);
        engineBarTop.setLayoutParams(new LinearLayout.LayoutParams(0, dp(10), 1f));
        engineBarTop.setProgress(enginePercent);
        engineProgressRow.addView(engineBarTop);
        enginePercentText = Ui.text(this,13,Ui.sub(this),false);
        enginePercentText.setText("");
        engineProgressRow.addView(enginePercentText, Ui.margin(Ui.lp(WRAP,WRAP), dp(8), 0, 0, 0));
        root.addView(engineProgressRow, Ui.margin(Ui.lp(FULL,WRAP),0,dp(2),0,dp(2)));
        scroll = new ScrollView(this);
        buildDashboard();
        root.addView(scroll,Ui.lp(FULL,0,1));
        web = new WebView(this);
        root.addView(web,Ui.lp(FULL,0,1));
        tools = Ui.row(this);
        action(tools,"返回",this::onBackPressed);
        if(ai())action(tools,"使用选中文字",()->readMenu("selection",true,0)).setTextSize(12);
        else if(module==0){ action(tools,"刷课",()->startEngineManual()); action(tools,"选项",this::showEngineOptions); }
        else if(module==0)action(tools,"章节进度",this::checkChapters);
        action(tools,"重新加载",web::reload);
        root.addView(tools);
        setContentView(root);
        WebSettings settings = web.getSettings();
        settings.setUserAgentString("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage m) {
                android.util.Log.i("CxEngine", "console: " + m.message() + " @ " + m.lineNumber());
                return true;
            }
        });
        web.addJavascriptInterface(new CxEngineBridge(), "CXNative");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (isDataPage(url)) {
                    if (browsing) view.post(()->load(LIST));
                    return true;
                }
                return !url.startsWith("https://");
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
                if (!browsing) return;
                if (isDataPage(url)) { load(LIST); return; }
                generation++;
                failed = false;
                status.setText("正在加载…");
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError error) {
                if (browsing && req.isForMainFrame()) {
                    generation++;
                    failed = true;
                    status.setText("学习通加载失败，请检查网络后重试。");
                }
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (!browsing || failed || url == null || !url.equals(view.getUrl())) return;
                if (isDataPage(url)) { load(LIST); return; }
                if (resetHistory) { view.clearHistory(); resetHistory = false; }
                boolean login = url.startsWith(HOME) || url.startsWith("https://passport2.chaoxing.com/");
                boolean engineWanted = pendingEngineStart != null && !login;
                boolean route = routePending && !login && !engineWanted;
                routePending = false;
                if (route) readMenu(CxPanel.NAMES[module],false,0);
                else if (engineWanted) {
                    String mode = pendingEngineStart; pendingEngineStart = null;
                    injectEngine(mode);
                }
                else status.setText(login ? (module==1?"登录完成后点「通知中心」":"登录完成后点「课程列表」")
                        : "学习通 · "+android.net.Uri.parse(url).getHost());
            }
        });
        load(module==1?NOTICE:LIST);
    }

    /** 注入 cx-engine.js 并启动任务（mode: chapters/homework/exam） */
    private void injectEngine(String mode) {
        String engine = scriptPlain("cx-engine.js");
        if (engine == null || engine.length() < 100) { toast("引擎脚本缺失"); return; }
        engineRunning = true;
        engineLogs.clear();
        enginePercent = 0;
        JSONObject opt = new JSONObject();
        try {
            opt = new JSONObject(engineOptions.toString());
            if (!mode.isEmpty()) opt.put("mode", mode);
        } catch (Throwable ignored) { }
        final String optJson = opt.toString();
        web.evaluateJavascript(engine, null);
        web.postDelayed(() -> web.evaluateJavascript("window.CxEngine && window.CxEngine.start(" + optJson + ");", r2 -> {
            if (r2 == null || "null".equals(r2) || "false".equals(r2)) {
                // 注入失败/页面未就绪，重试一次
                web.postDelayed(() -> {
                    web.evaluateJavascript(engine, null);
                    web.postDelayed(() -> web.evaluateJavascript("window.CxEngine && window.CxEngine.start(" + optJson + ");", null), 300);
                }, 800);
            }
        }), 250);
    }
    private void startEngineManual() {
        if (engineRunning) { web.evaluateJavascript("window.CxEngine && window.CxEngine.stop();", null); engineRunning = false; refreshEngineUi(); return; }
        injectEngine("chapters");
    }
    private void toast(String s) { android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show(); }
    private String scriptPlain(String name) {
        try (BufferedReader source = new BufferedReader(new InputStreamReader(getAssets().open(name), "UTF-8"))) {
            StringBuilder text = new StringBuilder();
            String line;
            while ((line = source.readLine()) != null) text.append(line).append('\n');
            return text.toString();
        } catch (IOException e) { return "null"; }
    }

    /** WebView 里的 CX.request → 原生发起（带 WebView Cookie），结果回调 CX_onResponse */
    private final class CxEngineBridge {
        @JavascriptInterface public void request(String json) {
            runOnUiThread(() -> {
                try {
                    JSONObject o = new JSONObject(json);
                    String url = o.optString("url"), method = o.optString("method", "GET"), data = o.optString("data", "");
                    JSONObject headers = o.optJSONObject("headers");
                    Map<String, String> h = new LinkedHashMap<>();
                    if (headers != null) { for (java.util.Iterator<String> it = headers.keys(); it.hasNext(); ) { String k = it.next(); h.put(k, headers.optString(k)); } }
                    new Thread(() -> {
                        int st = 0; String text = "";
                        try {
                            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                            c.setRequestMethod(method);
                            c.setConnectTimeout(15000); c.setReadTimeout(25000);
                            c.setInstanceFollowRedirects(true);
                            String cookie = CookieManager.getInstance().getCookie(url);
                            if (cookie != null) c.setRequestProperty("Cookie", cookie);
                            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36");
                            if (h != null) for (Map.Entry<String, String> e : h.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
                            if (("POST".equals(method) || "PUT".equals(method)) && !data.isEmpty()) {
                                c.setDoOutput(true);
                                if (!h.containsKey("Content-Type")) c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                                try (OutputStream os = c.getOutputStream()) { os.write(data.getBytes("UTF-8")); }
                            }
                            st = c.getResponseCode();
                            InputStream is = st >= 200 && st < 400 ? c.getInputStream() : c.getErrorStream();
                            if (is != null) {
                                ByteArrayOutputStream bs = new ByteArrayOutputStream();
                                byte[] buf = new byte[8192]; int n;
                                while ((n = is.read(buf)) > 0) bs.write(buf, 0, n);
                                text = bs.toString("UTF-8");
                                String set = c.getHeaderField("Set-Cookie");
                                if (set != null) CookieManager.getInstance().setCookie(url, set);
                            }
                        } catch (Throwable ignored) { }
                        final int fst = st; final String ftext = text;
                                runOnUiThread(() -> web.evaluateJavascript("window.CX_onResponse && window.CX_onResponse(" + fst + "," + JSONObject.quote(ftext) + ");", null));
                    }).start();
                } catch (Throwable ignored) { }
            });
        }
        @JavascriptInterface public void log(String json) {
            runOnUiThread(() -> {
                try {
                    JSONObject o = new JSONObject(json);
                    if (o.optBoolean("silent", false)) return;   // 过程日志不显示，只显示进度
                    String msg = o.optString("msg");
                    engineLogs.add(msg);
                    if (engineLogs.size() > 200) engineLogs.remove(0);
                    refreshEngineUi();
                } catch (Throwable ignored) { }
            });
        }
        @JavascriptInterface public void progress(String json) {
            runOnUiThread(() -> {
                try {
                    JSONObject o = new JSONObject(json);
                    enginePercent = o.optInt("percent", enginePercent);
                    refreshEngineUi();
                } catch (Throwable ignored) { }
            });
        }
        @JavascriptInterface public void done(String json) { runOnUiThread(() -> { engineRunning = false; refreshEngineUi(); }); }
        @JavascriptInterface public void left(String n) {
            runOnUiThread(() -> { engineLogs.add("题库剩余次数：" + n); refreshEngineUi(); });
        }
    }
    private void refreshEngineUi() {
        if (engineStatus != null) engineStatus.setText(engineRunning ? "任务运行中… 进度 " + enginePercent + "%" : (enginePercent > 0 ? "进度 " + enginePercent + "%" : ""));
        if (engineBar != null) engineBar.setProgress(enginePercent);
        if (engineBarTop != null) engineBarTop.setProgress(enginePercent);
        if (enginePercentText != null) enginePercentText.setText(engineRunning || enginePercent > 0 ? enginePercent + "%" : "");
        if (engineProgressRow != null) engineProgressRow.setVisibility((engineRunning || enginePercent > 0) && browsing ? View.VISIBLE : View.GONE);
    }

    private void checkChapters() {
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
    }

    private void buildDashboard() {
        LinearLayout body=Ui.col(this);
        body.setPadding(dp(6),dp(8),dp(6),dp(12));
        scroll.addView(body);
        LinearLayout hero=Ui.card(this);
        LinearLayout intro=Ui.row(this);
        intro.addView(new CxPanel.Symbol(this,module),Ui.lp(dp(50),dp(50)));
        LinearLayout summary=Ui.col(this);
        TextView name=Ui.text(this,19,Ui.text(this),true);
        name.setText(CxPanel.SECTIONS[module]);
        summary.addView(name);
        TextView hint=Ui.text(this,14,Ui.sub(this),false);
        hint.setText(CxPanel.HELP[module]);
        summary.addView(hint,Ui.margin(Ui.lp(FULL,WRAP),0,dp(4),0,0));
        intro.addView(summary,Ui.margin(Ui.lp(0,WRAP,1),dp(14),0,0,0));
        hero.addView(intro);
        hero.addView(Ui.divider(this),Ui.margin(Ui.lp(FULL,dp(1)),0,dp(15),0,dp(13)));
        listStatus=Ui.text(this,14,Ui.sub(this),false);
        hero.addView(listStatus);
        courseActions=Ui.lifeActions(this,"刷新课程",()->load(LIST),"登录学习通",()->load(LOGIN));
        hero.addView(courseActions,Ui.margin(Ui.lp(FULL,WRAP),0,dp(14),0,0));
        activityActions=Ui.lifeActions(this,"课程列表",()->load(LIST),"刷新签到",this::reloadActivities);
        hero.addView(activityActions,Ui.margin(Ui.lp(FULL,WRAP),0,dp(14),0,0));
        enterClass=Ui.lifeAction(this,"打开学习通",false);
        enterClass.setOnClickListener(v->launchCx());
        hero.addView(enterClass,Ui.margin(Ui.lp(FULL,dp(44)),0,dp(8),0,0));
        body.addView(hero,Ui.margin(Ui.lp(FULL,WRAP),0,0,0,dp(14)));
        // 脚本任务卡：只在进入课程页面后（或签到）显示，课程列表页不显示
        LinearLayout engineCard = Ui.card(this);
        TextView eTitle = Ui.text(this,16,Ui.text(this),true);
        eTitle.setText("脚本任务");
        engineCard.addView(eTitle);
        LinearLayout eRow = Ui.row(this);
        TextView startBtn = Ui.lifeAction(this,"开始",true);
        startBtn.setOnClickListener(v -> { if (engineRunning) { web.evaluateJavascript("window.CxEngine && window.CxEngine.stop();", null); engineRunning=false; refreshEngineUi(); } else { if (browsing) injectEngine(""); else toast("请先进入课程页面"); } });
        TextView optBtn = Ui.lifeAction(this,"选项",false);
        optBtn.setOnClickListener(v -> showEngineOptions());
        eRow.addView(startBtn,Ui.margin(Ui.lp(0,dp(44),1),0,dp(8),0,0));
        eRow.addView(optBtn,Ui.lp(0,dp(44),1));
        engineCard.addView(eRow,Ui.margin(Ui.lp(FULL,WRAP),0,dp(8),0,0));
        engineBar = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        engineBar.setMax(100); engineBar.setProgress(enginePercent);
        engineCard.addView(engineBar,Ui.margin(Ui.lp(FULL,dp(10)),0,dp(8),0,dp(6)));
        engineStatus = Ui.text(this,13,Ui.sub(this),false);
        refreshEngineUi();
        engineCard.addView(engineStatus);
        // 过程日志不显示，只留进度条
        engineCard.setVisibility(View.GONE); // 课程列表页不显示，进入课程页后显示
        engineCardRef = engineCard;
        body.addView(engineCard,Ui.margin(Ui.lp(FULL,WRAP),0,0,0,dp(14)));
        if(ai()){
            LinearLayout aiCard=Ui.card(this);
            LinearLayout row=Ui.row(this);
            TextView badge=Ui.text(this,18,Ui.dark(this)?0xffbbbaff:0xff5a50c5,true);
            badge.setText("AI");
            badge.setGravity(android.view.Gravity.CENTER);
            badge.setBackground(Ui.round(this,0x236c60e0,13));
            row.addView(badge,Ui.lp(dp(42),dp(42)));
            LinearLayout labels=Ui.col(this);
            TextView label=Ui.text(this,17,Ui.text(this),true);
            label.setText("AI 答题");
            labels.addView(label);
            TextView detail=Ui.text(this,13,Ui.sub(this),false);
            detail.setText("输入题目与选项，获取参考答案和解析");
            labels.addView(detail,Ui.margin(Ui.lp(FULL,WRAP),0,dp(4),0,0));
            row.addView(labels,Ui.margin(Ui.lp(0,WRAP,1),dp(12),0,dp(6),0));
            TextView arrow=Ui.text(this,22,Ui.sub(this),false);
            arrow.setText("›");
            row.addView(arrow);
            aiCard.addView(row);
            aiCard.setOnClickListener(v->answer(""));
            body.addView(aiCard,Ui.margin(Ui.lp(FULL,WRAP),0,0,0,dp(14)));
        }
        search=Sheets.input(this,"搜索课程或老师","");
        search.setSingleLine(true);
        search.setHintTextColor(Ui.sub(this));
        search.setBackground(Ui.round(this,Ui.cardColor(this),14));
        body.addView(search,Ui.margin(Ui.lp(FULL,WRAP),0,0,0,dp(14)));
        noMatches=Ui.text(this,14,Ui.sub(this),false);
        noMatches.setText("没有匹配的课程");
        noMatches.setGravity(android.view.Gravity.CENTER);
        body.addView(noMatches);
        cards=Ui.col(this);
        body.addView(cards);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable e) {
                String q=e.toString().trim().toLowerCase(java.util.Locale.ROOT);
                int count=0;
                for(int i=0;i<cards.getChildCount();i++){
                    View card=cards.getChildAt(i);
                    boolean show=card.getTag().toString().contains(q);
                    card.setVisibility(show?View.VISIBLE:View.GONE);
                    if(show)count++;
                }
                noMatches.setVisibility(count==0 && cards.getChildCount()>0?View.VISIBLE:View.GONE);
            }
        });
    }

    private String script(String name) {
        try (BufferedReader source = new BufferedReader(new InputStreamReader(getAssets().open(name+".txt"),"UTF-8"))) {
            StringBuilder text = new StringBuilder();
            String line;
            while ((line=source.readLine())!=null) text.append(line).append('\n');
            return text.toString();
        } catch (IOException e) { return "null"; }
    }

    private static boolean isDataPage(String address) {
        if (address == null) return false;
        String path = android.net.Uri.parse(address).getPath();
        return "/mycourse/backclazzdata".equals(path) || "/v2/apis/active/student/activelist".equals(path);
    }

    private void cancelRead() {
        scroll.removeCallbacks(readTimeout);
        if (reader == null) return;
        WebView old = reader;
        reader = null;
        old.setWebViewClient(null);
        old.stopLoading();
        old.destroy();
    }

    private void finishRead(String raw, String error) {
        cancelRead();
        if (raw != null) {
            try { display(new JSONArray(raw)); return; }
            catch (JSONException ignored) { cards.removeAllViews(); }
        }
        listStatus.setText(error != null ? error : attendance == null
            ? "未取得课程，请登录学习通，完成验证后点「课程列表」。" : "未能取得签到活动，请刷新或进入课程查看。");
    }

    // The reader shares the login cookies, but never the visible browser or its back stack.
    private void readData(String url) {
        reader = new WebView(this);
        android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
        cm.setAcceptCookie(true);
        reader.getSettings().setJavaScriptEnabled(true);
        reader.getSettings().setUserAgentString(web.getSettings().getUserAgentString());
        reader.getSettings().setAllowFileAccess(false);
        reader.getSettings().setAllowContentAccess(false);
        reader.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
        reader.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view, String address) {
                if (address.startsWith("https://") && isDataPage(address)) return false;
                scroll.post(()->{ if (reader == view) finishRead(null,null); });
                return true;
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError error) {
                if (req.isForMainFrame()) scroll.post(()->{
                    if (reader == view) finishRead(null,"学习通加载失败，请检查网络后重试。");
                });
            }
            @Override public void onPageFinished(WebView view,String address) {
                if (view != reader) return;
                boolean expected = address != null && android.net.Uri.parse(url).getPath().equals(android.net.Uri.parse(address).getPath());
                view.evaluateJavascript(expected ? script("cx-list") : "null",raw->{
                    if (reader == view && !isDestroyed()) finishRead(raw,null);
                });
            }
        });
        scroll.postDelayed(readTimeout,28000);
        reader.loadUrl(url);
    }

    private void reloadActivities() {
        load(attendance == null ? LIST : attendance.optString("activities",LIST));
    }

    private void launchCx() {
        android.content.Intent intent=getPackageManager().getLaunchIntentForPackage("com.chaoxing.mobile");
        if(intent!=null) startActivity(intent);
        else android.widget.Toast.makeText(this,"请先安装学习通",android.widget.Toast.LENGTH_SHORT).show();
    }

    private void openClass(JSONObject row) {
        String url = row.optString(module==2?"classHome":module==3?"examList":"url","");
        if(url.isEmpty() || module==4){status.setText("课程信息不完整，请刷新课程。");return;}
        load(url);
        routePending = module!=3 && !HOME.equals(url);
        if (module == 0) { pendingEngineStart = "chapters"; }
    }

    private void load(String url) {
        generation++;
        cancelRead();
        routePending=false;
        if (LIST.equals(url) || LOGIN.equals(url)) attendance=null;
        resetHistory=!browsing || LOGIN.equals(url) || NOTICE.equals(url);
        browsing = !isDataPage(url);
        courseActions.setVisibility(attendance==null?View.VISIBLE:View.GONE);
        activityActions.setVisibility(attendance!=null?View.VISIBLE:View.GONE);
        enterClass.setVisibility(activityActions.getVisibility());
        web.stopLoading();
        status=browsing?browserStatus:listStatus;
        nav.setVisibility(browsing?View.VISIBLE:View.GONE);
        browserStatus.setVisibility(nav.getVisibility());
        search.setVisibility(View.GONE);
        search.setText("");
        noMatches.setVisibility(View.GONE);
        scroll.scrollTo(0,0);
        web.getSettings().setCacheMode(browsing ? WebSettings.LOAD_DEFAULT : WebSettings.LOAD_NO_CACHE);
        cards.removeAllViews();
        refresh.setText(module==1?"通知中心":browsing?"课程列表":"刷新课程");
        web.setVisibility(browsing ? View.VISIBLE : View.INVISIBLE);
        web.setLayoutParams(Ui.lp(FULL,browsing ? 0 : 1,browsing ? 1 : 0));
        tools.setVisibility(browsing ? View.VISIBLE : View.GONE);
        if (engineCardRef != null) engineCardRef.setVisibility((browsing && module == 0) || attendance != null ? View.VISIBLE : View.GONE);
        scroll.setVisibility(browsing ? View.GONE : View.VISIBLE);
        refreshEngineUi();
        status.setText(browsing?"正在加载…":attendance==null?"正在同步课程…":"正在查询签到…");
        if (browsing) web.loadUrl(url);
        else readData(url);
    }

    private void display(JSONArray rows) throws JSONException {
        cards.removeAllViews();
        if (attendance!=null) status.setText(attendance.optString("name")+
                (rows.length()==0 ? " · 暂无进行中的签到" : " · "+rows.length()+" 个签到进行中"));
        else status.setText(rows.length()==0 ? "暂未找到课程，请确认已登录正确的学习通账号。" : "我的课程 · "+rows.length()+" 门");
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
            if (attendance!=null) label.setText("打开学习通，按要求完成签到");
            else if (module!=0) label.setText("进入课程查看"+(module==4?"课堂活动":CxPanel.NAMES[module]));
            else if (p!=null) {
                ProgressBar bar = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
                bar.setMax(p.getInt("total"));
                bar.setProgress(p.getInt("done"));
                card.addView(bar,Ui.lp(FULL,dp(10)));
                label.setText("任务点 "+bar.getProgress()+" / "+bar.getMax());
            } else label.setText(HOME.equals(url) ? "在学习通首页选择此课程" : "未返回任务点 · 打开课程查看章节");
            card.addView(label);
            card.setTag((row.getString("name")+" "+teacher).toLowerCase(java.util.Locale.ROOT));
            card.setOnClickListener(v -> {
                if (attendance!=null) {
                    String uid = attendance.optString("uid");
                    load(uid.isEmpty() ? url : url+"&uid="+uid);
                } else if(module==4 && !row.optString("activities").isEmpty()) {
                    attendance = row;
                    reloadActivities();
                } else openClass(row);
            });
            cards.addView(card,Ui.margin(Ui.lp(FULL,WRAP),0,0,0,dp(12)));
        }
        search.setVisibility(attendance==null && rows.length()>0?View.VISIBLE:View.GONE);
        scroll.scrollTo(0,0);
    }

    private void showEngineOptions() {
        LinearLayout body = Ui.col(this);
        ScrollView sv = new ScrollView(this); sv.addView(body);
        Ui.pad(body, dp(18), dp(10), dp(18), dp(10));
        java.util.LinkedHashMap<String, String> toggles = new java.util.LinkedHashMap<>();
        toggles.put("video", "视频任务"); toggles.put("document", "文档/图书/链接");
        toggles.put("work", "章节测试"); toggles.put("live", "直播任务"); toggles.put("chuangguan", "闯关模式");
        toggles.put("doAI", "AI 答题（题库）"); toggles.put("autoSubmit", "正确率达标自动提交");
        final java.util.List<CheckBox> checks = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, String> en : toggles.entrySet()) {
            CheckBox cb = new CheckBox(this);
            cb.setText(en.getValue());
            cb.setTextColor(Ui.text(this));
            cb.setChecked(engineOptions.optBoolean(en.getKey(), en.getKey().equals("video") || en.getKey().equals("document") || en.getKey().equals("autoSubmit")));
            cb.setTag(en.getKey());
            checks.add(cb);
            body.addView(cb);
        }
        final EditText beisu = Sheets.input(this, "视频倍速（1-4）", String.valueOf(engineOptions.optInt("beisu", 1)));
        body.addView(beisu);
        final EditText vg = Sheets.input(this, "最低正确率（0-100）", String.valueOf(engineOptions.optInt("vgqtlv", 85)));
        body.addView(vg);
        final EditText tk = Sheets.input(this, "题库 Token（32 位，留空自动生成）", engineOptions.optString("tkToken", ""));
        body.addView(tk);
        new AlertDialog.Builder(this).setTitle("脚本选项").setView(sv)
            .setNegativeButton("取消", null)
            .setPositiveButton("保存", (d, w) -> {
                try {
                    for (CheckBox cb : checks) engineOptions.put((String) cb.getTag(), cb.isChecked());
                    engineOptions.put("beisu", Integer.parseInt(beisu.getText().toString().trim()));
                    engineOptions.put("vgqtlv", Integer.parseInt(vg.getText().toString().trim()));
                    engineOptions.put("tkToken", tk.getText().toString().trim());
                } catch (Throwable ignored) { }
                toast("已保存");
            }).show();
    }
    private void showEngineLog() {
        TextView tv = Ui.text(this, 12, Ui.text(this), false);
        StringBuilder sb = new StringBuilder();
        for (String l : engineLogs) sb.append(l).append('\n');
        tv.setText(sb.length() == 0 ? "暂无日志" : sb.toString());
        ScrollView sv = new ScrollView(this); sv.addView(tv);
        new AlertDialog.Builder(this).setTitle("任务日志").setView(sv).setPositiveButton("好", null).show();
    }

    @Override public void onBackPressed() {
        if (!browsing) {
            if (attendance!=null) load(LIST); else finish();
            return;
        }
        WebBackForwardList history = web.copyBackForwardList();
        int prev = history.getCurrentIndex()-1;
        if (prev>=0 && !LIST.equals(history.getItemAtIndex(prev).getUrl())) web.goBack();
        else if(module==1)finish();
        else reloadActivities();
    }
    @Override protected void onDestroy() {
        generation++;
        cancelRead();
        web.stopLoading();
        ((ViewGroup)web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
