package cn.tgu.shangmao2;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewParent;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** A device observation, independent of the payment result. */
final class WashLiveCard extends LinearLayout {
    private final Activity screen;
    private final SharedPreferences store;
    private final WashTiming clock = new WashTiming();
    private final TextView status, countdown, caption, finish, machine, synced, refresh;
    private String goods, state, orderID;
    private long started, updated, nextCheck;
    private int generation;
    private boolean loading, failed;
    private final Runnable tick = this::update;

    WashLiveCard(Activity context) {
        super(context);
        screen = context;
        store = context.getSharedPreferences("pg_live", 0);
        setOrientation(VERTICAL);
        setLayoutParams(Ui.margin(Ui.lp(-1,-2),0,0,0,dp(12)));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff103d78,0xff136797,0xff087e85});
        bg.setCornerRadius(dp(22));
        setBackground(bg);
        setPadding(dp(18),dp(14),dp(18),dp(12));
        LinearLayout top = Ui.row(screen);
        status = label(15,true);
        top.addView(status,Ui.lp(0,-2,1));
        refresh = label(13,true);
        refresh.setGravity(Gravity.CENTER);
        refresh.setBackground(Ui.round(screen,0x26ffffff,19));
        refresh.setOnClickListener(v -> fetch());
        top.addView(refresh,Ui.lp(dp(84),dp(38)));
        addView(top);
        LinearLayout main = Ui.row(screen);
        LinearLayout info = Ui.col(screen);
        caption = label(12,false);
        countdown = label(40,true);
        countdown.setTypeface(android.graphics.Typeface.MONOSPACE,android.graphics.Typeface.BOLD);
        finish = label(14,false);
        info.addView(caption);
        info.addView(countdown);
        info.addView(finish);
        main.addView(info,Ui.lp(0,-2,1));
        TextView drop = label(29,true);
        drop.setText("💧");
        drop.setGravity(Gravity.CENTER);
        drop.setBackground(Ui.roundStroke(screen,0x19ffffff,40,0x55ffffff,2));
        main.addView(drop,Ui.lp(dp(76),dp(76)));
        addView(main,Ui.margin(Ui.lp(-1,-2),0,dp(10),0,dp(15)));
        View line = new View(screen);
        line.setBackgroundColor(0x40ffffff);
        addView(line,Ui.lp(-1,dp(1)));
        LinearLayout foot = Ui.row(screen);
        LinearLayout left = Ui.col(screen);
        machine = label(14,true);
        synced = label(12,false);
        left.addView(machine);
        left.addView(synced);
        foot.addView(left,Ui.lp(0,-2,1));
        TextView stop = label(13,false);
        stop.setText("停止跟踪");
        stop.setGravity(Gravity.CENTER);
        stop.setOnClickListener(v -> clear());
        foot.addView(stop,Ui.lp(dp(74),dp(44)));
        addView(foot,Ui.margin(Ui.lp(-1,-2),0,dp(10),0,0));
        goods = store.getString("goods","");
        state = store.getString("state","waiting");
        started = store.getLong("start",0);
        updated = store.getLong("updated",0);
        orderID = store.getString("order","");
        if(store.getInt("format",0)==2){
            clock.end = store.getLong("end",0);
            clock.lastMinutes = store.getInt("minutes",0);
        }
        machine.setText(store.getString("machine",""));
        if (!PgWash.loggedIn() || goods.isEmpty() || System.currentTimeMillis()-started >= 86400000L) clear();
        else render();
    }

    private TextView label(int size, boolean bold) { return Ui.text(screen,size,0xffffffff,bold); }
    private int dp(int value) { return Ui.dp(screen,value); }
    private String time(long value) {
        return new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date(value));
    }

    void clear() {
        generation++;
        goods = "";
        loading = false;
        removeCallbacks(tick);
        store.edit().clear().apply();
        setVisibility(GONE);
    }

    private boolean finished(){
        return "idle".equals(state) || "completed".equals(state) || "closed".equals(state);
    }
    boolean tracking(String id) { return goods.equals(id) && !finished(); }

    void start(String id,String title,JSONObject observation){start(id,title,observation,"");}
    void start(String id,String title,JSONObject observation,String number) {
        if (id.isEmpty() || !PgWash.loggedIn()) return;
        if (observation != null && !goods.isEmpty() && !goods.equals(id) && !finished()) return;
        if (observation != null && tracking(id) && !orderID.isEmpty() &&
                !orderID.equals(WashOrderState.text(observation,"orderNo"))) {
            fetch();
            return;
        }
        generation++;
        loading = failed = false;
        if (!tracking(id) || observation == null) {
            orderID = number;
            clock.clearConfirmation();
            state = "waiting";
            started = System.currentTimeMillis();
            updated = nextCheck = 0;
            clock.update(0,started);
            machine.setText(title);
        }
        goods = id;
        if (observation != null) apply(observation);
        save();
        setVisibility(VISIBLE);
        render();
        update();
        post(() -> {
            for (ViewParent parent = getParent(); parent != null; parent = parent.getParent()) {
                if (parent instanceof ScrollView) { ((ScrollView)parent).smoothScrollTo(0,0); break; }
            }
        });
    }

    private void save() {
        store.edit().putString("order",orderID).putInt("format",2).putString("goods",goods).putString("machine",machine.getText().toString())
                .putString("state",state).putLong("start",started).putLong("updated",updated)
                .putLong("end",clock.end).putInt("minutes",clock.lastMinutes).apply();
    }

    private void apply(JSONObject r) {
        updated = System.currentTimeMillis();
        String number=WashOrderState.text(r,"orderNo");
        if(!number.isEmpty()) orderID=number;
        long orderEnd = r.optLong("end",0);
        String next = clock.confirmedStatus(r.optString("status","unknown"),r.optLong("measured",updated));
        if (!("waiting".equals(state) && "idle".equals(next) && updated-started < 180000)) state = next;
        if ("running".equals(state) && orderEnd > updated) clock.setEnd(orderEnd,updated);
        else clock.update(("running".equals(state)||"verifying".equals(state))?r.optInt("remain",0):0,
                r.optLong("measured",updated));
        nextCheck = updated + ("waiting".equals(state)||"verifying".equals(state) ? 12000 : 30000);
    }

    private void fetch() {
        if (loading || goods.isEmpty() || !PgWash.loggedIn() || finished()) return;
        loading = true;
        refresh.setText("同步中…");
        final int request = generation;
        final String id = goods, number = orderID;
        new Thread(() -> {
            JSONObject result = PgWash.details(id,null,number);
            screen.runOnUiThread(() -> {
                if (request != generation || !isAttachedToWindow() || !PgWash.loggedIn()) return;
                loading = false;
                failed = !result.optBoolean("ok");
                if (failed) { clock.clearConfirmation(); nextCheck = System.currentTimeMillis()+60000; }
                else { apply(result); save(); }
                render();
                update();
            });
        },"wash-status").start();
    }

    private void render() {
        boolean idle = "idle".equals(state);
        status.setText("●  " + ("waiting".equals(state) ? "等待设备启动" : idle ? "设备已空闲" :
                "running".equals(state) ? "洗衣中" : NativeMain.pgStatusText(state)));
        refresh.setVisibility(finished() ? INVISIBLE : VISIBLE);
        refresh.setText(loading ? "同步中…" : "↻ 刷新");
        synced.setText(failed ? "同步失败，保留上次数据" : updated == 0 ? "正在同步设备状态" : "更新于 " + time(updated));
        displayTime();
    }

    private void displayTime() {
        String text = clock.remaining(System.currentTimeMillis());
        String newValue = text.isEmpty() ? ("completed".equals(state)?"洗衣完成":finished()?"跟踪结束":"等待同步") : text;
        caption.setVisibility(text.isEmpty() ? GONE : VISIBLE);
        caption.setText("verifying".equals(state)?"设备预计剩余 · 分钟 / 秒":"预计剩余 · 分钟 / 秒");
        countdown.setTextSize(text.isEmpty() ? 22 : text.length() > 5 ? 30 : 40);
        countdown.setText(newValue);
        finish.setText(text.isEmpty() ? ("completed".equals(state)?"订单已完成，请核对设备后取衣":finished()?"请核对机器和订单状态":"暂未确认结束时间，请以设备为准")
                : "预计 " + time(clock.end) + " 结束");
    }

    private void update() {
        removeCallbacks(tick);
        if (goods.isEmpty() || !isShown() || !hasWindowFocus() || finished()) return;
        displayTime();
        if (System.currentTimeMillis() >= nextCheck) fetch();
        postDelayed(tick,1000);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused && System.currentTimeMillis()-updated > 10000) nextCheck = 0;
        update();
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); post(tick); }
    @Override protected void onDetachedFromWindow() {
        generation++;
        loading = false;
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }
}
