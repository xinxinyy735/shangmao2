package cn.tgu.shangmao2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class LifeCampusCard extends LinearLayout {
    private final Activity screen;
    private final TextView refresh, card, wallet, status;
    private String stamp = "", owner = "";
    private int generation;
    private boolean busy;
    private final int soft, accent;
    private final int gap;
    private AlertDialog sheet;

    /** 支付返回后：关掉充值弹窗并刷新余额 */
    void reload() {
        if (sheet != null) {
            try { sheet.dismiss(); } catch (Throwable ignored) { }
            sheet = null;
        }
        refresh();
    }

    LifeCampusCard(Activity screen, Runnable history, Runnable payment) {
        super(screen);
        this.screen = screen;
        gap = Ui.dp(screen,10);
        soft = Ui.dark(screen) ? Ui.BRAND_SOFT_DARK : Ui.BRAND_SOFT_LIGHT;
        accent = Ui.dark(screen) ? 0xffaacfff : Ui.BLUE;
        setOrientation(VERTICAL);
        setLayoutParams(Ui.margin(Ui.lp(-1,-2),0,0,0,gap));
        LinearLayout box = Ui.card(screen);
        addView(box,Ui.lp(-1,-2));
        LinearLayout head = Ui.row(screen);
        head.addView(label("💳  一卡通",16,Ui.text(screen),true),Ui.lp(0,-2,1));
        TextView log = label("消费记录",13,accent,false);
        log.setOnClickListener(v -> history.run());
        head.addView(log,Ui.lp(-2,dp(40)));
        refresh = label("↻ 刷新",13,accent,false);
        refresh.setContentDescription("刷新余额");
        refresh.setOnClickListener(v -> refresh());
        head.addView(refresh,Ui.margin(Ui.lp(-2,dp(40)),gap,0,0,0));
        box.addView(head,Ui.lp(-1,-2));
        LinearLayout row = Ui.row(screen);
        card = addAmount(row,"校园卡余额");
        View rule = new View(screen);
        rule.setBackgroundColor(Ui.line(screen));
        row.addView(rule,Ui.margin(Ui.lp(Math.max(1,dp(1)),dp(38)),gap,0,gap,0));
        wallet = addAmount(row,"电子账户");
        box.addView(row,Ui.margin(Ui.lp(-1,-2),0,dp(4),0,0));
        status = label("",12,Ui.sub(screen),false);
        box.addView(status,Ui.margin(Ui.lp(-1,-2),0,gap,0,gap));
        LinearLayout actions = Ui.lifeActions(screen, "充值", this::topUpSheet, "付款码", payment);
        box.addView(actions,Ui.lp(-1,-2));
    }

    private int dp(int n) { return Ui.dp(screen,n); }
    private TextView label(String value,float size,int color,boolean bold) {
        TextView t = Ui.text(screen,size,color,bold);
        t.setText(value);
        t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        return t;
    }
    private TextView addAmount(LinearLayout row,String name) {
        LinearLayout column = Ui.col(screen);
        column.addView(label(name,13,Ui.sub(screen),false));
        TextView text = label("—",23,Ui.text(screen),true);
        column.addView(text,Ui.margin(Ui.lp(-1,-2),0,dp(4),0,0));
        row.addView(column,Ui.lp(0,-2,1));
        return text;
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refresh();
    }
    @Override protected void onDetachedFromWindow() {
        generation++;
        busy = false;
        super.onDetachedFromWindow();
    }
    private void clearBalance() {
        card.setText("—");
        wallet.setText("—");
        stamp = "";
    }
    private void refresh() {
        if (busy) return;
        final String user = Creds.user(screen,Creds.PORTAL);
        final String password = Creds.pass(screen,Creds.PORTAL);
        if (!owner.equals(user)) clearBalance();
        if (user == null || user.isEmpty() || password == null || password.isEmpty()) {
            clearBalance();
            status.setText("请先在「我的」登录融合门户");
            return;
        }
        owner = user;
        final int request = ++generation;
        busy = true;
        refresh.setEnabled(false);
        status.setText("正在更新余额…");
        new Thread(() -> {
            CardBalances result = null;
            try {
                PortalApi api = new PortalApi();
                JSONObject identity = api.login(user,password).optJSONObject("data");
                if (identity != null && !identity.optString("userName","").isEmpty()) {
                    result = CardBalances.parse(api.oneGet(
                        "/berserker-app/ykt/tsm/queryCard?scene=recharge&synAccessSource=h5&enlink-vpn"));
                }
            } catch (Exception ignored) { /* retain last known amounts */ }
            final CardBalances value = result;
            screen.runOnUiThread(() -> {
                if (request != generation || screen.isFinishing() || screen.isDestroyed()) return;
                busy = false;
                refresh.setEnabled(true);
                if (!user.equals(Creds.user(screen,Creds.PORTAL))) {
                    clearBalance();
                    status.setText("账号已变更，请刷新");
                    return;
                }
                if (value == null) {
                    status.setText(stamp.isEmpty() ? "未能获取余额，请重试" : "刷新失败 · 上次更新于 " + stamp);
                    return;
                }
                card.setText(value.card == null ? "—" : "¥ " + value.card);
                wallet.setText(value.electronic == null ? "—" : "¥ " + value.electronic);
                stamp = new SimpleDateFormat("HH:mm",Locale.CHINA).format(new Date());
                status.setText("更新于 " + stamp);
            });
        },"card-balance").start();
    }

    private void topUpSheet() {
        ScrollView scroll = new ScrollView(screen);
        LinearLayout body = Ui.col(screen);
        scroll.addView(body);
        Ui.pad(body,dp(20),dp(14),dp(20),dp(8));
        body.addView(label("充值金额",15,Ui.text(screen),true));
        final TextView summary = Ui.lifeAction(screen, "",false);
        final String[] choice = {"10","支付宝"};
        Runnable update = () -> summary.setText(choice[1]+" · ¥"+choice[0]+".00");
        choices(body,new String[]{"10","50","100"},0,choice,update);
        body.addView(label("支付方式",15,Ui.text(screen),true));
        choices(body,new String[]{"支付宝","微信支付"},1,choice,update);
        body.addView(label("充值金额将进入校园卡账户，支付由支付宝 / 微信完成。",13,Ui.sub(screen),false));
        body.addView(summary,Ui.margin(Ui.lp(-1,dp(46)),0,dp(16),0,0));
        update.run();
        final AlertDialog dialog = new AlertDialog.Builder(screen).setTitle("校园卡充值").setView(scroll)
                .setNegativeButton("关闭",null).setPositiveButton("确认充值",null).create();
        dialog.setOnShowListener(dd -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> startTopUp(choice[0], choice[1], summary)));
        sheet = dialog;
        dialog.show();
    }

    private void startTopUp(final String amountText, final String method, final TextView summary) {
        final String user = Creds.user(screen, Creds.PORTAL);
        final String password = Creds.pass(screen, Creds.PORTAL);
        if (user == null || user.isEmpty() || password == null || password.isEmpty()) {
            summary.setText("请先在「我的」登录融合门户");
            return;
        }
        int amount = 10;
        try { amount = Integer.parseInt(amountText.trim()); } catch (Throwable ignored) { }
        final int chargeAmount = amount;
        summary.setText("正在创建充值订单…");
        new Thread(() -> {
            String url = "", html = "", base = "", weixin = "", error = "";
            try {
                PortalApi api = new PortalApi();
                JSONObject identity = api.login(user, password).optJSONObject("data");
                if (identity == null || identity.optString("userName", "").isEmpty())
                    throw new Exception("融合门户登录失败，请重新登录");
                String appid = PortalApi.CHARGE_APPID;
                JSONObject fi = api.oneFeeitem().optJSONObject("feeitem");
                if (fi != null && !fi.optString("chargeunit", "").isEmpty()) appid = fi.optString("chargeunit");
                JSONObject ud = api.oneGet("/berserker-base/user?synAccessSource=h5&enlink-vpn").optJSONObject("data");
                String card = ud != null ? ud.optString("cardAccount", "") : "";
                if (card.isEmpty()) throw new Exception("未获取到一卡通卡号，请刷新余额后重试。");
                String orderid = api.oneChargeOrder(card, chargeAmount, appid);
                JSONObject info = api.onePayInfo(orderid);
                JSONArray list = info.optJSONArray("payList");
                JSONObject picked = null;
                boolean wx = method != null && method.contains("微信");
                if (list != null) {
                    for (int i = 0; i < list.length(); i++) {
                        JSONObject it = list.optJSONObject(i);
                        if (it == null) continue;
                        String remark = it.optString("remark", "").toLowerCase();
                        String name = it.optString("name", "");
                        boolean match = wx ? (remark.equals("weixin") || remark.equals("wechat") || name.contains("微信"))
                                           : (remark.equals("alipay") || name.contains("支付宝"));
                        if (match) { picked = it; break; }
                    }
                }
                if (picked == null) throw new Exception("未找到可用的支付方式，请稍后重试。");
                String payid = picked.optString("payid", "");
                JSONObject pay = api.oneBladePay(orderid, payid, picked.optString("code", "CAMPUSCARD"));
                base = "http://onecard.jsbc.edu.cn:28992/payment/?name=result&orderid=" + orderid + "&payid=" + payid;
                JSONObject data = pay.optJSONObject("data");
                if (data != null) {
                    url = data.optString("webUrl", "");
                    html = data.optString("paysubmit", "");
                    weixin = api.weixinPayFromPage(html, base);
                }
                if (url.isEmpty() && html.isEmpty()) {
                    String msg = pay.optString("msg", "");
                    throw new Exception(msg.isEmpty() ? "发起支付失败，请稍后重试。" : msg);
                }
            } catch (Throwable t) {
                error = t.getMessage() == null ? "充值失败，请稍后重试。" : t.getMessage();
            }
            final String fUrl = url, fHtml = html, fBase = base, fWeixin = weixin, fErr = error;
            screen.runOnUiThread(() -> {
                if (screen.isFinishing() || screen.isDestroyed()) return;
                if (!fErr.isEmpty()) {
                    summary.setText(fErr);
                    return;
                }
                if (!fWeixin.isEmpty()) {
                    // 微信 H5 支付：直接拉起 weixin://wap/pay 深链（与 checkmweb 页面 onload 的跳转一致）
                    try {
                        screen.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(fWeixin)));
                        summary.setText("已跳转到微信支付，付款完成后返回点「刷新」");
                        return;
                    } catch (Throwable ignored) {
                        // 未安装微信：回退到内置支付页
                    }
                }
                Intent i = new Intent(screen, PayWebActivity.class);
                if (!fUrl.isEmpty()) i.putExtra("url", fUrl);
                if (!fHtml.isEmpty()) i.putExtra("html", fHtml);
                if (!fBase.isEmpty()) i.putExtra("base", fBase);
                screen.startActivity(i);
            });
        }, "card-recharge").start();
    }
    private void choices(LinearLayout parent,String[] items,int index,String[] choice,Runnable update) {
        LinearLayout row = Ui.row(screen);
        parent.addView(row,Ui.margin(Ui.lp(-1,-2),0,gap,0,dp(18)));
        for (String item:items) {
            TextView option = Ui.lifeAction(screen, index == 0 ? item+" 元" : item,false);
            row.addView(option,Ui.margin(Ui.lp(0,dp(48),1),row.getChildCount()==0 ? 0 : dp(7),0,0,0));
            option.setOnClickListener(v -> {
                choice[index] = item;
                for (int i=0;i<row.getChildCount();i++) {
                    TextView t = (TextView)row.getChildAt(i);
                    boolean on = t == option;
                    t.setSelected(on);
                    t.setTextColor(on ? 0xffffffff : accent);
                    t.setBackground(Ui.round(screen,on ? Ui.BLUE : soft,14));
                }
                update.run();
            });
        }
        row.getChildAt(0).performClick();
    }
}
