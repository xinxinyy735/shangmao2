package cn.tgu.shangmao2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

final class CampusBadge extends View {
    private final String key;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    CampusBadge(Context context, String key) {
        super(context);
        this.key=key;
        int shade=Ui.dark(context)?0xffaad2ff:Ui.BLUE;
        ink.setColor(shade);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(1.8f);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        setBackground(Ui.round(context,Ui.dark(context)?0xff162b47:0xffe6effb,10));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    @Override protected void onMeasure(int w,int h){
        int size=Ui.dp(getContext(),34);
        setMeasuredDimension(resolveSize(size,w),resolveSize(size,h));
    }
    private void line(Canvas c,float... v) {
        Path p=new Path();p.moveTo(v[0],v[1]);
        for(int i=2;i<v.length;i+=2)p.lineTo(v[i],v[i+1]);
        c.drawPath(p,ink);
    }
    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        c.scale(getWidth()/36f,getHeight()/36f);
        c.translate(6,6);
        switch(key) {
            case "🏅": case "🎓":
                line(c,1,9,12,3,23,9,12,15,1,9);
                line(c,5,12,5,17,12,21,19,17,19,12);line(c,23,9,23,16);break;
            case "🗓":
                c.drawRoundRect(3,5,21,21,3,3,ink);line(c,3,10,21,10);
                line(c,8,3,8,7);line(c,16,3,16,7);break;
            case "💳":
                c.drawRoundRect(2,5,22,19,3,3,ink);line(c,2,10,22,10);line(c,6,15,11,15);break;
            case "💧":
                c.drawRoundRect(4,2,20,22,3,3,ink);line(c,8,5,10,5);
                c.drawCircle(12,14,5,ink);line(c,7,14,11,13,16,15);break;
            case "📦":
                line(c,2,7,12,2,22,7,22,17,12,22,2,17,2,7,12,12,22,7);
                line(c,12,12,12,22);line(c,7,5,17,10);break;
            case "📚":
                line(c,12,6,3,4,3,18,12,20,21,18,21,4,12,6,12,20);break;
            case "📊": case "📈":
                line(c,3,3,3,21,21,21);line(c,7,16,7,12);line(c,12,16,12,7);line(c,17,16,17,10);break;
            case "🎧":
                c.drawArc(3,3,21,21,180,180,false,ink);
                c.drawRoundRect(3,12,8,20,2,2,ink);c.drawRoundRect(16,12,21,20,2,2,ink);break;
            case "🧹":case "🚿":
                line(c,12,2,15,9,22,12,15,15,12,22,9,15,2,12,9,9,12,2);break;
            case "🔄":
                c.drawArc(3,3,21,21,25,145,false,ink);c.drawArc(3,3,21,21,205,145,false,ink);
                line(c,3,19,3,13,9,13);line(c,21,5,21,11,15,11);break;
            case "⚙️":
                c.drawCircle(12,12,7,ink);c.drawCircle(12,12,3,ink);
                for(int i=0;i<8;i++){line(c,12,2,12,5);c.rotate(45,12,12);}break;
            case "✏️": case "📝":case "🔧":
                line(c,3,21,4,16,17,3,21,7,8,20,3,21);line(c,14,6,18,10);break;
            case "🖼️":case "📁":
                c.drawRoundRect(3,4,21,20,3,3,ink);line(c,4,17,10,11,14,15,18,11,21,14);
                c.drawCircle(15,8,1,ink);break;
            case "⬆️":line(c,5,11,12,4,19,11);line(c,12,4,12,19);break;
            case "ℹ️":c.drawCircle(12,12,9,ink);line(c,12,11,12,16);line(c,12,7,12,7.5f);break;
            case "🔋":c.drawRoundRect(2,6,20,18,2,2,ink);line(c,23,10,23,14);line(c,6,12,15,12);break;
            case "🐞":line(c,3,4,21,4,21,17,11,17,5,21,5,17,3,17,3,4);line(c,8,10,16,10);break;
            default: c.drawCircle(12,12,9,ink);line(c,8,12,11,15,16,9);
        }
    }
}
