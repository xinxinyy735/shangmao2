package cn.tgu.shangmao2;

import android.app.AlertDialog;
import android.app.Dialog;
import android.view.Gravity;
import android.view.Window;
import android.widget.ScrollView;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;

/** One local, recoverable order. Payment callbacks only schedule status reads. */
final class WashCheckout {
    private final NativeMain host;
    private final SharedPreferences pending;
    private final Handler main=new Handler(Looper.getMainLooper());
    private static final int[] DELAYS={2000,4000,8000,12000};
    private boolean busy,active;
    private String notice="";
    private LinearLayout panel;

    WashCheckout(NativeMain host) {
        this.host=host;
        pending=host.getSharedPreferences("wash_checkout",0);
    }
    private String field(String key){return pending.getString(key,"");}
    private int method(){return pending.getInt("method",0);}
    boolean hasOrder(){return !field("number").isEmpty();}
    private boolean valid(String id){
        return !host.isDestroyed() && !host.isFinishing() && PgWash.loggedIn() && id.equals(field("number"));
    }
    void pause(){active=false;}
    void resume(){
        active=true;
        if(hasOrder() && method()!=0 && !busy && PgWash.loggedIn())check();
    }
    void attach(LinearLayout parent){
        panel=Ui.col(host);
        parent.addView(panel,Ui.lp(-1,-2));
        render();
    }
    void created(String number,String orderId,String goods,String title){
        if(number.isEmpty() || hasOrder())return;
        pending.edit().clear().putString("number",number).putString("orderId",orderId).putString("goods",goods).putString("title",title).apply();
        message("订单已保留，请选择支付方式。");
        if(active)choose();
    }
    private int dp(int n){return Ui.dp(host,n);}
    private void choose(){
        if(!hasOrder() || busy || method()!=0 || !active)return;
        Dialog sheet=new Dialog(host);
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout body=Ui.col(host);
        body.setPadding(dp(18),dp(20),dp(18),dp(16));
        body.setBackground(Ui.round(host,Ui.cardColor(host),24));
        TextView heading=Ui.text(host,21,Ui.text(host),true);
        heading.setText("选择支付方式");
        body.addView(heading);
        TextView order=Ui.text(host,15,Ui.sub(host),false);
        order.setText(field("title"));
        body.addView(order,Ui.margin(Ui.lp(-1,-2),0,dp(6),0,dp(16)));
        option(sheet,body,2,"余","胖乖钱包","确认后使用账户余额",0xff7753ba);
        option(sheet,body,13,"支","支付宝","前往支付宝确认付款",0xff1069ca);
        option(sheet,body,32,"微","微信支付","需设备支持微信支付链接",0xff098458);
        TextView later=Ui.lifeAction(host,"稍后支付",false);
        later.setOnClickListener(v->sheet.dismiss());
        body.addView(later,Ui.margin(Ui.lp(-1,dp(48)),0,dp(5),0,0));
        ScrollView scroll=new ScrollView(host);
        scroll.addView(body);
        sheet.setContentView(scroll);
        Window w=sheet.getWindow();
        w.setGravity(Gravity.BOTTOM);
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
        w.setDimAmount(.42f);
        sheet.show();
        android.util.DisplayMetrics size=host.getResources().getDisplayMetrics();
        android.view.WindowManager.LayoutParams lp=w.getAttributes();
        lp.width=Math.min(size.widthPixels-dp(18),dp(520));
        lp.y=dp(8);
        w.setAttributes(lp);
    }
    private void option(Dialog sheet,LinearLayout body,int channel,String badge,String name,String hint,int tint){
        LinearLayout row=Ui.row(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.round(host,Ui.bg(host),16));
        row.setPadding(dp(12),dp(12),dp(12),dp(12));
        TextView icon=Ui.text(host,18,0xffffffff,true);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(Ui.round(host,tint,13));
        icon.setText(badge);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(icon,Ui.lp(dp(40),dp(40)));
        LinearLayout labels=Ui.col(host);
        TextView label=Ui.text(host,16,Ui.text(host),true);
        label.setText(name);
        labels.addView(label);
        TextView subtitle=Ui.text(host,13,Ui.sub(host),false);
        subtitle.setText(hint);
        labels.addView(subtitle,Ui.margin(Ui.lp(-1,-2),0,dp(3),0,0));
        row.addView(labels,Ui.margin(Ui.lp(0,-2,1),dp(12),0,dp(8),0));
        TextView next=Ui.text(host,23,Ui.sub(host),false);
        next.setText("›");
        row.addView(next);
        row.setContentDescription(name+"，"+hint);
        row.setOnClickListener(view->{
            sheet.dismiss();
            if(channel==2)new AlertDialog.Builder(host).setTitle("确认使用钱包余额支付？")
                .setMessage(field("title")).setPositiveButton("确认支付",(v,w)->pay(2)).setNegativeButton("取消",null).show();
            else pay(channel);
        });
        body.addView(row,Ui.margin(Ui.lp(-1,-2),0,0,0,dp(10)));
    }
    private void render(){
        if(panel==null)return;
        panel.removeAllViews();
        panel.setVisibility(hasOrder() || !notice.isEmpty()?View.VISIBLE:View.GONE);
        if(panel.getVisibility()==View.GONE)return;
        panel.setBackground(Ui.round(host,Ui.bg(host),16));
        int p=Ui.dp(host,12);
        panel.setPadding(p,p,p,p);
        if(hasOrder()){
            TextView title=Ui.text(host,15,Ui.text(host),true);
            title.setText(field("title"));
            panel.addView(title);
        }
        TextView info=Ui.text(host,13,Ui.sub(host),false);
        info.setText(!notice.isEmpty()?notice:method()==0?"订单已创建，可继续支付":"支付结果待确认，请勿重复付款。");
        panel.addView(info,Ui.margin(Ui.lp(-1,-2),0,p/2,0,p));
        if(!hasOrder() || busy)return;
        LinearLayout actions=Ui.lifeActions(host,"查询结果",this::check,
                method()==0?"继续支付":"移除记录",()->{if(method()==0)choose();else discard();});
        panel.addView(actions);
        if(method()==0){
            TextView remove=Ui.text(host,13,Ui.sub(host),false);
            remove.setText("移除本机订单记录");
            remove.setGravity(android.view.Gravity.CENTER);
            remove.setOnClickListener(v->discard());
            panel.addView(remove,Ui.lp(-1,Ui.dp(host,44)));
        }
    }
    private void discard(){
        if(busy || !hasOrder())return;
        new AlertDialog.Builder(host).setTitle("移除本机订单记录？")
            .setMessage("这不会取消胖乖中的订单。请先核对是否扣款，避免重复下单。")
            .setNegativeButton("取消",null).setPositiveButton("移除",(d,w)->{
                if(!busy){ pending.edit().clear().apply();message(""); }
            }).show();
    }
    private void message(String s){notice=s;render();}
    private void restoreChoice(String text){
        busy=false;
        pending.edit().remove("method").apply();
        message(text);
    }
    private void pay(int channel){
        String number=field("number");
        if(busy || !hasOrder() || method()!=0 || !valid(number))return;
        pending.edit().putInt("method",channel).apply();
        busy=true;
        message("正在请求支付…");
        new Thread(()->{
            JSONObject result=channel==2?PgWash.walletPay(host,number):PgWash.prePay(host,number,channel,pending.getBoolean("prepaid",false));
            main.post(()->{
                if(!valid(number))return;
                busy=false;
                if(channel==2){ check();return; }
                String payload=WashOrderState.text(result,"prepayParam");
                if(!result.optBoolean("ok") || payload.isEmpty() || payload.length()>16384){
                    restoreChoice("此渠道未返回可用支付信息，请核对订单或更换渠道。");return;
                }
                pending.edit().putBoolean("prepaid",true).apply();
                Uri target;
                String pkg;
                if(channel==13){
                    target=Uri.parse("alipays://platformapi/startapp").buildUpon()
                            .appendQueryParameter("appId","20000125").appendQueryParameter("orderSuffix",payload).build();
                    pkg="com.eg.android.AlipayGphone";
                }else{
                    if(!payload.startsWith("weixin://wap/pay?")){
                        restoreChoice("该设备未提供可直接打开的微信支付链接，请改用其他渠道。");return;
                    }
                    target=Uri.parse(payload);
                    pkg="com.tencent.mm";
                }
                if(!active){restoreChoice("请回到洗衣订单继续支付。");return;}
                try{
                    host.startActivity(new Intent(Intent.ACTION_VIEW,target).setPackage(pkg));
                    message("返回后自动核对支付结果，请勿重复支付。");
                }catch(RuntimeException e){restoreChoice("无法打开支付应用，请确认已安装或更换渠道。");}
            });
        },"wash-pay").start();
    }
    private void check(){
        if(busy || !hasOrder() || !active)return;
        busy=true;
        message("正在核对支付状态…");
        verify(field("number"),method(),0);
    }
    private void verify(String number,int channel,int attempt){
        if(!valid(number))return;
        if(!active){busy=false;render();return;}
        String goods=field("goods");
        String orderId=pending.getString("orderId",number);
        new Thread(()->{
            JSONObject result=channel==0?new JSONObject():PgWash.payStatus(host,number,channel);
            WashOrderState detail=PgWash.detail(orderId.isEmpty()?number:orderId,goods,orderId.isEmpty());
            String trackingId=detail!=null?detail.id:orderId;
            main.post(()->{
                if(!valid(number))return;
                String state=detail==null?"":detail.status;
                if(state.matches("[1345]")){
                    if("3".equals(state))host.washPaid(goods,field("title"),trackingId);
                    finish("3".equals(state)?"正在核对设备状态，请以机器显示为准。":"订单已关闭或退款，请在胖乖核对。");return;
                }
                boolean synced=pending.getBoolean("synced",false);
                if(result.optBoolean("paid") || "2".equals(state) || synced){
                    boolean trigger=!synced && !"2".equals(state);
                    if(trigger)pending.edit().putBoolean("synced",true).apply();
                    message("已确认付款，正在同步设备…");
                    new Thread(()->{
                        boolean ok=!trigger || PgWash.syncPaid(number,channel);
                        main.post(()->{
                            if(!valid(number))return;
                            host.washPaid(goods,field("title"),trackingId);
                            finish(ok?"已确认付款，请以设备运行状态为准。":"已付款，设备同步未确认，请在胖乖核对，勿重复付款。");
                        });
                    },"wash-sync").start();
                    return;
                }
                if(channel!=0 && attempt<DELAYS.length){
                    message("等待支付结果（"+(attempt+1)+"/"+DELAYS.length+"），请勿重复付款。");
                    main.postDelayed(()->verify(number,channel,attempt+1),DELAYS[attempt]);
                    return;
                }
                busy=false;
                if("0".equals(state) && result.optBoolean("ok") && result.optBoolean("known"))
                    restoreChoice("平台显示未支付。如已扣款，请先核对订单，勿重复付款。");
                else message("暂未确认到账，订单已保留，请稍后查结果。");
            });
        },"wash-verify").start();
    }
    private void finish(String text){
        busy=false;
        pending.edit().clear().apply();
        message(text);
        Toast.makeText(host,text,Toast.LENGTH_LONG).show();
    }
}
