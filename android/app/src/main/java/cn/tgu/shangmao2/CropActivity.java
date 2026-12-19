package cn.tgu.shangmao2;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 选完图片后的「放大/缩小/拖动」裁剪页。
 *
 * 中间一个方形取景框，用户双指缩放、单指拖动，框里看到什么就存什么（圆形显示由界面裁掉）。
 * 确认后把结果存进 LogoStore，返回 RESULT_OK，主界面重载。
 */
public class CropActivity extends Activity {

    private static final int OUT = 512;      // 输出边长
    private static final int LOAD_MAX = 1280; // 读入上限，省内存

    private ImageView view;
    private Bitmap src;
    private final Matrix matrix = new Matrix();
    private ScaleGestureDetector scaleDetector;
    private float lastX, lastY;
    private int draggingId = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setResult(RESULT_CANCELED);
        Uri uri = getIntent() == null ? null : getIntent().getData();
        if (uri == null) { finish(); return; }

        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            getContentResolver().openInputStream(uri).close();
            java.io.InputStream in0 = getContentResolver().openInputStream(uri);
            BitmapFactory.decodeStream(in0, null, o);
            in0.close();
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > LOAD_MAX) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            java.io.InputStream in = getContentResolver().openInputStream(uri);
            src = BitmapFactory.decodeStream(in, null, o2);
            in.close();
        } catch (Throwable t) {
            src = null;
        }
        if (src == null) {
            Toast.makeText(this, "这张图读不了，换一张试试", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#101014"));

        // 取景框：正方形，居中，四周留一点边
        view = new ImageView(this);
        view.setScaleType(ImageView.ScaleType.MATRIX);
        view.setImageBitmap(src);
        FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        root.addView(view, vlp);

        // 中间方形遮罩（圆形取景区，外面压暗）
        MaskView mask = new MaskView(this);
        root.addView(mask, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 顶部提示
        TextView tip = new TextView(this);
        tip.setText("双指缩放 · 拖动调整位置");
        tip.setTextColor(Color.WHITE);
        tip.setTextSize(13);
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(0, dp(14), 0, dp(14));
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP;
        root.addView(tip, tlp);

        // 底部按钮
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(16), dp(10), dp(16), dp(24));
        TextView cancel = new TextView(this);
        cancel.setText("取消");
        cancel.setTextColor(Color.WHITE);
        cancel.setTextSize(16);
        cancel.setGravity(Gravity.CENTER);
        GradientDrawable cb = new GradientDrawable();
        cb.setColor(Color.parseColor("#2A2A33"));
        cb.setCornerRadius(dp(14));
        cancel.setBackground(cb);
        cancel.setPadding(0, dp(14), 0, dp(14));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { finish(); }
        });
        TextView ok = new TextView(this);
        ok.setText("确定");
        ok.setTextColor(Color.WHITE);
        ok.setTextSize(16);
        ok.setGravity(Gravity.CENTER);
        GradientDrawable ob = new GradientDrawable();
        ob.setColor(Color.parseColor("#2C5BD6"));
        ob.setCornerRadius(dp(14));
        ok.setBackground(ob);
        ok.setPadding(0, dp(14), 0, dp(14));
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { saveAndFinish(); }
        });
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half.rightMargin = dp(10);
        bar.addView(cancel, half);
        bar.addView(ok, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.BOTTOM;
        root.addView(bar, blp);

        setContentView(root);

        scaleDetector = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                float f = d.getScaleFactor();
                f = Math.max(0.5f, Math.min(1.6f, f));
                matrix.postScale(f, f, d.getFocusX(), d.getFocusY());
                clamp();
                view.setImageMatrix(matrix);
                return true;
            }
        });

        view.post(new Runnable() {
            @Override
            public void run() { centerFit(); }
        });
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                scaleDetector.onTouchEvent(e);
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        draggingId = e.getPointerId(0);
                        lastX = e.getX();
                        lastY = e.getY();
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (e.getPointerCount() == 1 && draggingId == e.getPointerId(0)) {
                            float x = e.getX(), y = e.getY();
                            matrix.postTranslate(x - lastX, y - lastY);
                            lastX = x;
                            lastY = y;
                            clamp();
                            view.setImageMatrix(matrix);
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        draggingId = -1;
                        break;
                }
                return true;
            }
        });
    }

    /** 初始：短边填满取景框并居中 */
    private void centerFit() {
        if (view.getWidth() == 0 || src == null) return;
        RectF box = frame();
        float s = Math.max(box.width() / src.getWidth(), box.height() / src.getHeight());
        matrix.reset();
        matrix.postScale(s, s);
        matrix.postTranslate(box.centerX() - src.getWidth() * s / 2f,
                box.centerY() - src.getHeight() * s / 2f);
        clamp();
        view.setImageMatrix(matrix);
    }

    private RectF frame() {
        float w = view.getWidth(), h = view.getHeight();
        float side = Math.min(w, h) * 0.78f;
        float cx = w / 2f, cy = h * 0.46f;
        return new RectF(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f);
    }

    /** 别让图跑出取景框（留边就拉回来） */
    private void clamp() {
        if (src == null) return;
        RectF box = frame();
        float[] v = new float[9];
        matrix.getValues(v);
        float tx = v[Matrix.MTRANS_X], ty = v[Matrix.MTRANS_Y];
        float sw = src.getWidth() * v[Matrix.MSCALE_X], sh = src.getHeight() * v[Matrix.MSCALE_Y];
        float dx = 0, dy = 0;
        if (sw < box.width()) dx = box.centerX() - (tx + sw / 2f);
        else {
            if (tx > box.left) dx = box.left - tx;
            if (tx + sw < box.right) dx = box.right - (tx + sw);
        }
        if (sh < box.height()) dy = box.centerY() - (ty + sh / 2f);
        else {
            if (ty > box.top) dy = box.top - ty;
            if (ty + sh < box.bottom) dy = box.bottom - (ty + sh);
        }
        if (dx != 0 || dy != 0) matrix.postTranslate(dx, dy);
    }

    private void saveAndFinish() {
        try {
            RectF box = frame();
            float[] v = new float[9];
            matrix.getValues(v);
            float scale = v[Matrix.MSCALE_X];
            float left = (box.left - v[Matrix.MTRANS_X]) / scale;
            float top = (box.top - v[Matrix.MTRANS_Y]) / scale;
            float side = box.width() / scale;
            left = Math.max(0, Math.min(left, src.getWidth() - 1));
            top = Math.max(0, Math.min(top, src.getHeight() - 1));
            int w = (int) Math.min(side, src.getWidth() - left);
            int h = (int) Math.min(side, src.getHeight() - top);
            if (w < 8 || h < 8) { finish(); return; }
            Bitmap cut = Bitmap.createBitmap(src, (int) left, (int) top, w, h);
            Bitmap out = Bitmap.createScaledBitmap(cut, OUT, OUT, true);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.PNG, 95, bos);
            java.io.InputStream in = new java.io.ByteArrayInputStream(bos.toByteArray());
            boolean ok = LogoStore.save(this, in);
            if (ok) {
                setResult(RESULT_OK);
                Toast.makeText(this, "Logo 已更新", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "保存失败，再试一次", Toast.LENGTH_SHORT).show();
            }
            finish();
        } catch (Throwable t) {
            Toast.makeText(this, "裁剪失败：" + t, Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    /** 取景框压暗遮罩 */
    private static final class MaskView extends View {
        private final Paint dark = new Paint();
        private final Paint clear = new Paint();
        private final Paint ring = new Paint();

        MaskView(android.content.Context c) {
            super(c);
            dark.setColor(0xAA000000);
            clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(3f);
            ring.setColor(0xFFFFFFFF);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float side = Math.min(w, h) * 0.78f;
            float cx = w / 2f, cy = h * 0.46f;
            RectF box = new RectF(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f);

            canvas.saveLayer(0, 0, w, h, null);
            canvas.drawRect(0, 0, w, h, dark);
            Paint p = new Paint();
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            canvas.drawRoundRect(box, 20f, 20f, p);
            canvas.restore();
            canvas.drawRoundRect(box, 20f, 20f, ring);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
