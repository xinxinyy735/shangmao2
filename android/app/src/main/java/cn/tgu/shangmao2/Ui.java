package cn.tgu.shangmao2;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 一套很小的原生 UI 工具：dp、圆角背景、文字样式、深浅色。 */
final class Ui {

    // 取自参考仓库 ui/theme/Colors.kt
    static final int BLUE = 0xFF174B8E;       // BrandGreen（深蓝绿）
    static final int RED = 0xFFD9534F;
    static final int GREEN = 0xFF2E7D5B;
    static final int AMBER = 0xFFC98A2B;
    static final int BRAND_SOFT_LIGHT = 0xFFE8EDF4;
    static final int BRAND_SOFT_DARK = 0xFF132C4F;

    private Ui() { }

    static boolean dark(Context c) {
        int mode = c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    static int bg(Context c) { return dark(c) ? 0xFF060608 : 0xFFF5F5F7; }
    static int cardColor(Context c) { return dark(c) ? 0xFF1C1C20 : 0xFFFFFFFF; }
    static int text(Context c) { return dark(c) ? 0xF5FFFFFF : 0xFF1D1D1F; }
    static int sub(Context c) { return dark(c) ? 0xFFAEBBD1 : 0xFF606B7D; }
    static int line(Context c) { return dark(c) ? 0x24FFFFFF : 0xFFE0E0E0; }

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static float dpf(Context c, float v) { return dp(c, v); }

    static GradientDrawable round(Context c, int color, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    static GradientDrawable roundStroke(Context c, int color, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable d = round(c, color, radiusDp);
        d.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return d;
    }

    static TextView text(Context c, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(color == BLUE && dark(c) ? 0xffaacfff : color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setIncludeFontPadding(false);
        return t;
    }

    static TextView lifeAction(Context c, String title, boolean primary) {
        int accent = dark(c) ? 0xffaacfff : BLUE;
        int soft = dark(c) ? BRAND_SOFT_DARK : BRAND_SOFT_LIGHT;
        TextView button = text(c, 15, primary ? Color.WHITE : accent, true);
        button.setText(title);
        button.setGravity(android.view.Gravity.CENTER);
        button.setBackground(round(c, primary ? BLUE : soft, 22));
        return button;
    }

    static LinearLayout lifeActions(Context c, String left, Runnable first, String right, Runnable second) {
        LinearLayout actions = row(c);
        TextView secondary = lifeAction(c, left, false);
        secondary.setOnClickListener(v -> first.run());
        actions.addView(secondary, lp(0, dp(c, 44), 1));
        TextView primary = lifeAction(c, right, true);
        primary.setOnClickListener(v -> second.run());
        actions.addView(primary, margin(lp(0, dp(c, 44), 1), dp(c, 10), 0, 0, 0));
        return actions;
    }

    // Nishi campus palette, MIT, see assets/Nishi-LICENSE.txt.
    static android.graphics.drawable.Drawable campusSurface(Context c, boolean banner) {
        boolean night=dark(c);
        return new android.graphics.drawable.Drawable() {
            final android.graphics.Paint fill=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            final android.graphics.RectF rect=new android.graphics.RectF();
            @Override protected void onBoundsChange(android.graphics.Rect bounds) {
                rect.set(bounds);
                if (bounds.isEmpty()) return;
                if (banner) {
                    fill.setShader(new android.graphics.LinearGradient(0,0,bounds.width(),0,
                            night?0xff25466f:0xffd8e8fc,night?0xff193455:0xffb9cff0,android.graphics.Shader.TileMode.CLAMP));
                } else {
                    fill.setShader(new android.graphics.LinearGradient(0,0,0,bounds.height()*(night?.42f:.46f),
                            night?0xff293c58:0xffeaf1fd,night?0xff111824:0xfff5f7fb,android.graphics.Shader.TileMode.CLAMP));
                }
            }
            @Override public void draw(android.graphics.Canvas canvas) {
                if (!banner) { canvas.drawRect(rect,fill); return; }
                float r=dp(c,24);
                canvas.drawRoundRect(rect,r,r,fill);
                android.graphics.Path outline=new android.graphics.Path();
                outline.addRoundRect(rect,r,r,android.graphics.Path.Direction.CW);
                int saved=canvas.save();
                canvas.clipPath(outline);
                android.graphics.Paint ring=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                ring.setColor(night?0x1cffffff:0x15174b8e);
                ring.setStyle(android.graphics.Paint.Style.STROKE);
                ring.setStrokeWidth(dp(c,1));
                for (int n=1;n<=3;n++)canvas.drawCircle(rect.right,rect.top,dp(c,n*31),ring);
                canvas.restoreToCount(saved);
            }
            @Override public void setAlpha(int alpha){fill.setAlpha(alpha);}
            @Override public void setColorFilter(android.graphics.ColorFilter filter){fill.setColorFilter(filter);}
            @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
        };
    }

    static LinearLayout heading(Context c,String symbol,String label) {
        LinearLayout line = row(c);
        line.addView(new CampusBadge(c,symbol));
        TextView title=text(c,16,text(c),true);
        title.setText(label);
        line.addView(title,margin(lp(0,-2,1),dp(c,10),0,0,0));
        return line;
    }

    static void systemBars(android.app.Activity screen) {
        android.view.Window w=screen.getWindow();
        boolean light=!dark(screen);
        w.setStatusBarColor(bg(screen));
        w.setNavigationBarColor(android.os.Build.VERSION.SDK_INT<26?Color.BLACK:bg(screen));
        int flags=light?View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR:0;
        if(light && android.os.Build.VERSION.SDK_INT>=26) flags|=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        w.getDecorView().setSystemUiVisibility(flags);
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(android.view.Gravity.CENTER_VERTICAL);
        l.setBaselineAligned(false);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w, h, weight); }

    static void pad(View v, int l, int t, int r, int b) { v.setPadding(l, t, r, b); }

    /** 通用的白色圆角卡片 */
    static LinearLayout card(Context c) {
        LinearLayout l = col(c);
        l.setBackground(roundStroke(c, cardColor(c), 18, dark(c) ? 0x14FFFFFF : 0x0D000000, 1));
        int p = dp(c, 16);
        pad(l, p, p, p, p);
        if (!dark(c)) { l.setElevation(dp(c, 1.5f)); l.setClipToOutline(false); }
        return l;
    }

    static LinearLayout.LayoutParams margin(LinearLayout.LayoutParams p, int l, int t, int r, int b) {
        p.setMargins(l, t, r, b);
        return p;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(line(c));
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.7f))));
        return v;
    }

    static String colorName(String name) {
        return name == null ? "" : name;
    }

    /** 参考仓库的 12 个马卡龙色相：hsl(h, .68, .90) 作底、hsl(h, .52, .36) 作字，按课程名稳定分配 */
    static final float[] HUES = {0f, 25f, 50f, 85f, 130f, 165f, 195f, 225f, 265f, 300f, 330f, 355f};

    static int[] paletteFor(String name) {
        int idx = name == null ? 0 : Math.abs(name.hashCode()) % HUES.length;
        float h = HUES[idx];
        return new int[]{hsl(h, 0.68f, 0.90f), hsl(h, 0.52f, 0.36f)};
    }

    static int hsl(float h, float s, float l) {
        float c = (1 - Math.abs(2 * l - 1)) * s;
        float x = c * (1 - Math.abs(((h / 60f) % 2) - 1));
        float m = l - c / 2;
        float r, g, b;
        if (h < 60) { r = c; g = x; b = 0; }
        else if (h < 120) { r = x; g = c; b = 0; }
        else if (h < 180) { r = 0; g = c; b = x; }
        else if (h < 240) { r = 0; g = x; b = c; }
        else if (h < 300) { r = x; g = 0; b = c; }
        else { r = c; g = 0; b = x; }
        int ri = Math.round((r + m) * 255), gi = Math.round((g + m) * 255), bi = Math.round((b + m) * 255);
        return 0xFF000000 | (ri << 16) | (gi << 8) | bi;
    }

    /** 兼容旧字段：courseColors(color) 仍可用，但排课/抓取一律按课程名取色 */
    static int[] courseColors(String color) {
        return paletteFor(color == null ? "" : color);
    }
}
