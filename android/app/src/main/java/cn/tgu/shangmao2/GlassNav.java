package cn.tgu.shangmao2;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/**
 * 底部液态玻璃 dock：半透明圆角胶囊 + 5 个「图标 + 文字」，
 * 选中项有一块玻璃指示胶囊，切换时用动画滑过去（带一点回弹的缓动）。
 * 全部 Canvas 绘制。
 */
final class GlassNav extends View {

    interface Listener { void onSelect(int index); }

    private static final String[] LABELS = {"课程", "日程", "学习", "生活", "我的"};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final RectF ind = new RectF();

    private int selected = 0;
    private float animX = -1f;
    private float animW = 0f;
    private ValueAnimator anim;

    private Listener listener;

    private final float barH, iconSize;

    GlassNav(Context c) {
        super(c);
        barH = Ui.dpf(c, 60);
        iconSize = Ui.dpf(c, 22);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Ui.dpf(c, 1.7f));
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTypeface(Typeface.DEFAULT);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
    }

    void setListener(Listener l) { listener = l; }

    void setSelected(int i) {
        if (i < 0 || i >= LABELS.length) return;
        if (i == selected) { invalidate(); return; }
        selected = i;
        animateIndicator(true);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        setMeasuredDimension(MeasureSpec.getSize(wSpec), (int) barH + Ui.dp(getContext(), 16));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && animX < 0) {
            animX = cxOf(selected);
            animW = indWidth();
        }
    }

    private float itemW() {
        int w = getWidth();
        if (w <= 0) return 0;
        return (w - 2 * Ui.dpf(getContext(), 10)) / (float) LABELS.length;
    }

    private float cxOf(int i) {
        return Ui.dpf(getContext(), 10) + itemW() * (i + 0.5f);
    }

    private float indWidth() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(Ui.dpf(getContext(), 12.5f));
        return iconSize + Ui.dpf(getContext(), 5) + p.measureText(LABELS[selected]) + Ui.dpf(getContext(), 18);
    }

    private void animateIndicator(boolean animate) {
        if (itemW() <= 0) {
            post(new Runnable() {
                public void run() { animateIndicator(false); }
            });
            return;
        }
        float tx = cxOf(selected), tw = indWidth();
        if (!animate || animX < 0) {
            animX = tx; animW = tw;
            invalidate();
            return;
        }
        if (anim != null) anim.cancel();
        final float sx = animX, sw = animW;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(420);
        anim.setInterpolator(new android.view.animation.PathInterpolator(0.22f, 1.28f, 0.36f, 1f));
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            public void onAnimationUpdate(ValueAnimator a) {
                float t = a.getAnimatedFraction();
                // 轻微的 ease-out 回弹：t→ 1 - (1-t)^3
                float e = 1f - (float) Math.pow(1f - t, 3);
                animX = sx + (tx - sx) * e;
                animW = sw + (tw - sw) * e;
                invalidate();
            }
        });
        anim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        boolean dark = Ui.dark(getContext());
        float pad = Ui.dpf(getContext(), 10);
        float top = Ui.dpf(getContext(), 6);
        rect.set(pad, top, getWidth() - pad, getHeight() - Ui.dpf(getContext(), 6));

        float radius = Ui.dpf(getContext(), 26);
        // 玻璃底：上亮下暗的渐变 + 细描边
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom,
                dark ? 0xE624242C : 0xF7FFFFFF, dark ? 0xB0181820 : 0xE6F4F6FA, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setShader(null);
        stroke.setColor(dark ? 0x26FFFFFF : 0x12000000);
        canvas.drawRoundRect(rect, radius, radius, stroke);

        float gap = Ui.dpf(getContext(), 5);
        float textSize = Ui.dpf(getContext(), 11.5f);
        float cy = rect.centerY();

        // 选中指示胶囊（带滑动动画）：1.0 的白色渐变 + 阴影
        if (animX > 0 && animW > 0) {
            ind.set(animX - animW / 2f, top + Ui.dpf(getContext(), 5),
                    animX + animW / 2f, rect.bottom - Ui.dpf(getContext(), 5));
            float ir = Ui.dpf(getContext(), 20);
            paint.setShader(new LinearGradient(0, ind.top, 0, ind.bottom,
                    dark ? 0x40FFFFFF : 0xFAFFFFFF, dark ? 0x14FFFFFF : 0x9EFFFFFF, Shader.TileMode.CLAMP));
            paint.setShadowLayer(Ui.dpf(getContext(), 3), 0, Ui.dpf(getContext(), 1.5f), 0x382F6BDD);
            canvas.drawRoundRect(ind, ir, ir, paint);
            paint.setShader(null);
            paint.clearShadowLayer();
            stroke.setColor(dark ? 0x26FFFFFF : 0x14FFFFFF);
            canvas.drawRoundRect(ind, ir, ir, stroke);
        }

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
            case 2: // 书（学习）
                rect.set(cx - s * 0.86f, cy - s * 0.9f, cx + s * 0.86f, cy + s * 0.9f);
                canvas.drawRoundRect(rect, s * 0.2f, s * 0.2f, stroke);
                canvas.drawLine(cx, cy - s * 0.9f, cx, cy + s * 0.9f, stroke);
                canvas.drawLine(cx - s * 0.55f, cy - s * 0.35f, cx - s * 0.2f, cy - s * 0.35f, stroke);
                canvas.drawLine(cx + s * 0.2f, cy - s * 0.35f, cx + s * 0.55f, cy - s * 0.35f, stroke);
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
            float w = itemW();
            if (w > 0) {
                int idx = (int) Math.floor((e.getX() - Ui.dpf(getContext(), 10)) / w);
                if (idx >= 0 && idx < LABELS.length) {
                    setSelected(idx);
                    if (listener != null) listener.onSelect(idx);
                }
            }
        }
        return true;
    }
}
