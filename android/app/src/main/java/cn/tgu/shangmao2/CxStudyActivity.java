package cn.tgu.shangmao2;

import android.text.Editable;
import android.text.TextWatcher;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import org.json.*;
import android.net.Uri;

public final class CxStudyActivity extends CampusScreen {
    private static final String HOME = "https://v8.chaoxing.com/";
    private static final String LOGIN = "https://passport2.chaoxing.com/mlogin?fid=&newversion=true&refer=https%3A%2F%2Fv8.chaoxing.com%2F";
    private static final String LIST = "https://mooc1-api.chaoxing.com/mycourse/backclazzdata?view=json&rss=1";
    private static final String NOTICE = "https://notice.chaoxing.com/pc/notice/myNotice";
    private static final String DESKTOP = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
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
    private boolean browsing, failed;
    private int module;
    private JSONObject selectedCourse;
    private ScrollView chapterScroll;
    private LinearLayout chapterRows;
    private JSONArray chapters = new JSONArray();
    private final boolean[] filters = {true,true,true,true,true,true,true};
    private boolean unfinished, overview, routing, directTried, triedCourseMenu, triedFrame;
    private boolean assessmentOpened;
    private boolean showingAssessmentDetail;
    private String assessmentList;
    private boolean checkingPage;
    private FrameLayout browser;
    private TextView retryPage, solve;
    private String entryPage;
    private static final int SIGN_LOCATION=432;
    private GeolocationPermissions.Callback signLocation;
    private android.app.AlertDialog signLocationDialog;
    private String signLocationOrigin;
    private int signLocationTicket;
    private boolean covered(){ return routing || checkingPage; }
    private void retry(){
        if((overview||routing) && selectedCourse!=null)openClass(selectedCourse);
        else if(checkingPage && entryPage!=null)load(entryPage);
        else web.reload();
    }
    private void unavailable(String message){
        status.setText(message);
        failed=true;
        showContent();
    }

    private String menuSource(String mode){
        String arg=JSONObject.quote(mode);
        if(selectedCourse!=null && !"question".equals(mode)){
            arg=new JSONArray().put(mode).put(selectedCourse.optString("classHome")).put(assessmentOpened?"opened":"entry").toString();
        }
        return script("cx-menu").replace("__MODE__",arg);
    }
    // Wait for the activity/notice HTML to render. Never reveal a raw API
    // response, or treat a blank container as a successful page.
    private void verifyPage(int attempt){
        int ticket=generation;
        web.evaluateJavascript(menuSource("page"),raw->{
            if(ticket!=generation || isDestroyed() || !checkingPage || failed)return;
            if("\"ready\"".equals(raw)){
                checkingPage=false;
                status.setText(module==4?"请按课堂要求本人签到。扫码、定位或手势无法完成时，请打开学习通。":"通知中心");
                showContent();
            } else if(attempt<8 && !"\"json\"".equals(raw)){
                web.postDelayed(()->{
                    if(ticket==generation && !isDestroyed() && checkingPage && !failed)verifyPage(attempt+1);
                },600);
            } else unavailable(module==4?"签到页未加载，请重试或返回刷新活动。":"通知页未加载，请重试或重新登录。");
        });
    }
    private int routeHops;
    private TextView chapterOptions, back;
    private boolean startWhenReady, openingLesson, readingCatalog;
    private final java.util.ArrayList<String> playlist=new java.util.ArrayList<>();
    private boolean continuing, autoPlay, foreground;
    private int watching;
    private boolean inLesson(){ return module==0 && selectedCourse!=null && !overview && chapters.length()>0; }
    private boolean ai(){return module==2 || module==3;}
    private void answer(String text){
        startActivityForResult(new android.content.Intent(this,StudyAIActivity.class).putExtra("question",text)
                .putExtra("page",generation),320);
    }
    @Override protected void onActivityResult(int code,int result,android.content.Intent data){
        super.onActivityResult(code,result,data);
        if(code!=320 || result!=RESULT_OK || data==null || !ai())return;
        String lines=data.getStringExtra("choices");
        int ticket=data.getIntExtra("page",-1);
        if(ticket!=generation || covered() || selectedCourse==null || lines==null){status.setText("页面已变化，请重新识题。");return;}
        web.evaluateJavascript(script("cx-choice").replace("__ANSWERS__",JSONObject.quote(lines)),raw->{
            if(ticket!=generation || isDestroyed())return;
            int count=0;
            try{count=Integer.parseInt(raw);}catch(Exception ignored){}
            status.setText(count>0?"已填入 "+count+" 道选择题，请逐题核对。未交卷。":"没有可匹配的空白选项，请手动核对。");
        });
    }
    private void readMenu(String mode, boolean selection, int attempt) {
        if(selection && (covered() || selectedCourse==null))return;
        int ticket=generation;
        String source=menuSource(mode);
        web.evaluateJavascript(source,raw->{
            if(ticket!=generation || isDestroyed())return;
            String value="";
            try {
                Object item=new JSONTokener(raw).nextValue();
                if(item instanceof String)value=(String)item;
            }catch(Exception ignored){}
            if(selection) {
                if(value.isEmpty()) status.setText("未识别到文本题。请在列表中打开具体题页，等题目加载后再试。");
                else if("__SM_TOO_LONG__".equals(value))status.setText("本页识别内容超过 12000 字。如有分页，请逐页打开后识别。");
                else answer(value);
            } else if("handled".equals(value) || value.startsWith("list:https://")) {
                assessmentOpened=true;
                showingAssessmentDetail="handled".equals(value);
                if(!showingAssessmentDetail)assessmentList=value.substring(5);
                routing=false;
                showContent();
                status.setText("打开题页后可直接识题。将题目发给已配置的模型，可能产生费用。请遵守课程规则。");
            } else if((!value.startsWith("https://") || assessmentOpened) && attempt<8){
                web.postDelayed(()->{if(ticket==generation && !isDestroyed() && routing)readMenu(mode,false,attempt+1);},600);
            } else if(assessmentOpened){
                unavailable("此页无法确认为本班"+mode+"，请重试或返回课程列表。");
            } else {
                if(value.isEmpty() && selectedCourse!=null){
                    if(module==3 && !directTried){
                        directTried=true;
                        value=selectedCourse.optString("examList");
                    }
                    if(value.isEmpty() && !triedCourseMenu){
                        triedCourseMenu=true;
                        value=selectedCourse.optString("url");
                    }
                }
                if(routeHops<3 && value.startsWith("https://") && !value.equals(web.getUrl())){
                    routeHops++;
                    web.loadUrl(value);
                } else {
                    unavailable("未取得本班"+mode+"列表，请重试或重新登录。");
                }
            }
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
        if(module==0)action(nav,"打开学习通",this::launchCx);
        if(module==4)action(nav,"打开学习通",this::openOfficialSign);
        if(ai())solve=action(nav,"识题并作答",()->readMenu("question",true,0));

        root.addView(nav);
        status = Ui.text(this,14,Ui.sub(this),false);
        status.setPadding(dp(6),dp(8),dp(6),dp(8));
        browserStatus=status;
        root.addView(browserStatus);
        chapterScroll = new ScrollView(this);
        chapterRows = Ui.col(this);
        chapterScroll.addView(chapterRows);
        // Keep a full viewport while loading. A 1-pixel WebView prevents
        // course menus that depend on viewport size from being mounted.
        browser=new FrameLayout(this);
        root.addView(browser,Ui.lp(FULL,0,1));
        scroll = new ScrollView(this);
        buildDashboard();
        root.addView(scroll,Ui.lp(FULL,0,1));
        web = new WebView(this);
        browser.addView(web,new FrameLayout.LayoutParams(FULL,FULL));
        browser.addView(chapterScroll,new FrameLayout.LayoutParams(FULL,FULL));
        retryPage=Ui.lifeAction(this,"重试",true);
        retryPage.setOnClickListener(v->retry());
        browser.addView(retryPage,new FrameLayout.LayoutParams(dp(144),dp(46),android.view.Gravity.CENTER));
        tools = Ui.row(this);
        back=action(tools,"返回",this::onBackPressed);
        if(module==0) chapterOptions=action(tools,"选项",()->{
            if(overview)pickProjects(selectedCourse);
            else checkChapters();
        });
        action(tools,"重新加载",this::retry);
        root.addView(tools);
        setContentView(root);
        WebSettings settings = web.getSettings();
        if(module!=4)settings.setUserAgentString(DESKTOP);
        settings.setJavaScriptEnabled(true);
        if(module==0)settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setGeolocationEnabled(module==4);
        web.setWebChromeClient(new WebChromeClient(){
            @Override public void onGeolocationPermissionsShowPrompt(String origin,GeolocationPermissions.Callback callback){
                requestSignLocation(origin,callback);
            }
            @Override public void onGeolocationPermissionsHidePrompt(){finishSignLocation(false);}
        });
        CookieManager.getInstance().setAcceptCookie(true);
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
                finishSignLocation(false);
                if (isDataPage(url)) { load(LIST); return; }
                generation++;
                openingLesson=false;
                if(ai() && selectedCourse!=null)routing=true;
                failed=false;
                showContent();
                status.setText("正在加载…");
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError error) {
                if (browsing && req.isForMainFrame()) {
                    generation++;
                    startWhenReady=openingLesson=readingCatalog=false;
                    unavailable("学习通加载失败，请检查网络后重试。");
                }
            }
            @Override public void onReceivedHttpError(WebView view,WebResourceRequest req,WebResourceResponse error){
                if(browsing && req.isForMainFrame() && covered() && req.getUrl().toString().equals(view.getUrl())){
                    generation++;
                    unavailable("学习通请求失败（"+error.getStatusCode()+"），请重试或重新登录。");
                }
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (!browsing || failed || url == null || !url.equals(view.getUrl())) return;
                if (isDataPage(url)) { load(LIST); return; }
                if (resetHistory) { view.clearHistory(); resetHistory = false; }
                Uri page=Uri.parse(url);
                String host=page.getHost()==null?"":page.getHost();
                String path=page.getPath()==null?"":page.getPath();
                if(url.equals(HOME) || host.startsWith("passport")){
                    checkingPage=routing=overview=startWhenReady=readingCatalog=false;
                    selectedCourse=null;
                    chapters=new JSONArray();
                    showContent();
                    status.setText(module==1?"登录完成后点「通知中心」":"登录完成后点「课程列表」");
                } else if(checkingPage){
                    verifyPage(0);
                } else if(routing){
                    status.setText("正在打开"+CxPanel.NAMES[module]+"列表…");
                    readMenu(CxPanel.NAMES[module],false,0);
                } else if(module==0 && selectedCourse!=null && path.matches("(?i).*/(?:mycourse/(?:studentcourse|stu)|fanyav3)/?")){
                    overview=readingCatalog=true;
                    showContent();
                    readChapters(0);
                } else {
                    overview=startWhenReady=readingCatalog=false;
                    showContent();
                    status.setText("学习通 · "+host);
                    observeLesson(0);
                }
            }
        });
        load(module==1?NOTICE:LIST);
    }

    private void readChapters(int attempt){
        final int ticket=generation;
        web.evaluateJavascript(script("cx-tasks"),raw->{
            if(ticket!=generation || !overview || isDestroyed())return;
            try { chapters=new JSONArray(raw); }
            catch(Exception ignored){ chapters=new JSONArray(); }
            if(chapters.length()==0 && !triedFrame && attempt>=3){
                triedFrame=true;
                web.evaluateJavascript(menuSource("catalog"),reply->{
                    if(ticket!=generation || !overview || isDestroyed())return;
                    try {
                        Object next=new JSONTokener(reply).nextValue();
                        if(next instanceof String && ((String)next).startsWith("https://") && !next.equals(web.getUrl())){
                            web.loadUrl((String)next);
                            return;
                        }
                    }catch(Exception ignored){}
                    readChapters(attempt+1);
                });
                return;
            }
            if(chapters.length()==0 && attempt<10){
                web.postDelayed(()->{if(ticket==generation && overview && !isDestroyed())readChapters(attempt+1);},650);
                return;
            }
            readingCatalog=false;
            if(chapters.length()==0){
                startWhenReady=continuing=false;
                status.setText("未读取到章节，请重新加载或重新登录。");
                renderChapters();
                return;
            }
            renderChapters();
            if(!openingLesson)checkChapters();
        });
    }
    private void renderChapters(){
        chapterRows.removeAllViews();
        chapterScroll.scrollTo(0,0);
        TextView title=Ui.text(this,18,Ui.text(this),true);
        title.setText(selectedCourse.optString("name"));
        chapterRows.addView(title,Ui.margin(Ui.lp(FULL,WRAP),dp(6),dp(10),dp(6),dp(6)));
        TextView count=Ui.text(this,13,Ui.sub(this),false);
        chapterRows.addView(count,Ui.margin(Ui.lp(FULL,WRAP),dp(6),0,0,dp(14)));
        TextView start=Ui.lifeAction(this,"开始刷课",true);
        chapterRows.addView(start,Ui.margin(Ui.lp(FULL,dp(48)),dp(2),0,dp(2),dp(14)));
        JSONArray available=new JSONArray();
        int shown=0;
        for(int i=0;i<chapters.length();i++){
            JSONObject row=chapters.optJSONObject(i);
            if(row==null)continue;
            JSONArray types=row.optJSONArray("tags");
            int type=-1;
            if(types!=null)for(int k=0;k<types.length();k++){
                int flag=types.optInt(k,-1);
                if(flag>=0 && flag<filters.length && filters[flag]){type=flag;break;}
            }
            String state=row.optString("state","");
            if(type<0 || (unfinished && "已完成".equals(state)))continue;
            shown++;
            LinearLayout card=Ui.card(this);
            TextView text=Ui.text(this,16,Ui.text(this),true);
            text.setText(row.optString("title"));
            card.addView(text);
            TextView subtitle=Ui.text(this,13,"已完成".equals(state)?0xff109880:Ui.sub(this),false);
            subtitle.setText(CxProjectPicker.NAMES[type]+(state.isEmpty()?"":"  ·  "+state)+(row.optBoolean("enabled")?"   ›":""));
            card.addView(subtitle,Ui.margin(Ui.lp(FULL,WRAP),0,dp(6),0,0));
            final int index=i;
            if(row.optBoolean("enabled")){
                available.put(index);
                card.setOnClickListener(v->{
                    playlist.clear();
                    autoPlay=false;
                    openLesson("window.smOpenChapter && window.smOpenChapter("+index+")");
                });
            }
            chapterRows.addView(card,Ui.margin(Ui.lp(FULL,WRAP),dp(2),0,dp(2),dp(10)));
        }
        count.setText(chapters.length()==0?"未读取到章节，请登录或重新加载。":shown==0?"没有符合条件的章节，可在选项中调整类型。":
            available.length()==0?"所选章节尚未解锁或暂不可打开，请调整选项。":"已筛选 "+shown+" / "+chapters.length()+" 节");
        start.setEnabled(available.length()>0);
        start.setAlpha(start.isEnabled()?1f:.45f);
        start.setOnClickListener(v->{
            if(openingLesson || readingCatalog || !overview)return;
            playlist.clear();
            for(int k=0;k<available.length();k++){
                JSONObject row=chapters.optJSONObject(available.optInt(k));
                if(!"已完成".equals(row.optString("state")))playlist.add(row.optString("key"));
            }
            if(playlist.isEmpty() && available.length()>0)playlist.add(chapters.optJSONObject(available.optInt(0)).optString("key"));
            playNext(available);
        });
        boolean launch=startWhenReady;
        startWhenReady=false;
        if(continuing)playNext(available);
        else if(launch && start.isEnabled())start.performClick();
    }

    private void playNext(JSONArray available){
        continuing=false;
        if(playlist.isEmpty())return;
        String key=playlist.remove(0);
        int index=-1;
        for(int k=0;k<available.length();k++){
            int i=available.optInt(k);
            if(key.equals(chapters.optJSONObject(i).optString("key"))){
                if(index!=-1){index=-1;break;}
                index=i;
            }
        }
        if(index<0){playlist.clear();status.setText("目录已变化，请重新选择章节。");return;}
        autoPlay=true;
        openLesson("window.smOpenChapter && window.smOpenChapter("+index+")");
    }

    @Override protected void onPause(){
        foreground=false;
        if(web!=null)web.onPause();
        super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();
        foreground=true;
        if(web!=null){web.onResume();observeLesson(0);}
    }
    private void observeLesson(int attempt){
        if(!inLesson() || !foreground)return;
        final int token=++watching, ticket=generation;
        web.postDelayed(()->{
            if(token!=watching || ticket!=generation || !inLesson() || !foreground || isDestroyed())return;
            web.evaluateJavascript(script("cx-lesson").replace("__START__",Boolean.toString(autoPlay)),raw->{
                if(token!=watching || ticket!=generation || !inLesson() || !foreground || isDestroyed())return;
                String state="无法读取播放器状态，请在页面内查看。";
                try{
                    Object result=new JSONTokener(raw).nextValue();
                    if(result instanceof String)state=(String)result;
                }catch(Exception ignored){}
                if("ended".equals(state)){
                    status.setText("视频播放结束");
                    if(autoPlay && !playlist.isEmpty()){
                        java.util.List<String> rest=new java.util.ArrayList<>(playlist);
                        openClass(selectedCourse);
                        playlist.addAll(rest);
                        continuing=true;
                    }
                    return;
                }
                boolean playing=state.startsWith("视频播放中") || state.startsWith("视频已暂停");
                boolean waitingForPlayer=state.equals("正在加载播放器…");
                if(attempt>=5 && state.startsWith("仍在目录")){
                    playlist.clear();
                    autoPlay=false;
                    overview=readingCatalog=true;
                    showContent();
                    status.setText("未进入章节，请选择可用的章节重试。");
                    readChapters(0);
                    return;
                }
                if(waitingForPlayer && attempt>=45){
                    status.setText("播放器加载超时，请重新加载或打开学习通。");
                    return;
                }
                if(playing || attempt>=3)status.setText(state);
                if(playing || waitingForPlayer || attempt<10)observeLesson(attempt+1);
            });
        },attempt==0?450:1200);
    }

    private void openLesson(String action){
        if(!overview || readingCatalog || openingLesson)return;
        final int ticket=generation;
        openingLesson=true;
        status.setText("正在打开章节…");
        web.evaluateJavascript("!!("+action+")",result->{
            if(generation!=ticket || isDestroyed())return;
            openingLesson=false;
            if("true".equals(result)){
                overview=false;
                status.setText("正在加载课程内容…");
                showContent();
                observeLesson(0);
            } else status.setText("本章节暂不可打开，请刷新目录。");
        });
    }

    private void pickProjects(JSONObject course){
        if(course==null || openingLesson || readingCatalog)return;
        CxProjectPicker.show(this,course.optString("name"),filters,unfinished,(values,only,start)->{
            System.arraycopy(values,0,filters,0,filters.length);
            unfinished=only;
            if(overview){
                startWhenReady=start;
                renderChapters();
            }else{
                openClass(course);
                startWhenReady=start && overview;
            }
        });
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
        reader.getSettings().setUserAgentString(DESKTOP);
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

    private boolean isSignPage(Uri url){
        return url!=null && "https".equals(url.getScheme()) && "mobilelearn.chaoxing.com".equals(url.getHost()) &&
                url.getPort()==-1 && url.getUserInfo()==null && "/newsign/preSign".equals(url.getPath());
    }

    private boolean mayUseSignLocation(String origin){
        if(module!=4 || !browsing || attendance==null || failed || entryPage==null || web.getUrl()==null)return false;
        if(!"https://mobilelearn.chaoxing.com".equals(origin) && !"https://mobilelearn.chaoxing.com/".equals(origin))return false;
        return isSignPage(Uri.parse(entryPage)) && isSignPage(Uri.parse(web.getUrl()));
    }

    private void requestSignLocation(String origin,GeolocationPermissions.Callback callback){
        if(signLocation!=null || !mayUseSignLocation(origin)){callback.invoke(origin,false,false);return;}
        signLocation=callback;
        signLocationOrigin=origin;
        signLocationTicket=generation;
        signLocationDialog=new android.app.AlertDialog.Builder(this)
                .setMessage("是否允许本次学习通签到页使用你的当前位置？")
                .setNegativeButton("不允许",(dialog,which)->finishSignLocation(false))
                .setOnCancelListener(dialog->finishSignLocation(false))
                .setPositiveButton("允许本次",(dialog,which)->{
                    if(signLocation==null || signLocationTicket!=generation || !mayUseSignLocation(origin)){
                        finishSignLocation(false);return;
                    }
                    if(checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED ||
                            checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED){
                        finishSignLocation(true);
                    } else requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,
                            android.Manifest.permission.ACCESS_FINE_LOCATION},SIGN_LOCATION);
                }).show();
    }

    private void finishSignLocation(boolean allow){
        GeolocationPermissions.Callback callback=signLocation;
        String origin=signLocationOrigin;
        signLocation=null;
        signLocationOrigin=null;
        if(signLocationDialog!=null){signLocationDialog.dismiss();signLocationDialog=null;}
        if(callback!=null)callback.invoke(origin,allow && signLocationTicket==generation && mayUseSignLocation(origin),false);
    }

    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults){
        super.onRequestPermissionsResult(requestCode,permissions,grantResults);
        if(requestCode!=SIGN_LOCATION || signLocation==null)return;
        boolean granted=checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED ||
                checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)==android.content.pm.PackageManager.PERMISSION_GRANTED;
        if(!granted && signLocationTicket==generation) status.setText("定位权限未开启。可以允许定位后重试，或在学习通 App 签到。");
        finishSignLocation(granted);
    }

    private void openOfficialSign() {
        Uri page=entryPage==null?null:Uri.parse(entryPage);
        if(isSignPage(page)){
            android.content.Intent activity=new android.content.Intent(android.content.Intent.ACTION_VIEW,page)
                    .addCategory(android.content.Intent.CATEGORY_BROWSABLE).setPackage("com.chaoxing.mobile");
            try { startActivity(activity); return; } catch(android.content.ActivityNotFoundException ignored){}
        }
        android.content.Intent official=getPackageManager().getLaunchIntentForPackage("com.chaoxing.mobile");
        String message=official==null?"请安装学习通 App，并在同一课程的签到活动中完成验证。":
                "打开学习通后，请进入同一课程的签到活动。";
        if(official!=null){
            android.widget.Toast.makeText(this,message,android.widget.Toast.LENGTH_LONG).show();
            startActivity(official);
        } else if(isSignPage(page)){
            new android.app.AlertDialog.Builder(this).setMessage(message).setNegativeButton("取消",null)
                    .setPositiveButton("在浏览器打开签到页",(dialog,which)->{
                        try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,page)); }
                        catch(android.content.ActivityNotFoundException ignored){status.setText(message);}
                    }).show();
        } else status.setText(message);
    }

    private void openClass(JSONObject row) {
        String url = row.optString(ai()?"classHome":"url","");
        if(url.isEmpty() || HOME.equals(url) || module==4){status.setText(module==4?"缺少班级信息，请刷新课程。":"课程信息不完整，请刷新课程。");return;}
        load(url,row);
    }

    private void showContent(){
        boolean visible=browsing && !overview && !covered();
        browser.setVisibility(browsing?View.VISIBLE:View.GONE);
        web.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        web.setImportantForAccessibility(visible ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        retryPage.setVisibility(failed && covered()?View.VISIBLE:View.GONE);
        if(solve!=null)solve.setVisibility(visible && assessmentOpened && selectedCourse!=null?View.VISIBLE:View.GONE);
        chapterScroll.setVisibility(overview?View.VISIBLE:View.GONE);
        back.setText(inLesson()?"返回目录":"返回");
        if(chapterOptions!=null) chapterOptions.setText(overview?"选项":"章节进度");
        scroll.setVisibility(browsing?View.GONE:View.VISIBLE);
        tools.setVisibility(browsing?View.VISIBLE:View.GONE);
    }

    private void load(String url) { load(url,null); }

    private void load(String url, JSONObject course) {
        finishSignLocation(false);
        generation++;
        cancelRead();
        failed=overview=routing=directTried=triedCourseMenu=triedFrame=assessmentOpened=showingAssessmentDetail=false;
        assessmentList=null;
        checkingPage=NOTICE.equals(url) || (module==4 && attendance!=null && !isDataPage(url) && !LOGIN.equals(url));
        entryPage=checkingPage?url:null;
        playlist.clear();
        autoPlay=continuing=false;
        startWhenReady=openingLesson=false;
        chapters=new JSONArray();
        routeHops=0;
        selectedCourse=course;
        readingCatalog=overview=course!=null && module==0;
        routing=course!=null && ai();
        chapterRows.removeAllViews();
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
        showContent();
        status.setText(routing?"正在打开"+CxPanel.NAMES[module]+"列表…":browsing?"正在加载…":attendance==null?"正在同步课程…":"正在查询签到…");
        if (browsing) web.loadUrl(url);
        else {
            if(module==0 && web.getUrl()!=null)web.loadUrl("about:blank");
            readData(url);
        }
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
            if(module==0){
                LinearLayout heading=Ui.row(this);
                heading.addView(name,Ui.lp(0,WRAP,1));
                TextView start=Ui.lifeAction(this,"开始刷课",true);
                start.setTextSize(13);
                heading.addView(start,Ui.margin(Ui.lp(dp(88),dp(36)),dp(8),0,0,0));
                card.addView(heading);
            }else card.addView(name);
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
                } else if(module==0)pickProjects(row);else openClass(row);
            });
            cards.addView(card,Ui.margin(Ui.lp(FULL,WRAP),0,0,0,dp(12)));
        }
        search.setVisibility(attendance==null && rows.length()>0?View.VISIBLE:View.GONE);
        scroll.scrollTo(0,0);
    }

    private static boolean chapterPage(String path) {
        return path != null && path.matches("(?i).*/(?:mycourse/(?:stu|studentcourse|studentstudy)|fanyav3)/?");
    }

    @Override public void onBackPressed() {
        if (!browsing) {
            if (attendance!=null) load(LIST); else finish();
            return;
        }
        if(inLesson()){openClass(selectedCourse);return;}
        if(overview||routing){load(LIST);return;}
        if(checkingPage){reloadActivities();return;}
        if(showingAssessmentDetail && assessmentList!=null){
            routing=true;
            showContent();
            web.loadUrl(assessmentList);
            return;
        }
        WebBackForwardList history = web.copyBackForwardList();
        int prev = history.getCurrentIndex()-1;
        if (prev>=0 && ai() && chapterPage(Uri.parse(history.getItemAtIndex(prev).getUrl()).getPath())) load(LIST);
        else if (prev>=0 && !LIST.equals(history.getItemAtIndex(prev).getUrl())) web.goBack();
        else if(module==1)finish();
        else reloadActivities();
    }
    @Override protected void onDestroy() {
        finishSignLocation(false);
        generation++;
        cancelRead();
        web.stopLoading();
        ((ViewGroup)web.getParent()).removeView(web);
        web.destroy();
        super.onDestroy();
    }
}
