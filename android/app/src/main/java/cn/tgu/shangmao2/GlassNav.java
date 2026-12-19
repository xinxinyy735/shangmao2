package cn.tgu.shangmao2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * 底部液态玻璃导航条：一条半透明圆角胶囊，5 个「图标 + 文字」，
 * 选中项蓝色，指示块跟着滑动。全部 Canvas 绘制（对齐参考仓库的底部栏）。
 */
final class GlassNav extends View {

    interface Listener { void onSelect(int index); }

    private static final String[] LABELS = {"课程", "学习", "宿舍", "生活", "我的"};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    private int selected = 0;
    private float indX, indW;
    private boolean animate = true;
    private Listener listener;

    private final float barH, iconSize;

    GlassNav(Context c) {
        super(c);
        barH = Ui.dpf(c, 60);
        iconSize = Ui.dpf(c, 19);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Ui.dpf(c, 1.7f));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTypeface(Typeface.DEFAULT);
    }

    void setListener(Listener l) { listener = l; }

    void setSelected(int i) {
        if (i == selected) return;
        selected = i;
        invalidate();
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(MeasureSpec.getSize(wSpec), (int) barH + Ui.dp(getContext(), 16));
    }

    private float itemW() { return (getWidth() - 2 * Ui.dpf(getContext(), 10)) / (float) LABELS.length; }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        boolean dark = Ui.dark(getContext());
        float pad = Ui.dpf(getContext(), 10);
        float top = Ui.dpf(getContext(), 6);
        rect.set(pad, top, getWidth() - pad, getHeight() - Ui.dpf(getContext(), 6));

        // 玻璃底
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(dark ? 0xCC22222A : 0xF2FFFFFF);
        canvas.drawRoundRect(rect, Ui.dpf(getContext(), 26), Ui.dpf(getContext(), 26), paint);
        stroke.setColor(dark ? 0x22FFFFFF : 0x14000000);
        canvas.drawRoundRect(rect, Ui.dpf(getContext(), 26), Ui.dpf(getContext(), 26), stroke);

        // 每一项都按「图标 + 文字」整体居中，避免最后一个被裁掉
        float gap = Ui.dpf(getContext(), 5);
        float textSize = Ui.dpf(getContext(), 12.5f);
        float cy = rect.centerY();

        for (int i = 0; i < LABELS.length; i++) {
            boolean on = i == selected;
            int color = on ? Ui.BLUE : Ui.sub(getContext());
            float cx = pad + itemW() * (i + 0.5f);

            textPaint.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            textPaint.setTextSize(textSize);
            textPaint.setColor(color);
            textPaint.setTextAlign(Paint.Align.LEFT);
            float tw = textPaint.measureText(LABELS[i]);
            float total = iconSize + gap + tw;
            float x0 = cx - total / 2f;

            if (on) {
                paint.setColor(dark ? 0x26FFFFFF : 0x0F2F6BDD);
                float iw = total + Ui.dpf(getContext(), 18);
                RectF ind = new RectF(cx - iw / 2f, top + Ui.dpf(getContext(), 4),
                        cx + iw / 2f, rect.bottom - Ui.dpf(getContext(), 4));
                canvas.drawRoundRect(ind, Ui.dpf(getContext(), 16), Ui.dpf(getContext(), 16), paint);
            }

            drawIcon(canvas, i, x0 + iconSize / 2f, cy, color);
            canvas.drawText(LABELS[i], x0 + iconSize + gap,
                    cy + textSize * 0.36f, textPaint);
        }
    }

    /** 五个简单的线性图标（Path 手绘） */
    private void drawIcon(Canvas canvas, int index, float cx, float cy, int color) {
        stroke.setColor(color);
        paint.setColor(color);
        float s = iconSize / 2f;

        switch (index) {
            case 0: // 日历
                rect.set(cx - s, cy - s * 0.86f, cx + s, cy + s * 0.86f);
                canvas.drawRoundRect(rect, s * 0.3f, s * 0.3f, stroke);
                canvas.drawLine(cx - s, cy - s * 0.25f, cx + s, cy - s * 0.25f, stroke);
                canvas.drawLine(cx - s * 0.45f, cy - s * 1.1f, cx - s * 0.45f, cy - s * 0.6f, stroke);
                canvas.drawLine(cx + s * 0.45f, cy - s * 1.1f, cx + s * 0.45f, cy - s * 0.6f, stroke);
                break;
            case 1: // 时钟
                canvas.drawCircle(cx, cy, s * 0.92f, stroke);
                canvas.drawLine(cx, cy, cx, cy - s * 0.5f, stroke);
                canvas.drawLine(cx, cy, cx + s * 0.42f, cy + s * 0.2f, stroke);
                break;
            case 2: // 房子
                path.reset();
                path.moveTo(cx - s, cy + s * 0.15f);
                path.lineTo(cx, cy - s * 0.95f);
                path.lineTo(cx + s, cy + s * 0.15f);
                canvas.drawPath(path, stroke);
                path.reset();
                path.moveTo(cx - s * 0.62f, cy + s * 0.1f);
                path.lineTo(cx - s * 0.62f, cy + s * 0.95f);
                path.lineTo(cx + s * 0.62f, cy + s * 0.95f);
                path.lineTo(cx + s * 0.62f, cy + s * 0.1f);
                canvas.drawPath(path, stroke);
                break;
            case 3: // 购物袋
                rect.set(cx - s * 0.86f, cy - s * 0.55f, cx + s * 0.86f, cy + s);
                canvas.drawRoundRect(rect, s * 0.28f, s * 0.28f, stroke);
                rect.set(cx - s * 0.4f, cy - s * 1.05f, cx + s * 0.4f, cy - s * 0.2f);
                canvas.drawArc(rect, 180, 180, false, stroke);
                break;
            case 4: // 人
            default:
                canvas.drawCircle(cx, cy - s * 0.42f, s * 0.42f, stroke);
                rect.set(cx - s * 0.82f, cy + s * 0.1f, cx + s * 0.82f, cy + s * 1.5f);
                canvas.drawArc(rect, 180, 180, false, stroke);
                break;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            float pad = Ui.dpf(getContext(), 10);
            int idx = (int) Math.floor((e.getX() - pad) / itemW());
            if (idx >= 0 && idx < LABELS.length) {
                selected = idx;
                invalidate();
                if (listener != null) listener.onSelect(idx);
            }
        }
        return true;
    }
}
