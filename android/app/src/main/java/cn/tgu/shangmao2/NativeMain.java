package cn.tgu.shangmao2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * 商贸助手 · 原生版主界面。
 * 参照有梧 / 泥石的结构：底部玻璃导航 + 课程（Canvas 课表）/ 日程 / 宿舍 / 生活 / 我的。
 * 抓取仍然走 WebLoginActivity（WebView + extract.js），回来后把 JSON 并进 Data。
 */
public class NativeMain extends Activity implements ScheduleView.Listener, GlassNav.Listener {

    private static final int REQ_JW = 1001;
    private static final int REQ_LOGIN = 1002;
    private static final int REQ_LOGO = 1003;
    private static final int REQ_CROP = 1004;
    private static final int REQ_PG_SCAN = 1005;

    private static final int REQ_DORM_LOGIN = 1006;
    private TextView dormSubtitle;
    private boolean dormBusy;
    private Data data;
    private int week;
    private GlassNav nav;
    private FrameLayout contentHost;
    private ScheduleView schedule;
    private TextView arrangeTip;
    private boolean arrangeMode;
    private String pgLastCode = "";

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        Uri data = intent == null ? null : intent.getData();
        if (data != null && "shangmao2".equalsIgnoreCase(data.getScheme())) {
            // 支付完成后支付宝/微信跳到 shangmao2://pay/result?... → 回到助手界面刷新余额
            if (lifeCard != null) lifeCard.reload();
            Toast.makeText(this, "已从支付返回，正在刷新余额", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (PayWebActivity.returned) {
            PayWebActivity.returned = false;
            if (lifeCard != null) lifeCard.reload();
            Toast.makeText(this, "已从支付返回，正在刷新余额", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            if (!getSharedPreferences("tgu", MODE_PRIVATE).getBoolean("welcome_done", false)) {
                Data tmp = Data.load(this);
                String nm = tmp.nick();
                if (nm == null || nm.trim().isEmpty()) {
                    startActivity(new Intent(this, WelcomeActivity.class));
                    finish();
                    return;
                }
                getSharedPreferences("tgu", MODE_PRIVATE).edit().putBoolean("welcome_done", true).apply();
            }
        } catch (Throwable ignored) { }
        try {
            android.view.Window win = getWindow();
            win.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            win.setStatusBarColor(0x00000000);
            win.setNavigationBarColor(0x00000000);
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                win.setDecorFitsSystemWindows(false);
                android.view.WindowInsetsController ctl = win.getInsetsController();
                if (ctl != null) {
                    int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    if (Ui.dark(this)) ctl.setSystemBarsAppearance(0, mask);
                    else ctl.setSystemBarsAppearance(mask, mask);
                }
            } else {
                int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
                if (!Ui.dark(this) && android.os.Build.VERSION.SDK_INT >= 23) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (!Ui.dark(this) && android.os.Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                win.getDecorView().setSystemUiVisibility(flags);
            }
        } catch (Throwable ignored) { }
        data = Data.load(this);
        // Keep the history saved by older builds when upgrading an existing installation.
        String oldOwner = Creds.user(this, Creds.PORTAL);
        android.content.SharedPreferences history = getSharedPreferences("dorm_history", MODE_PRIVATE);
        if (!history.contains("migrated")) {
            android.content.SharedPreferences.Editor edit = history.edit();
            if (oldOwner != null && !oldOwner.isEmpty() && data.dorm().length() > 0
                    && !history.contains("rows." + oldOwner)) {
                edit.putString("rows." + oldOwner, data.dorm().toString());
            }
            edit.putBoolean("migrated", true).apply();
        }
        week = data.currentWeek();

        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.bg(this));

        contentHost = new FrameLayout(this);
        root.addView(contentHost, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        nav = new GlassNav(this);
        nav.setListener(this);
        root.addView(nav, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                top = bars.top; bottom = bars.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(0, top, 0, bottom);
            return insets;
        });
        root.requestApplyInsets();
        buildTab(0);
        String startJson = getIntent() != null ? getIntent().getStringExtra(WebLoginActivity.EXTRA_RESULT) : null;
        if (startJson != null) {
            try { mergeFetched(startJson); } catch (Throwable ignored) { }
        }
        runLog("native start v" + versionName());

        // 第一次启动：尝试从旧版 H5 的 localStorage 迁移课表/成绩/宿舍
        if (Migrate.needed(this)) {
            Migrate.run(this, data, ok -> {
                if (ok) {
                    week = data.currentWeek();
                    buildTab(0);
                    Toast.makeText(this, "已从旧版导入数据", Toast.LENGTH_SHORT).show();
                }
            });
        }
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "?";
        }
    }

    private void runLog(String s) {
        try { RunLog.i(s); } catch (Throwable ignored) { }
    }

    // ---------- 底部导航 ----------

    @Override
    public void onSelect(int index) {
        buildTab(index);
    }

    private int curTab = -1;

    private void buildTab(int index) {
        boolean first = curTab < 0;
        boolean rightward = index >= (curTab < 0 ? 0 : curTab);
        curTab = index;
        contentHost.removeAllViews();
        arrangeMode = false;
        arrangeTip = null;
        View page = null;
        switch (index) {
            case 0: page = courseTab(); break;
            case 1: page = agendaTab(); break;
            case 2: page = learningTab(); break;
            case 3: page = lifeTab(); break;
            default: page = meTab(); break;
        }
        contentHost.addView(page);
        nav.setSelected(index);
        if (!first) {
            float d = Ui.dpf(this, 18);
            page.setAlpha(0f);
            page.setTranslationX(rightward ? d : -d);
            page.animate().alpha(1f).translationX(0f).setDuration(240)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
        }
    }

    private ScrollView scroll(View content) {
        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(content);
        return sc;
    }

    private LinearLayout page() {
        LinearLayout p = Ui.col(this);
        p.setPadding(Ui.dp(this, 18), Ui.dp(this, 22), Ui.dp(this, 18), Ui.dp(this, 30));
        return p;
    }

    // ---------- 课程 ----------

    private View courseTab() {
        LinearLayout page = page();

        // 问候
        LinearLayout greet = Ui.row(this);
        TextView leaf = Ui.text(this, 24, Ui.text(this), false);
        leaf.setText("🍃");
        LinearLayout names = Ui.col(this);
        TextView h1 = Ui.text(this, 25, Ui.text(this), true);
        h1.setText(greeting() + "，" + (data.nick().isEmpty() ? "同学" : data.nick() + "同学"));
        TextView meta = Ui.text(this, 12.5f, Ui.sub(this), false);
        meta.setText(dayLabel() + " · " + data.city());
        names.addView(h1);
        names.addView(meta);
        greet.addView(leaf, Ui.margin(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, Ui.dp(this, 8), 0));
        greet.addView(names, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        page.addView(greet, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, Ui.dp(this, 14)));

        // 状态卡
        page.addView(statusCard(), Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, Ui.dp(this, 16)));

        // 周次 + 操作
        LinearLayout bar = Ui.row(this);
        TextView wk = Ui.text(this, 15, Ui.text(this), true);
        wk.setText("第 " + week + " 周");
        TextView sem = Ui.text(this, 11.5f, Ui.sub(this), false);
        sem.setText(data.semester().optString("label", ""));
        sem.setPadding(Ui.dp(this, 8), 0, 0, 0);
        LinearLayout left = Ui.row(this);
        left.addView(wk);
        left.addView(sem);
        bar.addView(left, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        bar.addView(roundBtn("⌕", v -> Sheets.search(this, data, () -> refreshCourse())));
        bar.addView(roundBtn("＋", v -> toggleArrange()));
        bar.addView(roundBtn("‹", v -> { week = Math.max(1, week - 1); refreshCourse(); }));
        bar.addView(roundBtn("›", v -> { week = Math.min(data.totalWeeks(), week + 1); refreshCourse(); }));
        page.addView(bar);

        arrangeTip = Ui.text(this, 11.5f, Ui.sub(this), false);
        arrangeTip.setText("在网格上按住往上下拖，圈出节次；松手后填课程名");
        arrangeTip.setVisibility(View.GONE);
        page.addView(arrangeTip, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 6), 0, Ui.dp(this, 4)));

        // 同步提示（靠右）
        LinearLayout syncRow = Ui.row(this);
        syncRow.setGravity(Gravity.END);
        TextView sync = Ui.text(this, 11.5f, Ui.BLUE, true);
        sync.setText("⟳ " + syncText());
        sync.setBackground(Ui.round(this, 0x142F6BDD, 9));
        sync.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        sync.setOnClickListener(v -> apiSync());
        syncRow.addView(sync);
        page.addView(syncRow, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 4), 0, Ui.dp(this, 8)));

        schedule = new ScheduleView(this, data);
        schedule.setListener(this);
        schedule.setWeek(week);
        page.addView(schedule);

        if (data.coursesOfWeek(week).isEmpty()) {
            TextView empty = Ui.text(this, 13, Ui.sub(this), false);
            empty.setText("第 " + week + " 周没有课");
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 10));
            page.addView(empty);
        }

        TextView foot = Ui.text(this, 11.5f, Ui.sub(this), false);
        foot.setText("点课程看详情与笔记；＋ 进入手动排课");
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, Ui.dp(this, 14), 0, 0);
        page.addView(foot);

        return scroll(page);
    }

    private TextView roundBtn(String text, View.OnClickListener l) {
        TextView t = Ui.text(this, 16, Ui.text(this), false);
        t.setText(text);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.roundStroke(this, Ui.cardColor(this), 14, Ui.line(this), 1));
        int s = Ui.dp(this, 34);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(s, s);
        p.setMargins(Ui.dp(this, 7), 0, 0, 0);
        t.setLayoutParams(p);
        t.setOnClickListener(l);
        return t;
    }

    private void toggleArrange() {
        arrangeMode = !arrangeMode;
        if (schedule != null) schedule.setArrangeMode(arrangeMode);
        if (arrangeTip != null) arrangeTip.setVisibility(arrangeMode ? View.VISIBLE : View.GONE);
        Toast.makeText(this, arrangeMode ? "排课模式：在网格上拖出节次" : "已退出排课", Toast.LENGTH_SHORT).show();
    }

    private void refreshCourse() {
        if (schedule != null) schedule.setWeek(week);
        buildTab(0);
    }

    private String syncText() {
        long last = data.lastSync();
        if (last <= 0) return "还没同步 · 点这里获取";
        long days = (System.currentTimeMillis() - last) / (24L * 3600 * 1000);
        if (days <= 0) return "今天已同步 · 点这里刷新";
        if (days < 7) return days + " 天前同步 · 每周自动更新";
        return "本周还没同步 · 点这里获取";
    }

    private View statusCard() {
        LinearLayout card = Ui.card(this);

        List<Data.Course> today = data.coursesOfDay(week, Data.todayIndex());
        int nowM = nowMinutes();
        Data.Course live = null, next = null;
        int liveEnd = 0, nextStart = 0;

        int[][] times = periodMinutes();
        for (Data.Course c : today) {
            int s = times[Math.min(12, c.start - 1)][0];
            int e = times[Math.min(12, c.end - 1)][1];
            if (nowM >= s && nowM < e) { live = c; liveEnd = e; }
            else if (nowM < s && next == null) { next = c; nextStart = s; }
        }

        String tag, head, title, sub;
        if (live != null) {
            tag = "上课中";
            head = "还剩 " + (liveEnd - nowM) + " 分钟";
            title = live.name;
            sub = join(live.teacher, live.room);
        } else if (next != null) {
            int mins = nextStart - nowM;
            tag = mins <= 45 ? "马上上课" : "下一节课";
            head = mins >= 60 ? ("还有 " + (mins / 60) + " 小时 " + (mins % 60) + " 分") : ("还有 " + mins + " 分钟");
            title = next.name;
            sub = join(next.teacher, next.room);
        } else {
            Data.Course ahead = firstAhead();
            tag = "今天";
            head = today.isEmpty() ? "没有课" : ("今天 " + today.size() + " 节 · 已上完");
            title = today.isEmpty() ? "今天没有课" : "今天的课都上完了";
            sub = ahead == null ? "这一周都没有课，好好休息" : ("明天 " + ahead.name);
        }

        LinearLayout top = Ui.row(this);
        TextView tagV = Sheets.chip(this, tag, Ui.BLUE);
        top.addView(tagV);
        TextView cnt = Ui.text(this, 11.5f, Ui.sub(this), false);
        cnt.setText("今天 " + today.size() + " 节");
        cnt.setPadding(Ui.dp(this, 8), 0, 0, 0);
        top.addView(cnt, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView headV = Ui.text(this, 12, Ui.BLUE, true);
        headV.setText(head);
        top.addView(headV);
        card.addView(top);

        TextView titleV = Ui.text(this, 17, Ui.text(this), true);
        titleV.setText(title);
        titleV.setPadding(0, Ui.dp(this, 9), 0, 0);
        card.addView(titleV);

        if (!Sheets.empty(sub)) {
            TextView subV = Ui.text(this, 12.5f, Ui.sub(this), false);
            subV.setText(sub);
            subV.setPadding(0, Ui.dp(this, 4), 0, 0);
            card.addView(subV);
        }
        card.setOnClickListener(v -> showAgendaPage());
        return card;
    }

    private Data.Course firstAhead() {
        for (int i = 1; i <= 7; i++) {
            int d = Data.todayIndex() + i;
            int w = week;
            while (d > 7) { d -= 7; w++; }
            List<Data.Course> l = data.coursesOfDay(w, d);
            if (!l.isEmpty()) return l.get(0);
        }
        return null;
    }

    private int[][] periodMinutes() {
        return new int[][]{
                {470, 510}, {520, 560}, {575, 615}, {630, 670}, {680, 720},
                {825, 865}, {875, 915}, {935, 975}, {975, 1015}, {1110, 1150},
                {1150, 1190}, {1200, 1240}, {1240, 1280}
        };
    }

    private int nowMinutes() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    private String greeting() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (h >= 5 && h < 9) return "早上好";
        if (h < 11) return "上午好";
        if (h < 13) return "中午好";
        if (h < 18) return "下午好";
        return "晚上好";
    }

    private String dayLabel() {
        Calendar c = Calendar.getInstance();
        String[] cn = {"日", "一", "二", "三", "四", "五", "六"};
        return (c.get(Calendar.MONTH) + 1) + "月" + c.get(Calendar.DAY_OF_MONTH) + "日 周" + cn[c.get(Calendar.DAY_OF_WEEK) - 1];
    }

    private static String join(String a, String b) {
        boolean ea = Sheets.empty(a), eb = Sheets.empty(b);
        if (ea && eb) return "";
        if (ea) return b;
        if (eb) return a;
        return a + " · " + b;
    }

    // ---------- 日程 ----------

    private View agendaTab() {
        LinearLayout page = page();
        TextView title = Ui.text(this, 28, Ui.text(this), true);
        title.setText("日程");
        TextView sub = Ui.text(this, 12.5f, Ui.sub(this), false);
        sub.setText(dayLabel() + " · 第 " + week + " 周");
        page.addView(title);
        page.addView(sub, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 4), 0, Ui.dp(this, 16)));

        List<Data.Course> list = data.coursesOfDay(week, Data.todayIndex());
        if (list.isEmpty()) {
            LinearLayout card = Ui.card(this);
            TextView em = Ui.text(this, 30, Ui.sub(this), false);
            em.setText("🌤️");
            em.setGravity(Gravity.CENTER);
            TextView t = Ui.text(this, 15, Ui.text(this), true);
            t.setText("今天没课，去图书馆坐坐");
            t.setGravity(Gravity.CENTER);
            card.addView(em);
            card.addView(t);
            page.addView(card);
        }

        int[][] times = periodMinutes();
        int nowM = nowMinutes();
        for (Data.Course c : list) {
            LinearLayout row = Ui.card(this);
            LinearLayout head = Ui.row(this);
            TextView tm = Ui.text(this, 13, Ui.text(this), true);
            int s = times[Math.min(12, c.start - 1)][0];
            int e = times[Math.min(12, c.end - 1)][1];
            tm.setText(fmt(s) + " - " + fmt(e));
            head.addView(tm, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            boolean live = nowM >= s && nowM < e;
            boolean done = nowM >= e;
            TextView st = Sheets.chip(this, live ? "上课中" : (done ? "已结束" : "待上课"),
                    live ? Ui.RED : (done ? Ui.sub(this) : Ui.BLUE));
            head.addView(st);
            row.addView(head);

            TextView nm = Ui.text(this, 16.5f, Ui.text(this), true);
            nm.setText(c.name);
            nm.setPadding(0, Ui.dp(this, 8), 0, 0);
            row.addView(nm);

            TextView meta = Ui.text(this, 12.5f, Ui.sub(this), false);
            meta.setText(join(c.teacher, c.room) + " · 第 " + c.start + (c.end > c.start ? "-" + c.end : "") + " 节");
            meta.setPadding(0, Ui.dp(this, 4), 0, 0);
            row.addView(meta);

            final Data.Course cc = c;
            row.setOnClickListener(v -> Sheets.course(this, data, cc, () -> {
                data.save(this);
                buildTab(0);
            }));
            page.addView(row, Ui.margin(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, Ui.dp(this, 10)));
        }
        addReminderSection(page);
        rescheduleAlarms();
        return scroll(page);
    }

    private void showDormRecords(JSONArray dorm) {
        StringBuilder sb = new StringBuilder();
        int n = Math.min(dorm.length(), 30);
        for (int i = 0; i < n; i++) {
            JSONObject o = dorm.optJSONObject(i);
            if (o == null) continue;
            sb.append(o.optString("date", "")).append("   ")
                    .append(o.optString("room", "")).append("   ")
                    .append(o.optDouble("score", 0)).append(" 分\n");
        }
        if (sb.length() == 0) sb.append("暂无宿舍卫生记录");
        new AlertDialog.Builder(this).setTitle("宿舍卫生（已保存 " + n + " 条）")
                .setMessage(sb.toString().trim()).setNeutralButton("刷新", (dialog, which) -> apiDorm())
                .setPositiveButton("好", null).show();
    }

    // ---------- 上课提醒（参考 1.0） ----------

    private void addReminderSection(LinearLayout page) {
        page.addView(sectionLabel("上课提醒"));
        LinearLayout card = Ui.card(this);
        card.addView(remRow("开启上课提醒", "课前与上课时通过通知提醒", "remind", true));
        card.addView(Ui.divider(this));
        card.addView(remRow("课前提醒", "提前 10 分钟提醒", "notifyBefore", true));
        card.addView(Ui.divider(this));
        card.addView(remRow("上课时刻提醒", "打铃时提醒一次", "notifyAtStart", true));
        page.addView(card, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 4), 0, 0));
        TextView foot = Ui.text(this, 11.5f, Ui.sub(this), false);
        foot.setText("系统通知提醒，App 退到后台也会响");
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        page.addView(foot, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 14), 0, Ui.dp(this, 10)));
    }

    private View remRow(String title, String subtitle, final String key, boolean defVal) {
        LinearLayout row = Ui.row(this);
        LinearLayout col = Ui.col(this);
        TextView t = Ui.text(this, 15, Ui.text(this), true);
        t.setText(title);
        TextView sub = Ui.text(this, 12, Ui.sub(this), false);
        sub.setText(subtitle);
        sub.setPadding(0, Ui.dp(this, 3), 0, 0);
        col.addView(t);
        col.addView(sub);
        row.addView(col, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final android.widget.Switch sw = new android.widget.Switch(this);
        sw.setChecked(data.settings().optBoolean(key, defVal));
        sw.setOnCheckedChangeListener((b, checked) -> {
            try { data.settings().put(key, checked); } catch (Throwable ignored) { }
            data.save(this);
            if ("remind".equals(key) && checked) requestNotifPermission();
            rescheduleAlarms();
        });
        row.addView(sw);
        row.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        return row;
    }

    private void requestNotifPermission() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                if (checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 9101);
                }
            }
        } catch (Throwable ignored) { }
    }

    /** 按当前课程表 + 设置，排接下来 7 天的上课提醒（AlarmManager → 系统通知） */
    private void rescheduleAlarms() {
        try {
            JSONObject st = data.settings();
            if (!st.optBoolean("remind", true)) {
                Alarms.cancelAll(this);
                return;
            }
            boolean before = st.optBoolean("notifyBefore", true);
            boolean atStart = st.optBoolean("notifyAtStart", true);
            int minutes = Math.max(0, st.optInt("remindMinutes", 10));
            int[][] times = periodMinutes();
            JSONArray arr = new JSONArray();
            Calendar now = Calendar.getInstance();
            long startMs = data.semesterStart().getTimeInMillis();
            for (int off = 0; off < 7; off++) {
                Calendar d = (Calendar) now.clone();
                d.add(Calendar.DAY_OF_YEAR, off);
                int wd = d.get(Calendar.DAY_OF_WEEK);
                int dayIdx = wd == Calendar.SUNDAY ? 7 : wd - 1;
                Calendar sd = (Calendar) d.clone();
                sd.set(Calendar.HOUR_OF_DAY, 0);
                sd.set(Calendar.MINUTE, 0);
                sd.set(Calendar.SECOND, 0);
                sd.set(Calendar.MILLISECOND, 0);
                int wk = (int) Math.floor((sd.getTimeInMillis() - startMs) / (7L * 24 * 3600 * 1000)) + 1;
                for (Data.Course c : data.allCourses()) {
                    if (c.day != dayIdx || !c.inWeek(wk)) continue;
                    int sm = times[Math.min(12, Math.max(0, c.start - 1))][0];
                    Calendar t0 = (Calendar) sd.clone();
                    t0.set(Calendar.HOUR_OF_DAY, sm / 60);
                    t0.set(Calendar.MINUTE, sm % 60);
                    long at = t0.getTimeInMillis();
                    long nowMs = System.currentTimeMillis();
                    if (before && at - minutes * 60000L > nowMs) {
                        JSONObject o = new JSONObject();
                        o.put("at", at - minutes * 60000L);
                        o.put("title", "快上课了：" + c.name);
                        o.put("body", fmt(sm) + " 上课 · " + join(c.teacher, c.room));
                        arr.put(o);
                    }
                    if (atStart && at > nowMs) {
                        JSONObject o = new JSONObject();
                        o.put("at", at);
                        o.put("title", "上课了：" + c.name);
                        o.put("body", fmt(sm) + " · " + join(c.teacher, c.room));
                        arr.put(o);
                    }
                }
            }
            Alarms.schedule(this, arr.toString());
            runLog("alarms n=" + arr.length());
        } catch (Throwable t) {
            runLog("alarms fail " + t);
        }
    }

    private String fmt(int minutes) {
        return String.format(Locale.CHINA, "%02d:%02d", minutes / 60, minutes % 60);
    }


    private void showAgendaPage() {
        contentHost.removeAllViews();
        LinearLayout wrap = Ui.col(this);
        wrap.setBackgroundColor(Ui.bg(this));
        LinearLayout top = Ui.row(this);
        TextView back = Ui.text(this, 14, Ui.BLUE, true);
        back.setText("‹ 返回课程");
        back.setPadding(Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 8));
        back.setOnClickListener(v -> buildTab(0));
        top.addView(back);
        wrap.addView(top);
        wrap.addView(agendaTab(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        contentHost.addView(wrap);
    }

    // ---------- 学习 ----------

    private View learningTab() {
        LinearLayout page = page();
        TextView title = Ui.text(this, 28, Ui.text(this), true);
        title.setText("学习");
        TextView sub = Ui.text(this, 12.5f, Ui.sub(this), false);
        sub.setText(data.school() + " · 第 " + week + " 周");
        page.addView(title);
        page.addView(sub, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 4), 0, Ui.dp(this, 16)));

        // 成绩查询卡（对齐参考仓库的 GradeEntryCard）
        LinearLayout grade = Ui.card(this);
        grade.setBackground(Ui.round(this, Ui.cardColor(this), 22));
        LinearLayout gr = Ui.row(this);
        TextView gi = Ui.text(this, 22, Ui.BLUE, true);
        gi.setText("🏅");
        gi.setGravity(Gravity.CENTER);
        gi.setBackground(Ui.round(this, Ui.dark(this) ? Ui.BRAND_SOFT_DARK : Ui.BRAND_SOFT_LIGHT, 26));
        LinearLayout.LayoutParams gip = new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52));
        gr.addView(gi, gip);
        LinearLayout gt = Ui.col(this);
        gt.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView g1 = Ui.text(this, 20, Ui.text(this), true);
        g1.setText("成绩查询");
        TextView g2 = Ui.text(this, 12, Ui.sub(this), false);
        g2.setText(data.scores().length() > 0 ? ("已录 " + data.scores().length() + " 门 · 加权 "
                + String.format(Locale.CHINA, "%.1f", weightedAvg())) : "绩点、学分与加权均分");
        gt.addView(g1);
        gt.addView(g2);
        TextView chev = Ui.text(this, 18, Ui.sub(this), false);
        chev.setText("›");
        gr.addView(gt, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        gr.addView(chev);
        grade.addView(gr);
        grade.setOnClickListener(v -> Sheets.grades(this, data, () -> buildTab(2)));
        page.addView(grade, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, Ui.dp(this, 12)));

        // 四级倒计时
        LinearLayout cet = Ui.card(this);
        LinearLayout cr = Ui.row(this);
        TextView ci = Ui.text(this, 20, Ui.text(this), false);
        ci.setText("🎧");
        LinearLayout ct = Ui.col(this);
        ct.setPadding(Ui.dp(this, 10), 0, 0, 0);
        TextView c1 = Ui.text(this, 15, Ui.text(this), true);
        c1.setText("四级倒计时");
        TextView c2 = Ui.text(this, 12, Ui.sub(this), false);
        c2.setText("2026-12-19 · 还剩 " + daysToCet() + " 天");
        ct.addView(c1);
        ct.addView(c2);
        TextView cd = Ui.text(this, 24, Ui.BLUE, true);
        cd.setText(daysToCet() + "");
        cr.addView(ci);
        cr.addView(ct, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        cr.addView(cd);
        cet.addView(cr);
        page.addView(cet, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, Ui.dp(this, 16)));

        // 学业工具（2 列网格）
        TextView sec = Ui.text(this, 12, Ui.sub(this), true);
        sec.setText("学业工具");
        sec.setPadding(Ui.dp(this, 4), 0, 0, Ui.dp(this, 8));
        page.addView(sec);

        LinearLayout row1 = Ui.row(this);
        row1.addView(toolCard("📈", "学业统计", "进度 · 课时 · 考试周", v -> Sheets.stats(this, data)));
        row1.addView(toolCard("📝", "成绩与绩点", "录入或从教务导入", v -> Sheets.grades(this, data, () -> buildTab(2))));
        page.addView(row1, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, Ui.dp(this, 10)));

        LinearLayout row2 = Ui.row(this);
        row2.addView(toolCard("📚", "已选课程", "本学期全部课程", v -> showAllCourses()));
        row2.addView(toolCard("🗓", "考试周", "第 " + data.totalWeeks() + " 周", v ->
                Toast.makeText(this, "考试周：第 " + data.totalWeeks() + " 周", Toast.LENGTH_SHORT).show()));
        page.addView(row2);

        // 最近成绩
        if (data.scores().length() > 0) {
            TextView t2 = Ui.text(this, 12, Ui.sub(this), true);
            t2.setText("最近成绩");
            t2.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 8));
            page.addView(t2);
            LinearLayout list = Ui.card(this);
            for (int i = 0; i < Math.min(5, data.scores().length()); i++) {
                JSONObject o = data.scores().optJSONObject(i);
                if (o == null) continue;
                LinearLayout r = Ui.row(this);
                TextView nm = Ui.text(this, 14.5f, Ui.text(this), true);
                nm.setText(o.optString("name"));
                TextView sc = Ui.text(this, 16, Ui.BLUE, true);
                sc.setText(String.valueOf((int) o.optDouble("score", 0)));
                r.addView(nm, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                r.addView(sc);
                r.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));
                list.addView(r);
                if (i < 4) list.addView(Ui.divider(this));
            }
            page.addView(list);
        }

        return scroll(page);
    }

    private View toolCard(String icon, String title, String sub, View.OnClickListener l) {
        LinearLayout card = Ui.card(this);
        card.setBackground(Ui.round(this, Ui.cardColor(this), 20));
        TextView ic = Ui.text(this, 18, Ui.text(this), false);
        ic.setText(icon);
        TextView t = Ui.text(this, 15, Ui.text(this), true);
        t.setText(title);
        TextView s = Ui.text(this, 11.5f, Ui.sub(this), false);
        s.setText(sub);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        card.addView(ic);
        card.addView(t);
        card.addView(s);
        card.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        p.setMargins(Ui.dp(this, 0), 0, Ui.dp(this, 10), 0);
        card.setLayoutParams(p);
        return card;
    }

    private double weightedAvg() {
        double credit = 0, sum = 0;
        for (int i = 0; i < data.scores().length(); i++) {
            JSONObject o = data.scores().optJSONObject(i);
            if (o == null) continue;
            double c = o.optDouble("credit", 0), sc = o.optDouble("score", 0);
            credit += c;
            sum += c * sc;
        }
        return credit > 0 ? sum / credit : 0;
    }

    private void showAllCourses() {
        LinearLayout body = Ui.col(this);
        List<Data.Course> all = data.allCourses();
        all.sort((a, b) -> a.name.compareTo(b.name));
        for (Data.Course c : all) {
            LinearLayout r = Ui.row(this);
            TextView nm = Ui.text(this, 14.5f, Ui.text(this), true);
            nm.setText(c.name);
            TextView sub = Ui.text(this, 11.5f, Ui.sub(this), false);
            sub.setText("周" + "一二三四五六日".charAt(c.day - 1) + " · 第 " + c.start + "-" + c.end
                    + " 节 · " + (Sheets.empty(c.teacher) ? "" : c.teacher + " · ") + (Sheets.empty(c.room) ? "" : c.room));
            LinearLayout mid = Ui.col(this);
            mid.addView(nm);
            mid.addView(sub);
            r.addView(mid, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            r.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));
            final Data.Course cc = c;
            r.setOnClickListener(v -> Sheets.course(this, data, cc, () -> buildTab(2)));
            body.addView(r);
            body.addView(Ui.divider(this));
        }
        if (all.isEmpty()) {
            TextView e = Ui.text(this, 13, Ui.sub(this), false);
            e.setText("还没有课程，先去「课程」页同步课表");
            body.addView(e);
        }
        Sheets.bottom(this, "已选课程", body, null, null);
    }

    // ---------- 宿舍 ----------

    private View dormTab() {
        LinearLayout page = page();
        TextView title = Ui.text(this, 28, Ui.text(this), true);
        title.setText("宿舍");
        TextView sub = Ui.text(this, 12.5f, Ui.sub(this), false);
        sub.setText("宿舍卫生 · 宿舍报修");
        page.addView(title);
        page.addView(sub, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 4), 0, Ui.dp(this, 16)));

        JSONArray dorm = data.dorm();
        LinearLayout card = Ui.card(this);
        LinearLayout hd = Ui.row(this);
        TextView t = Ui.text(this, 15.5f, Ui.text(this), true);
        t.setText("🧹 宿舍卫生");
        hd.addView(t);
        card.addView(hd);

        TextView latest = Ui.text(this, 12.5f, Ui.sub(this), false);
        if (dorm.length() > 0) {
            JSONObject o = dorm.optJSONObject(0);
            latest.setText("最新一条：" + o.optString("room", "—") + " · " + o.optString("score", "—") + " 分"
                    + (o.optString("date", "").isEmpty() ? "" : " · " + o.optString("date")));
        } else {
            latest.setText("还没有记录，点下面按钮去门户获取");
        }
        latest.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        card.addView(latest);

        LinearLayout btns = Ui.row(this);
        Button get = Sheets.primary(this, "获取最新数据", android.graphics.Color.WHITE,
                v -> apiDorm());
        btns.addView(get, Ui.margin(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 0, 0, Ui.dp(this, 8), 0));
        Button fix = Sheets.primary(this, "我的报修", Ui.text(this),
                v -> apiRepair());
        fix.setBackground(Ui.round(this, Ui.dark(this) ? 0x22FFFFFF : 0xFFF1F2F6, 13));
        btns.addView(fix, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(btns);
        page.addView(card);

        for (int i = 0; i < Math.min(10, dorm.length()); i++) {
            JSONObject o = dorm.optJSONObject(i);
            LinearLayout row = Ui.row(this);
            LinearLayout lb = Ui.col(this);
            TextView room = Ui.text(this, 14.5f, Ui.text(this), true);
            room.setText(o.optString("room", "—"));
            TextView meta = Ui.text(this, 11.5f, Ui.sub(this), false);
            meta.setText("门户 · " + o.optString("date", "") + (o.optString("level", "").isEmpty() ? "" : " · " + o.optString("level")));
            lb.addView(room);
            lb.addView(meta);
            TextView sc = Ui.text(this, 14, Ui.sub(this), false);
            sc.setText(o.optString("score", "—") + " 分");
            row.addView(lb, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(sc);
            row.setPadding(0, Ui.dp(this, 11), 0, Ui.dp(this, 11));
            page.addView(row);
            page.addView(Ui.divider(this));
        }
        return scroll(page);
    }

    // ---------- 生活 ----------

    private View lifeTab() {
        LinearLayout page = page();
        TextView title = Ui.text(this, 28, Ui.text(this), true);
        title.setText("生活");
        TextView sub = Ui.text(this, 12.5f, Ui.sub(this), false);
        sub.setText(data.school() + " · 第 " + week + " 周");
        page.addView(title);
        page.addView(sub, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 4), 0, Ui.dp(this, 16)));

        PgWash.loadToken(this);
        washLive = new WashLiveCard(this);
        page.addView(washLive);
        page.addView(lifeTile("🎧", "四级倒计时", "2026 年 12 月 · 还剩 " + daysToCet() + " 天",
                v -> Toast.makeText(this, "四级考试：2026-12-19", Toast.LENGTH_SHORT).show()));
        lifeCard = new LifeCampusCard(this, this::apiOnecard, this::apiOnecardQr);
        page.addView(lifeCard);
        page.addView(lifeTile("🧹", "宿舍卫生", dormSummary(savedDorm()), v -> {
            JSONArray cached = savedDorm();
            if (cached.length() > 0) showDormRecords(cached);
            else apiDorm();
        }));
        page.addView(new LifeRepairCard(this, this::apiRepair));
        page.addView(pgInlineCard());
        page.addView(lifeTile("🚿", "宿舍淋浴", "浴室预约 · 用水码 · 今日记录（nct 接口）", v -> showerDialog()));

        TextView sec = Ui.text(this, 12, Ui.sub(this), true);
        sec.setText("取快递");
        sec.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 8));
        page.addView(sec);

        LinearLayout pk = Ui.row(this);
        String[] names = {"淘宝", "拼多多", "菜鸟"};
        String[] keys = {"taobao", "pinduoduo", "cainiao"};
        for (int i = 0; i < 3; i++) {
            final String key = keys[i];
            LinearLayout box = Ui.card(this);
            box.setGravity(Gravity.CENTER);
            TextView ic = Ui.text(this, 20, Ui.text(this), false);
            ic.setText(i == 0 ? "🛍️" : (i == 1 ? "🍑" : "📦"));
            ic.setGravity(Gravity.CENTER);
            TextView nm = Ui.text(this, 12.5f, Ui.text(this), true);
            nm.setText(names[i]);
            nm.setGravity(Gravity.CENTER);
            box.addView(ic);
            box.addView(nm);
            box.setOnClickListener(v -> {
                try { PickupLinks.open(this, key); } catch (Throwable t) {
                    Toast.makeText(this, "没装这个 App", Toast.LENGTH_SHORT).show();
                }
            });
            pk.addView(box, Ui.margin(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1),
                    i == 0 ? 0 : Ui.dp(this, 8), 0, 0, 0));
        }
        page.addView(pk);
        return scroll(page);
    }

    private View lifeTile(String icon, String title, String sub, View.OnClickListener l) {
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.row(this);
        TextView ic = Ui.text(this, 20, Ui.text(this), false);
        ic.setText(icon);
        LinearLayout mid = Ui.col(this);
        TextView t = Ui.text(this, 15.5f, Ui.text(this), true);
        t.setText(title);
        TextView s = Ui.text(this, 12, Ui.sub(this), false);
        if ("宿舍卫生".equals(title)) dormSubtitle = s;
        s.setText(sub);
        mid.addView(t);
        mid.addView(s);
        row.addView(ic, Ui.margin(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, Ui.dp(this, 10), 0));
        row.addView(mid, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(row);
        card.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = Ui.dp(this, 10);
        card.setLayoutParams(p);
        return card;
    }

    private long daysToCet() {
        Calendar exam = Calendar.getInstance();
        exam.set(2026, Calendar.DECEMBER, 19);
        long d = (exam.getTimeInMillis() - System.currentTimeMillis()) / (24L * 3600 * 1000);
        return Math.max(0, d);
    }

    // ---------- 我的 ----------

    private View meTab() {
        LinearLayout page = page();

        LinearLayout head = Ui.row(this);
        String n = data.nick();
        final int avSize = Ui.dp(this, 60);
        ImageView avatar = new ImageView(this);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        android.graphics.Bitmap lg = LogoStore.load(this);
        if (lg != null) avatar.setImageBitmap(lg); else avatar.setImageResource(R.drawable.school_crest);
        avatar.setClipToOutline(true);
        avatar.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(avSize, avSize);
        head.addView(avatar, alp);
        LinearLayout names = Ui.col(this);
        names.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView nm = Ui.text(this, 21, Ui.text(this), true);
        nm.setText(n.isEmpty() ? "还没起名字" : n);
        TextView sc = Ui.text(this, 12.5f, Ui.sub(this), false);
        sc.setText(data.school());
        names.addView(nm);
        names.addView(sc);
        head.addView(names, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        page.addView(head, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, Ui.dp(this, 16)));

        page.addView(sectionLabel("课程与同步"));
        LinearLayout g1 = Ui.card(this);
        g1.addView(meRow("✏️", "改名字", n.isEmpty() ? "还没设置" : "当前：" + n, v -> renameDialog()));
        g1.addView(Ui.divider(this));
        g1.addView(meRow("🖼️", "换 Logo", "只改这里的头像（默认校徽）", v -> pickLogo()));
        g1.addView(Ui.divider(this));
        g1.addView(meRow("🔄", "同步课表", syncText(), v -> apiSync()));
        page.addView(g1);

        page.addView(sectionLabel("学业"));
        LinearLayout g2 = Ui.card(this);
        g2.addView(meRow("📊", "学业统计", "学期进度 · 周课时 · 考试周", v -> Sheets.stats(this, data)));
        g2.addView(Ui.divider(this));
        g2.addView(meRow("🎓", "成绩与绩点", data.scores().length() == 0 ? "手动录入或从教务导入"
                : (data.scores().length() + " 门"), v -> Sheets.grades(this, data, () -> buildTab(4))));
        page.addView(g2);

        page.addView(sectionLabel("其它"));
        LinearLayout g3 = Ui.card(this);
        g3.addView(meRow("🔋", "后台运行权限", "允许后台常驻，提醒才准时", v -> askBattery()));
        g3.addView(Ui.divider(this));
        g3.addView(meRow("📁", "存储权限", "日志与报告写到 Yxin助手 文件夹", v -> askStorage()));
        g3.addView(Ui.divider(this));
        g3.addView(meRow("🐞", "向开发者报告问题", "生成加密报告，发给开发者排查", v -> makeReport()));
        g3.addView(Ui.divider(this));
        g3.addView(meRow("⬆️", "检查更新", "当前 v" + versionName(), v -> checkUpdate()));
        g3.addView(Ui.divider(this));
        g3.addView(meRow("ℹ️", "关于商贸助手", "v" + versionName(), v -> about()));
        page.addView(g3);

        TextView foot = Ui.text(this, 11.5f, Ui.sub(this), false);
        foot.setText("商贸助手 v" + versionName() + "\n数据只存这台设备");
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, Ui.dp(this, 20), 0, 0);
        page.addView(foot);

        return scroll(page);
    }

    private TextView sectionLabel(String text) {
        TextView t = Ui.text(this, 12, Ui.sub(this), true);
        t.setText(text);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), 0, Ui.dp(this, 6));
        return t;
    }

    private View meRow(String icon, String title, String sub, View.OnClickListener l) {
        LinearLayout row = Ui.row(this);
        TextView ic = Ui.text(this, 17, Ui.text(this), false);
        ic.setText(icon);
        LinearLayout mid = Ui.col(this);
        TextView t = Ui.text(this, 15, Ui.text(this), true);
        t.setText(title);
        TextView s = Ui.text(this, 11.5f, Ui.sub(this), false);
        s.setText(sub);
        mid.addView(t);
        mid.addView(s);
        TextView chev = Ui.text(this, 18, Ui.sub(this), false);
        chev.setText("›");
        row.addView(ic, Ui.margin(Ui.lp(Ui.dp(this, 24), ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, Ui.dp(this, 10), 0));
        row.addView(mid, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(chev);
        row.setPadding(0, Ui.dp(this, 11), 0, Ui.dp(this, 11));
        row.setOnClickListener(l);
        return row;
    }

    private void renameDialog() {
        LinearLayout box = Ui.col(this);
        int pad = Ui.dp(this, 22);
        box.setPadding(pad, pad, pad, Ui.dp(this, 16));
        box.setBackground(Ui.round(this, Ui.dark(this) ? 0xFF1C1C20 : 0xFFFFFFFF, 22));

        TextView title = Ui.text(this, 20, Ui.text(this), true);
        title.setText("改名字");
        box.addView(title);
        TextView hint = Ui.text(this, 12.5f, Ui.sub(this), false);
        hint.setText("课表页会这样跟你打招呼：「早上好，小明同学」");
        hint.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 14));
        box.addView(hint);

        final EditText e = new EditText(this);
        e.setText(data.nick());
        e.setHint("比如：小明");
        e.setSingleLine(true);
        e.setTextSize(17);
        e.setTextColor(Ui.text(this));
        e.setHintTextColor(Ui.sub(this));
        e.setPadding(Ui.dp(this, 18), Ui.dp(this, 15), Ui.dp(this, 18), Ui.dp(this, 15));
        e.setBackground(Ui.roundStroke(this, Ui.dark(this) ? 0xFF24242C : 0xFFF3F4F7, 18, Ui.line(this), 1));
        box.addView(e);

        final AlertDialog[] holder = new AlertDialog[1];
        LinearLayout btns = Ui.row(this);
        Button save = Sheets.primary(this, "保存", 0xFFFFFFFF, v -> {
            String n = e.getText().toString().trim();
            if (n.isEmpty()) { Toast.makeText(this, "先写个名字", Toast.LENGTH_SHORT).show(); return; }
            try { data.profile().put("name", n); } catch (Throwable ignored) { }
            data.save(this);
            if (holder[0] != null) holder[0].dismiss();
            buildTab(4);
            Toast.makeText(this, "好，" + n + "同学", Toast.LENGTH_SHORT).show();
        });
        save.setBackground(Ui.round(this, Ui.BLUE, 20));
        Button cancel = Sheets.primary(this, "取消", Ui.text(this), v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        cancel.setBackground(Ui.round(this, Ui.dark(this) ? 0xFF2A2A32 : 0xFFF1F2F6, 20));
        btns.addView(save, Ui.margin(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 0, Ui.dp(this, 16), 0, 0));
        btns.addView(cancel, Ui.margin(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), Ui.dp(this, 9), Ui.dp(this, 16), 0, 0));
        box.addView(btns);

        AlertDialog d = new AlertDialog.Builder(this).setView(box).create();
        holder[0] = d;
        d.show();
        e.requestFocus();
    }

    private void askBattery() {
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (Throwable ignored) { }
        }
    }

    private void askStorage() {
        if (Storage.granted(this)) {
            Toast.makeText(this, "已有存储权限", Toast.LENGTH_SHORT).show();
            return;
        }
        Storage.request(this);
    }

    private void makeReport() {
        try {
            java.io.File f = Report.build(this, "{\"source\":\"native\"}");
            if (f == null) { Toast.makeText(this, "报告生成失败", Toast.LENGTH_SHORT).show(); return; }
            new AlertDialog.Builder(this)
                    .setTitle("报告已生成")
                    .setMessage("文件：\n" + f.getAbsolutePath() + "\n\n把文件发给开发者即可。")
                    .setPositiveButton("知道了", null)
                    .show();
        } catch (Throwable t) {
            Toast.makeText(this, "报告生成失败：" + t, Toast.LENGTH_SHORT).show();
        }
    }

    // ---------- 检查更新 ----------

    private void checkUpdate() {
        Toast.makeText(this, "正在检查更新…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String tag = "", url = "", name = "";
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(
                        "https://api.github.com/repos/xinxinyy735/shangmao2/releases/latest").openConnection();
                c.setRequestProperty("User-Agent", "shangmao2");
                c.setRequestProperty("Accept", "application/vnd.github+json");
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                java.io.InputStream in = c.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                JSONObject o = new JSONObject(new String(bo.toByteArray(), "UTF-8"));
                tag = o.optString("tag_name", "");
                url = o.optString("html_url", "");
                name = o.optString("name", "");
            } catch (Throwable ignored) { }
            final String ft = tag, fu = url, fn = name;
            runOnUiThread(() -> {
                if (ft.isEmpty()) {
                    new AlertDialog.Builder(this).setTitle("检查更新").setMessage("没连上 GitHub，稍后再试")
                            .setPositiveButton("好", null).show();
                    return;
                }
                String msg = "当前版本：v" + versionName() + "\n最新版本：" + ft + (fn.isEmpty() ? "" : "\n" + fn);
                new AlertDialog.Builder(this).setTitle("检查更新").setMessage(msg)
                        .setPositiveButton("去下载", (d, w) -> {
                            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(fu))); } catch (Throwable ignored) { }
                        })
                        .setNegativeButton("关闭", null).show();
            });
        }).start();
    }

    // ---------- 宿舍淋浴（nct） ----------

    private void showerDialog() {
        LinearLayout box = Ui.col(this);
        EditText tok = Sheets.input(this, "nct JWT Token（企业微信授权后拿到，可留空）", NctApi.token(this));
        tok.setSingleLine(true);
        box.addView(tok);
        TextView out = Ui.text(this, 13, Ui.text(this), false);
        out.setText("点下面的按钮查接口；没有 token 时业务接口会返回 401");
        out.setPadding(0, Ui.dp(this, 12), 0, 0);
        LinearLayout btns = Ui.row(this);
        TextView b1 = Sheets.chip(this, "浴室列表", Ui.BLUE);
        TextView b2 = Sheets.chip(this, "用水码", Ui.BLUE);
        TextView b3 = Sheets.chip(this, "今日记录", Ui.BLUE);
        TextView b4 = Sheets.chip(this, "我的预约", Ui.BLUE);
        btns.addView(b1);
        btns.addView(b2, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), Ui.dp(this, 8), 0, 0, 0));
        btns.addView(b3, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), Ui.dp(this, 8), 0, 0, 0));
        btns.addView(b4, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), Ui.dp(this, 8), 0, 0, 0));
        box.addView(btns, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 12), 0, 0));
        LinearLayout btns2 = Ui.row(this);
        TextView b5 = Sheets.chip(this, "企业微信授权码", Ui.BLUE);
        TextView b6 = Sheets.chip(this, "刷新 Token", Ui.BLUE);
        TextView b7 = Sheets.chip(this, "怎么拿 Token", Ui.BLUE);
        TextView b8 = Sheets.chip(this, "粘贴剪贴板", Ui.BLUE);
        btns2.addView(b5);
        btns2.addView(b6, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), Ui.dp(this, 8), 0, 0, 0));
        btns2.addView(b7, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), Ui.dp(this, 8), 0, 0, 0));
        btns2.addView(b8, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), Ui.dp(this, 8), 0, 0, 0));
        box.addView(btns2, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 8), 0, 0));
        box.addView(out);

        final TextView result = out;
        final EditText tokenField = tok;
        b1.setOnClickListener(v -> runNct(tokenField, result, "浴室列表", () -> NctApi.bathRooms(this)));
        b2.setOnClickListener(v -> runNct(tokenField, result, "用水码", () -> NctApi.applyWaterCode(this)));
        b3.setOnClickListener(v -> runNct(tokenField, result, "今日记录", () -> NctApi.todayRecord(this)));
        b4.setOnClickListener(v -> runNct(tokenField, result, "我的预约", () -> NctApi.bathRecords(this)));
        b5.setOnClickListener(v -> showNctAuthQr());
        b6.setOnClickListener(v -> runNct(tokenField, result, "刷新 Token", () -> NctApi.refreshToken(this)));
        b7.setOnClickListener(v -> showNctTokenHelp());
        b8.setOnClickListener(v -> pasteNctTokenFromClipboard(tokenField, result));

        Sheets.bottom(this, "宿舍淋浴（nct）", box, null, null);
    }

    private void showNctTokenHelp() {
        new AlertDialog.Builder(this).setTitle("怎么拿 Token")
                .setMessage("1. 用企业微信/微信扫码进入「校园生活服务」页面（授权后已登录）\n\n"
                        + "2. 在手机上打开抓包工具（Reqable / HttpCanary），或电脑 mitmproxy + 手机 Wi-Fi 代理\n\n"
                        + "3. 抓到任意一条 /api/v1/app/ 请求，复制请求头 Authorization 里 Bearer 后面那串（eyJ 开头），或 Set-Cookie 里 jwt=... 的值\n\n"
                        + "4. 粘到上面的 Token 输入框，点「刷新 Token」即可，之后 App 会自动续期\n\n"
                        + "安卓免工具：企业微信里打开 http://debugx5.qq.com 勾「WebView 调试」，电脑 Chrome 开 chrome://inspect/#devices，inspect 到 nct 页面后在 Console 输入 document.cookie 取 jwt=\n\n"
                        + "提示：直接粘整串「jwt=…; path=/」也可以，App 会自动截出 JWT")
                .setPositiveButton("知道了", null).show();
    }

    private void pasteNctTokenFromClipboard(EditText tokenField, TextView out) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null || cm.getPrimaryClip() == null || cm.getPrimaryClip().getItemCount() == 0) {
                out.setText("剪贴板是空的");
                return;
            }
            String raw = String.valueOf(cm.getPrimaryClip().getItemAt(0).getText());
            String tok = NctApi.normalizeToken(raw);
            if (tok.isEmpty()) { out.setText("剪贴板里没有 JWT（eyJ 开头）"); return; }
            tokenField.setText(tok);
            NctApi.setToken(this, tok);
            out.setText("已从剪贴板写入 Token（长度 " + tok.length() + "）");
        } catch (Throwable t) {
            out.setText("读剪贴板失败：" + t);
        }
    }

    /** 企业微信授权二维码：扫码后在微信/企业微信内置浏览器完成 hostFlag=weCom 的 OAuth */
    private void showNctAuthQr() {
        try {
            String url = "https://nct.jsbc.edu.cn/user/?hostFlag=weCom&isWanxiaoBind=0&redirectFlag=User&state=login#/";
            int size = Ui.dp(this, 260);
            java.util.EnumMap<com.google.zxing.EncodeHintType, Object> hints = new java.util.EnumMap<>(com.google.zxing.EncodeHintType.class);
            hints.put(com.google.zxing.EncodeHintType.MARGIN, 1);
            com.google.zxing.common.BitMatrix bm = new com.google.zxing.qrcode.QRCodeWriter()
                    .encode(url, com.google.zxing.BarcodeFormat.QR_CODE, size, size, hints);
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(bm.getWidth(), bm.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
            for (int y = 0; y < bm.getHeight(); y++) {
                for (int x = 0; x < bm.getWidth(); x++) bmp.setPixel(x, y, bm.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
            }
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setAdjustViewBounds(true);
            LinearLayout box = Ui.col(this);
            box.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 8));
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            box.addView(iv, new LinearLayout.LayoutParams(size, size));
            TextView tip = Ui.text(this, 12.5f, Ui.sub(this), false);
            tip.setText("用企业微信/微信扫码，完成 hostFlag=weCom 的 OAuth 后，从抓包或 cookie 里复制 jwt 值填到 Token 输入框；之后点「刷新 Token」可续期");
            tip.setPadding(0, Ui.dp(this, 10), 0, 0);
            box.addView(tip);
            new AlertDialog.Builder(this).setTitle("企业微信授权").setView(box)
                    .setPositiveButton("关闭", null).show();
        } catch (Throwable t) {
            Toast.makeText(this, "二维码生成失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private interface NctCall { JSONObject call() throws Exception; }

    private void runNct(EditText tokenField, TextView out, String label, NctCall call) {
        NctApi.setToken(this, tokenField.getText().toString().trim());
        out.setText(label + " 查询中…");
        new Thread(() -> {
            JSONObject r;
            try { r = call.call(); } catch (Throwable t) { r = null; }
            final String text = nctText(r);
            runOnUiThread(() -> out.setText(label + "\n" + text));
        }).start();
    }

    private static String nctText(JSONObject r) {
        if (r == null) return "没返回";
        int code = r.optInt("code", -1);
        if (code == 401) return "未登录（JWT 为空）：" + r.optString("msg", "");
        if (code != 200) return "失败(" + code + ")：" + r.optString("msg", "");
        String base = "HTTP OK";
        Object data = r.opt("data");
        String pretty = data == null ? "" : nctPretty(data, 0);
        if (pretty.length() > 1200) pretty = pretty.substring(0, 1200) + "…";
        return pretty.isEmpty() ? base : pretty;
    }

    private static String nctPretty(Object o, int depth) {
        StringBuilder sb = new StringBuilder();
        String pad = "  ";
        for (int i = 0; i < depth; i++) sb.append(pad);
        if (o instanceof JSONObject) {
            JSONObject jo = (JSONObject) o;
            if (jo.length() == 0) return "{}";
            sb.append("{\n");
            java.util.Iterator<String> it = jo.keys();
            while (it.hasNext()) {
                String k = it.next();
                sb.append(pad).append(pad).append(k).append(": ").append(nctPretty(jo.opt(k), depth + 1)).append("\n");
            }
            sb.append(pad).append("}");
            return sb.toString();
        }
        if (o instanceof JSONArray) {
            JSONArray ja = (JSONArray) o;
            if (ja.length() == 0) return "[]";
            sb.append("[");
            for (int i = 0; i < ja.length(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(nctPretty(ja.opt(i), depth + 1));
            }
            sb.append("]");
            return sb.toString();
        }
        if (o == null || JSONObject.NULL.equals(o)) return "null";
        return String.valueOf(o);
    }

    // ---------- 洗衣（胖乖） ----------

    private WashLiveCard washLive;
    private LifeCampusCard lifeCard;
    private int pgRequest;
    private boolean creatingWashOrder;
    private LinearLayout pgBox;
    private LinearLayout pgResultBox;
    private EditText pgCodeInput;
    private String pgPhoneText = "";
    private String pgCodeText = "";

    private View pgInlineCard() {
        PgWash.loadToken(this);
        LinearLayout card = Ui.card(this);
        card.setLayoutParams(Ui.margin(Ui.lp(-1,-2),0,0,0,Ui.dp(this,10)));
        pgBox = card;
        pgResultBox = null;
        pgRender();
        return card;
    }

    private void pgDialog() {
        pgInlineCard();
    }

    private void pgRender() {
        pgRequest++;
        pgBox.removeAllViews();
        TextView title = Ui.text(this,17,Ui.text(this),true);
        title.setText("💧  胖乖洗衣");
        pgBox.addView(title);
        TextView subtitle = Ui.text(this,13,Ui.sub(this),false);
        subtitle.setText(PgWash.loggedIn() ? "扫码选机 · 查看洗衣进度" : "绑定手机号，开始洗衣");
        pgBox.addView(subtitle,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(this,4),0,Ui.dp(this,14)));
        if (PgWash.loggedIn()) pgRenderLogged();
        else pgRenderLogin();
    }

    private void pgRenderLogin() {
        final EditText phone = Sheets.input(this, "手机号", pgPhoneText);
        phone.setSingleLine(true);
        phone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        pgBox.addView(phone);
        LinearLayout codeRow = Ui.row(this);
        final EditText code = Sheets.input(this, "短信验证码", pgCodeText);
        code.setSingleLine(true);
        codeRow.addView(code, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button send = Sheets.primary(this, "发验证码", Ui.text(this), v -> {
            final String ph = phone.getText().toString().trim();
            pgPhoneText = ph;
            if (ph.isEmpty()) { Toast.makeText(this, "先填手机号", Toast.LENGTH_SHORT).show(); return; }
            new Thread(() -> {
                final JSONObject r = PgWash.sendCode(ph);
                runOnUiThread(() -> Toast.makeText(this, r.optString("msg", "已发送"), Toast.LENGTH_SHORT).show());
            }).start();
        });
        codeRow.addView(send);
        pgBox.addView(codeRow, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 9), 0, 0));
        Button login = Sheets.primary(this, "登录胖乖", 0xFFFFFFFF, v -> {
            final String ph = phone.getText().toString().trim();
            final String cd = code.getText().toString().trim();
            pgPhoneText = ph;
            pgCodeText = cd;
            if (ph.isEmpty() || cd.isEmpty()) { Toast.makeText(this, "手机号和验证码都要填", Toast.LENGTH_SHORT).show(); return; }
            new Thread(() -> {
                final JSONObject r = PgWash.login(ph, cd);
                if (r.optBoolean("ok", false)) PgWash.saveToken(this, r.optString("token", ""));
                runOnUiThread(() -> {
                    Toast.makeText(this, r.optString("msg", "登录完成"), Toast.LENGTH_SHORT).show();
                    if (r.optBoolean("ok", false)) pgRender();
                });
            }).start();
        });
        pgBox.addView(login, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 12), 0, 0));
    }

    private void pgRenderLogged() {
        LinearLayout input = Ui.row(this);
        pgCodeInput = Sheets.input(this, "机器码或扫码链接", pgLastCode);
        pgCodeInput.setSingleLine(true);
        input.addView(pgCodeInput,Ui.lp(0,-2,1));
        TextView clear = Ui.text(this,20,Ui.sub(this),false);
        clear.setText("×");
        clear.setGravity(Gravity.CENTER);
        clear.setContentDescription("清空机器码");
        clear.setOnClickListener(v -> { pgLastCode = ""; pgCodeInput.setText(""); });
        input.addView(clear,Ui.lp(Ui.dp(this,40),Ui.dp(this,44)));
        pgBox.addView(input);
        pgCodeInput.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void afterTextChanged(android.text.Editable s) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                pgRequest++;
                if (pgResultBox != null) pgResultBox.removeAllViews();
            }
        });
        LinearLayout btns = Ui.lifeActions(this,"查询设备",() -> queryPg(pgCodeInput.getText().toString()),
                "扫码洗衣",() -> {
                    try { startActivityForResult(new Intent(this, QrScanActivity.class), REQ_PG_SCAN); }
                    catch (Exception e) { Toast.makeText(this,"扫码页打不开",Toast.LENGTH_SHORT).show(); }
                });
        pgBox.addView(btns,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(this,10),0,0));
        JSONArray favs = pgFavs();
        if (favs.length() > 0) {
            TextView lbl = Ui.text(this, 12, Ui.sub(this), true);
            lbl.setText("最近使用");
            lbl.setPadding(0,Ui.dp(this,12),0,0);
            pgBox.addView(lbl);
            LinearLayout favRow = Ui.row(this);
            int shown = 0;
            for (int k = favs.length() - 1; k >= 0 && shown < 4; k--) {
                JSONObject f = favs.optJSONObject(k);
                if (f == null) continue;
                final String fcode = f.optString("code", "");
                TextView chip = Sheets.chip(this, f.optString("name", fcode), Ui.BLUE);
                chip.setOnClickListener(v -> {
                    pgLastCode = fcode;
                    if (pgCodeInput != null) pgCodeInput.setText(fcode);
                    queryPg(fcode);
                });
                if (shown > 0) favRow.addView(chip, Ui.margin(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT),
                        Ui.dp(this, 8), 0, 0, 0));
                else favRow.addView(chip);
                shown++;
            }
            android.widget.HorizontalScrollView recent = new android.widget.HorizontalScrollView(this);
            recent.setHorizontalScrollBarEnabled(false);
            recent.addView(favRow);
            pgBox.addView(recent,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(this,6),0,0));
        }

        pgResultBox = Ui.col(this);
        pgBox.addView(pgResultBox);

        TextView logout = Ui.text(this, 12, Ui.sub(this), false);
        logout.setText("退出胖乖账号");
        logout.setPadding(0, Ui.dp(this, 12), 0, 0);
        logout.setOnClickListener(v -> {
            washLive.clear();
            PgWash.saveToken(this, "");
            pgLastCode = "";
            pgRender();
        });
        pgBox.addView(logout);
    }

    private void queryPg(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            Toast.makeText(this, "先填机器码或扫码", Toast.LENGTH_SHORT).show();
            return;
        }
        final String code = PgWash.normalizeCode(raw);
        pgLastCode = code;
        pgCodeInput.setText(code);
        final int request = ++pgRequest;
        TextView loading = Ui.text(this,14,Ui.sub(this),false);
        loading.setText("正在查询设备…");
        pgResultBox.addView(loading);
        new Thread(() -> {
            final JSONObject r = PgWash.query(code);
            runOnUiThread(() -> {
                if (request == pgRequest && pgResultBox != null && pgResultBox.isAttachedToWindow()) pgShowResult(r);
            });
        },"wash-query").start();
    }

    private void pgShowResult(JSONObject r) {
        pgResultBox.removeAllViews();
        if (!r.optBoolean("ok", false)) {
            TextView err = Ui.text(this, 14, Ui.RED, false);
            err.setText(r.optString("msg", "查询失败"));
            pgResultBox.addView(err);
            return;
        }
        pgFavAdd(pgLastCode, r.optString("name", ""));
        final String goodsId = r.optString("goodsId", "");
        final String orgId = r.optString("orgId", "");

        StringBuilder head = new StringBuilder();
        head.append("设备：").append(r.optString("name", "")).append("\n");
        String org = r.optString("orgName", "");
        if (!org.isEmpty()) head.append("位置：").append(org).append("\n");
        String st = pgStatusText(r.optString("status", ""));
        int remain = r.optInt("remain", 0);
        head.append("状态：").append(st);
        if ("running".equals(r.optString("status"))) {
            head.append(" · 查询时");
            head.append(remain > 0 ? "预计剩余 " + remain + " 分钟" : "暂无剩余时间");
        }
        String errMsg = r.optString("errMsg", "");
        if (!errMsg.isEmpty()) head.append("\n设备提示：").append(errMsg);
        String tel = r.optString("tel", "");
        if (!tel.isEmpty()) head.append("\n客服：").append(tel);
        TextView tv = Ui.text(this, 14, Ui.text(this), false);
        tv.setText(head.toString());
        int pad = Ui.dp(this,12);
        tv.setPadding(pad,pad,pad,pad);
        tv.setBackground(Ui.round(this,Ui.dark(this) ? 0xff243142 : 0xfff3f5f9,14));
        pgResultBox.addView(tv,Ui.margin(Ui.lp(-1,-2),0,pad,0,0));

        final String name = r.optString("name","").isEmpty() ? "洗衣机 " + pgLastCode : r.optString("name");
        if ("running".equals(r.optString("status"))) washLive.start(goodsId,name,r);
        boolean idle = "idle".equals(r.optString("status")) && !washLive.tracking(goodsId);
        JSONArray skus = r.optJSONArray("skus");
        if (idle && skus != null && skus.length() > 0) {
            TextView lbl = Ui.text(this, 12, Ui.sub(this), true);
            lbl.setText("可选套餐");
            lbl.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
            pgResultBox.addView(lbl);
            int n = Math.min(6, skus.length());
            for (int i = 0; i < n; i++) {
                final JSONObject sk = skus.optJSONObject(i);
                if (sk == null) continue;
                LinearLayout row = Ui.row(this);
                String price = sk.optString("discountPrice", "");
                if (price.isEmpty()) price = sk.optString("price", "");
                row.setBackground(Ui.round(this,Ui.dark(this) ? 0xff243142 : 0xfff3f5f9,16));
                row.setPadding(pad,pad,pad,pad);
                TextView nm = Ui.text(this,15,Ui.text(this),true);
                nm.setText(sk.optString("name","套餐"));
                row.addView(nm,Ui.lp(0,-2,1));
                TextView amount = Ui.text(this,16,Ui.dark(this) ? 0xffaacfff : Ui.BLUE,true);
                amount.setText("¥" + price);
                row.addView(amount,Ui.margin(Ui.lp(-2,-2),0,0,pad,0));
                TextView buy = Ui.lifeAction(this,"下单",true);
                final String summary = name + "\n" + sk.optString("name","洗衣") + " · ¥" + price;
                buy.setOnClickListener(v -> new AlertDialog.Builder(this)
                        .setTitle("确认创建洗衣订单？").setMessage(summary)
                        .setNegativeButton("取消",null)
                        .setPositiveButton("确认下单",(dialog,which) -> {
                            if (buy.isAttachedToWindow() && !washLive.tracking(goodsId))
                                pgOrder(goodsId,orgId,sk,name);
                        }).show());
                row.addView(buy,Ui.lp(Ui.dp(this,68),Ui.dp(this,40)));
                pgResultBox.addView(row, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 8), 0, 0));
            }
        }

        if (idle && (skus == null || skus.length() == 0)) tv.append("\n暂无可选套餐，请刷新设备状态。");
        TextView refresh = Ui.lifeAction(this,"刷新状态",false);
        refresh.setOnClickListener(v -> queryPg(pgLastCode));
        refresh.setMinHeight(Ui.dp(this,44));
        pgResultBox.addView(refresh, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 12), 0, 0));
    }

    private JSONArray pgFavs() {
        try {
            String s = getSharedPreferences("tgu_pg_fav", MODE_PRIVATE).getString("list", "[]");
            return new JSONArray(s);
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    private void pgFavAdd(String code, String name) {
        if (code == null) return;
        String c = code.trim();
        if (c.isEmpty()) return;
        try {
            JSONArray old = pgFavs();
            JSONArray out = new JSONArray();
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.optJSONObject(i);
                if (o != null && c.equals(o.optString("code", ""))) continue;
                if (o != null) out.put(o);
            }
            JSONObject n = new JSONObject();
            n.put("code", c);
            n.put("name", name == null || name.isEmpty() ? c : name);
            out.put(n);
            while (out.length() > 8) out.remove(0);
            getSharedPreferences("tgu_pg_fav", MODE_PRIVATE).edit().putString("list", out.toString()).apply();
        } catch (Throwable ignored) { }
    }

    private void pgOrder(final String goodsId, final String orgId, final JSONObject sku, final String name) {
        if (!PgWash.loggedIn()) { pgRender(); return; }
        if (creatingWashOrder) return;
        creatingWashOrder = true;
        final String skuId = sku.optString("skuId", "");
        Toast.makeText(this, "正在下单…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final JSONObject tr = PgWash.createTrade(this, goodsId, skuId, orgId);
            runOnUiThread(() -> {
                creatingWashOrder = false;
                if (isDestroyed() || isFinishing()) return;
                if (!tr.optBoolean("ok", false)) {
                    new AlertDialog.Builder(this).setTitle("下单失败").setMessage(tr.optString("msg", ""))
                            .setPositiveButton("好", null).show();
                    return;
                }
                final String orderNo = tr.optString("orderNo", "");
                new AlertDialog.Builder(this).setTitle("选择支付方式")
                        .setItems(new String[]{"钱包余额支付", "支付宝", "微信支付"}, (d, which) -> {
                            int payType = which == 0 ? 2 : (which == 1 ? 13 : 32);
                            pgPay(orderNo, payType, goodsId, name + " · " + sku.optString("name","洗衣"));
                        })
                        .setNegativeButton("取消", null).show();
            });
        }).start();
    }

    private void pgPay(final String orderNo, final int payType, String goodsId, String title) {
        Toast.makeText(this, "正在支付…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final JSONObject r = payType == 2 ? PgWash.walletPay(this, orderNo)
                    : PgWash.prePay(this, orderNo, payType);
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                if (r.optBoolean("ok") && washLive != null && PgWash.loggedIn()) {
                    washLive.start(goodsId,title,null);
                    if (pgResultBox != null) pgResultBox.removeAllViews();
                }
                String extra = r.optString("prepayParam", "");
                String msg = r.optString("msg", "") + (extra.isEmpty() ? "" : "\n" + extra);
                new AlertDialog.Builder(this).setTitle(r.optBoolean("ok", false) ? "支付请求已提交" : "支付失败")
                        .setMessage(msg).setPositiveButton("好", null).show();
            });
        }).start();
    }

    static String pgStatusText(String k) {
        switch (k) {
            case "idle": return "空闲";
            case "running": return "使用中";
            case "reserved": return "已预约";
            case "offline": return "离线";
            case "fault": return "故障";
            case "disabled": return "停用";
            default: return "未知";
        }
    }

    private void about() {
        new AlertDialog.Builder(this)
                .setTitle("关于商贸助手")
                .setMessage("商贸助手 v" + versionName() + "\n\n发布者：商贸助手\n作者：Yxin\n\n原生版（Java + Canvas 课表）")
                .setPositiveButton("好", null)
                .show();
    }

    // ---------- 换 Logo ----------

    private void pickLogo() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        startActivityForResult(i, REQ_LOGO);
    }

    // ---------- 抓取结果 ----------

    @Override
    public void onCourseTap(Data.Course c) {
        Sheets.course(this, data, c, () -> {
            data.save(this);
            buildTab(0);
        });
    }

    @Override
    public void onWeekSwipe(int delta) {
        int w = Math.max(1, Math.min(data.totalWeeks(), week + delta));
        if (w == week) return;
        week = w;
        refreshCourse();
    }

    @Override
    public void onArrangeDraft(int day, int start, int end) {
        Sheets.arrange(this, data, day, start, end, () -> {
            data.save(this);
            refreshCourse();
        });
    }

    /** 纯接口取我的报修（xgxt ssbxapp），不走 WebView */
    private void apiRepair() {
        final String u = Creds.user(this, Creds.PORTAL);
        final String p = Creds.pass(this, Creds.PORTAL);
        if (u == null || u.isEmpty() || p == null || p.isEmpty()) {
            startActivityForResult(new Intent(this, LoginActivity.class), REQ_LOGIN);
            return;
        }
        LifeRepairCard.showProgress(this, u, p);
    }

    /** 纯接口取一卡通（校园e卡），不走 WebView */
    private void apiOnecard() {
        final String u = Creds.user(this, Creds.PORTAL);
        final String p = Creds.pass(this, Creds.PORTAL);
        if (u == null || u.isEmpty() || p == null || p.isEmpty()) {
            startActivityForResult(new Intent(this, LoginActivity.class), REQ_LOGIN);
            return;
        }
        Toast.makeText(this, "正在通过接口获取一卡通…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                try {
                    PortalApi.get().login(u, p);
                    java.util.TimeZone zone = java.util.TimeZone.getTimeZone("Asia/Shanghai");
                    Calendar now = Calendar.getInstance(zone);
                    java.text.SimpleDateFormat date = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
                    date.setTimeZone(zone);
                    now.set(Calendar.DAY_OF_MONTH, 1);
                    String start = date.format(now.getTime());
                    now.set(Calendar.DAY_OF_MONTH, now.getActualMaximum(Calendar.DAY_OF_MONTH));
                    final JSONObject sum = PortalApi.get().onecardSummary(start, date.format(now.getTime()));
                    runOnUiThread(new Runnable() {
                        public void run() {
                            JSONArray recs = sum.optJSONArray("records");
                            StringBuilder sb = new StringBuilder();
                            sb.append("当月收入 ").append(fmt(sum.optDouble("income", 0) / 100.0)).append(" 元 · 支出 ")
                              .append(fmt(sum.optDouble("expenses", 0) / 100.0)).append(" 元\n\n");
                            double bal = 0;
                            if (recs != null && recs.length() > 0) {
                                JSONObject r0 = recs.optJSONObject(0);
                                if (r0 != null) bal = r0.optDouble("cardBalance", 0) / 100.0;
                                sb.append("最近余额 ").append(fmt(bal)).append(" 元\n");
                                for (int i = 0; i < Math.min(recs.length(), 6); i++) {
                                    JSONObject r = recs.optJSONObject(i);
                                    if (r == null) continue;
                                    sb.append("· ").append(r.optString("jndatetimeStr", ""))
                                      .append(" ").append(r.optString("turnoverType", ""))
                                      .append(" ").append(fmt(r.optDouble("tranamt", 0) / 100.0)).append(" 元")
                                      .append(" | ").append(r.optString("resume", "")).append("\n");
                                }
                            }
                            new AlertDialog.Builder(NativeMain.this)
                                    .setTitle("一卡通")
                                    .setMessage(sb.toString())
                                    .setNegativeButton("出示付款码", (dd, ww) -> apiOnecardQr())
                                    .setPositiveButton("好", null)
                                    .show();
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            Toast.makeText(NativeMain.this, "一卡通接口失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }

    /** 一卡通付款码：batchGetBarCodeGet → ZXing 生成二维码 */
    private void apiOnecardQr() {
        final String u = Creds.user(this, Creds.PORTAL);
        final String p = Creds.pass(this, Creds.PORTAL);
        if (u == null || u.isEmpty() || p == null || p.isEmpty()) {
            startActivityForResult(new Intent(this, LoginActivity.class), REQ_LOGIN);
            return;
        }
        Toast.makeText(this, "正在获取付款码…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                try {
                    PortalApi.get().login(u, p);
                    JSONObject usr = PortalApi.get().oneGet("/berserker-base/user?synAccessSource=h5&enlink-vpn");
                    JSONObject ud = usr.optJSONObject("data");
                    String acc = ud != null ? ud.optString("cardAccount", "") : "";
                    JSONObject bc = PortalApi.get().oneBarcode(acc, "%23%23%23", "1");
                    JSONObject bd = bc.optJSONObject("data");
                    JSONArray arr = bd != null ? bd.optJSONArray("barcode") : null;
                    final String code = arr != null && arr.length() > 0 ? arr.optString(0, "") : "";
                    if (code.isEmpty()) {
                        runOnUiThread(() -> Toast.makeText(NativeMain.this, "付款码为空", Toast.LENGTH_SHORT).show());
                        return;
                    }
                    runOnUiThread(() -> showQrDialog(code));
                } catch (final Throwable t) {
                    runOnUiThread(() -> Toast.makeText(NativeMain.this, "付款码失败：" + t.getMessage(), Toast.LENGTH_LONG).show());
                }
            }
        }).start();
    }

    private void showQrDialog(String code) {
        try {
            int size = Ui.dp(this, 280);
            java.util.EnumMap<com.google.zxing.EncodeHintType, Object> hints = new java.util.EnumMap<>(com.google.zxing.EncodeHintType.class);
            hints.put(com.google.zxing.EncodeHintType.MARGIN, 1);
            com.google.zxing.common.BitMatrix bm = new com.google.zxing.qrcode.QRCodeWriter()
                    .encode(code, com.google.zxing.BarcodeFormat.QR_CODE, size, size, hints);
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(bm.getWidth(), bm.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
            for (int y = 0; y < bm.getHeight(); y++) {
                for (int x = 0; x < bm.getWidth(); x++) bmp.setPixel(x, y, bm.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
            }
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setAdjustViewBounds(true);
            LinearLayout box = Ui.col(this);
            int pad = Ui.dp(this, 18);
            box.setPadding(pad, pad, pad, pad);
            box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            box.addView(iv, new LinearLayout.LayoutParams(size, size));
            // 条形码（Code128），一卡通读卡器扫的就是这个
            int bw = Ui.dp(this, 280), bh = Ui.dp(this, 72);
            com.google.zxing.common.BitMatrix bm1 = new com.google.zxing.oned.Code128Writer()
                    .encode(code, com.google.zxing.BarcodeFormat.CODE_128, bw, bh, hints);
            android.graphics.Bitmap bar = android.graphics.Bitmap.createBitmap(bm1.getWidth(), bm1.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
            for (int y = 0; y < bm1.getHeight(); y++) {
                for (int x = 0; x < bm1.getWidth(); x++) bar.setPixel(x, y, bm1.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
            }
            android.widget.ImageView ivBar = new android.widget.ImageView(this);
            ivBar.setImageBitmap(bar);
            ivBar.setAdjustViewBounds(true);
            box.addView(ivBar, Ui.margin(new LinearLayout.LayoutParams(bw, bh), 0, Ui.dp(this, 12), 0, 0));
            TextView tv = Ui.text(this, 13, Ui.sub(this), false);
            tv.setText(code);
            tv.setPadding(0, Ui.dp(this, 10), 0, 0);
            box.addView(tv);
            new AlertDialog.Builder(this)
                    .setTitle("一卡通付款码")
                    .setView(box)
                    .setPositiveButton("关闭", null)
                    .show();
        } catch (Throwable t) {
            Toast.makeText(this, "二维码生成失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private static String fmt(double v) { return String.format(java.util.Locale.CHINA, "%.2f", v); }

    /** 纯接口取宿舍卫生（xgxt sswsapp），不走 WebView */
    private JSONArray savedDorm() {
        String account = Creds.user(this, Creds.PORTAL);
        if (account == null || account.isEmpty()) return new JSONArray();
        String raw = getSharedPreferences("dorm_history", MODE_PRIVATE).getString("rows." + account, "[]");
        try { return new JSONArray(raw); }
        catch (Exception badHistory) { return new JSONArray(); }
    }

    private String dormSummary(JSONArray rows) {
        JSONObject latest = rows.optJSONObject(0);
        if (latest == null) return "接口获取 · 最近检查记录";
        return latest.optString("date") + " · " + latest.optString("room")
                + " · " + latest.optDouble("score") + " 分";
    }

    private void apiDorm() {
        if (dormBusy) return;
        final String u = Creds.user(this, Creds.PORTAL);
        final String p = Creds.pass(this, Creds.PORTAL);
        if (u == null || u.isEmpty() || p == null || p.isEmpty()) {
            startActivityForResult(new Intent(this, LoginActivity.class), REQ_DORM_LOGIN);
            return;
        }
        dormBusy = true;
        Toast.makeText(this, "正在通过接口获取宿舍卫生…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String notice = null;
            try {
                PortalApi api = new PortalApi();
                api.login(u, p);
                JSONArray dorm = DormHistory.parse(api.dormList(1, 30));
                if (dorm.length() == 0) {
                    notice = "本次没有新记录，已保留本机数据";
                } else if (!getSharedPreferences("dorm_history", MODE_PRIVATE).edit()
                        .putString("rows." + u, dorm.toString()).commit()) {
                    notice = "本机保存失败，请检查存储空间";
                }
            } catch (Exception failure) {
                notice = "宿舍卫生查询失败，已保留本机数据";
            }
            final String message = notice;
            runOnUiThread(() -> {
                dormBusy = false;
                if (isFinishing() || isDestroyed() || curTab != 3 ||
                        !u.equals(Creds.user(this, Creds.PORTAL))) return;
                JSONArray rows = savedDorm();
                if (dormSubtitle != null) dormSubtitle.setText(dormSummary(rows));
                if (message != null) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                if (rows.length() > 0) showDormRecords(rows);
            });
        }).start();
    }

    /** 纯接口同步：CAS 登录 → 教务 jsxsd 课表 → 合并进本地数据 */
    private void apiSync() {
        final String u = Creds.user(this, Creds.PORTAL);
        final String p = Creds.pass(this, Creds.PORTAL);
        if (u == null || u.isEmpty() || p == null || p.isEmpty()) {
            startActivityForResult(new Intent(this, LoginActivity.class), REQ_LOGIN);
            return;
        }
        Toast.makeText(this, "正在通过接口同步…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                try {
                    PortalApi.get().login(u, p);
                    String html = PortalApi.get().timetableHtml("2026-2027-1");
                    final JSONArray courses = PortalApi.get().parseTimetable(html);
                    runOnUiThread(new Runnable() {
                        public void run() {
                            JSONObject res = new JSONObject();
                            try { res.put("courses", courses); } catch (Throwable ignored) { }
                            mergeFetched(res.toString());
                        }
                    });
                } catch (final Throwable t) {
                    runOnUiThread(new Runnable() {
                        public void run() {
                            Toast.makeText(NativeMain.this, "接口同步失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }

    @Override
    public void onArrangeDone() { }

    @Override
    protected void onActivityResult(int req, int res, Intent dataIn) {
        super.onActivityResult(req, res, dataIn);
        if (req == REQ_DORM_LOGIN) {
            if (res == RESULT_OK && !Creds.user(this, Creds.PORTAL).isEmpty()
                    && !Creds.pass(this, Creds.PORTAL).isEmpty()) apiDorm();
            return;
        }
        if (req == REQ_LOGIN && res == RESULT_OK && dataIn != null) {
            String jsonL = dataIn.getStringExtra(WebLoginActivity.EXTRA_RESULT);
            if (jsonL != null) mergeFetched(jsonL);
        } else if (req == REQ_JW && res == RESULT_OK && dataIn != null) {
            String json = dataIn.getStringExtra(WebLoginActivity.EXTRA_RESULT);
            if (json != null) mergeFetched(json);
        } else if (req == REQ_LOGO && res == RESULT_OK && dataIn != null && dataIn.getData() != null) {
            Intent c = new Intent(this, CropActivity.class);
            c.setData(dataIn.getData());
            startActivityForResult(c, REQ_CROP);
        } else if (req == REQ_CROP && res == RESULT_OK) {
            Toast.makeText(this, "Logo 已更新", Toast.LENGTH_SHORT).show();
            buildTab(4);
        } else if (req == REQ_PG_SCAN && res == RESULT_OK && dataIn != null) {
            String txt = dataIn.getStringExtra(QrScanActivity.EXTRA_RESULT);
            if (txt != null && !txt.trim().isEmpty()) {
                if (pgResultBox != null) queryPg(txt.trim());
                else { pgLastCode = txt.trim(); pgRender(); }
            }
        }
    }

    /** 把 extract.js 抓回来的 JSON 并进本地数据 */
    private void mergeFetched(String json) {
        try {
            JSONObject o = new JSONObject(json);

            JSONArray courses = o.optJSONArray("courses");
            if (courses != null && courses.length() > 0) {
                JSONArray keep = new JSONArray();
                JSONArray old = data.coursesJson();
                for (int i = 0; i < old.length(); i++) {
                    JSONObject c = old.optJSONObject(i);
                    if (c != null && c.optString("id", "").startsWith("my")) keep.put(c);
                }
                for (int i = 0; i < courses.length(); i++) {
                    JSONObject c = courses.optJSONObject(i);
                    if (c != null) keep.put(c);
                }
                data.root.put("courses", keep);
                data.root.put("lastSync", System.currentTimeMillis());
                runLog("merge courses=" + keep.length());
            }

            JSONArray dorm = o.optJSONArray("dorm");
            if (dorm != null && dorm.length() > 0) {
                data.root.put("dorm", dorm);
                runLog("merge dorm=" + dorm.length());
            }

            JSONArray scores = o.optJSONArray("scores");
            if (scores != null && scores.length() > 0) {
                data.root.put("scores", scores);
            }

            data.save(this);
            week = data.currentWeek();
            buildTab(0);
            Toast.makeText(this, "已同步", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "同步结果解析失败", Toast.LENGTH_SHORT).show();
        }
    }
}
