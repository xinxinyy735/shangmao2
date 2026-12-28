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
 * 底部五栏与 iOS 同序，周课表、日程和月历共用课表入口。
 * 抓取仍然走 WebLoginActivity（WebView + extract.js），回来后把 JSON 并进 Data。
 */
public class NativeMain extends CampusScreen implements ScheduleView.Listener, TabBar.Listener {

    private static final int REQ_JW = 1001;
    private static final int REQ_LOGIN = 1002;
    private static final int REQ_LOGO = 1003;
    private static final int REQ_CROP = 1004;
    private static final int REQ_PG_SCAN = 1005;

    private static final int REQ_DORM_LOGIN = 1006;
    private TextView dormSubtitle;
    private boolean dormBusy;
    private Data data;
    private int week; // Only the timetable pager can change this value.
    private TextView weekLabel, emptyWeek, courseDate, agendaDate;
    private LinearLayout todayBox, agendaBox;
    private long lastMinute = -1;
    private int lastDay = -1;
    private final Runnable minuteTick = this::updateClock;

    private String teachingLabel() {
        int current = data.teachingWeek();
        return current == 0 ? "学期外" : "第 " + current + " 周";
    }

    private void updateClock() {
        if (contentHost == null || data == null) return;
        long now = System.currentTimeMillis();
        Calendar date = Data.schoolNow();
        int day = date.get(Calendar.YEAR)*1000 + date.get(Calendar.DAY_OF_YEAR);
        if (lastDay != -1 && lastDay != day) {
            week = data.currentWeek();
            if (selectedDay.get(Calendar.YEAR)*1000+selectedDay.get(Calendar.DAY_OF_YEAR)==lastDay) selectedDay=Data.schoolNow();
            if (curTab == 1 && calendarMode==2) buildTab(1);
            if (schedule != null && schedule.isAttachedToWindow()) {
                showWeek(week);
            } else if (curTab==0 && courseDate!=null) {
                courseDate.setText(dayLabel()+" · "+teachingLabel());
            }
        }
        if (lastMinute != now/60000) {
            if (todayBox != null && todayBox.isAttachedToWindow()) {
                todayBox.removeAllViews();
                todayBox.addView(statusCard());
            }
            if (agendaBox != null && agendaBox.isAttachedToWindow()) {
                agendaDate.setText(dayLabel()+" · "+teachingLabel());
                renderAgenda(agendaBox);
            }
        }
        lastMinute = now/60000;
        lastDay = day;
        contentHost.removeCallbacks(minuteTick);
        contentHost.postDelayed(minuteTick,60010-now%60000);
    }

    private CampusHub campusHub;
    @Override protected void onPause() {
        if (campusHub != null) campusHub.pause();
        if (contentHost != null) contentHost.removeCallbacks(minuteTick);
        if(washCheckout!=null) washCheckout.pause();
        super.onPause();
    }
    private TabBar nav;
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
            if(washCheckout!=null && washCheckout.hasOrder() && "wash".equals(data.getHost())) { washCheckout.resume(); return; }
            // 支付完成后支付宝/微信跳到 shangmao2://pay/result?... → 回到助手界面刷新余额
            if (lifeCard != null) lifeCard.reload();
            Toast.makeText(this, "已从支付返回，正在刷新余额", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (campusHub == null) campusHub = new CampusHub(this);
        campusHub.resume();
        PgWash.loadToken(this);
        if(washCheckout==null)washCheckout=new WashCheckout(this);
        washCheckout.resume();
        updateClock();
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

        if (b != null) {
            calendarMode = Math.max(0, Math.min(2, b.getInt("calendarMode",0)));
            int[] offsets = b.getIntArray("pageScroll");
            if (offsets != null && offsets.length == scrollOffsets.length)
                System.arraycopy(offsets, 0, scrollOffsets, 0, offsets.length);
            week = b.getInt("shownWeek",week);
            selectedDay.setTimeInMillis(b.getLong("shownDay",selectedDay.getTimeInMillis()));
        }
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.bg(this));

        contentHost = new FrameLayout(this);
        root.addView(contentHost, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        nav = new TabBar(this, this);
        root.addView(nav, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int left, top, right, bottom;
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                left = bars.left; right = bars.right;
                top = bars.top; bottom = bars.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                right = insets.getSystemWindowInsetRight();
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            v.setPadding(left, top, right, 0);
            nav.setPadding(0, 0, 0, bottom);
            return insets;
        });
        root.requestApplyInsets();
        buildTab(b == null ? 0 : b.getInt("activePage",0));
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
                    buildTab(curTab);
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
        if (curTab == index) {
            // Tapping the active tab must not recreate cards or restart requests.
            if (visibleScroll != null) visibleScroll.smoothScrollTo(0, 0);
            return;
        }
        buildTab(index);
    }

    private int curTab = -1;
    // The three schedule modes have independent scroll positions.
    private static final int AGENDA_SCROLL = 5, MONTH_SCROLL = 6;
    private final int[] scrollOffsets = new int[MONTH_SCROLL + 1];
    private int scrollKey;
    private ScrollView visibleScroll;

    private void saveScroll() {
        if (visibleScroll != null && visibleScroll.isLaidOut()) {
            scrollOffsets[scrollKey] = visibleScroll.getScrollY();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if(curTab>=0)state.putInt("activePage",curTab);
        saveScroll();
        state.putIntArray("pageScroll",scrollOffsets.clone());
        state.putInt("calendarMode",calendarMode);
        state.putInt("shownWeek",week);
        state.putLong("shownDay",selectedDay.getTimeInMillis());
    }

    private void buildTab(int index) {
        if (index < 0 || index >= nav.getChildCount()) index = 0;
        saveScroll();
        boolean switching = curTab >= 0 && curTab != index;
        if (switching && index == 3) scrollOffsets[3] = 0;
        scrollKey = index;
        if (index == 1 && calendarMode == 1) scrollKey = AGENDA_SCROLL;
        if (index == 1 && calendarMode == 2) scrollKey = MONTH_SCROLL;
        visibleScroll = null;
        curTab = index;
        View canvas=(View)contentHost.getParent();
        if(index==0 || index==1 || index==3) canvas.setBackground(Ui.campusSurface(this,false));
        else canvas.setBackgroundColor(Ui.bg(this));
        contentHost.removeAllViews();
        agendaBox = null;
        todayBox = null;
        schedule = null;
        arrangeMode = false;
        arrangeTip = null;
        View page = null;
        switch (index) {
            case 0: page = homeTab(); break;
            case 1: page = calendarTab(); break;
            case 2: page = learningTab(); break;
            case 3: page = lifeTab(); break;
            default: page = meTab(); break;
        }
        contentHost.addView(page);
        nav.select(index);
        int offset = scrollOffsets[scrollKey];
        if (visibleScroll != null && offset > 0) {
            ScrollView target = visibleScroll;
            target.post(() -> {
                if (visibleScroll == target) target.scrollTo(0, offset);
            });
        }
    }

    private ScrollView tabScroll(View content) {
        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);
        sc.setVerticalScrollBarEnabled(false);
        sc.addView(content);
        visibleScroll = sc;
        return sc;
    }

    private LinearLayout page() {
        LinearLayout p = Ui.col(this);
        p.setPadding(Ui.dp(this, 18), Ui.dp(this, 22), Ui.dp(this, 18), Ui.dp(this, 30));
        return p;
    }

    // ---------- 课程 ----------

    private int calendarMode;
    private Calendar selectedDay = Data.schoolNow();
    private String focusService = "";

    @Override public void onBackPressed() {
        if (curTab > 0) buildTab(0);
        else super.onBackPressed();
    }

    private void services(String focus) {
        focusService = focus;
        buildTab(3);
    }

    private View homeTab() {
        LinearLayout page = page();
        TextView greet = Ui.text(this,28,Ui.text(this),true);
        greet.setText(greeting() + (data.nick().isEmpty() ? "" : "，"+data.nick()));
        page.addView(greet);
        courseDate = Ui.text(this,14,Ui.sub(this),false);
        courseDate.setText(dayLabel()+" · "+teachingLabel());
        page.addView(courseDate,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(this,6),0,Ui.dp(this,18)));
        todayBox = Ui.col(this);
        todayBox.addView(statusCard());
        page.addView(todayBox);
        TextView shortcuts = Ui.text(this,18,Ui.text(this),true);
        shortcuts.setText("快捷入口");
        page.addView(shortcuts,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(this,20),0,Ui.dp(this,12)));
        String grades = data.scores().length()==0 ? "成绩与绩点" : String.format(Locale.CHINA,"加权 %.1f",weightedAvg());
        shortcutRow(page,toolCard("🎓","成绩",grades,v -> Sheets.grades(this,data,() -> buildTab(0))),
                toolCard("🗓","课表","本周课程",v -> { calendarMode=0;week=data.currentWeek();scrollOffsets[1]=0;buildTab(1); }));
        shortcutRow(page,toolCard("💳","一卡通","余额与付款码",v -> services("card")),
                toolCard("💧","洗衣","洗衣机与订单",v -> services("wash")));
        shortcutRow(page,toolCard("📦","快递","查看取件码",v -> services("pickup")),
                toolCard("📚","学习通","课程与通知",v -> startActivity(new Intent(this,CxStudyActivity.class))));
        page.addView(lifeTile("🔧","校园服务","宿舍卫生、我的报修与更多服务",v -> services("")));
        page.addView(lifeTile("🔄","同步课表",syncText(),v -> apiSync()));
        return tabScroll(page);
    }

    private void shortcutRow(LinearLayout page,View first,View second) {
        LinearLayout row = Ui.row(this);
        row.addView(first,Ui.margin(Ui.lp(0,-2,1),0,0,Ui.dp(this,5),0));
        row.addView(second,Ui.margin(Ui.lp(0,-2,1),Ui.dp(this,5),0,0,0));
        page.addView(row,Ui.margin(Ui.lp(-1,-2),0,0,0,Ui.dp(this,10)));
    }

    private View calendarTab() {
        LinearLayout wrap = Ui.col(this);
        LinearLayout modes = Ui.row(this);
        String[] names = {"周课表","日程","月历"};
        for (int i=0;i<names.length;i++) {
            final int idx=i;
            TextView b=Ui.lifeAction(this,names[i],false);
            b.setSelected(calendarMode==i);
            if (i!=calendarMode) { b.setBackground(null); b.setTextColor(Ui.sub(this)); }
            b.setOnClickListener(v->{ calendarMode=idx;buildTab(1); });
            modes.addView(b,Ui.lp(0,Ui.dp(this,40),1));
        }
        wrap.addView(modes,Ui.margin(Ui.lp(-1,-2),Ui.dp(this,16),Ui.dp(this,10),Ui.dp(this,16),0));
        wrap.addView(calendarMode==0 ? courseTab() : calendarMode==1 ? agendaTab() : monthTab(), Ui.lp(-1,0,1));
        return wrap;
    }

    private View monthTab() {
        LinearLayout page = page();
        Calendar start=(Calendar)selectedDay.clone();
        start.set(Calendar.DAY_OF_MONTH,1);
        int lead=(start.get(Calendar.DAY_OF_WEEK)+5)%7;
        int length=start.getActualMaximum(Calendar.DAY_OF_MONTH);
        LinearLayout title=Ui.row(this);
        title.addView(roundBtn("‹",v->{selectedDay.add(Calendar.MONTH,-1);buildTab(1);}));
        TextView ym=Ui.text(this,19,Ui.text(this),true);
        ym.setText(start.get(Calendar.YEAR)+" 年 "+(start.get(Calendar.MONTH)+1)+" 月");
        ym.setGravity(Gravity.CENTER);
        ym.setOnClickListener(v->{selectedDay=Data.schoolNow();buildTab(1);});
        title.addView(ym,Ui.lp(0,Ui.dp(this,48),1));
        title.addView(roundBtn("›",v->{selectedDay.add(Calendar.MONTH,1);buildTab(1);}));
        page.addView(title);
        for(int r=-1;r*7<length+lead;r++){
            LinearLayout line=Ui.row(this);
            for(int d=0;d<7;d++){
                int n=r*7+d+1-lead;
                TextView cell=Ui.text(this,r<0?12:15,Ui.sub(this),false);
                cell.setGravity(Gravity.CENTER);
                if(r<0)cell.setText("一二三四五六日".substring(d,d+1));
                else if(n>0 && n<=length){
                    Calendar date=(Calendar)start.clone();
                    date.set(Calendar.DAY_OF_MONTH,n);
                    int wk=data.weekAt(date.getTimeInMillis());
                    boolean has=wk>=1 && wk<=data.totalWeeks() && !data.coursesOfDay(wk,d+1).isEmpty();
                    boolean selected=n==selectedDay.get(Calendar.DAY_OF_MONTH);
                    cell.setText(n+(has?"\n•":"\n "));
                    cell.setBackground(Ui.round(this,selected ? Ui.BLUE : Ui.cardColor(this),10));
                    cell.setTextColor(selected ? android.graphics.Color.WHITE : Ui.text(this));
                    cell.setOnClickListener(v->{selectedDay=date;buildTab(1);});
                }
                line.addView(cell,Ui.margin(Ui.lp(0,Ui.dp(this,r<0?32:48),1),2,2,2,2));
            }
            page.addView(line);
        }
        int wk=data.weekAt(selectedDay.getTimeInMillis());
        int day=(selectedDay.get(Calendar.DAY_OF_WEEK)+5)%7+1;
        List<Data.Course> rows=wk<1 || wk>data.totalWeeks()?java.util.Collections.emptyList():data.coursesOfDay(wk,day);
        page.addView(sectionLabel(selectedDay.get(Calendar.DAY_OF_MONTH)+" 日 · "+(rows.isEmpty()?"当天没有课程":rows.size()+" 节课")));
        for(Data.Course c:rows)page.addView(lifeTile("📚",c.name,"第 "+c.start+"–"+c.end+" 节 · "+c.room,v->onCourseTap(c)));
        return tabScroll(page);
    }

    private View courseTab() {
        LinearLayout page = page();
        page.setPadding(Ui.dp(this,8),Ui.dp(this,8),Ui.dp(this,8),Ui.dp(this,24));
        LinearLayout weekRow = Ui.row(this);
        weekRow.addView(roundBtn("‹",v->schedule.turn(-1)));
        LinearLayout center=Ui.col(this);
        weekLabel=Ui.text(this,20,Ui.text(this),true);
        weekLabel.setGravity(Gravity.CENTER);
        courseDate=Ui.text(this,12,Ui.sub(this),false);
        courseDate.setGravity(Gravity.CENTER);
        center.addView(weekLabel);
        center.addView(courseDate);
        center.setOnClickListener(v->{
            String[] weeks=new String[data.totalWeeks()];
            for(int i=0;i<weeks.length;i++)weeks[i]="第 "+(i+1)+" 周";
            new AlertDialog.Builder(this).setTitle("选择周次").setSingleChoiceItems(weeks,week-1,(dlg,idx)->{
                showWeek(idx+1);dlg.dismiss();
            }).show();
        });
        weekRow.addView(center,Ui.lp(0,-2,1));
        weekRow.addView(roundBtn("›",v->schedule.turn(1)));
        page.addView(weekRow);
        LinearLayout bar=Ui.row(this);
        TextView reset=Ui.text(this,14,Ui.BLUE,true);
        reset.setText("本周");
        reset.setGravity(Gravity.CENTER);
        reset.setOnClickListener(v->showWeek(data.currentWeek()));
        bar.addView(reset,Ui.lp(Ui.dp(this,52),Ui.dp(this,44)));
        bar.addView(roundBtn("⌕",v->Sheets.search(this,data,this::refreshCourse)));
        bar.addView(roundBtn("＋",v->toggleArrange()));
        TextView sem=Ui.text(this,12,Ui.sub(this),false);
        sem.setGravity(Gravity.END);
        sem.setText(data.semester().optString("label",""));
        bar.addView(sem,Ui.lp(0,-2,1));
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
        page.addView(schedule);
        emptyWeek = Ui.text(this,13,Ui.sub(this),false);
        emptyWeek.setGravity(Gravity.CENTER);
        emptyWeek.setPadding(0,Ui.dp(this,18),0,Ui.dp(this,10));
        page.addView(emptyWeek);
        showWeek(week);

        TextView foot = Ui.text(this, 11.5f, Ui.sub(this), false);
        foot.setText("点课程看详情与笔记；＋ 进入手动排课");
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, Ui.dp(this, 14), 0, 0);
        page.addView(foot);

        return tabScroll(page);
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

    private void showWeek(int target) {
        week = Math.max(1,Math.min(target,data.totalWeeks()));
        weekLabel.setText("第 " + week + " 周" + (week == data.currentWeek() ? "" : " ↩"));
        Calendar from=data.dateOf(week,1), to=data.dateOf(week,7);
        courseDate.setText((from.get(Calendar.MONTH)+1)+"月"+from.get(Calendar.DAY_OF_MONTH)+"日 – "+
                (to.get(Calendar.MONTH)+1)+"月"+to.get(Calendar.DAY_OF_MONTH)+"日");
        emptyWeek.setText("第 " + week + " 周没有课");
        emptyWeek.setVisibility(data.coursesOfWeek(week).isEmpty() ? View.VISIBLE : View.GONE);
        schedule.setWeek(week);
    }

    private void refreshCourse() {
        buildTab(1);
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

        card.setBackground(Ui.campusSurface(this,true));
        List<Data.Course> today = data.todayCourses();
        int nowM = nowMinutes();
        Data.Course live = null, next = null;
        int liveEnd = 0, nextStart = 0;

        int[][] times = periodMinutes();
        for (Data.Course c : today) {
            int s = times[Math.max(0,Math.min(12, c.start - 1))][0];
            int e = times[Math.max(0,Math.min(12, c.end - 1))][1];
            if (TeachingClock.live(nowM,s,e)) { live = c; liveEnd = e; }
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
            sub = ahead == null ? "近期暂无后续课程" : ("下一次 · 周" + "一二三四五六日".charAt(ahead.day-1) + " " + ahead.name);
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

        TextView titleV = Ui.text(this, 22, Ui.text(this), true);
        titleV.setText(title);
        titleV.setTextColor(Ui.dark(this)?0xffeaf2ff:0xff142c53);
        titleV.setPadding(0, Ui.dp(this, 9), 0, 0);
        card.addView(titleV);

        Data.Course showing = live==null?next:live;
        if(showing!=null && showing.start>=1 && showing.end>=showing.start && showing.end<=times.length)sub=join(fmt(times[showing.start-1][0])+" – "+fmt(times[showing.end-1][1]),sub);
        if (!Sheets.empty(sub)) {
            TextView subV = Ui.text(this, 13, Ui.dark(this)?0xffbcd3f2:0xff395379, false);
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
            int w = data.teachingWeek();
            if (w == 0) return null;
            while (d > 7) { d -= 7; w++; }
            if (w > data.totalWeeks()) break;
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
        Calendar c = Data.schoolNow();
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    private String greeting() {
        int h = Data.schoolNow().get(Calendar.HOUR_OF_DAY);
        if (h < 5) return "夜深了";
        if (h < 9) return "早上好";
        if (h < 11) return "上午好";
        if (h < 13) return "中午好";
        if (h < 18) return "下午好";
        return "晚上好";
    }

    private String dayLabel() {
        Calendar c = Data.schoolNow();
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
        agendaDate = sub;
        sub.setText(dayLabel() + " · " + teachingLabel());
        page.addView(title);
        page.addView(sub, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 4), 0, Ui.dp(this, 16)));

        agendaBox = Ui.col(this);
        page.addView(agendaBox,Ui.lp(-1,-2));
        renderAgenda(agendaBox);
        addReminderSection(page);
        rescheduleAlarms();
        return tabScroll(page);
    }

    private void renderAgenda(LinearLayout page) {
        page.removeAllViews();
        List<Data.Course> list = data.todayCourses();
        if (list.isEmpty()) {
            LinearLayout card = Ui.card(this);
            View em = new CampusBadge(this,"🗓");
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView t = Ui.text(this, 15, Ui.text(this), true);
            t.setText("今天没课，去图书馆坐坐");
            t.setGravity(Gravity.CENTER);
            card.addView(em,Ui.margin(Ui.lp(-2,-2),0,0,0,Ui.dp(this,8)));
            card.addView(t);
            page.addView(card);
        }

        int[][] times = periodMinutes();
        int nowM = nowMinutes();
        for (Data.Course c : list) {
            if (c.start > times.length || c.end > times.length) continue;
            int start = times[c.start-1][0], end = times[c.end-1][1];
            boolean live = TeachingClock.live(nowM,start,end);
            LinearLayout row = Ui.card(this);
            if (live) {
                android.graphics.drawable.GradientDrawable gradient = new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                        new int[]{0xffab2f9d,0xff861f81,0xff6d1a72});
                gradient.setCornerRadius(Ui.dp(this,26));
                row.setBackground(gradient);
                int pad = Ui.dp(this,18);
                row.setPadding(pad,Ui.dp(this,16),pad,pad);
                row.setElevation(Ui.dp(this,5));
            }
            int ink = live ? 0xffffffff : Ui.text(this);
            LinearLayout head = Ui.row(this);
            if (live) {
                TextView dot = Ui.text(this,11,0xffffd34d,true);
                dot.setText("●  ");
                head.addView(dot);
            }
            String range = fmt(start)+" - "+fmt(end);
            TextView time = Ui.text(this,13,ink,true);
            time.setText(live ? "正在进行" : range);
            head.addView(time,Ui.lp(0,-2,1));
            if (live) {
                TextView left = Ui.text(this,12,ink,true);
                left.setText("还剩 "+(end-nowM)+" 分钟下课");
                head.addView(left);
            } else {
                boolean done = nowM >= end;
                head.addView(Sheets.chip(this,done ? "已结束" : "待上课",done ? Ui.sub(this) : Ui.BLUE));
            }
            row.addView(head);
            TextView name = Ui.text(this,live ? 23 : 16.5f,ink,true);
            name.setText(c.name);
            row.addView(name,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(this,live ? 10 : 8),0,0));
            String periods = "第 "+c.start+(c.end>c.start ? "-"+c.end : "")+" 节";
            if (live) {
                LinearLayout line = Ui.row(this);
                TextView hours = Ui.text(this,13,ink,false);
                hours.setText(range);
                line.addView(hours);
                TextView badge = Ui.text(this,11,ink,true);
                badge.setBackground(Ui.round(this,0x33ffffff,7));
                badge.setPadding(Ui.dp(this,7),Ui.dp(this,3),Ui.dp(this,7),Ui.dp(this,3));
                badge.setText(periods);
                line.addView(badge,Ui.margin(Ui.lp(-2,-2),Ui.dp(this,8),0,0,0));
                row.addView(line,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(this,10),0,0));
            }
            TextView meta = Ui.text(this,live ? 13 : 12.5f,live ? ink : Ui.sub(this),false);
            meta.setText(live ? "📍 "+join(Sheets.empty(c.room) ? "地点待定" : c.room,c.teacher)
                    : join(join(c.teacher,c.room),periods));
            row.addView(meta,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(this,live ? 8 : 4),0,0));
            row.setOnClickListener(v -> Sheets.course(this,data,c,() -> {
                data.save(this);
                renderAgenda(page);
                rescheduleAlarms();
            }));
            page.addView(row,live ? 0 : -1,Ui.margin(Ui.lp(-1,-2),0,0,0,Ui.dp(this,live ? 18 : 10)));
        }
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
            Calendar now = Data.schoolNow();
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
                int wk = data.weekAt(sd.getTimeInMillis());
                if (wk < 1 || wk > data.totalWeeks()) continue;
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
        calendarMode = 1;
        scrollOffsets[AGENDA_SCROLL] = 0;
        buildTab(1);
    }

    private View learningTab() {
        LinearLayout page = page();
        TextView title = Ui.text(this, 28, Ui.text(this), true);
        title.setText("学习");
        TextView sub = Ui.text(this, 12.5f, Ui.sub(this), false);
        sub.setText(data.school() + " · " + teachingLabel());
        page.addView(title);
        page.addView(sub, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(this, 4), 0, Ui.dp(this, 16)));

        page.addView(new CxPanel(this),Ui.margin(Ui.lp(-1,-2),0,0,0,Ui.dp(this,14)));
        LinearLayout grade = Ui.card(this);
        grade.setBackground(Ui.campusSurface(this,true));
        LinearLayout gr = Ui.row(this);
        View gi = new CampusBadge(this,"🎓");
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
        View ci = new CampusBadge(this,"🎧");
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

        page.addView(sectionLabel("学业信息"));
        LinearLayout tools=Ui.card(this);
        tools.addView(meRow("📈","学业统计","进度、课时与考试周",v->Sheets.stats(this,data)));
        tools.addView(Ui.divider(this));
        tools.addView(meRow("📝","成绩与绩点","录入或从教务导入",v->Sheets.grades(this,data,()->buildTab(2))));
        page.addView(tools);
        page.addView(sectionLabel("课程与考试"));
        LinearLayout study=Ui.card(this);
        study.addView(meRow("📚","已选课程","本学期全部课程",v->showAllCourses()));
        study.addView(Ui.divider(this));
        study.addView(meRow("🗓","考试周","第 "+data.totalWeeks()+" 周",v->
                Toast.makeText(this,"考试周：第 "+data.totalWeeks()+" 周",Toast.LENGTH_SHORT).show()));
        page.addView(study);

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

        return tabScroll(page);
    }

    private View toolCard(String icon, String title, String sub, View.OnClickListener l) {
        LinearLayout card = Ui.card(this);
        card.setBackground(Ui.roundStroke(this,Ui.dark(this)?0xff1d2635:0xffffffff,20,Ui.dark(this)?0xff303e52:0xffdce5f1,1));
        LinearLayout heading = Ui.heading(this,icon,title);
        TextView arrow=Ui.text(this,18,Ui.sub(this),false);
        arrow.setText("›");
        heading.addView(arrow);
        card.addView(heading);
        TextView detail=Ui.text(this,12,Ui.sub(this),false);
        detail.setText(sub);
        detail.setPadding(0,Ui.dp(this,10),0,0);
        card.addView(detail);
        card.setOnClickListener(l);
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
        return tabScroll(page);
    }

    // ---------- 生活 ----------

    private View lifeTab() {
        LinearLayout page = page();
        TextView title = Ui.text(this, 28, Ui.text(this), true);
        title.setText("校园服务");
        TextView sub = Ui.text(this, 12.5f, Ui.sub(this), false);
        sub.setText(data.school() + " · " + teachingLabel());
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
        View laundry = pgInlineCard();
        page.addView(laundry);
        if (getSharedPreferences("local_features",MODE_PRIVATE).getBoolean("shower",false)) {
            page.addView(lifeTile("🚿","宿舍淋浴","浴室预约 · 用水码 · 今日记录",v -> showerDialog()));
        }
        View pickup = parcelCard();
        page.addView(pickup);
        ScrollView sc = tabScroll(page);
        View target = "pickup".equals(focusService) ? pickup : "wash".equals(focusService) ? laundry :
                "card".equals(focusService) ? lifeCard : null;
        focusService = "";
        if (target != null) sc.post(() -> sc.scrollTo(0,target.getTop()));
        return sc;
    }

    private View parcelCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.heading(this,"📦","取快递"));
        LinearLayout row = Ui.row(this);
        String[] names = {"淘宝","拼多多"};
        String[] keys = {"taobao","pinduoduo"};
        int[] colors = {0xffe85408,0xffd92d42};
        for (int i=0;i<names.length;i++) {
            final String key = keys[i];
            LinearLayout box = Ui.col(this);
            box.setGravity(Gravity.CENTER);
            int pad = Ui.dp(this,13);
            box.setPadding(0,pad,0,pad);
            box.setBackground(Ui.round(this,(colors[i]&0xffffff)|(Ui.dark(this) ? 0x35000000 : 0x15000000),17));
            TextView mark = Ui.text(this,20,0xffffffff,true);
            mark.setText(names[i].substring(0,1));
            mark.setGravity(Gravity.CENTER);
            mark.setBackground(Ui.round(this,colors[i],13));
            box.addView(mark,Ui.lp(Ui.dp(this,38),Ui.dp(this,38)));
            TextView name = Ui.text(this,14,Ui.text(this),true);
            name.setGravity(Gravity.CENTER);
            name.setText(names[i]+" ↗");
            box.addView(name,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(this,8),0,0));
            box.setContentDescription("打开"+names[i]);
            box.setOnClickListener(v -> {
                try { PickupLinks.open(this,key); }
                catch (Exception e) { Toast.makeText(this,"暂时无法打开应用",Toast.LENGTH_SHORT).show(); }
            });
            row.addView(box,Ui.margin(Ui.lp(0,-2,1),i==0 ? 0 : Ui.dp(this,8),0,0,0));
        }
        card.addView(row,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(this,12),0,0));
        return card;
    }

    private View lifeTile(String icon, String title, String sub, View.OnClickListener l) {
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.row(this);
        View ic = new CampusBadge(this,icon);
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
        Calendar exam = Data.schoolNow();
        exam.set(2026, Calendar.DECEMBER, 19);
        long d = (exam.getTimeInMillis() - System.currentTimeMillis()) / (24L * 3600 * 1000);
        return Math.max(0, d);
    }

    // ---------- 我的 ----------

    private View meTab() {
        LinearLayout page = page();

        TextView title = Ui.text(this,28,Ui.text(this),true);
        title.setText("我的");
        page.addView(title,Ui.margin(Ui.lp(-1,-2),0,0,0,Ui.dp(this,14)));
        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.round(this,Ui.cardColor(this),20));
        int pad=Ui.dp(this,16);
        head.setPadding(pad,pad,pad,pad);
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

        page.addView(sectionLabel("校园服务"));
        LinearLayout campus = Ui.card(this);
        campus.addView(meRow("📅", "今日校园请假", "申请 · 记录 · 查看分享假条", v -> campusHub.leave()));
        campus.addView(Ui.divider(this));
        campus.addView(meRow("📮", "公告与反馈", "上传日志 · 手机控制台", v -> campusHub.hub()));
        page.addView(campus);
        page.addView(sectionLabel("其它"));
        LinearLayout g3 = Ui.card(this);
        g3.addView(meRow("⚙️","设置","课程与提醒",v -> showSettings()));
        g3.addView(Ui.divider(this));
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
        foot.setText("商贸助手 v" + versionName() + "\n反馈仅在主动提交后上传");
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, Ui.dp(this, 20), 0, 0);
        page.addView(foot);

        return tabScroll(page);
    }

    private AlertDialog settingsDialog;
    private void showSettings() {
        LinearLayout body = page();
        TextView heading = Ui.text(this,22,Ui.text(this),true);
        heading.setText("设置");
        heading.setPadding(0,Ui.dp(this,6),0,Ui.dp(this,10));
        body.addView(heading);
        body.addView(sectionLabel(data.semester().optString("label","")+" · "+teachingLabel()));
        android.content.SharedPreferences prefs = getSharedPreferences("local_features",MODE_PRIVATE);
        String[] options = {"跟随系统","浅色","深色"};
        int mode = Math.max(0,Math.min(2,prefs.getInt(STYLE,0)));
        LinearLayout group = Ui.card(this);
        group.addView(meRow("⚙️","外观模式",options[mode],v -> {
            new AlertDialog.Builder(this).setTitle("外观模式").setSingleChoiceItems(options,mode,(dialog,i)->{
                dialog.dismiss();
                if(i!=mode) {
                    prefs.edit().putInt(STYLE,i).apply();
                    if(settingsDialog!=null)settingsDialog.dismiss();
                    recreate();
                }
            }).show();
        }));
        group.addView(Ui.divider(this));
        group.addView(meRow("🗓","作息时间表","查看每天各节课的起止时间",v->{
            LinearLayout times=Ui.col(this);
            int index=1;
            for(int[] pair:periodMinutes()){
                times.addView(Sheets.kvRow(this,"第 "+(index++)+" 节",fmt(pair[0])+" – "+fmt(pair[1])));
            }
            Sheets.bottom(this,"作息时间表",times,null,null);
        }));
        body.addView(group);
        addReminderSection(body);
        android.widget.Switch enabled = new android.widget.Switch(this);
        enabled.setText("宿舍淋浴");
        enabled.setTextColor(Ui.text(this));
        enabled.setChecked(prefs.getBoolean("shower",false));
        enabled.setVisibility(enabled.isChecked() ? View.VISIBLE : View.GONE);
        enabled.setOnCheckedChangeListener((v,checked) -> {
            prefs.edit().putBoolean("shower",checked).apply();
            enabled.setVisibility(checked ? View.VISIBLE : View.GONE);
        });
        body.addView(enabled,Ui.margin(Ui.lp(-1,Ui.dp(this,48)),0,Ui.dp(this,10),0,0));
        heading.setOnLongClickListener(v -> {
            EditText input = Sheets.input(this,"输入代码","");
            input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
            input.setSaveEnabled(false);
            new AlertDialog.Builder(this).setView(input).setNegativeButton("取消",null)
                    .setPositiveButton("确定",(dialog,index) -> {
                        try {
                            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                                    .digest(input.getText().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                            StringBuilder hash = new StringBuilder();
                            for (byte b:digest) hash.append(String.format(Locale.ROOT,"%02x",b&255));
                            if ("b18548644669a4218e9a46cb4a30a74f5e6e882f6b3b3a8feaac9b6b9cacad50".contentEquals(hash))
                                enabled.setChecked(true);
                        } catch (java.security.NoSuchAlgorithmException ignored) {}
                        input.setText("");
                    }).show();
            return true;
        });
        body.setBackgroundColor(Ui.bg(this));
        ScrollView settingsScroll = new ScrollView(this);
        settingsScroll.addView(body);
        settingsDialog = new AlertDialog.Builder(this).setView(settingsScroll)
                .setPositiveButton("完成",null).show();
    }

    private TextView sectionLabel(String text) {
        TextView t = Ui.text(this, 12, Ui.sub(this), true);
        t.setText(text);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 16), 0, Ui.dp(this, 6));
        return t;
    }

    private View meRow(String icon, String title, String sub, View.OnClickListener l) {
        LinearLayout row = Ui.row(this);
        View ic = new CampusBadge(this,icon);
        LinearLayout mid = Ui.col(this);
        TextView t = Ui.text(this, 15, Ui.text(this), true);
        t.setText(title);
        TextView s = Ui.text(this, 11.5f, Ui.sub(this), false);
        s.setText(sub);
        mid.addView(t);
        mid.addView(s);
        TextView chev = Ui.text(this, 18, Ui.sub(this), false);
        chev.setText("›");
        row.addView(ic, Ui.margin(Ui.lp(Ui.dp(this, 34), Ui.dp(this,34)), 0, 0, Ui.dp(this, 10), 0));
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

    private static final String SHOWER_ENTRY =
            "https://nct.jsbc.edu.cn/user/?hostFlag=weCom&isWanxiaoBind=0&redirectFlag=User&state=login#/";
    private static final String WECOM_PACKAGE = "com.tencent.wework";

    private void showerDialog() {
        LinearLayout box = Ui.col(this);
        TextView hint = Ui.text(this, 15, Ui.text(this), false);
        hint.setText("切换到学校身份，把链接发到自己的会话，再点开链接。授权后请留在企业微信内预约浴室、查看用水码和今日记录。");
        hint.setPadding(0, 0, 0, Ui.dp(this, 16));
        box.addView(hint);
        box.addView(Sheets.primary(this, "分享入口到企业微信", Ui.BLUE, v -> {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .setPackage(WECOM_PACKAGE).putExtra(Intent.EXTRA_TEXT, SHOWER_ENTRY);
            try { startActivity(send); }
            catch (RuntimeException unavailable) { copyShowerEntry(); }
        }));
        TextView copy = Ui.lifeAction(this, "复制入口并打开企业微信", false);
        copy.setOnClickListener(v -> copyShowerEntry());
        box.addView(copy, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)), 0, Ui.dp(this, 10), 0, 0));
        TextView qr = Ui.lifeAction(this, "显示学校入口二维码", false);
        qr.setOnClickListener(v -> showNctAuthQr());
        box.addView(qr, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)), 0, Ui.dp(this, 10), 0, 0));

        // Only existing app sessions can query directly. WeCom returns to the school site.
        if (!NctApi.token(this).isEmpty()) {
            TextView result = Ui.text(this, 14, Ui.sub(this), false);
            result.setText("使用本机已有登录查询");
            box.addView(result);
            addShowerQuery(box, result, "浴室列表", () -> NctApi.bathRooms(this));
            addShowerQuery(box, result, "用水码", () -> NctApi.applyWaterCode(this));
            addShowerQuery(box, result, "今日记录", () -> NctApi.todayRecord(this));
            addShowerQuery(box, result, "我的预约", () -> NctApi.bathRecords(this));
        }
        Sheets.bottom(this, "宿舍淋浴", box, null, null);
    }

    private void copyShowerEntry() {
        android.content.ClipboardManager clipboard =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard == null) {
            Toast.makeText(this, "无法复制，请使用企业微信扫码", Toast.LENGTH_LONG).show();
            return;
        }
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("宿舍淋浴", SHOWER_ENTRY));
        try {
            Intent launch = getPackageManager().getLaunchIntentForPackage(WECOM_PACKAGE);
            if (launch != null) {
                startActivity(launch);
                Toast.makeText(this, "已复制，请在企业微信内粘贴并打开链接", Toast.LENGTH_LONG).show();
                return;
            }
        } catch (RuntimeException unavailable) { /* Fall back to manual launch. */ }
        Toast.makeText(this, "已复制，请手动打开企业微信或用其他设备扫码", Toast.LENGTH_LONG).show();
    }

    private void showNctAuthQr() {
        try {
            String url = SHOWER_ENTRY;
            int size = Ui.dp(this, 260);
            java.util.EnumMap<com.google.zxing.EncodeHintType, Object> hints = new java.util.EnumMap<>(com.google.zxing.EncodeHintType.class);
            hints.put(com.google.zxing.EncodeHintType.MARGIN, 4);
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
            tip.setText("请用学校企业微信扫一扫，也可截图后在扫一扫中从相册选择。授权后在企业微信内使用淋浴服务。");
            tip.setPadding(0, Ui.dp(this, 10), 0, 0);
            box.addView(tip);
            new AlertDialog.Builder(this).setTitle("企业微信授权").setView(box)
                    .setPositiveButton("关闭", null).show();
        } catch (Throwable t) {
            Toast.makeText(this, "二维码生成失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private interface NctCall { JSONObject call() throws Exception; }

    private void addShowerQuery(LinearLayout box, TextView out, String label, NctCall call) {
        TextView button = Ui.lifeAction(this, label, false);
        box.addView(button, Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 48)), 0, Ui.dp(this, 10), 0, 0));
        button.setOnClickListener(v -> {
            v.setEnabled(false);
            out.setText(label + " 查询中…");
            new Thread(() -> {
                JSONObject r;
                try { r = call.call(); } catch (Exception failed) { r = null; }
                final String text = nctText(r);
                runOnUiThread(() -> {
                    v.setEnabled(true);
                    out.setText(label + "\n" + text);
                });
            }).start();
        });
    }

    private static String nctText(JSONObject r) {
        if (r == null) return "没返回";
        int code = r.optInt("code", -1);
        if (code == 401 || code == 403) return "本机登录失效，请使用上方企业微信入口继续。";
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
    private WashCheckout washCheckout;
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
        pgBox.addView(Ui.heading(this,"💧","胖乖洗衣"));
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
        if(washCheckout==null)washCheckout=new WashCheckout(this);
        washCheckout.attach(pgBox);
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
            if(washCheckout.hasOrder()){Toast.makeText(this,"请先核对或移除洗衣订单记录",Toast.LENGTH_SHORT).show();return;}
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
        if(washCheckout.hasOrder()){
            Toast.makeText(this,"请先核对已有订单，避免重复下单。",Toast.LENGTH_LONG).show();
            return;
        }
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
                if(!PgWash.loggedIn())return;
                String price=WashOrderState.text(sku,"discountPrice");
                if(price.isEmpty())price=WashOrderState.text(sku,"price");
                washCheckout.created(tr.optString("orderNo",""),tr.optString("orderId",""),goodsId,
                    name+" · "+sku.optString("name","洗衣")+" · ¥"+price);
            });
        },"wash-create").start();
    }

    void washPaid(String goods,String title,String number){
        // A quick status reply may precede the window's first attach.
        // Reuse the card already added to the page even in that interval.
        if(washLive==null)washLive=new WashLiveCard(this);
        washLive.start(goods,title,null,number);
        if(pgResultBox!=null)pgResultBox.removeAllViews();
    }

    static String pgStatusText(String k) {
        switch (k) {
            case "completed": return "订单已完成";
            case "closed": return "订单已关闭或退款";
            case "verifying": return "正在核对订单";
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
            buildTab(1);
        });
    }

    @Override
    public void onWeekSwipe(int delta) {
        int w = Math.max(1, Math.min(data.totalWeeks(), week + delta));
        if (w == week) return;
        if (schedule != null) showWeek(w);
    }

    @Override
    public void onArrangeDraft(int day, int start, int end) {
        Sheets.arrange(this, data, week, day, start, end, () -> {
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
