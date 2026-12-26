package cn.tgu.shangmao2;

import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.view.*;
import android.widget.*;

final class CxPanel extends LinearLayout {
    static final String[] NAMES={"刷课","通知","作业","考试","签到"};
    static final String[] SECTIONS={"章节与任务点","通知中心","课程作业","考试安排","课堂签到"};
    static final int[] COLORS={0xff2678d9,0xffe58918,0xff7058d2,0xffde4f7a,0xff0b998e};
    static final String[] HELP={
        "选择课程和学习项目，点「开始刷课」进入章节。",
        "在学习通通知中心查看消息。",
        "选择课程查看作业列表和提交情况。",
        "选择课程查看考试安排。仅在允许使用 AI 时提问。",
        "选择课程后进入课堂活动，按老师要求本人签到。"
    };
    CxPanel(Context c){
        super(c);
        setOrientation(VERTICAL);
        setBackground(Ui.round(c,Ui.cardColor(c),20));
        setPadding(Ui.dp(c,12),Ui.dp(c,10),Ui.dp(c,12),Ui.dp(c,15));
        LinearLayout row=Ui.row(c);
        TextView title=Ui.text(c,19,Ui.text(c),true);
        title.setText("学习通");
        title.setPadding(Ui.dp(c,5),0,0,0);
        row.addView(title,Ui.lp(0,-2,1));
        TextView setup=Ui.text(c,14,Ui.BLUE,true);
        setup.setText("AI 设置  ›");
        setup.setGravity(Gravity.CENTER);
        setup.setOnClickListener(v->StudyAIActivity.settings(c));
        row.addView(setup,Ui.lp(Ui.dp(c,82),Ui.dp(c,44)));
        addView(row);
        LinearLayout menu=Ui.row(c);
        for(int i=0;i<NAMES.length;i++){
            final int item=i;
            LinearLayout column=Ui.col(c);
            column.setGravity(Gravity.CENTER_HORIZONTAL);
            column.addView(new Symbol(c,i),Ui.lp(Ui.dp(c,42),Ui.dp(c,42)));
            TextView label=Ui.text(c,14,Ui.text(c),true);
            label.setText(NAMES[i]);
            label.setGravity(Gravity.CENTER);
            column.addView(label,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(c,8),0,0));
            column.setOnClickListener(v->c.startActivity(new Intent(c,CxStudyActivity.class).putExtra("module",item)));
            menu.addView(column,Ui.lp(0,-2,1));
        }
        addView(menu,Ui.margin(Ui.lp(-1,-2),0,Ui.dp(c,8),0,0));
    }

    static final class Symbol extends View {
        private final int module;
        private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        Symbol(Context c,int module){
            super(c);this.module=module;
            int color=COLORS[module];
            setBackground(Ui.round(c,(color&0xffffff)|(Ui.dark(c)?0x40000000:0x1c000000),13));
            pen.setStrokeWidth(2);
            pen.setStrokeJoin(Paint.Join.ROUND);pen.setStrokeCap(Paint.Cap.ROUND);
            pen.setColor(Ui.dark(c)?Color.rgb((Color.red(color)+255)/2,(Color.green(color)+255)/2,(Color.blue(color)+255)/2):color);
        }
        private void path(Canvas c,float... coords){
            Path shape=new Path();
            shape.moveTo(coords[0],coords[1]);
            for(int i=2;i<coords.length;i+=2)shape.lineTo(coords[i],coords[i+1]);
            c.drawPath(shape,pen);
        }
        @Override protected void onDraw(Canvas c){
            c.scale(getWidth()/40f,getHeight()/40f);
            pen.setStyle(Paint.Style.STROKE);
            switch(module){
                case 0:
                    c.drawRoundRect(9,12,31,28,4,4,pen);
                    pen.setStyle(Paint.Style.FILL);path(c,18,16,24,20,18,24,18,16);break;
                case 1:
                    path(c,12,26,28,26,26,22,26,17,25,14,22,12,18,12,15,14,14,17,14,22,12,26);
                    path(c,19,29,21,29);path(c,20,10,20,12);break;
                case 2:
                    c.drawRoundRect(12,10,28,30,3,3,pen);path(c,16,16,24,16);path(c,16,20,24,20);path(c,16,24,20,24);break;
                case 3:
                    path(c,11,28,12,23,25,10,30,15,17,28,11,28);path(c,22,13,27,18);path(c,21,29,30,29);break;
                case 4:
                    c.drawCircle(20,20,10,pen);path(c,15,20,19,24,25,17);break;
            }
        }
    }
}