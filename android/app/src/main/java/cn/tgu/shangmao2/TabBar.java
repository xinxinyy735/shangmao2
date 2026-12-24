package cn.tgu.shangmao2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;

/** Each destination has its own focusable target. Order matches RootView.tabs. */
final class TabBar extends LinearLayout {
    interface Listener { void onSelect(int index); }
    private static final String[] LABELS = {"首页", "课表", "学习", "服务", "我的"};
    private final Paint separator = new Paint();

    TabBar(Context context, Listener listener) {
        super(context);
        setOrientation(HORIZONTAL);
        setBaselineAligned(false);
        setWillNotDraw(false);
        boolean dark = Ui.dark(context);
        setBackgroundColor(dark ? 0xff171719 : 0xfffafafd);
        separator.setColor(dark ? 0xff38383a : 0xffd7d7dc);
        for (int i = 0; i < LABELS.length; i++) {
            final int index = i;
            Item item = new Item(context, index);
            item.setOnClickListener(v -> listener.onSelect(index));
            addView(item, Ui.lp(0, Ui.dp(context, 51), 1));
        }
    }

    void select(int index) {
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).setSelected(i == index);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawRect(0, 0, getWidth(), 1, separator);
    }

    private static final class Item extends View {
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shape = new Path();
        private final int index, active, inactive;
        private final float unit, textSize;

        Item(Context context, int index) {
            super(context);
            this.index = index;
            boolean dark = Ui.dark(context);
            active = dark ? 0xff0a84ff : 0xff007aff;
            inactive = dark ? 0xff99999e : 0xff8e8e93;
            unit = Ui.dpf(context, 1);
            textSize = Math.min(12 * unit, 10.5f * getResources().getDisplayMetrics().scaledDensity);
            ink.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setTextSize(textSize);
            setFocusable(true);
            setContentDescription(LABELS[index]);
        }

        @Override public CharSequence getAccessibilityClassName() {
            return android.widget.Button.class.getName();
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            if (isFocused()) {
                ink.setColor(0x22007aff);
                canvas.drawRoundRect(2*unit, 2*unit, getWidth()-2*unit, getHeight()-2*unit, 8*unit, 8*unit, ink);
            }
            ink.setColor(isSelected() ? active : inactive);
            if (isPressed()) ink.setAlpha(145);
            canvas.save();
            canvas.translate(cx, 18 * unit);
            canvas.scale(unit, unit);
            drawIcon(canvas);
            canvas.restore();
            canvas.drawText(LABELS[index], cx, 41 * unit - (ink.ascent()+ink.descent())/2, ink);
        }

        private void drawIcon(Canvas canvas) {
            shape.rewind();
            switch (index) {
                case 0:
                    shape.moveTo(-13, -1);
                    shape.lineTo(-1, -11.5f);
                    shape.quadTo(0, -12.5f, 1, -11.5f);
                    shape.lineTo(6, -7);
                    shape.lineTo(6, -10);
                    shape.lineTo(9, -10);
                    shape.lineTo(9, -4.5f);
                    shape.lineTo(13, -1);
                    shape.quadTo(14, 1.5f, 11, 1);
                    shape.lineTo(10, 0);
                    shape.lineTo(10, 9);
                    shape.quadTo(10, 11, 8, 11);
                    shape.lineTo(3, 11);
                    shape.lineTo(3, 4);
                    shape.quadTo(3, 3, 2, 3);
                    shape.lineTo(-2, 3);
                    shape.quadTo(-3, 3, -3, 4);
                    shape.lineTo(-3, 11);
                    shape.lineTo(-8, 11);
                    shape.quadTo(-10, 11, -10, 9);
                    shape.lineTo(-10, 0);
                    shape.lineTo(-11, 1);
                    shape.quadTo(-14, 1.5f, -13, -1);
                    canvas.drawPath(shape, ink);
                    break;
                case 1:
                    shape.setFillType(Path.FillType.EVEN_ODD);
                    shape.addRoundRect(-11.5f, -10, 11.5f, 11, 3, 3, Path.Direction.CW);
                    shape.addRoundRect(-9.5f, -4, 9.5f, 9, 1, 1, Path.Direction.CW);
                    canvas.drawPath(shape, ink);
                    for (int x = -6; x <= 6; x += 4)
                        for (int y = -1; y <= 7; y += 4)
                            if ((y != -1 || x >= 2) && (y != 7 || x < 6))
                                canvas.drawCircle(x, y - .4f, 1.22f, ink);
                    break;
                case 2:
                    shape.moveTo(-15, -4);
                    shape.lineTo(0, -11);
                    shape.lineTo(15, -4);
                    shape.lineTo(0, 3);
                    shape.close();
                    shape.moveTo(-9, 1);
                    shape.lineTo(0, 5.2f);
                    shape.lineTo(9, 1);
                    shape.lineTo(9, 7);
                    shape.quadTo(0, 13, -9, 7);
                    shape.close();
                    canvas.drawPath(shape, ink);
                    canvas.drawRoundRect(-12.8f, -4, -11, 7, 1, 1, ink);
                    canvas.drawCircle(-11.9f, 7, 1.7f, ink);
                    break;
                case 3:
                    for (int x = -11; x <= 1; x += 12)
                        for (int y = -11; y <= 1; y += 12)
                            canvas.drawRoundRect(x, y, x+10, y+10, 2.4f, 2.4f, ink);
                    break;
                case 4:
                    canvas.drawOval(-5.5f, -11.5f, 5.5f, .5f, ink);
                    shape.moveTo(-10.5f, 9);
                    shape.cubicTo(-10.5f, 0, 10.5f, 0, 10.5f, 9);
                    shape.quadTo(10.5f, 11, 8, 11);
                    shape.lineTo(-8, 11);
                    shape.quadTo(-10.5f, 11, -10.5f, 9);
                    canvas.drawPath(shape, ink);
                    break;
            }
        }
    }
}
