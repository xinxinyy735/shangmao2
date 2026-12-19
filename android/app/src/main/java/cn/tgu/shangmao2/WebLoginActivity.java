package cn.tgu.shangmao2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * 校内教务系统的「浏览器页」。
 *
 * 学工号 / 密码是在学校自己的登录页里输入的，本类不读取、不保存、不上传这些输入框的值；
 * 这个 WebView 也【没有】挂任何 JavascriptInterface，避免远程页面拿到本地能力。
 * 只有用户点「抓取课表」时，才执行 assets/www/extract.js 读当前页面的表格文本。
 */
public class WebLoginActivity extends Activity {

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_MODE = "mode";
    public static final String EXTRA_AUTO = "auto";
    public static final String EXTRA_PREFILL = "prefill";
    public static final String EXTRA_RESULT = "courses";

    private static final String PREF = "tgu";
    /** 稳定入口：会先发 GUESTSESSIONID，再 302 到 WebVPN 映射后的「网上办事服务大厅」 */
    private static final String DEFAULT_PORTAL = "https://portal.casb.jsbc.edu.cn:5443/";
    /** 备用：ehall 融合服务平台的 CAS 登录直连 */
    private static final String DEFAULT_EHALL =
            "https://client.casb.jsbc.edu.cn:5443/https/webvpnf632aa79d797ca3e26392ad110ba91c1c5f45d96500c642f102d02b1dfa601fc/authserver/login?service=https://ehall.jsbc.edu.cn/login";
    /** 学习通（超星）v8 */
    private static final String DEFAULT_CX = "https://v8.chaoxing.com/";
    /** 教务课表（学生课表 xskb，带周次和教室），登录后自动跳过去抓 */
    private static final String TIMETABLE_URL =
            "https://jwglqz.jsbc.edu.cn/jsxsd/sso.jsp?jumpUrl=/xskb/xskb_list.do";

    private WebView web;
    /** 主 WebView 用的 client / chrome，门户弹出来的新窗口也复用它们 */
    private WebViewClient mainClient;
    private WebChromeClient mainChrome;
    /** 换 WebView（门户弹窗）时要用的父容器和布局参数 */
    private LinearLayout rootLayout;
    private LinearLayout.LayoutParams webLp;
    private TextView title;
    private TextView uaBtn;
    private ProgressBar bar;
    private String extractJs;
    private String hookJs;
    /** 门户大厅里的入口定位 / 点击反馈脚本（assets/www/tap.js） */
    private String tapJs;
    /** 报修表单自动填写（assets/www/repair.js） */
    private String repairJs;
    private String mode = "admin";
    private String modeLabel = "学校门户";
    private boolean desktopMode;
    /** 只在内存里待一会儿，填进学校表单后立刻清空 */
    private String loginUser = "";
    private String loginPass = "";
    private boolean submitted;
    private boolean autoMode;
    private boolean autoStarted;
    private boolean jumpedToTimetable;
    private boolean jumpedXskb;
    private boolean preparedTerm;
    private String prefillJson;
    private boolean prefilledRepair;
    private String weekMapJson;

    /** 逐周扫一遍课表：返回 {课程名: [周次...]}，用来补全每门课的真实周次 */
    private static final String SWEEP_JS =
            "(async function(){"
            + "function T(el){return (el.innerText||'').trim();}"
            + "function cn(s){var m={一:1,二:2,三:3,四:4,五:5,六:6,七:7,八:8,九:9,十:10};"
            + " if(/^十[一二三四五六七八九]$/.test(s)) return 10+m[s[1]];"
            + " if(s==='十') return 10;"
            + " if(/^[一二三四五六七八九]十$/.test(s)) return m[s[0]]*10;"
            + " if(/^[一二三四五六七八九]十[一二三四五六七八九]$/.test(s)) return m[s[0]]*10+m[s[2]];"
            + " return m[s]||0;}"
            + "var sel=null;"
            + "var all=document.querySelectorAll('select');"
            + "for(var i=0;i<all.length;i++){"
            + " var opts=[].slice.call(all[i].options).map(function(o){return o.text||'';});"
            + " if(opts.some(function(t){return /第[一二三四五六七八九十]+周/.test(t);})){ sel=all[i]; break; }"
            + "}"
            + "if(!sel) return '';"
            + "var map={};"
            + "var opts=[].slice.call(sel.options);"
            + "for(var k=0;k<opts.length;k++){"
            + " var mt=(opts[k].text||'').match(/第([一二三四五六七八九十]+)周/);"
            + " if(!mt) continue;"
            + " var wk=cn(mt[1]); if(!wk||wk>25) continue;"
            + " sel.selectedIndex=k;"
            + " sel.dispatchEvent(new Event('change',{bubbles:true}));"
            + " await new Promise(function(r){setTimeout(r,1000);});"
            + " var tds=document.querySelectorAll('td');"
            + " for(var t=0;t<tds.length;t++){"
            + "  var s=T(tds[t]); if(!s) continue;"
            + "  var lines=s.split('\\n');"
            + "  var nm=(lines[0]||'').trim();"
            + "  if(!nm||nm.length>20) continue;"
            + "  if(!map[nm]) map[nm]=[];"
            + "  if(map[nm].indexOf(wk)<0) map[nm].push(wk);"
            + " }"
            + "}"
            + "return JSON.stringify(map);})()";

    /** 已切到「全部」后，把每门课缺的周次用扫描结果补上 */
    private String mergeWeekMap(String json, String mapJson) {
        try {
            if (mapJson == null || mapJson.isEmpty() || "null".equals(mapJson)) return json;
            JSONObject map = new JSONObject(mapJson);
            if (map.length() == 0) return json;
            JSONObject root = new JSONObject(json);
            org.json.JSONArray courses = root.optJSONArray("courses");
            if (courses == null) return json;
            for (int i = 0; i < courses.length(); i++) {
                JSONObject c = courses.getJSONObject(i);
                org.json.JSONArray ranges = c.optJSONArray("ranges");
                if (ranges != null && ranges.length() > 0) continue;
                String name = c.optString("name", "");
                org.json.JSONArray weeks = map.optJSONArray(name);
                if (weeks == null || weeks.length() == 0) continue;
                int min = 99, max = 0;
                for (int w = 0; w < weeks.length(); w++) {
                    int v = weeks.getInt(w);
                    if (v < min) min = v;
                    if (v > max) max = v;
                }
                org.json.JSONArray r = new org.json.JSONArray();
                r.put(new org.json.JSONArray().put(min).put(max));
                c.put("ranges", r);
                c.put("weeks", new org.json.JSONArray().put(min).put(max));
            }
            return root.toString();
        } catch (Exception e) {
            return json;
        }
    }

    /** 把「周次」下拉切到「全部」 */
    private static final String PREPARE_JS =
            "(function(){"
            + "var ds=document.querySelectorAll('select');"
            + "for(var i=0;i<ds.length;i++){var s=ds[i];"
            + " for(var j=0;j<s.options.length;j++){var t=s.options[j].text||'';"
            + "  if(t.indexOf('全部')>=0){ if(s.selectedIndex!==j){ s.selectedIndex=j;"
            + "   s.dispatchEvent(new Event('change',{bubbles:true})); return 'set'; } return 'already'; }"
            + " }"
            + "}"
            + "return 'noselect';})()";
    private boolean clickedInHall;
    private int tapTries;
    private boolean triedOtherUA;
    private int clickTries;
    private int autoTries;
    private int autofillTries;
    private final android.os.Handler uiHandler = new android.os.Handler();

    /* ---- 坐标点击的状态 ---- */
    /** tap.js 已经注入到当前页 */
    private boolean tapJsReady;
    /** 正在找入口 / 试探 / 点，别叠加另一次 */
    private boolean tapBusy;
    /** 这一页量过换算比例了（页面缩放变了要重量） */
    private boolean tapCalibrated;
    /** 估出来的「设备像素 / CSS 像素」再乘这个修正系数 */
    private float tapCalK = 1f;
    /** 试探时用的候选系数下标 */
    private int tapStep;
    private float tapX;
    private float tapY;
    private String tapLabel = "";
    private String tapUrlBase = "";
    private int tapOpBase = -1;
    /** 「大厅里没找到入口」只提示一次，免得每页都弹 */
    private boolean warnedNoEntry;
    /** 同一个页面上的同一个入口最多点两次，防止门户原地刷新时来回点 */
    private final java.util.HashMap<String, Integer> tapSeen = new java.util.HashMap<String, Integer>();
    /** 这一页点了 3 下都没反应之后，同一页同一个入口就别再点了 */
    private String tapNote = "";
    /** 页面代号：换页 / 换 WebView 时加一，旧页面排下的定时器一看代号变了就收手 */
    private int pageGen;
    /** JS 直接 click 兜底的次数 */
    private int jsClickTries;
    /** 每步先试「JS 直接点」的次数（学工平台的 tab/卡片吃合成 click） */
    private int jsFirstTries;
    /** 自动流程走了多久（用来判断是不是卡住了） */
    private final long flowStartedAt = SystemClock.elapsedRealtime();
    /** 卡住之后是否已经交给用户手动 */
    private boolean handedOff;
    /** 空结果自动重试次数（用户无感，最多 2 次） */
    private int autoRetries;
    /** 往右拨 tab 条的次数（宿舍服务 tab 可能被藏起来） */
    private int tabScrollTries;
    /** 连点几步了（门户 SPA 换路由不会触发 onPageFinished） */
    private int navSteps;
    /** 报修/宿舍：按步骤推进（地址没变也允许放过） */
    private boolean stepMode;
    /** 报修类型的选择框只弹一次 */
    private boolean repairTypePicked;
    /** 抓课表时「周次」下拉的文字，写进日志方便定位 */
    private String lastZcText = "";
    /** 为了拿到带周次的课表，最多再跳几次「学期理论课表」 */
    private int theoryJumpTries;
    /** 课表已经抓过一次了（重载/兜底定时器可能重复触发） */
    private boolean timetableGrabbed;
    /** 逐周扫描的代号：JS 回调一直不来时超时兜底 */
    private int sweepGen;
    /** 当前页是一坨 JSON（登录失效之类），点它抓它都没意义 */
    private boolean jsonDeadEnd;

    /** 试探点击的候选换算系数（相对 baseK）；从大到小，落点越界时退一档 */
    private static final float[] PROBE_K = {1f, 0.5f, 0.25f, 2f};

    /** 门户大厅里各模式要点的入口，按优先级排（门户会自己生成 webvpn token 再跳转） */
    private static final String WANTS_ADMIN = "['我的课表','教务管理系统','学生课表信息']";
    private static final String WANTS_DORM = "['宿舍卫生','宿舍服务','学工服务平台']";
    private static final String WANTS_REPAIR = "['办事大厅','学工服务','宿舍报修','报修申请','报修']";

    /** 后台门户是给电脑做的，手机 UA 进去会拿到残缺的移动版；默认后台用桌面 UA */
    private static final String UA_DESKTOP =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        mode = getIntent().getStringExtra(EXTRA_MODE);
        if (mode == null) mode = "admin";
        modeLabel = "admin".equals(mode) ? "学校门户"
                : ("cx".equals(mode) ? "学习通"
                : ("dorm".equals(mode) ? "宿舍卫生"
                : ("repair".equals(mode) ? "宿舍报修" : "融合服务平台")));
        // 门户桌面版才有「我的课表」卡片，默认桌面；抓不到会自动切手机版再试
        desktopMode = prefs().getBoolean("desktop_" + mode, !"cx".equals(mode));

        String url = getIntent().getStringExtra(EXTRA_URL);
        if (url == null || url.trim().isEmpty()) {
            url = prefs().getString("url_" + mode, defUrl());
        }
        extractJs = readAsset("www/extract.js");
        hookJs = readAsset("www/hook.js");
        tapJs = readAsset("www/tap.js");
        repairJs = readAsset("www/repair.js");
        loginUser = getIntent().getStringExtra("user") == null ? "" : getIntent().getStringExtra("user");
        loginPass = getIntent().getStringExtra("pass") == null ? "" : getIntent().getStringExtra("pass");
        autoMode = getIntent().getBooleanExtra(EXTRA_AUTO, false);
        prefillJson = getIntent().getStringExtra(EXTRA_PREFILL);
        if (loginUser.isEmpty()) {
            String realm = "cx".equals(mode) ? Creds.CX : Creds.PORTAL;
            loginUser = Creds.user(this, realm);
            if (loginPass.isEmpty()) loginPass = Creds.pass(this, realm);
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#F4F4F7"));

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(6), dp(8), dp(8), dp(8));
        toolbar.setBackgroundColor(Color.parseColor("#FFFFFF"));

        toolbar.addView(button("‹ 返回", 0xCC333333, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onBack();
            }
        }));
        title = button(modeLabel, 0xFF17171B, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editUrl();
            }
        });
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        title.setLayoutParams(tp);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.addView(title);
        uaBtn = button(desktopMode ? "手机" : "桌面", 0xCC333333, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                desktopMode = !desktopMode;
                prefs().edit().putBoolean("desktop_" + mode, desktopMode).apply();
                applyUA();
                uaBtn.setText(desktopMode ? "手机" : "桌面");
                web.reload();
            }
        });
        toolbar.addView(uaBtn);
        toolbar.addView(button("⟳", 0xCC333333, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                web.reload();
            }
        }));
        TextView grab = button("获取", 0xFFFFFFFF, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                grab();
            }
        });
        grab.setBackgroundColor(Color.parseColor("#16161A"));
        grab.setPadding(dp(12), dp(7), dp(12), dp(7));
        toolbar.addView(grab);
        root.addView(toolbar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setVisibility(View.GONE);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        initNavTodo();
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        applyUA();
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        mainClient = new WebViewClient() {
            @Override
            public void onPageStarted(WebView v, String u, android.graphics.Bitmap favicon) {
                // 门户用 window.open 打开业务系统（webvpn 那套流程要靠原页面继续跑完拿 cookie），
                // 所以不能把 window.open 改成当前页跳转；等新窗口有真内容了，把它换上来
                if (web != null && v != web && u != null && !u.startsWith("about:")) {
                    adoptPopup(v);
                }
            }

            @Override
            public void onPageFinished(WebView v, String u) {
                if (v != web) return;
                pageGen++;
                if (title != null) title.setText(modeLabel + " · " + shortTitle(u));
                // 有的接口直接把 JSON 当页面显示（门户登录失效就是 {"flag1":2,"msgContent":"请先登录系统"}），
                // 这种页面没法点也没法抓，至少要把话说清楚
                checkJsonBody(v);
                // 单页应用的数据在接口里，页面加载完后挂钩子旁听本页请求
                if (hookJs != null && !hookJs.isEmpty()) v.evaluateJavascript(hookJs, null);
                // 入口定位 / 点击反馈 + 接管 window.open（卡片就是用它打开教务的）
                injectTap(v);
                tapJsReady = true;
                tapBusy = false;
                tapCalibrated = false;
                tapCalK = 1f;
                tapStep = 0;
                tapTries = 0;
                tapOpBase = -1;

                if (autoMode) setProgress(40, "正在打开页面");
                boolean isLoginPage = u != null && u.contains("authserver/login");
                if (isLoginPage) {
                    autofillOnce();
                    return;
                }

                // 学习通：登录后如果页面上有成绩表/作业表就顺手抽一次，结果写日志（成绩主要在这里，不在正方）
                if ("cx".equals(mode) && u != null && (u.contains("chaoxing") || u.contains("fanya"))
                        && !cxGrabbed) {
                    cxGrabbed = true;
                    v.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (web == null) return;
                            web.evaluateJavascript(extractJs, new android.webkit.ValueCallback<String>() {
                                @Override
                                public void onReceiveValue(String value) {
                                    String json = unwrap(value);
                                    int ns = 0, nh = 0;
                                    try {
                                        JSONObject o = new JSONObject(json);
                                        JSONArray a = o.optJSONArray("scores");
                                        JSONArray b = o.optJSONArray("homework");
                                        ns = a == null ? 0 : a.length();
                                        nh = b == null ? 0 : b.length();
                                    } catch (Exception ignored) { }
                                    android.util.Log.i("tgu", "cx url=" + shortUrl(web.getUrl())
                                            + " scores=" + ns + " homework=" + nh);
                                }
                            });
                        }
                    }, 2500);
                }

                // 学习页：进到正方后直接去「成绩查询」，把成绩表抓下来（考试安排同理再跳一次）
                if (autoMode && "study".equals(mode) && u != null && u.contains("/jsxsd/")) {
                    if (!u.contains("/kscj/")) {
                        jumpToScores();
                    } else {
                        grabScores();
                    }
                    return;
                }

                // 已经进到正方：个人中心默认只显示“本周课表”，没有周次区间。
                // 换成「培养管理 → 学期理论课表」那张总表（xskb_list），才有 6-18(周) 这种数据。
                if (autoMode && "admin".equals(mode) && u != null
                        && u.contains("/jsxsd/") && !u.contains("xskb_list.do") && !jumpedXskb) {
                    jumpedXskb = true;
                    String prefix = u.substring(0, u.indexOf("/jsxsd/"));
                    progressMsg("切到「学期理论课表」抓全部周次");
                    v.loadUrl(prefix + "/jsxsd/xskb/xskb_list.do");
                    return;
                }

                // 学期理论课表：单元格里本来就带「6-18(周)」，所以先直接抓，抓不到周次才去逐周扫。
                // 注意这页几个 select 的 onchange 都是 Form1.submit()，切周次等于整页重载，
                // 以前「先切全部再逐周扫」会被这次重载打断，最后什么都抓不到。
                if (autoMode && u != null && u.contains("xskb_list")) {
                    if (!preparedTerm) {
                        preparedTerm = true;
                        v.evaluateJavascript(PREPARE_JS, new android.webkit.ValueCallback<String>() {
                            @Override
                            public void onReceiveValue(String value) {
                                String r = unwrap(value);
                                if (r != null && r.startsWith("already")) {
                                    grabTimetable();          // 已经是「(全部)」，直接抓
                                } else {
                                    progressMsg("已切到「全部」周次，等页面重载");
                                    uiHandler.postDelayed(new Runnable() {
                                        @Override
                                        public void run() {
                                            grabTimetable();      // 万一没触发重载，4 秒后照样抓
                                        }
                                    }, 4000);
                                }
                            }
                        });
                        // 切周次会触发提交，回调可能来不及回来：重载后的 onPageFinished 会再进来
                        uiHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                grabTimetable();
                            }
                        }, 6000);
                        return;
                    }
                    grabTimetable();
                    return;
                }

                // 报修：直达模式。只有 H5 真带了预填内容时才帮它写进去，其它什么都不做
                //（以前这里会注入自动填 + 弹「选报修类型」，现在改成让用户在门户的树里自己选）
                if ("repair".equals(mode) && !prefilledRepair
                        && prefillJson != null && !prefillJson.isEmpty()) {
                    prefilledRepair = true;
                    final String pj = prefillJson;
                    uiHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (web == null) return;
                            injectRepairFill(pj);
                            progressMsg("报修信息已自动填入，检查后点提交");
                            uiHandler.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    reportRepairPicked();
                                }
                            }, 2600);
                        }
                    }, 3000);
                }

                // 每一页加载完都重新尝试：大厅是 SPA，页面可能分几次渲染
                if (autoMode) {
                    clickTries = 0;
                    autoClickEntry();
                    // 报修是表单页，没有数据可抓，自动跳过去就停
                    if (!"repair".equals(mode)) scheduleAutoGrab();
                }
            }
        };
        web.setWebViewClient(mainClient);
        // 门户常用 window.open 打开业务系统：这里给它们开真窗口，再换上来看
        web.getSettings().setSupportMultipleWindows(true);
        web.getSettings().setJavaScriptCanOpenWindowsAutomatically(true);
        mainChrome = new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture,
                                          android.os.Message resultMsg) {
                WebView tmp = newPopup();
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(tmp);
                resultMsg.sendToTarget();
                return true;
            }
        };
        web.setWebChromeClient(mainChrome);

        rootLayout = root;
        webLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(web, webLp);

        setContentView(root);
        if (autoMode) {
            // 进度面板只是装饰，任何异常都不能把获取打断
            try {
                showProgress("repair".equals(mode) ? "正在打开报修"
                        : ("dorm".equals(mode) ? "正在获取宿舍卫生" : "正在获取课表"));
                setProgress(12, "正在登录门户");
            } catch (Throwable t) {
                android.util.Log.w("tgu", "progress overlay failed: " + t);
                progressOverlay = null;
            }
        }
        web.loadUrl(url);
    }

    /** 门户 window.open 出来的窗口：配置和主 WebView 一致，事件走同一个 client */
    private WebView newPopup() {
        WebView tmp = new WebView(this);
        WebSettings ts = tmp.getSettings();
        ts.setJavaScriptEnabled(true);
        ts.setDomStorageEnabled(true);
        ts.setDatabaseEnabled(true);
        ts.setSupportZoom(true);
        ts.setBuiltInZoomControls(true);
        ts.setDisplayZoomControls(false);
        ts.setTextZoom(100);
        ts.setSupportMultipleWindows(true);
        ts.setJavaScriptCanOpenWindowsAutomatically(true);
        if (web != null) {
            WebSettings ms = web.getSettings();
            try {
                ts.setUserAgentString(ms.getUserAgentString());
                ts.setUseWideViewPort(desktopMode);
                ts.setLoadWithOverviewMode(desktopMode);
            } catch (Throwable ignored) { }
        }
        try { CookieManager.getInstance().setAcceptThirdPartyCookies(tmp, true); } catch (Throwable ignored) { }
        tmp.setWebViewClient(mainClient);
        tmp.setWebChromeClient(mainChrome);
        return tmp;
    }

    /** 把门户弹出来的窗口换到界面位置上，旧的收掉 */
    private void adoptPopup(WebView v) {
        if (v == null || v == web || rootLayout == null) return;
        pageGen++;
        WebView old = web;
        try { if (old != null) rootLayout.removeView(old); } catch (Throwable ignored) { }
        web = v;
        try { rootLayout.addView(web, webLp); } catch (Throwable ignored) { }
        if (old != null && old != v) {
            try {
                old.stopLoading();
                old.loadUrl("about:blank");
                old.destroy();
            } catch (Throwable ignored) { }
        }
        // 新窗口是新页面：入口定位、抓取都从头来
        clickTries = 0;
        tapBusy = false;
        tapJsReady = false;
        tapCalibrated = false;
        tapCalK = 1f;
        tapTries = 0;
        autoStarted = false;
        autoTries = 0;
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private TextView button(String text, int color, View.OnClickListener l) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setTextColor(color);
        tv.setPadding(dp(10), dp(8), dp(10), dp(8));
        tv.setOnClickListener(l);
        return tv;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private String shortTitle(String url) {
        try {
            String host = android.net.Uri.parse(url).getHost();
            return host == null ? "教务系统" : host;
        } catch (Exception e) {
            return "教务系统";
        }
    }

    private void onBack() {
        if (web != null && web.canGoBack()) web.goBack();
        else finish();
    }

    @Override
    public void onBackPressed() {
        onBack();
    }

    private String defUrl() {
        if ("cx".equals(mode)) return DEFAULT_CX;
        if ("admin".equals(mode) || "dorm".equals(mode) || "repair".equals(mode)) return DEFAULT_PORTAL;
        return DEFAULT_EHALL;
    }

    /** 桌面 UA 让后台门户按 PC 版渲染（它本来就不是给手机做的） */
    private void applyUA() {
        WebSettings s = web.getSettings();
        if (desktopMode) {
            s.setUserAgentString(UA_DESKTOP);
            s.setUseWideViewPort(true);
            s.setLoadWithOverviewMode(true);
        } else {
            s.setUserAgentString(null);
            s.setUseWideViewPort(false);
            s.setLoadWithOverviewMode(false);
        }
        s.setTextZoom(100);
    }

    /** 长按标题可以改地址（WebVPN 的链接经常带一次性 token） */
    private void editUrl() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        input.setText(prefs().getString("url_" + mode, defUrl()));
        input.setSelection(input.getText().length());
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);

        new AlertDialog.Builder(this)
                .setTitle(modeLabel + " 地址")
                .setMessage("把「" + modeLabel + "」的完整链接粘进来（带 webvpn 的那条）。")
                .setView(input)
                .setPositiveButton("打开", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String u = input.getText().toString().trim();
                        if (u.isEmpty()) return;
                        if (!u.startsWith("http")) u = "https://" + u;
                        prefs().edit().putString("url_" + mode, u).apply();
                        web.loadUrl(u);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void grab() {
        if (extractJs == null || extractJs.isEmpty()) {
            progressMsg("缺少解析脚本");
            return;
        }
        progressMsg("正在识别…");
        // 记住这次能用的页面地址（SPA 的 hash 路由会变），下次直接开到这一页
        try {
            String cur = web.getUrl();
            if (cur != null && cur.startsWith("http")) {
                prefs().edit().putString("url_" + mode, cur).apply();
            }
        } catch (Exception ignored) { }
        web.evaluateJavascript(extractJs, new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                onExtracted(value);
            }
        });
    }

    /**
     * 在「学期理论课表」页直接抓：单元格里已经带周次区间，抓到了就收工。
     *
     * 但必须先确认「这页是不是全部周次」：个人中心那张「本周课表」也有课程，
     * 格子却没写周次——抓回来会变成「只有本周有课、而且被当成 1-18 周」，
     * 正是「本期课程对了但未来课程没有、周次还乱」的原因。所以：
     *   · 大部分课程没有周次区间 → 不当成功，跳到学期理论课表重来；
     *   · 真跳不过去才逐周扫（那一步会触发整页重载，只作兜底）。
     */
    private void grabTimetable() {
        if (web == null || timetableGrabbed) return;
        setProgress(72, "正在解析课表");
        timetableGrabbed = true;
        final int gen = pageGen;
        // 先看一眼「周次」下拉当前是什么，日志里有它就能判断抓的是不是全部周次
        web.evaluateJavascript("(function(){var ss=document.querySelectorAll('select');"
                + "for(var i=0;i<ss.length;i++){var s=ss[i];if(!s.options||!s.options.length)continue;"
                + "var hasAll=false;for(var j=0;j<s.options.length;j++){"
                + " if(String(s.options[j].text||'').indexOf('全部')>=0){hasAll=true;break;}}"
                + "if(!hasAll)continue;var o=s.options[s.selectedIndex];"
                + "return o?String(o.text||'').trim():'';}return '';})()",
                new android.webkit.ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String zv) {
                        if (web == null || gen != pageGen) { timetableGrabbed = false; return; }
                        lastZcText = unwrap(zv);
                        web.evaluateJavascript(extractJs, new android.webkit.ValueCallback<String>() {
                            @Override
                            public void onReceiveValue(String value) {
                                onTimetableExtracted(gen, unwrap(value));
                            }
                        });
                    }
                });
    }

    private void onTimetableExtracted(int gen, String json) {
        if (web == null) return;
        if (gen != pageGen) { timetableGrabbed = false; return; }
        int[] c = countCourses(json);
        android.util.Log.i("tgu", "tt url=" + shortUrl(web.getUrl())
                + " courses=" + c[0] + " withRange=" + c[1] + " zc=" + lastZcText);
        if (c[0] == 0) {
            timetableGrabbed = false;
            jumpToTheoryTable("这页没有课表");
            return;
        }
        // 少于一半的课带周次 → 抓的是「本周课表」那种页，不能就这么同步
        if (c[1] * 2 < c[0]) {
            timetableGrabbed = false;
            jumpToTheoryTable("这页没写周次（" + c[1] + "/" + c[0] + "）");
            return;
        }
        finishWith(json);
    }

    /** 数一下 courses 数量，以及其中带周次区间的数量 */
    private int[] countCourses(String json) {
        int total = 0, withRange = 0;
        try {
            JSONArray cs = new JSONObject(json).optJSONArray("courses");
            if (cs != null) {
                total = cs.length();
                for (int i = 0; i < cs.length(); i++) {
                    JSONArray r = cs.getJSONObject(i).optJSONArray("ranges");
                    if (r != null && r.length() > 0) withRange++;
                }
            }
        } catch (Exception ignored) { }
        return new int[]{total, withRange};
    }

    /** 跳到「学期理论课表」；已经在这页还跳，就退回逐周扫 */
    /** 学习页：切到正方「成绩查询」 */
    private boolean jumpedScores;
    private boolean scoresGrabbed;
    /** 学习通页面是否已经抽过一次 */
    private boolean cxGrabbed;

    private void jumpToScores() {
        if (web == null || jumpedScores) return;
        String u = web.getUrl() == null ? "" : web.getUrl();
        int at = u.indexOf("/jsxsd/");
        if (at < 0) return;
        jumpedScores = true;
        web.loadUrl(u.substring(0, at) + "/jsxsd/kscj/cjcx_list");
    }

    /** 抓成绩：直接复用 extract.js（它里面有 parseScores），只把 scores 数出来写日志 */
    private void grabScores() {
        if (web == null || scoresGrabbed) return;
        scoresGrabbed = true;
        final int gen = pageGen;
        web.evaluateJavascript(extractJs, new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                if (web == null) return;
                if (gen != pageGen) { scoresGrabbed = false; return; }
                String json = unwrap(value);
                int n = 0;
                try {
                    JSONObject o = new JSONObject(json);
                    JSONArray a = o.optJSONArray("scores");
                    n = a == null ? 0 : a.length();
                } catch (Exception ignored) { }
                android.util.Log.i("tgu", "scores url=" + shortUrl(web.getUrl()) + " n=" + n);
                if (n == 0) {
                    scoresGrabbed = false;
                    progressMsg("这页没有成绩表，先留在教务里手动看一眼");
                    return;
                }
                finishWith(json);
            }
        });
    }
    private void jumpToTheoryTable(String why) {
        if (web == null) return;
        String u = web.getUrl() == null ? "" : web.getUrl();
        if (theoryJumpTries >= 2) {
            progressMsg(why + "，逐周扫一遍");
            sweepWeeks();
            return;
        }
        int at = u.indexOf("/jsxsd/");
        if (at < 0) {
            progressMsg(why + "，没找到教务入口，请手动进「学期理论课表」");
            return;
        }
        theoryJumpTries++;
        String prefix = u.substring(0, at);
        progressMsg(why + "，切到「学期理论课表」重新抓");
        preparedTerm = false;       // 新页面上再确认一次「(全部)」
        jumpedXskb = true;
        web.loadUrl(prefix + "/jsxsd/xskb/xskb_list.do");
    }

    private String shortUrl(String u) {
        if (u == null) return "";
        int q = u.indexOf('?');
        String s = q > 0 ? u.substring(0, q) : u;
        return s.length() > 80 ? s.substring(0, 80) : s;
    }

    private boolean hasWeekRanges(String json) {
        return countCourses(json)[1] > 0;
    }

    /** 逐周扫一遍（补全每门课的真实周次），扫完再正式抓 */    private void sweepWeeks() {
        if (web == null) { scheduleAutoGrab2(); return; }
        // 先把课表滚到屏幕中央、并整体缩放适配宽度，省得用户自己拖
        web.evaluateJavascript(
                "(function(){try{"
                + "var t=document.querySelector('table');if(t){t.scrollIntoView({block:'center'});}"
                + "var w=document.documentElement.scrollWidth||0, vw=window.innerWidth||360;"
                + "if(w>vw*1.15){document.documentElement.style.zoom=(vw/w*0.98).toFixed(3);}"
                + "}catch(e){}})()", null);
        progressMsg("正在逐周核对课表…");
        // 切「周次」下拉有两种实现：页面自己刷新表格，或者整页提交重载。
        // 后者会让下面这个 JS 连同页面一起消失、回调永远不来——加一道超时，别把整个流程卡死在这儿。
        final int gen = ++sweepGen;
        web.evaluateJavascript(SWEEP_JS, new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                if (gen != sweepGen) return;
                weekMapJson = unwrap(value);
                sweepGen++;
                scheduleAutoGrab2();
            }
        });
        uiHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (gen != sweepGen) return;   // 回调已经回来了
                sweepGen++;
                weekMapJson = null;            // 没扫到：按页面自带的周次来
                progressMsg("周次没扫完（切周次像整页刷新），直接抓当前页");
                scheduleAutoGrab2();
            }
        }, 15000);
    }

    /* ================= 抓取进度（只看进度 + 日志，不展示网页过程） ================= */

    private View progressOverlay;
    private TextView progressTitle;
    private TextView progressLog;
    private TextView progressPct;
    private android.widget.ProgressBar progressBar;
    private android.widget.ScrollView progressScroll;
    private int progressTarget;
    private int progressShown;
    private final android.os.Handler progressHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            if (progressOverlay == null) return;
            if (progressShown < progressTarget) {
                // 慢一点、连续地爬，看起来就是「一直在前进」
                int step = Math.max(1, (progressTarget - progressShown) / 12);
                progressShown = Math.min(progressTarget, progressShown + step);
                progressBar.setProgress(progressShown);
                progressHandler.postDelayed(this, 90);
            } else {
                progressHandler.postDelayed(this, 240);
            }
        }
    };

    private void showProgress(String title) {
        if (progressOverlay != null) {
            progressTitle.setText(title);
            return;
        }
        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(Color.parseColor("#F4F4F7"));
        wrap.setClickable(true);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(24), dp(26), dp(24), dp(22));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(22));
        bg.setColor(Color.WHITE);
        card.setBackground(bg);

        TextView icon = new TextView(this);
        icon.setText("☁");
        icon.setTextSize(30);
        icon.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable cir = new android.graphics.drawable.GradientDrawable();
        cir.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        cir.setColor(Color.parseColor("#EDF1FA"));
        icon.setBackground(cir);
        card.addView(icon, new LinearLayout.LayoutParams(dp(64), dp(64)));

        progressTitle = new TextView(this);
        progressTitle.setText(title);
        progressTitle.setTextColor(Color.parseColor("#1B1B20"));
        progressTitle.setTextSize(21);
        progressTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        progressTitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(16);
        card.addView(progressTitle, tlp);

        TextView sub = new TextView(this);
        sub.setText("正在从系统同步最新数据，请稍候");
        sub.setTextColor(Color.parseColor("#7B7B85"));
        sub.setTextSize(13);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(7);
        card.addView(sub, slp);

        // 连续前进的进度条
        progressBar = new android.widget.ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        if (progressBar.getProgressDrawable() != null) {
            progressBar.getProgressDrawable().setColorFilter(
                    Color.parseColor("#2C5BD6"), android.graphics.PorterDuff.Mode.SRC_IN);
        }
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        blp.topMargin = dp(18);
        card.addView(progressBar, blp);

        progressPct = new TextView(this);
        progressPct.setTextColor(Color.parseColor("#2C5BD6"));
        progressPct.setTextSize(12);
        progressPct.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(10);
        card.addView(progressPct, plp);

        // 日志区：当前进度都写在这里，不再弹 toast
        progressLog = new TextView(this);
        progressLog.setTextColor(Color.parseColor("#3A3A42"));
        progressLog.setTextSize(11.5f);
        progressLog.setLineSpacing(dp(3), 1f);
        progressLog.setPadding(dp(12), dp(10), dp(12), dp(10));
        android.graphics.drawable.GradientDrawable lb = new android.graphics.drawable.GradientDrawable();
        lb.setCornerRadius(dp(12));
        lb.setColor(Color.parseColor("#F5F7F1"));
        progressLog.setBackground(lb);

        progressScroll = new android.widget.ScrollView(this);
        progressScroll.addView(progressLog);
        // 日志区高度按屏幕算：小屏别把卡片顶出屏幕
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int logH = Math.max(dp(90), Math.min(dp(150), (int) (screenH * 0.24f)));
        LinearLayout.LayoutParams loglp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, logH);
        loglp.topMargin = dp(14);
        card.addView(progressScroll, loglp);

        ProgressBar spin = new ProgressBar(this);
        spin.setIndeterminate(true);
        LinearLayout.LayoutParams splp = new LinearLayout.LayoutParams(dp(24), dp(24));
        splp.topMargin = dp(14);
        card.addView(spin, splp);

        // 自适应：窄屏占 92%，大屏最多 420dp，平板上卡片不会被拉太长
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.min((int) (screenW * 0.92f), dp(420));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        wrap.addView(card, clp);

        ViewGroup content = findViewById(android.R.id.content);
        content.addView(wrap, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        progressOverlay = wrap;
        progressShown = 0;
        progressTarget = 0;
        progressHandler.post(progressTicker);
        setProgress(8, "启动获取引擎");
    }

    /** 更新百分比（进度条会自己慢慢追上去） */
    private void setProgress(final int pct, final String label) {
        progressTarget = Math.max(progressTarget, Math.max(0, Math.min(100, pct)));
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (progressOverlay == null) return;
                progressPct.setText(progressTarget + "%" + (label == null || label.isEmpty() ? "" : " · " + label));
                if (label != null && !label.isEmpty()) logProgress(label);
            }
        });
    }

    /** 往日志区追加一行（带时间），同时作为「不再弹 toast」的提示通道 */
    private void logProgress(final String msg) {
        if (msg == null || msg.isEmpty()) return;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (progressLog == null) return;
                String t = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.CHINA)
                        .format(new java.util.Date());
                CharSequence old = progressLog.getText();
                StringBuilder sb = new StringBuilder(old == null ? "" : old);
                if (sb.length() > 0) sb.append('\n');
                sb.append(t).append("  ").append(progressTarget).append("%  ").append(msg);
                progressLog.setText(sb);
                progressScroll.post(new Runnable() {
                    @Override
                    public void run() {
                        if (progressScroll != null) progressScroll.fullScroll(View.FOCUS_DOWN);
                    }
                });
            }
        });
    }

    /** 有进度面板时写进日志，没有时才用 toast */
    private void progressMsg(String msg) {
        if (progressOverlay != null) {
            logProgress(msg);
        } else {
            Toast.makeText(this, msg == null ? "" : msg, Toast.LENGTH_SHORT).show();
        }
    }

    private void hideProgress() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                progressHandler.removeCallbacks(progressTicker);
                if (progressOverlay == null) return;
                ViewGroup parent = (ViewGroup) progressOverlay.getParent();
                if (parent != null) parent.removeView(progressOverlay);
                progressOverlay = null;
            }
        });
    }
    private void finishWith(String json) {
        setProgress(100, "完成");
        hideProgress();
        json = mergeWeekMap(json, weekMapJson);
        try {
            JSONObject o = new JSONObject(json);
            JSONArray c = o.optJSONArray("courses");
            JSONArray d = o.optJSONArray("dorm");
            int withRange = 0;
            if (c != null) {
                for (int i = 0; i < c.length(); i++) {
                    JSONArray r = c.getJSONObject(i).optJSONArray("ranges");
                    if (r != null && r.length() > 0) withRange++;
                }
            }
            RunLog.i("finish courses=" + (c == null ? 0 : c.length())
                    + " withRange=" + withRange + " dorm=" + (d == null ? 0 : d.length()));
            android.util.Log.i("tgu", "finish courses=" + (c == null ? 0 : c.length())
                    + " withRange=" + withRange + " dorm=" + (d == null ? 0 : d.length()));
        } catch (Exception ignored) { }

        // 一个都没抓到：自动重试（不用用户管），最多 2 次
        int gotCourses = 0, gotDorm = 0;
        try {
            JSONObject oo = new JSONObject(json);
            JSONArray cc = oo.optJSONArray("courses");
            JSONArray dd = oo.optJSONArray("dorm");
            gotCourses = cc == null ? 0 : cc.length();
            gotDorm = dd == null ? 0 : dd.length();
        } catch (Exception ignored) { }
        if (autoMode && gotCourses == 0 && gotDorm == 0 && autoRetries < 2) {
            autoRetries++;
            android.util.Log.i("tgu", "auto retry " + autoRetries + " (nothing grabbed)");
            RunLog.w("auto retry " + autoRetries + " (nothing grabbed)");
            navTodo.clear();
            initNavTodo();
            timetableGrabbed = false;
            scoresGrabbed = false;
            handedOff = false;
            try {
                if (web != null) {
                    showProgress("dorm".equals(mode) ? "正在获取宿舍卫生" : "正在获取课表");
                    setProgress(15, "没拿到数据，正在重试 " + autoRetries + "/2");
                    web.reload();
                    scheduleAutoGrab();
                }
            } catch (Throwable ignored) { }
            return;
        }

        // 把页面自己发过的接口地址写进日志（以后要改成「直连接口」时用得上）
        try {
            JSONArray caps = new JSONObject(json).optJSONArray("caps");
            for (int i = 0; caps != null && i < caps.length() && i < 6; i++) {
                JSONObject cap = caps.optJSONObject(i);
                if (cap != null) android.util.Log.i("tgu", "cap " + shortUrl(cap.optString("u", "")));
            }
        } catch (Throwable ignored) { }

        Intent data = new Intent();
        data.putExtra(EXTRA_RESULT, json);
        setResult(RESULT_OK, data);
        finish();
    }

    /** 自动抓取：每 2.5 秒试一次，最多 8 次；抓到东西就回传，最后一次仍为空也回传（交给 H5 提示） */
    private void scheduleAutoGrab() {
        if (!autoMode || autoStarted) return;
        autoStarted = true;
        uiHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                autoGrabOnce();
            }
        }, 2500);
    }

    private void autoGrabOnce() {
        if (isFinishing() || web == null) return;
        autoTries++;
        // 宿舍/报修交给手动之后还要继续轮询，轮询次数给大一点
        final int autoCap = ("dorm".equals(mode) || "repair".equals(mode)) ? 150 : 40;
        final boolean last = autoTries >= autoCap;
        if (autoTries == 1) { progressMsg("正在获取最新数据…"); RunLog.i("auto grab start mode=" + mode); }
        web.evaluateJavascript(extractJs, new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                String json = unwrap(value);
                boolean hasData = false, onLogin = false;
                int courseN = 0, withRange = 0;
                try {
                    JSONObject o = new JSONObject(json);
                    JSONArray cs = o.optJSONArray("courses");
                    courseN = cs == null ? 0 : cs.length();
                    if (cs != null) {
                        for (int i = 0; i < cs.length(); i++) {
                            JSONArray r = cs.getJSONObject(i).optJSONArray("ranges");
                            if (r != null && r.length() > 0) withRange++;
                        }
                    }
                    // 只有真正的数据才算成功；只拿到用户名不算（那可能只是壳子渲染了一半）
                    hasData = courseN > 0
                            || (o.optJSONArray("dorm") != null && o.optJSONArray("dorm").length() > 0)
                            || (o.optJSONArray("scores") != null && o.optJSONArray("scores").length() > 0)
                            || (o.optJSONArray("homework") != null && o.optJSONArray("homework").length() > 0);

                    String raw = o.optString("raw", "");
                    String ttl = o.optString("title", "");
                    onLogin = raw.contains("统一身份认证") || raw.contains("账号登录")
                            || ttl.contains("统一身份认证");
                } catch (Exception ignored) { }

                // 有课但几乎都没周次：这是「本周课表」那类页，同步进去会变成「所有周都有、未来课没有」，
                // 宁可不同步，先去学期理论课表拿带周次的那张
                boolean weak = courseN > 0 && withRange * 2 < courseN;
                if (weak) {
                    android.util.Log.i("tgu", "grab skip: courses=" + courseN + " withRange=" + withRange);
                    if (!last) {
                        if (autoTries >= 3) jumpToTheoryTable("课表没带周次（" + withRange + "/" + courseN + "）");
                        else retryAutoGrab();
                        return;
                    }
                }

                // 宿舍卫生：大厅/学工首页上也常有一两条卫生摘要，行太少就当还没到那一页，
                // 继续等（真页面一般十几条，且都带检查日期）
                int dormN = 0, dormWithDate = 0;
                try {
                    JSONArray ds = new JSONObject(json).optJSONArray("dorm");
                    if (ds != null) {
                        dormN = ds.length();
                        for (int i = 0; i < ds.length(); i++) {
                            String dt = ds.getJSONObject(i).optString("date", "");
                            if (dt != null && dt.length() >= 8) dormWithDate++;
                        }
                    }
                } catch (Exception ignored) { }
                // 到了「宿舍卫生」页（navTodo 走完）就按实际条数收；还在大厅里时行数太少才当没到
                boolean arrivedDorm = navTodo.isEmpty();
                if ("dorm".equals(mode) && dormN > 0
                        && ((dormN < 3 && !arrivedDorm) || dormWithDate * 2 < dormN)) {
                    android.util.Log.i("tgu", "dorm skip: rows=" + dormN + " withDate=" + dormWithDate
                            + " arrived=" + arrivedDorm);
                    if (!last) { retryAutoGrab(); return; }
                }

                if (hasData && !weak) { finishWith(json); return; }
                // 还停在登录页：不算失败，继续等；但提示用户检查账号
                if (onLogin && !last) {
                    if (autoTries == 6 && !submitted) progressMsg("还停在登录页，检查账号密码");
                    retryAutoGrab();
                    return;
                }
                if (last) { finishWith(json); return; }
                retryAutoGrab();
            }
        });
    }

    /** tap.js 读不到时的最小垫片：只把 window.open 换成当前页跳转，并记下地址 */
    private static final String FALLBACK_SHIM =
            "(function(){var T=window;try{T=window.top||window;}catch(e){}"
            + "if(!T.__OP)T.__OP=[];"
            + "function hook(w){try{w.open=function(u){if(u){T.__OP.push(String(u));"
            + "try{w.location.href=u;}catch(e){}}return null;};}catch(e){}}"
            + "hook(window);"
            + "function walk(doc,d){if(!doc||d>3)return;try{var fs=doc.querySelectorAll('iframe,frame');"
            + "for(var i=0;i<fs.length;i++){try{hook(fs[i].contentWindow);walk(fs[i].contentDocument,d+1);}catch(e){}}}catch(e){}}"
            + "walk(document,0);})()";

    /**
     * 页面正文要是 JSON（门户/网关的接口错误页），把里面的提示读出来告诉用户。
     * 常见的两种：{"flag1":2,"msgContent":"请先登录系统"}、{"errmsg":"请求失败"}。
     */
    private void checkJsonBody(WebView v) {
        if (v == null) return;
        jsonDeadEnd = false;
        v.evaluateJavascript("(function(){"
                + "var b=document.body;if(!b)return '';"
                + "var t=String(b.innerText||b.textContent||'').replace(/\\s+/g,' ').trim();"
                + "if(t.charAt(0)!=='{')return '';"
                + "var m=t.match(/\"(?:msgContent|errmsg|msg|message|error)\"\\s*:\\s*\"([^\"]{1,80})\"/);"
                + "if(m)return m[1];"
                + "return t.slice(0,60);"
                + "})()", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                String msg = unwrap(value);
                if (msg == null || msg.isEmpty() || "null".equals(msg)) return;
                jsonDeadEnd = true;
                clickTries = 15;
                String show = fixMojibake(msg);
                if (show.length() > 46) show = show.substring(0, 46) + "…";
                if (show.matches(".*(登录|登陆|login|Login).*")) {
                    toastLong("门户说：" + show + "（重进一次门户登录后再试）");
                } else {
                    toastLong("门户返回：" + show);
                }
            }
        });
    }

    /**
     * 学校有些接口 Content-Type 不写 charset，UTF-8 的中文会被按 GBK 读成「璇峰厛鐧诲綍绯荤粺」。
     * 这里按 GBK 取回字节再按 UTF-8 读一遍，能还原成「请先登录系统」。
     */
    private String fixMojibake(String s) {
        if (s == null) return "";
        if (!s.matches(".*[\\u00c0-\\u00ff\\u4e00-\\u9fa5].*")) return s;
        try {
            byte[] raw = s.getBytes("GBK");
            String fixed = new String(raw, "UTF-8");
            if (fixed.indexOf('\uFFFD') < 0 && fixed.matches(".*[\\u4e00-\\u9fa5].*")) return fixed;
        } catch (Exception ignored) { }
        return s;
    }

    /** 注入 tap.js：定位入口 / 量落点 / 记录 window.open 的地址（不改门户的弹窗流程） */
    private void injectTap(WebView v) {
        if (v == null) return;
        if (tapJs != null && !tapJs.isEmpty()) {
            v.evaluateJavascript(tapJs + "\n;__TGU_TAP.shim()", null);
        } else {
            v.evaluateJavascript(FALLBACK_SHIM, null);
        }
    }

    /** 大厅里要依次点开的入口（点过一个就划掉，避免 SPA 导航栏里的同名文字重复命中） */
    private final java.util.ArrayList<String> navTodo = new java.util.ArrayList<String>();

    private void initNavTodo() {
        navTodo.clear();
        if ("repair".equals(mode)) {
            // 首页就有「学工服务」，不用先去办事大厅；进了报修应用还要点「我要报修 / 新增报修」
            navTodo.add("学工服务");
            navTodo.add("宿舍服务");   // 报修在「宿舍服务」tab 下面
            navTodo.add("宿舍报修");
            navTodo.add("我要报修");
            navTodo.add("新增报修");
            navTodo.add("报修申请");
            navTodo.add("申请报修");
        } else if ("dorm".equals(mode)) {
            // 学工平台里「宿舍卫生」不一定在收藏应用里，要走「宿舍服务」这个 tab 才找得到；
            // 首页直接有「学工服务」，不需要先去办事大厅
            navTodo.add("学工服务");
            navTodo.add("宿舍服务");
            navTodo.add("宿舍卫生");
        } else {
            navTodo.add("我的课表");
            navTodo.add("教务管理系统");
            navTodo.add("学生课表信息");
        }
    }

    private String wantsJs() {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < navTodo.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append("'").append(navTodo.get(i).replace("'", "\\'")).append("'");
        }
        return sb.append("]").toString();
    }
    private String wantsForMode() {
        if ("dorm".equals(mode)) return WANTS_DORM;
        if ("repair".equals(mode)) return WANTS_REPAIR;
        if ("study".equals(mode)) return WANTS_ADMIN;
        return WANTS_ADMIN;
    }

    private String entryName() {
        if ("dorm".equals(mode)) return "宿舍卫生";
        if ("repair".equals(mode)) return "宿舍报修";
        return "我的课表";
    }

    /** 教务 / 学习通页面里没有大厅那种卡片，别在那儿白点 */
    private boolean hallLike(String u) {
        if (u == null) return false;
        if (u.contains("authserver/login")) return false;
        if (u.contains("/jsxsd/")) return false;
        if (u.contains("chaoxing") || u.contains("fanya")) return false;
        return true;
    }

    /**
     * 在大厅里替用户点「我的课表 / 宿舍卫生 / 校园报修」。
     * 不能用 el.click()：门户卡片只认真实输入，合成 click 的 isTrusted=false，
     * 有的还绑在 pointerdown 上。所以这里让 tap.js 报出坐标，原生侧发真实触摸事件，
     * 门户自己的处理函数才会跑，才会生成 webvpn token 再跳转。
     */
    private void autoClickEntry() {
        if (web == null || tapBusy) return;
        if (navTodo.isEmpty()) return;   // 该点的都点过了
        android.util.Log.i("tgu", "nav step -> " + navTodo.toString());
        // 到站就停：报修看表单字段，宿舍卫生看表头（页面里全是「宿舍服务/宿舍报修」这种字，到了还点会误点）
        if ("repair".equals(mode) || "dorm".equals(mode)) {
            final String probe = "repair".equals(mode)
                    ? "(function(){var t=document.body?document.body.innerText:'';"
                      + "return (t.indexOf('问题描述')>=0||t.indexOf('报修类型')>=0||t.indexOf('报修人')>=0)?'1':'0';})()"
                    : "(function(){var t=document.body?document.body.innerText:'';"
                      + "return (t.indexOf('检查日期')>=0||t.indexOf('宿舍楼')>=0||t.indexOf('当日分数')>=0)?'1':'0';})()";
            web.evaluateJavascript(probe,
                    new android.webkit.ValueCallback<String>() {
                        @Override
                        public void onReceiveValue(String value) {
                            if ("\"1\"".equals(value)) {
                                navTodo.clear();
                                progressMsg("已经到目标页了");
                            } else {
                                clickStep();
                            }
                        }
                    });
            return;
        }
        clickStep();
    }

    /** 真正去大厅里找下一个入口并点 */
    private void clickStep() {
        if (web == null || tapBusy || navTodo.isEmpty()) return;
        if (jsonDeadEnd) return;
        if (!hallLike(web.getUrl())) return;
        if (clickTries >= 15) {
            // 报修最终会停在表单页，那页本来就没有入口，别多嘴
            if (!warnedNoEntry && !"repair".equals(mode)) {
                warnedNoEntry = true;
                progressMsg("大厅里没自动找到「" + entryName() + "」，手动点它一下");
            }
            return;
        }
        // 学工平台的分类 tab 和卡片：先用 JS 直接点（它们都是 Vue 元素，吃合成 click）。
        // 坐标点在这类页面上很容易因为翻页/重排而落空——落空了我们又乐观地当成功，就走了空步。
        boolean stepMode = "dorm".equals(mode) || "repair".equals(mode);
        if (stepMode && jsFirstTries < 2) {
            jsFirstTries++;
            final String want = navTodo.get(0);
            if (!tapJsReady) { tapJsReady = true; injectTap(web); }
            web.evaluateJavascript(jsClickExpr(want),
                    new android.webkit.ValueCallback<String>() {
                        @Override
                        public void onReceiveValue(String value) {
                            if (value != null && value.indexOf("clicked") >= 0) {
                                tapLabel = want;
                                android.util.Log.i("tgu", "js click: " + want);
                                uiHandler.postDelayed(new Runnable() {
                                    @Override
                                    public void run() {
                                        tapSucceeded();
                                    }
                                }, 1600);
                            } else {
                                clickByPoint();
                            }
                        }
                    });
            return;
        }
        clickByPoint();
    }

    /**
     * 按文字找到入口，再顺着卡片找「真正可点」的元素去 click。
     * 学工平台的卡片是：文字在 .p_card_name 里，可点的却是旁边带 data-yyid 的
     * span.click-goTo-Url —— 直接点文字那个 div 什么都不会发生。
     */
    private String jsClickExpr(String want) {
        String w = org.json.JSONObject.quote(want);
        return "(function(w){"
                + "function pick(n){"
                + " if(!n||!n.querySelector)return null;"
                + " if(n.matches&&n.matches('[data-yyid],a[href],.click-goTo-Url,[onclick]'))return n;"
                + " var c=n.querySelector('[data-yyid],a[href],.click-goTo-Url,[onclick]');"
                + " return c||null;}"
                + "function fire(el){var e1=new MouseEvent('pointerdown',{bubbles:true});"
                + " var e2=new MouseEvent('mousedown',{bubbles:true});"
                + " var e3=new MouseEvent('mouseup',{bubbles:true});"
                + " try{el.dispatchEvent(e1);el.dispatchEvent(e2);el.dispatchEvent(e3);}catch(e){}"
                + " try{el.click();}catch(e){}}"
                + "var els=document.querySelectorAll('div,span,p,a,li,strong,b,button,label'),hit=null,i;"
                + "for(i=0;i<els.length;i++){var t=(els[i].innerText||'').trim();if(t===w){hit=els[i];break;}}"
                + "if(!hit){for(i=0;i<els.length;i++){var u=(els[i].innerText||'').trim();"
                + " if(u.indexOf(w)>=0&&u.length<20){hit=els[i];break;}}}"
                + "if(!hit)return 'none';"
                + "var target=pick(hit);"
                + "if(!target){var p=hit.parentElement;for(var k=0;k<3&&p;k++){var c=pick(p);if(c){target=c;break;}p=p.parentElement;}}"
                + "fire(target||hit);"
                + "return 'clicked';})(" + w + ")";
    }
    /** 坐标点：注入 tap.js 找元素 → 探路 → 真实触摸 */
    private void clickByPoint() {
        if (web == null || tapBusy || navTodo.isEmpty()) return;
        clickTries++;

        // evaluateJavascript 是排队执行的，先注脚本再查，顺序有保证
        if (!tapJsReady) {
            tapJsReady = true;
            injectTap(web);
        }
        final String wants = wantsJs();
        web.evaluateJavascript("__TGU_TAP.find(" + wants + ")", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                onEntry(unwrap(value));
            }
        });
    }

    /** tap.js 报回来的入口位置 */
    private void onEntry(String json) {
        android.util.Log.i("tgu", "find -> " + (json == null ? "null" : (json.length() > 200 ? json.substring(0, 200) : json)));
        float x, y;
        String label;
        try {
            JSONObject o = new JSONObject(json);
            if (o.optInt("ok") != 1) { retryFind(); return; }
            // hb!=0：入口没真正露出来（被遮罩盖着，或者被「翻页箭头」藏起来了）→ 去翻页/等渲染
            if (o.optInt("hb") != 0) { retryFind(); return; }
            x = (float) o.optDouble("x", 0);
            y = (float) o.optDouble("y", 0);
            label = o.optString("label", "");
            if (x < 1 || y < 1) { retryFind(); return; }
        } catch (Exception e) {
            retryFind();
            return;
        }
        tapX = x;
        tapY = y;
        tapLabel = label;
        tapNote = "";

        tapBusy = true;
        tapTries = 0;
        // 探路那一下有透明罩子挡着，不会真的点到页面；用它量出来的比例比估算准得多
        if (tapCalibrated) realTap(); else startProbe();
    }

    private String pathOf(String u) {
        if (u == null) return "";
        int a = u.indexOf('#');
        if (a >= 0) u = u.substring(0, a);
        int q = u.indexOf('?');
        if (q >= 0) u = u.substring(0, q);
        return u;
    }

    /**
     * 宿舍/报修这类要在门户里点好几层的流程，如果 20 秒还没走出去，
     * 就把页面交还给用户（撤掉进度面板、清空待点队列），让他自己点进去。
     * 抓取轮询还在跑，用户手动点到目标页之后照样会自动同步。
     */
    private boolean handOffToManual() {
        if (handedOff) return true;
        if (!("dorm".equals(mode) || "repair".equals(mode))) return false;
        long el = SystemClock.elapsedRealtime() - flowStartedAt;
        if (el < 20000) return false;
        handedOff = true;
        navTodo.clear();
        hideProgress();
        android.util.Log.i("tgu", "hand off to manual: mode=" + mode + " elapsed=" + el + "ms url="
                + shortUrl(web == null ? "" : web.getUrl()));
        RunLog.w("hand off to manual: mode=" + mode + " elapsed=" + el + "ms");
        toastLong("自动没走通，你自己点进「宿舍卫生」页，再点右上角「获取」就行");
        return true;
    }
    private void retryFind() {
        if (handOffToManual()) return;
        // 学工平台：先试「JS 直接点这个文字」——tab 和卡片都是 Vue 元素，吃合成 click，
        // 比坐标点更稳（坐标一旦偏一点就打到隔壁 tab 上）
        if (("dorm".equals(mode) || "repair".equals(mode)) && navTodo.size() > 0 && jsClickTries < 6) {
            jsClickTries++;
            final String want = navTodo.get(0);
            web.evaluateJavascript(jsClickExpr(want), null);
            uiHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    autoClickEntry();
                }
            }, 1400);
            return;
        }
        // 兜底二：把 tab 条往右拨一拨再找
        if (("dorm".equals(mode) || "repair".equals(mode)) && tabScrollTries < 8) {
            tabScrollTries++;
            web.evaluateJavascript("(function(){"
                    + "var sels=['.tab-more-right','.tab-more-right:not(.disabled)','[class*=arrowright]','[class*=ArrowRight]','.icon-keyboardarrowright'];"
                    + "for(var s=0;s<sels.length;s++){var a=document.querySelector(sels[s]);"
                    + " if(a&&!/disabled/.test(String(a.className))){a.click();return 'arrow';}}"
                    + "var it=document.querySelectorAll('.p_items,.xszm-yyfz-tab-container,.p_header');"
                    + "for(var i=0;i<it.length;i++){"
                    + " if(it[i].scrollWidth>it[i].clientWidth+4){it[i].scrollLeft+=it[i].clientWidth*0.8;return 'scroll';}"
                    + "}return 'none';})()", null);
        }
        uiHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                autoClickEntry();
            }
        }, 1600);
    }

    /* ------------------------------------------------------------------
     * 先量一次：盖一层透明罩子，罩住这次点击，读回它落在页面上的 CSS 坐标，
     * 就能反推出「设备像素 / CSS 像素」到底是多少（页面缩放、UA 切换都会影响它）。
     * 罩子会吞掉这次点击，所以不会有副作用。
     * ---------------------------------------------------------------- */

    private void startProbe() {
        tapStep = 0;
        // 记下探路前的位置：探路的那一下万一把卡片真点开了（罩子没盖住），
        // 后面几个候选值就不该再往新页面上点
        tapUrlBase = web == null || web.getUrl() == null ? "" : web.getUrl();
        doProbe();
    }

    private boolean urlMoved() {
        String now = web == null ? null : web.getUrl();
        return now != null && tapUrlBase != null && !now.equals(tapUrlBase);
    }

    private void doProbe() {
        if (web == null) return;
        // 页面已经跳走了：刚才那一下其实点成了
        if (urlMoved()) { tapSucceeded(); return; }
        if (tapStep >= PROBE_K.length) {
            tapCalibrated = true;
            tapCalK = 1f;
            realTap();
            return;
        }
        final float k = baseK() * PROBE_K[tapStep];
        final int gen = pageGen;
        web.evaluateJavascript("__TGU_TAP.probeBegin(" + px(tapX) + "," + px(tapY) + ")",
                new android.webkit.ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        if (web == null || gen != pageGen) return;
                        tapAt(tapX, tapY, k);
                        uiHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if (gen != pageGen) return;
                                readProbe();
                            }
                        }, 400);
                    }
                });
    }

    private void readProbe() {
        if (web == null) return;
        web.evaluateJavascript("__TGU_TAP.probeRead()", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                boolean hit = false;
                float ox = 0, oy = 0;
                try {
                    JSONObject o = new JSONObject(unwrap(value));
                    hit = o.optInt("hit") == 1;
                    ox = (float) o.optDouble("x", 0);
                    oy = (float) o.optDouble("y", 0);
                } catch (Exception ignored) { }
                if (web != null) web.evaluateJavascript("__TGU_TAP.probeEnd()", null);

                // 没接到落点、但页面动了：说明罩子没盖住，那一下真点开了
                if (!hit && urlMoved()) { tapSucceeded(); return; }

                if (hit) {
                    tapCalK = clampK(PROBE_K[tapStep] * ratio(tapX, ox, tapY, oy));
                    tapCalibrated = true;
                    tapNote = "";
                    realTap();
                } else if (tapStep + 1 < PROBE_K.length) {
                    tapStep++;
                    doProbe();
                } else {
                    // 怎么试都没落点：用估算值直接点，至少不会卡在这里
                    tapCalibrated = true;
                    tapCalK = 1f;
                    tapNote = "触摸没进到网页";
                    realTap();
                }
            }
        });
    }

    /** 想让点击落在 ix，实际落在 ox，两者的比值就是换算系数的修正量 */
    private float ratio(float ix, float ox, float iy, float oy) {
        float rx = ox > 4 ? ix / ox : 0;
        float ry = oy > 4 ? iy / oy : 0;
        float r = (rx > 0 && ry > 0) ? (rx + ry) / 2f : (rx > 0 ? rx : (ry > 0 ? ry : 1f));
        if (!(r > 0.05f) || r > 20f) r = 1f;
        return r;
    }

    private float clampK(float v) {
        return Math.max(0.05f, Math.min(4f, v));
    }

    /**
     * 点之前重新量一次位置：大厅会懒加载、会滚动，几百毫秒前的坐标可能已经偏了。
     * 量不到入口就停手（页面多半已经跳走了），绝不拿旧坐标硬点。
     */
    private void realTap() {
        if (web == null) return;
        tapTries++;
        final int gen = pageGen;
        web.evaluateJavascript("__TGU_TAP.find(" + wantsJs() + ")",
                new android.webkit.ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        if (web == null || gen != pageGen) return;
                        try {
                            JSONObject o = new JSONObject(unwrap(value));
                            float x = (float) o.optDouble("x", 0);
                            float y = (float) o.optDouble("y", 0);
                            if (o.optInt("ok") != 1 || x < 1 || y < 1) { abortTap(); return; }
                            // 位置挪得太远，说明已经不是刚才那张卡片了
                            if (Math.abs(x - tapX) > 140 || Math.abs(y - tapY) > 140) { abortTap(); return; }
                            tapX = x;
                            tapY = y;
                        } catch (Exception e) {
                            abortTap();
                            return;
                        }
                        doRealTap();
                    }
                });
    }

    private void abortTap() {
        tapBusy = false;
        tapUrlBase = web == null || web.getUrl() == null ? "" : web.getUrl();
        retryFind();
    }

    private void doRealTap() {
        if (web == null) return;
        final int gen = pageGen;

        // 同一页同一入口最多点两轮（一轮里可能重试 3 下），防止门户原地刷新时来回点
        if (tapTries == 1) {
            String key = tapLabel + "@" + pathOf(web.getUrl());
            Integer seen = tapSeen.get(key);
            int n = seen == null ? 0 : seen.intValue();
            if (n >= 2) {
                tapBusy = false;
                clickTries = 15;
                return;
            }
            tapSeen.put(key, Integer.valueOf(n + 1));
        }

        tapUrlBase = web.getUrl() == null ? "" : web.getUrl();
        web.evaluateJavascript("__TGU_TAP.fbArm();__TGU_TAP.fbClear()", null);
        web.evaluateJavascript("__TGU_TAP.opLen()", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                try {
                    tapOpBase = Integer.parseInt(unwrap(value).trim());
                } catch (Exception e) {
                    tapOpBase = -1;
                }
                if (web == null || gen != pageGen) return;
                tapAt(tapX, tapY, baseK() * tapCalK);
                // 报修/宿舍：门户是 SPA，换路由时地址比对不一定及时，点完就直接走下一步
                stepMode = "repair".equals(mode) || "dorm".equals(mode);
                final boolean stepwise = stepMode;
                uiHandler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        // 连点几步的流程：点完就认为这一步完成，直接走下一步。
                        // 注意不能在这里判 gen——路由一换 WebView 会再报一次 onPageFinished，gen 变了就把这一步丢了。
                        if (stepwise) { tapSucceeded(); return; }
                        if (gen != pageGen) return;
                        verifyTap();
                    }
                }, stepwise ? 2000 : 1300);
            }
        });
    }

    private void verifyTap() {
        if (web == null) return;
        web.evaluateJavascript("__TGU_TAP.state()", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                String url = "";
                int op = -1;
                boolean fbHit = false;
                float fx = 0, fy = 0;
                try {
                    JSONObject o = new JSONObject(unwrap(value));
                    url = o.optString("u", "");
                    op = o.optInt("o", -1);
                    JSONObject f = o.optJSONObject("f");
                    if (f != null && f.optInt("hit") == 1) {
                        fbHit = true;
                        fx = (float) f.optDouble("x", 0);
                        fy = (float) f.optDouble("y", 0);
                    }
                } catch (Exception ignored) { }
                android.util.Log.i("tgu", "verify url=" + shortUrl(url) + " base=" + shortUrl(tapUrlBase));
                boolean moved = (!url.isEmpty() && !url.equals(tapUrlBase))
                        || (tapOpBase >= 0 && op > tapOpBase);
                if (moved) { tapSucceeded(); return; }
                // 报修/宿舍这种连点几步的：点了 3 次还没换路由也先把这一步放过，别把整条流程卡死
                if (stepMode && tapTries >= 3) { tapSucceeded(); return; }

                // 点到了页面、但落点偏了：只有「两个轴按同一比例偏」才是换算系数不对；
                // 只偏一个轴多半是页面滚了，再按比例改反而会越改越歪，那种情况交给重试里的重新定位
                if (fbHit && tapTries < 3) {
                    float off = Math.max(Math.abs(fx - tapX), Math.abs(fy - tapY));
                    if (off > 12f) {
                        float rx = fx > 4 ? tapX / fx : 0;
                        float ry = fy > 4 ? tapY / fy : 0;
                        boolean scaleLike = rx > 0.2f && ry > 0.2f
                                && Math.max(rx, ry) / Math.min(rx, ry) < 1.35f;
                        if (scaleLike) {
                            tapCalK = clampK(tapCalK * (rx + ry) / 2f);
                            tapCalibrated = true;
                            tapNote = "落点偏 " + Math.round(off) + " px";
                        } else {
                            tapNote = "落点偏 " + Math.round(off) + " px（页面滚动）";
                        }
                    } else {
                        tapNote = "点中了但门户没反应";
                    }
                } else if (!fbHit && tapTries < 3) {
                    tapNote = "这一下没落到网页上";
                }
                if (tapTries < 3) { realTap(); return; }
                // 三次真实点击都没反应，退回合成 click 试一次（有的页面其实认）
                jsClickFallback();
            }
        });
    }

    private void tapSucceeded() {
        tapBusy = false;
        String who = (tapLabel == null || tapLabel.isEmpty()) ? entryName() : tapLabel;
        // 这一步点开了：从待办里划掉（连同它之前的），避免导航栏里的同名文字再被点一次
        for (int i = navTodo.size() - 1; i >= 0; i--) {
            String w = navTodo.get(i);
            if (who.indexOf(w) >= 0 || w.indexOf(who) >= 0) { navTodo.subList(0, i + 1).clear(); break; }
        }
        // 门户的「首页 → 办事大厅 → 学工服务」是 SPA 路由，换路由不会触发 onPageFinished，
        // 所以报修/宿舍这种要连点几步的，这里自己接着走（最多 4 步），别点一下就停。
        navSteps++;
        jsFirstTries = 0;
        jsClickTries = 0;
        android.util.Log.i("tgu", "tap ok: " + tapLabel + ", left " + navTodo.toString());
        boolean multi = ("repair".equals(mode) || "dorm".equals(mode));
        if (multi && navSteps < 8) {
            clickTries = 0;
            progressMsg("已点开「" + who + "」，继续往里走");
            uiHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    autoClickEntry();
                }
            }, 2500);
            return;
        }
        clickTries = 15;
        progressMsg("已点开「" + who + "」，等它跳转");
    }

    private void jsClickFallback() {
        if (web == null) {
            tapBusy = false;
            return;
        }
        web.evaluateJavascript("__TGU_TAP.click(" + wantsJs() + ")",
                new android.webkit.ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        final String label = unwrap(value);
                        uiHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if (web == null) return;
                                String now = web.getUrl();
                                if (now != null && !now.equals(tapUrlBase)) {
                                    tapSucceeded();
                                } else {
                                    giveUp(label);
                                }
                            }
                        }, 1800);
                    }
                });
    }

    private void giveUp(String label) {
        tapBusy = false;
        clickTries = 15;
        String who = (label != null && !label.isEmpty() && !"null".equals(label)) ? label : tapLabel;
        if (who == null || who.isEmpty() || "null".equals(who)) who = entryName();
        String why = (tapNote == null || tapNote.isEmpty()) ? "" : "（" + tapNote + "）";
        progressMsg("「" + who + "」需要手动点一下" + why);
    }

    /** 设备像素 / CSS 像素 的估算值：屏幕密度 × WebView 页面缩放 */
    private float baseK() {
        float d = 1f;
        try {
            d = getResources().getDisplayMetrics().density;
        } catch (Throwable ignored) { }
        float s = 1f;
        try {
            float g = web == null ? 1f : web.getScale();
            if (g > 0.05f && g < 10f) s = g;
        } catch (Throwable ignored) { }
        float k = d * s;
        if (!(k > 0.05f) || k > 20f) k = 1f;
        return k;
    }

    private String px(float v) {
        return String.valueOf(Math.round(v));
    }

    /**
     * 用真实触摸事件点这个 CSS 坐标。
     * dispatchTouchEvent 用的是 View 自己的坐标系：CSS px × k，不加工具栏高度；
     * k 由 probe 量出来（tapCalK 是修正系数），所以页面缩放变了也不会点歪。
     */
    private void tapAt(float cssX, float cssY, float k) {
        if (web == null) return;
        try {
            float x = cssX * k;
            float y = cssY * k;
            long t = SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0);
            down.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            web.dispatchTouchEvent(down);
            down.recycle();
            MotionEvent up = MotionEvent.obtain(t, t + 55, MotionEvent.ACTION_UP, x, y, 0);
            up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            web.dispatchTouchEvent(up);
            up.recycle();
        } catch (Throwable ignored) { }
    }

    /** 已经点过入口之后再抓（不受 autoStarted 限制） */
    private void scheduleAutoGrab2() {
        if ("repair".equals(mode)) return;
        autoStarted = false;
        autoTries = 0;
        scheduleAutoGrab();
    }

    /**
     * 报修表单用的一段脚本：
     *  1) 有预填内容就写进对应的输入框；
     *  2) 下拉框按「瀑布流」补：用户选了「水电工」这类父项后，后面还空着的子项自动选第一个有效值，
     *     子项一变又可能带出下一级，所以监听 change / DOM 变化，连着补几轮。
     * 只填空着的、可见的、没禁用的下拉，不覆盖用户已经选好的东西。
     */
    /** 报修页的自动填写脚本在 assets/www/repair.js（单独一个文件，方便在浏览器里验） */
    private void injectRepairFill(String prefill) {
        if (web == null) return;
        if (repairJs == null || repairJs.isEmpty()) return;
        String pj = (prefill == null || prefill.isEmpty()) ? "{}" : prefill;
        web.evaluateJavascript(repairJs + "\n;__TGU_REPAIR_FILL(" + pj + ")", null);
    }
    /**
     * 报修类型是「某某类-什么工 → 具体问题」两级，得让人自己选：
     * 先从门户的代码表里把选项读出来，弹两个列表（先选类-工，再选问题），选完写回页面。
     * 只处理还空着的「报修类型」；用户已经选过就不打扰。
     */
    private void pickRepairType() {
        if (web == null || repairTypePicked) return;
        web.evaluateJavascript("__TGU_REPAIR_LOAD_OPTIONS()", null);
        uiHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (web == null) return;
                web.evaluateJavascript("JSON.stringify(window.__tguTrees||null)",
                        new android.webkit.ValueCallback<String>() {
                            @Override
                            public void onReceiveValue(String value) {
                                onRepairOptions(unwrap(value));
                            }
                        });
            }
        }, 1600);
    }

    private void onRepairOptions(String json) {
        if (web == null || repairTypePicked) return;
        JSONArray trees;
        try {
            trees = new JSONArray(json);
        } catch (Exception e) {
            return;
        }
        JSONObject target = null;
        for (int i = 0; i < trees.length(); i++) {
            JSONObject t = trees.optJSONObject(i);
            if (t == null) continue;
            String cap = t.optString("cap", "") + t.optString("name", "");
            if (!cap.matches(".*(类型|项目).*") && !cap.contains("XMDM")) continue;
            String cur = t.optString("text", "");
            if (cur != null && !cur.isEmpty() && !cur.contains("请选择")) continue;  // 已经选过
            target = t;
            break;
        }
        if (target == null) return;
        JSONArray leaves = target.optJSONArray("leaves");
        if (leaves == null || leaves.length() == 0) return;

        repairTypePicked = true;
        final String cap = target.optString("cap", "");
        // 按「某某类-什么工」分组：路径的第一段
        final java.util.LinkedHashMap<String, java.util.List<JSONObject>> groups =
                new java.util.LinkedHashMap<String, java.util.List<JSONObject>>();
        for (int i = 0; i < leaves.length(); i++) {
            JSONObject l = leaves.optJSONObject(i);
            if (l == null) continue;
            String path = l.optString("path", l.optString("name", ""));
            String[] seg = path.split("/");
            String head = seg.length > 1 ? seg[0] : "其他";
            java.util.List<JSONObject> list = groups.get(head);
            if (list == null) { list = new java.util.ArrayList<JSONObject>(); groups.put(head, list); }
            list.add(l);
        }
        final String[] heads = groups.keySet().toArray(new String[0]);
        if (heads.length == 0) return;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                new AlertDialog.Builder(WebLoginActivity.this)
                        .setTitle("选报修类型（1/2）：哪一类")
                        .setItems(heads, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                showRepairProblems(cap, heads[which], groups.get(heads[which]));
                            }
                        })
                        .setNegativeButton("我自己点", null)
                        .show();
            }
        });
    }

    private void showRepairProblems(final String cap, String head,
                                    final java.util.List<JSONObject> list) {
        final String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            JSONObject l = list.get(i);
            String path = l.optString("path", l.optString("name", ""));
            int p = path.lastIndexOf('/');
            labels[i] = p >= 0 ? path.substring(p + 1) : path;
        }
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                new AlertDialog.Builder(WebLoginActivity.this)
                        .setTitle("选报修类型（2/2）：" + head)
                        .setItems(labels, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                JSONObject l = list.get(which);
                                final String id = l.optString("id", "");
                                final String name = l.optString("name", "");
                                if (web == null || id.isEmpty()) return;
                                web.evaluateJavascript("__TGU_REPAIR_SET(" + JSONObject.quote(cap) + ","
                                        + JSONObject.quote(id) + "," + JSONObject.quote(name) + ")", null);
                                progressMsg("报修类型已选：" + labels[which]);
                            }
                        })
                        .setNegativeButton("取消", null)
                        .show();
            }
        });
    }

    /** 报修页填完之后，把「报了哪一类、选了哪个子项」回读出来提示用户 */
    private void reportRepairPicked() {
        if (web == null) return;
        web.evaluateJavascript("(function(){var a=window.__tguRepairPicked||[];"
                + "return a.length?JSON.stringify(a):'';})()",
                new android.webkit.ValueCallback<String>() {
                    @Override
                    public void onReceiveValue(String value) {
                        String s = unwrap(value);
                        if (s == null || s.isEmpty() || "null".equals(s) || "[]".equals(s)) return;
                        try {
                            JSONArray arr = new JSONArray(s);
                            StringBuilder sb = new StringBuilder();
                            for (int i = 0; i < arr.length(); i++) {
                                if (sb.length() > 0) sb.append("；");
                                sb.append(arr.getString(i));
                            }
                            toastLong("已按宿舍报修自动选好：" + sb);
                        } catch (Exception ignored) { }
                    }
                });
    }

    private void retryAutoGrab() {
        // 注意：交给手动之后轮询必须继续——用户自己点进宿舍卫生页，靠的就是这个轮询去抓
        uiHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                autoGrabOnce();
            }
        }, 2500);
    }

    private void onExtracted(String value) {
        String json = unwrap(value);
        try {
            new JSONObject(json);
        } catch (Exception e) {
            json = "{\"ok\":false,\"courses\":[],\"dorm\":[],\"raw\":\"\",\"caps\":[]}";
        }
        // 无论抓到什么都带回 H5，由界面决定是「已导入」还是「把原文发我」
        Intent data = new Intent();
        data.putExtra(EXTRA_RESULT, json);
        setResult(RESULT_OK, data);
        finish();
    }

    /**
     * 把学工号 / 密码填进学校自己的登录表单并提交。
     * 门户是 SPA + 302 链，登录框常常晚一步才出现，所以最多重试 12 次（每次 1.6s）。
     * 只读登录框、只写登录框；提交成功后立刻把内存里的密码清掉。
     */
    private void autofillOnce() {
        if (submitted || loginUser.isEmpty() || loginPass.isEmpty()) return;
        if (autofillTries >= 12) return;
        autofillTries++;

        final String u = loginUser;
        final String p = loginPass;

        String js = "(function(u,p){try{"
                + "var f=document.querySelector('#username')||document.querySelector('input[name=username]')"
                + "||document.querySelector('input[name=account]')||document.querySelector('input[id=account]')"
                + "||document.querySelector('input[type=text]');"
                + "var w=document.querySelector('#password')||document.querySelector('input[type=password]');"
                + "if(!f||!w)return 'noform';"
                + "f.value=u;w.value=p;"
                + "['input','change'].forEach(function(t){"
                + "f.dispatchEvent(new Event(t,{bubbles:true}));"
                + "w.dispatchEvent(new Event(t,{bubbles:true}));});"
                + "var vis=function(el){if(!el)return false;var s=getComputedStyle(el);return s.display!=='none'&&s.visibility!=='hidden'&&el.getBoundingClientRect().width>2;};"
                + "if(vis(document.querySelector('#captcha,input[name=captcha],input[name=verifyCode],input[name=validateCode]'))||vis(document.querySelector('#captchaImg')))return 'captcha';"
                + "var b=document.querySelector('#login_submit,.login-btn,#fm1 input[type=submit],input[type=submit],button[type=submit],.btn-submit');"
                + "if(b){b.click();return 'click';}"
                + "if(w.form){w.form.submit();return 'form';}return 'noform';"
                + "}catch(e){return 'err';}})(" + JSONObject.quote(u) + "," + JSONObject.quote(p) + ")";

        web.evaluateJavascript(js, new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String value) {
                String r = unwrap(value);
                if ("noform".equals(r)) {
                    uiHandler.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            autofillOnce();
                        }
                    }, 1600);
                } else if ("captcha".equals(r)) {
                    progressMsg("这页有验证码，填完验证码再点登录");
                    loginPass = "";
                } else if ("click".equals(r) || "form".equals(r)) {
                    submitted = true;
                    loginPass = "";
                    progressMsg("已填入并提交，等页面跳转");
                    if (autoMode) scheduleAutoGrab();
                } else if ("err".equals(r)) {
                    progressMsg("自动填写被拦，请手动登录");
                    loginPass = "";
                }
            }
        });
    }

    /** evaluateJavascript 回传的是 JSON 字面量，字符串会多一层引号 */
    private String unwrap(String value) {
        if (value == null) return "{}";
        String v = value.trim();
        if (v.length() >= 2 && v.charAt(0) == '"' && v.charAt(v.length() - 1) == '"') {
            try {
                return new JSONArray("[" + v + "]").getString(0);
            } catch (Exception ignored) {
                return v;
            }
        }
        return v;
    }

    private void copy(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("tgu-page", text));
        progressMsg("已复制，发给我就行");
    }

    private void toastLong(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private String readAsset(String name) {
        try {
            InputStream in = getAssets().open(name);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            return out.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.loadUrl("about:blank");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
