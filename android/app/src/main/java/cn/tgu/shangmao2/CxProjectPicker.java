package cn.tgu.shangmao2;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class CxProjectPicker {
    static final String[] NAMES={"视频","章节测试","文档与课件","直播与回放","任务引擎","非任务点","未标明类型"};
    private static final int[] SYMBOLS={0,2,2,0,3,4,1};
    interface Confirm { void accept(boolean[] selection,boolean unfinished,boolean start); }
    private static final int FULL=-1, WRAP=-2;
    private final Activity host;
    private final boolean[] selected;
    private final TextView[] marks=new TextView[NAMES.length];
    private final TextView submit,preview,selectAll,summary;
    private final Dialog dialog;
    private int dp(int value){return Ui.dp(host,value);}

    static void show(Activity host,String title,boolean[] previous,boolean unfinished,Confirm confirm){
        new CxProjectPicker(host,title,previous,unfinished,confirm);
    }
    private CxProjectPicker(Activity screen,String title,boolean[] previous,boolean unfinished,Confirm confirm){
        host=screen;
        selected=previous.clone();
        dialog=new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout body=Ui.col(host);
        body.setBackground(Ui.round(host,Ui.cardColor(host),26));
        body.setPadding(dp(18),dp(12),dp(18),dp(16));
        View grip=new View(host);
        grip.setBackground(Ui.round(host,Ui.line(host),3));
        LinearLayout.LayoutParams gripSize=Ui.lp(dp(36),dp(5));
        gripSize.gravity=Gravity.CENTER_HORIZONTAL;
        body.addView(grip,gripSize);
        LinearLayout heading=Ui.row(host);
        TextView name=Ui.text(host,21,Ui.text(host),true);
        name.setText("选择学习项目");
        heading.addView(name,Ui.lp(0,WRAP,1));
        TextView cancel=Ui.text(host,14,Ui.sub(host),false);
        cancel.setGravity(Gravity.CENTER);
        cancel.setText("取消");
        cancel.setOnClickListener(v->dialog.dismiss());
        selectAll=Ui.text(host,14,Ui.dark(host)?0xff9ac6ff:Ui.BLUE,true);
        selectAll.setGravity(Gravity.CENTER);
        selectAll.setOnClickListener(v->{
            java.util.Arrays.fill(selected,!allSelected());
            refresh();
        });
        heading.addView(selectAll,Ui.lp(dp(52),dp(44)));
        heading.addView(cancel,Ui.lp(dp(48),dp(44)));
        body.addView(heading,Ui.margin(Ui.lp(FULL,WRAP),0,dp(8),0,0));
        TextView course=Ui.text(host,14,Ui.sub(host),false);
        course.setText(title);
        course.setMaxLines(2);
        course.setEllipsize(android.text.TextUtils.TruncateAt.END);
        body.addView(course,Ui.margin(Ui.lp(FULL,WRAP),0,0,0,dp(14)));
        LinearLayout rows=Ui.col(host);
        ScrollView scroll=new ScrollView(host);
        scroll.addView(rows);
        body.addView(scroll,Ui.lp(FULL,0,1));
        for(int i=0;i<NAMES.length;i++){
            final int index=i;
            LinearLayout row=Ui.row(host);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12),dp(8),dp(12),dp(8));
            row.addView(new CxPanel.Symbol(host,SYMBOLS[i]),Ui.lp(dp(32),dp(32)));
            TextView label=Ui.text(host,15,Ui.text(host),true);
            label.setText(NAMES[i]);
            row.addView(label,Ui.margin(Ui.lp(0,WRAP,1),dp(12),0,dp(6),0));
            marks[i]=Ui.text(host,15,Color.WHITE,true);
            marks[i].setGravity(Gravity.CENTER);
            row.addView(marks[i],Ui.lp(dp(22),dp(22)));
            row.setOnClickListener(v->{selected[index]=!selected[index];refresh();});
            rows.addView(row,Ui.margin(Ui.lp(FULL,WRAP),0,0,0,dp(6)));
        }
        android.widget.Switch only=new android.widget.Switch(host);
        only.setText("只看未完成和进度未知的章节");
        only.setTextSize(14);
        only.setTextColor(Ui.text(host));
        only.setChecked(unfinished);
        only.setMinHeight(dp(48));
        rows.addView(only,Ui.lp(FULL,WRAP));
        TextView hint=Ui.text(host,12,Ui.sub(host),false);
        hint.setText("优先打开未完成的章节。未标注类型的章节请选「未标明类型」。");
        rows.addView(hint,Ui.margin(Ui.lp(FULL,WRAP),0,dp(4),0,dp(8)));
        summary=Ui.text(host,13,Ui.sub(host),false);
        summary.setGravity(Gravity.CENTER);
        body.addView(summary,Ui.margin(Ui.lp(FULL,WRAP),0,dp(8),0,0));
        LinearLayout footer=Ui.row(host);
        preview=Ui.lifeAction(host,"查看章节",false);
        preview.setOnClickListener(v->{dialog.dismiss();confirm.accept(selected,only.isChecked(),false);});
        footer.addView(preview,Ui.lp(0,dp(48),1));
        submit=Ui.lifeAction(host,"开始刷课",true);
        submit.setOnClickListener(v->{dialog.dismiss();confirm.accept(selected,only.isChecked(),true);});
        footer.addView(submit,Ui.margin(Ui.lp(0,dp(48),1),dp(10),0,0,0));
        body.addView(footer,Ui.margin(Ui.lp(FULL,WRAP),0,dp(12),0,0));
        refresh();
        dialog.setContentView(body);
        Window w=dialog.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setGravity(Gravity.BOTTOM);
        w.setDimAmount(.38f);
        dialog.show();
        android.util.DisplayMetrics size=host.getResources().getDisplayMetrics();
        WindowManager.LayoutParams lp=w.getAttributes();
        lp.width=Math.min(size.widthPixels-dp(16),dp(520));
        lp.height=Math.min((int)(size.heightPixels*.88),dp(715));
        lp.y=dp(8);
        w.setAttributes(lp);
    }
    private boolean allSelected(){
        for(boolean item:selected)if(!item)return false;
        return true;
    }
    private void refresh(){
        int count=0;
        for(int i=0;i<selected.length;i++){
            boolean on=selected[i];
            if(on)count++;
            TextView mark=marks[i];
            View row=(View)mark.getParent();
            mark.setText(on?"✓":"");
            mark.setBackground(on?Ui.round(host,Ui.BLUE,11):Ui.roundStroke(host,0,11,Ui.sub(host),1));
            row.setSelected(on);
            row.setContentDescription(NAMES[i]+(on?"，已选":"，未选"));
            row.setBackground(on?Ui.roundStroke(host,Ui.dark(host)?0xff172e46:0xffeff6ff,15,0x452678d9,1)
                                :Ui.round(host,Ui.bg(host),15));
        }
        selectAll.setText(allSelected()?"清空":"全选");
        submit.setEnabled(count>0);
        submit.setAlpha(count>0?1f:.45f);
        preview.setEnabled(count>0);
        preview.setAlpha(count>0?1f:.45f);
        summary.setText(count>0?"已选 "+count+" 类学习项目":"请至少选择一项");
    }
}
