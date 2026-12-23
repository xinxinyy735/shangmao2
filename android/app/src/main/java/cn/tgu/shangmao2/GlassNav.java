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
 * 底部液态玻璃 dock：半透明圆角胶囊 + 4 个「图标 + 文字」，
 * 选中项有一块玻璃指示胶囊，切换时用动画滑过去（带一点回弹的缓动）。
 * 全部 Canvas 绘制。
 */
final class GlassNav extends View {

    interface Listener { void onSelect(int index); }

    private static final String[] LABELS = {"首页", "日程", "学习", "我的"};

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
        iconSize = Ui.dpf(c, 19);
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
        if (w > 0) {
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
        return Math.max(0,itemW()-Ui.dpf(getContext(),6));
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

        float radius = rect.height()/2;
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
            float ir = ind.height()/2;
            paint.setShader(new LinearGradient(0, ind.top, 0, ind.bottom,
                    dark ? 0xff183860 : 0xffe2edfc, dark ? 0xff102949 : 0xffd2e5fa, Shader.TileMode.CLAMP));
            paint.setShadowLayer(Ui.dpf(getContext(), 3), 0, Ui.dpf(getContext(), 1.5f), 0x382F6BDD);
            canvas.drawRoundRect(ind, ir, ir, paint);
            paint.setShader(null);
            paint.clearShadowLayer();
            stroke.setColor(dark ? 0x26FFFFFF : 0x14FFFFFF);
            canvas.drawRoundRect(ind, ir, ir, stroke);
        }

        for (int i = 0; i < LABELS.length; i++) {
            boolean on = i == selected;
            int color = on ? (dark ? 0xffb4d4ff : Ui.BLUE) : Ui.sub(getContext());
            float cx = pad + itemW() * (i + 0.5f);

            textPaint.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            textPaint.setTextSize(textSize);
            textPaint.setColor(color);
            textPaint.setTextAlign(Paint.Align.CENTER);
            drawIcon(canvas,i,cx,cy-Ui.dpf(getContext(),8),color);
            canvas.drawText(LABELS[i],cx,cy+Ui.dpf(getContext(),18),textPaint);
        }
    }

    private void drawIcon(Canvas canvas, int index, float cx, float cy, int color) {
        stroke.setColor(color);
        paint.setColor(color);
        float s = iconSize / 2f;

        switch (index) {
            case 0:
                android.graphics.Path house = new android.graphics.Path();
                house.moveTo(cx-s,cy); house.lineTo(cx,cy-s); house.lineTo(cx+s,cy);
                house.lineTo(cx+s*.74f,cy); house.lineTo(cx+s*.74f,cy+s*.84f);
                house.lineTo(cx+s*.22f,cy+s*.84f); house.lineTo(cx+s*.22f,cy+s*.2f);
                house.lineTo(cx-s*.22f,cy+s*.2f); house.lineTo(cx-s*.22f,cy+s*.84f);
                house.lineTo(cx-s*.74f,cy+s*.84f); house.lineTo(cx-s*.74f,cy);house.close();
                canvas.drawPath(house,stroke);
                break;
            case 1: // 日历
                rect.set(cx - s, cy - s * 0.86f, cx + s, cy + s * 0.86f);
                canvas.drawRoundRect(rect, s * 0.3f, s * 0.3f, stroke);
                canvas.drawLine(cx - s, cy - s * 0.25f, cx + s, cy - s * 0.25f, stroke);
                canvas.drawLine(cx - s * 0.45f, cy - s * 1.1f, cx - s * 0.45f, cy - s * 0.6f, stroke);
                canvas.drawLine(cx + s * 0.45f, cy - s * 1.1f, cx + s * 0.45f, cy - s * 0.6f, stroke);
                break;
            case 2:
                android.graphics.Path hat = new android.graphics.Path();
                hat.moveTo(cx-s,cy-s*.25f); hat.lineTo(cx,cy-s*.86f);
                hat.lineTo(cx+s,cy-s*.25f); hat.lineTo(cx,cy+s*.34f);hat.close();
                canvas.drawPath(hat,stroke);
                canvas.drawLine(cx+s,cy-s*.25f,cx+s,cy+s*.6f,stroke);
                canvas.drawArc(new RectF(cx-s*.62f,cy,cx+s*.62f,cy+s*.82f),0,180,false,stroke);
                break;
            case 3:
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
