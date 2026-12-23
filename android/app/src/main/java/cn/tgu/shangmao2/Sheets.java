package cn.tgu.shangmao2;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 底部抽屉：课程详情 / 排课 / 搜索 / 统计 / 成绩 / 改名，全部原生控件拼出来。 */
final class Sheets {

    private Sheets() { }

    // ---------- 通用外壳 ----------

    static Dialog bottom(Activity a, String title, View body, String actionText, final Runnable action) {
        Context c = a;
        Dialog dlg = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar);
        FrameLayout root = new FrameLayout(c);
        root.setClipToPadding(false);
        root.setBackgroundColor(0x73000000); // 自带全屏遮罩，盖住状态栏/小白条区域

        LinearLayout sheet = Ui.col(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.cardColor(c));
        float r = Ui.dpf(c, 24);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(bg);
        sheet.setPadding(Ui.dp(c, 18), Ui.dp(c, 10), Ui.dp(c, 18), Ui.dp(c, 18));

        // 顶部小横条
        View handle = new View(c);
        GradientDrawable hb = Ui.round(c, Ui.dark(c) ? 0x55FFFFFF : 0x33000000, 3);
        handle.setBackground(hb);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(Ui.dp(c, 36), Ui.dp(c, 4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = Ui.dp(c, 12);
        sheet.addView(handle, hlp);

        // 标题行
        LinearLayout head = Ui.row(c);
        TextView t = Ui.text(c, 20, Ui.text(c), true);
        t.setText(title);
        head.addView(t, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView close = Ui.text(c, 15, Ui.BLUE, false);
        close.setText("关闭");
        close.setPadding(Ui.dp(c, 12), Ui.dp(c, 6), Ui.dp(c, 4), Ui.dp(c, 6));
        close.setOnClickListener(v -> dlg.dismiss());
        head.addView(close);
        sheet.addView(head);

        MaxScroll sc = new MaxScroll(c);
        sc.setVerticalScrollBarEnabled(false);
        sc.maxH = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.50f);
        sc.addView(body);
        sheet.addView(sc, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(c, 10), 0, 0));

        if (actionText != null) {
            Button b = new Button(c);
            b.setText(actionText);
            b.setAllCaps(false);
            b.setTextSize(16);
            b.setTextColor(Color.WHITE);
            b.setBackground(Ui.round(c, Ui.BLUE, 14));
            int ph = Ui.dp(c, 13);
            b.setPadding(0, ph, 0, ph);
            b.setMinimumHeight(0);
            b.setOnClickListener(v -> { if (action != null) action.run(); });
            sheet.addView(b, Ui.margin(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(c, 14), 0, 0));
        }

        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.gravity = Gravity.BOTTOM;
        root.addView(sheet, slp);
        dlg.setContentView(root);

        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setGravity(Gravity.BOTTOM);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0f;
            w.setAttributes(lp);
            try {
                w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                w.setStatusBarColor(0x00000000);
                w.setNavigationBarColor(0x00000000);
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    w.setDecorFitsSystemWindows(false);
                    android.view.WindowInsetsController ctl = w.getInsetsController();
                    if (ctl != null) {
                        int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                        if (Ui.dark(c)) ctl.setSystemBarsAppearance(0, mask);
                        else ctl.setSystemBarsAppearance(mask, mask);
                    }
                } else {
                    int f = android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
                    if (!Ui.dark(c) && android.os.Build.VERSION.SDK_INT >= 26) f |= android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                    w.getDecorView().setSystemUiVisibility(f);
                }
            } catch (Throwable ignored) { }
        }
        dlg.show();
        final int[] tries = {0};
        final Runnable applyInsets = new Runnable() {
            @Override public void run() {
                int top = 0, bottom = 0;
                try {
                    android.view.WindowInsets wi = root.getRootWindowInsets();
                    if (wi != null) {
                        if (android.os.Build.VERSION.SDK_INT >= 30) {
                            android.graphics.Insets bars = wi.getInsets(android.view.WindowInsets.Type.systemBars());
                            top = bars.top; bottom = bars.bottom;
                        } else {
                            top = wi.getSystemWindowInsetTop();
                            bottom = wi.getSystemWindowInsetBottom();
                        }
                    }
                } catch (Throwable ignored) { }
                if (bottom <= 0 && tries[0] < 15) {
                    tries[0]++;
                    root.postDelayed(this, 60);
                    return;
                }
                if (bottom <= 0) {
                    int id = c.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
                    if (id > 0) bottom = c.getResources().getDimensionPixelSize(id);
                }
                if (bottom <= 0) bottom = Ui.dp(c, 24);
                root.setPadding(0, 0, 0, 0);
                sheet.setPadding(Ui.dp(c, 18), Ui.dp(c, 10), Ui.dp(c, 18), Ui.dp(c, 18) + bottom);
                int screenH = a.getResources().getDisplayMetrics().heightPixels;
                int avail = screenH - top - bottom;
                try {
                    android.view.ViewGroup.LayoutParams raw = sheet.getLayoutParams();
                    if (raw instanceof FrameLayout.LayoutParams) {
                        FrameLayout.LayoutParams flp2 = (FrameLayout.LayoutParams) raw;
                        flp2.height = FrameLayout.LayoutParams.WRAP_CONTENT;
                        flp2.topMargin = 0;
                        sheet.setLayoutParams(flp2);
                    }
                    android.view.ViewGroup.LayoutParams slpRaw = sc.getLayoutParams();
                    if (slpRaw instanceof LinearLayout.LayoutParams) {
                        LinearLayout.LayoutParams slp2 = (LinearLayout.LayoutParams) slpRaw;
                        slp2.height = LinearLayout.LayoutParams.WRAP_CONTENT;
                        slp2.weight = 0;
                        sc.setLayoutParams(slp2);
                    }
                    sc.maxH = Math.max(Ui.dp(c, 220), avail - Ui.dp(c, 180));
                    sc.requestLayout();
                    if (body.getPaddingBottom() < Ui.dp(c, 16)) {
                        body.setPadding(body.getPaddingLeft(), body.getPaddingTop(),
                                body.getPaddingRight(), Ui.dp(c, 16));
                    }
                } catch (Throwable ignored) { }
            }
        };
        root.postDelayed(applyInsets, 60);
        sheet.setTranslationY(Ui.dp(c, 48));
        sheet.setAlpha(0.85f);
        sheet.animate().translationY(0f).alpha(1f).setDuration(230)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        return dlg;
    }

    /** 限制最大高度的 ScrollView，避免二级页长内容把底部按钮顶出屏幕 */
    static final class MaxScroll extends ScrollView {
        int maxH = Integer.MAX_VALUE;
        MaxScroll(Context c) { super(c); }
        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            if (maxH > 0 && maxH < Integer.MAX_VALUE) {
                hSpec = MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST);
            }
            super.onMeasure(wSpec, hSpec);
        }
    }

    // ---------- 小部件 ----------

    static TextView chip(Context c, String text, int color) {
        TextView t = Ui.text(c, 11.5f, color, true);
        t.setText(text);
        GradientDrawable bg = Ui.round(c, (color & 0x00FFFFFF) | 0x1A000000, 8);
        t.setBackground(bg);
        t.setPadding(Ui.dp(c, 8), Ui.dp(c, 3), Ui.dp(c, 8), Ui.dp(c, 3));
        return t;
    }

    static LinearLayout kvRow(Context c, String k, String v) {
        LinearLayout row = Ui.row(c);
        TextView key = Ui.text(c, 12.5f, Ui.sub(c), false);
        key.setText(k);
        key.setWidth(Ui.dp(c, 52));
        TextView val = Ui.text(c, 14, Ui.text(c), false);
        val.setText(v == null || v.isEmpty() ? "未填写" : v);
        row.addView(key);
        row.addView(val, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.setPadding(0, Ui.dp(c, 9), 0, Ui.dp(c, 9));
        return row;
    }

    /** 重新绘制的胶囊按钮：固定 46dp 高、文字居中、圆角 14dp，不受父布局测量影响 */
    static final class PillButton extends Button {
        private final int fixedH;
        PillButton(Context c) {
            super(c);
            fixedH = Ui.dp(c, 46);
            setAllCaps(false);
            setGravity(Gravity.CENTER);
            setIncludeFontPadding(false);
            try { setStateListAnimator(null); } catch (Throwable ignored) { }
            setMinHeight(0);
            setMinimumHeight(0);
            setMinWidth(0);
            setMinimumWidth(0);
            setPadding(0, 0, 0, 0);
        }
        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int mode = MeasureSpec.getMode(hSpec);
            int use = mode == MeasureSpec.EXACTLY ? MeasureSpec.getSize(hSpec) : fixedH;
            super.onMeasure(wSpec, MeasureSpec.makeMeasureSpec(use, MeasureSpec.EXACTLY));
            setMeasuredDimension(getMeasuredWidth(), use);
        }
    }

    /** 重新绘制的一行两按钮：直接 Canvas 画圆角块 + 居中字，彻底避开 Button/权重测量问题 */
    static final class TwoBtn extends android.view.View {
        private final String lt, rt;
        private final int lbg, lfg, rbg, rfg;
        private final Runnable onL, onR;
        private final android.graphics.Paint bgP = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint txP = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF rect = new android.graphics.RectF();

        TwoBtn(android.content.Context c, String lt, int lbg, int lfg, Runnable onL,
               String rt, int rbg, int rfg, Runnable onR) {
            super(c);
            this.lt = lt; this.lbg = lbg; this.lfg = lfg; this.onL = onL;
            this.rt = rt; this.rbg = rbg; this.rfg = rfg; this.onR = onR;
            setClickable(true);
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            if (w <= 0) w = Ui.dp(getContext(), 320);
            setMeasuredDimension(w, Ui.dp(getContext(), 46));
        }

        private float half() {
            float w = getWidth();
            float gap = Ui.dpf(getContext(), 9);
            return rt == null ? w : (w - gap) / 2f;
        }

        @Override protected void onDraw(android.graphics.Canvas cv) {
            float w = getWidth(), h = getHeight();
            float r = Ui.dpf(getContext(), 14);
            float gap = rt == null ? 0 : Ui.dpf(getContext(), 9);
            float half = half();
            txP.setTextSize(Ui.dpf(getContext(), 15.5f));
            txP.setTextAlign(android.graphics.Paint.Align.CENTER);
            android.graphics.Paint.FontMetrics fm = txP.getFontMetrics();
            float base = h / 2f - (fm.ascent + fm.descent) / 2f;

            rect.set(0, 0, half, h);
            bgP.setColor(lbg);
            cv.drawRoundRect(rect, r, r, bgP);
            txP.setColor(lfg);
            cv.drawText(lt == null ? "" : lt, half / 2f, base, txP);

            if (rt != null) {
                rect.set(half + gap, 0, w, h);
                bgP.setColor(rbg);
                cv.drawRoundRect(rect, r, r, bgP);
                txP.setColor(rfg);
                cv.drawText(rt, half + gap + half / 2f, base, txP);
            }
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                float x = e.getX();
                float half = half();
                float gap = rt == null ? 0 : Ui.dpf(getContext(), 9);
                if (x <= half) { if (onL != null) onL.run(); }
                else if (rt != null && x >= half + gap) { if (onR != null) onR.run(); }
            }
            return true;
        }
    }

    static Button primary(Context c, String text, int color, View.OnClickListener l) {
        PillButton b = new PillButton(c);
        b.setText(text);
        b.setTextSize(15.5f);
        b.setTextColor(color==Ui.BLUE && Ui.dark(c) ? 0xffaacfff : color);
        b.setBackground(Ui.round(c, color == Color.WHITE ? Ui.BLUE : 0x14000000, 14));
        b.setOnClickListener(l);
        return b;
    }

    static EditText input(Context c, String hint, String value) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setTextSize(15);
        e.setTextColor(Ui.text(c));
        e.setHintTextColor(Ui.sub(c));
        e.setBackground(Ui.roundStroke(c, Ui.dark(c) ? 0x14FFFFFF : 0xFFF4F5F9, 12, Ui.line(c), 1));
        e.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
        return e;
    }

    // ---------- 课程详情 ----------

    static void course(final Activity a, final Data data, final Data.Course c, final Runnable after) {
        Context ctx = a;
        LinearLayout body = Ui.col(ctx);

        LinearLayout head = Ui.row(ctx);
        TextView icon = Ui.text(ctx, 22, Ui.paletteFor(c.name)[1], true);
        icon.setText(c.name == null || c.name.isEmpty() ? "课" : c.name.substring(0, 1));
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(Ui.round(ctx, Ui.paletteFor(c.name)[0], 16));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(ctx, 54), Ui.dp(ctx, 54));
        head.addView(icon, ilp);

        LinearLayout titles = Ui.col(ctx);
        titles.setPadding(Ui.dp(ctx, 13), 0, 0, 0);
        TextView name = Ui.text(ctx, 19, Ui.text(ctx), true);
        name.setText(c.name);
        TextView meta = Ui.text(ctx, 12.5f, Ui.sub(ctx), false);
        meta.setText((empty(c.teacher) ? "" : c.teacher + " · ") + (empty(c.room) ? "未填写教室" : c.room));
        titles.addView(name);
        titles.addView(meta);
        head.addView(titles, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        body.addView(head);

        body.addView(kvRow(ctx, "时间", "周" + "一二三四五六日".charAt(c.day - 1) + " · 第 " + c.start + (c.end > c.start ? "-" + c.end : "") + " 节"));
        StringBuilder weekText = new StringBuilder();
        int[][] intervals = c.ranges != null && c.ranges.length > 0
                ? c.ranges : new int[][]{{c.w0, c.w1}};
        for (int[] interval : intervals) {
            if (weekText.length() > 0) weekText.append("、");
            weekText.append(interval[0]);
            if (interval[1] != interval[0]) weekText.append("-").append(interval[1]);
        }
        body.addView(kvRow(ctx, "周次", "第 " + weekText + " 周"));
        int cw = data.currentWeek();
        int totalW = 0, doneW = 0, thisWeek = 0;
        if (c.ranges != null && c.ranges.length > 0) {
            for (int[] rg : c.ranges) {
                for (int w2 = rg[0]; w2 <= rg[1]; w2++) {
                    totalW++;
                    if (w2 < cw) doneW++;
                    if (w2 == cw) thisWeek = 1;
                }
            }
        } else {
            for (int w2 = c.w0; w2 <= c.w1; w2++) {
                totalW++;
                if (w2 < cw) doneW++;
                if (w2 == cw) thisWeek = 1;
            }
        }
        String prog = "共 " + totalW + " 周 · 已过 " + doneW + " 周 · 还剩 " + (totalW - doneW) + " 周";
        prog += (totalW > 0 && doneW >= totalW) ? " · 已结课" : (thisWeek == 1 ? " · 本周有课" : " · 本周没课");
        body.addView(kvRow(ctx, "进度", prog));

        LinearLayout noteBox = Ui.col(ctx);
        noteBox.setPadding(0, Ui.dp(ctx, 14), 0, 0);
        TextView noteTitle = Ui.text(ctx, 14, Ui.text(ctx), true);
        noteTitle.setText("课程笔记");
        noteBox.addView(noteTitle);

        final EditText note = input(ctx, "记点什么，比如：周三交作业 / 考点在第 4 章", data.note(c.id));
        note.setMinLines(3);
        note.setGravity(Gravity.TOP);
        note.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        noteBox.addView(note, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(ctx, 8), 0, 0));

        Button save = primary(ctx, "保存笔记", Color.WHITE, v -> {
            data.setNote(c.id, note.getText().toString());
            data.save(ctx);
            Toast.makeText(ctx, "笔记已保存", Toast.LENGTH_SHORT).show();
        });
        noteBox.addView(save, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(ctx, 10), 0, 0));
        body.addView(noteBox);

        final Dialog[] holder = new Dialog[1];
        LinearLayout actions = Ui.row(ctx);
        Button del = primary(ctx, "删除这门课", Ui.RED, v -> {
            data.removeCourse(c.id);
            data.save(ctx);
            if (holder[0] != null) holder[0].dismiss();
            if (after != null) after.run();
        });
        del.setBackground(Ui.round(ctx, 0x14E0574A, 13));
        if (after != null) {
            Button edit = primary(ctx, "完成", Color.WHITE, v -> { if (holder[0] != null) holder[0].dismiss(); });
            body.addView(new TwoBtn(ctx, "删除这门课", 0x14E0574A, Ui.RED, () -> del.performClick(),
                    "完成", Ui.BLUE, Color.WHITE, () -> edit.performClick()),
                    Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 46)), 0, Ui.dp(ctx, 14), 0, 0));
        } else {
            body.addView(new TwoBtn(ctx, "删除这门课", 0x14E0574A, Ui.RED, () -> del.performClick(),
                    null, 0, 0, null),
                    Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 46)), 0, Ui.dp(ctx, 14), 0, 0));
        }

        holder[0] = bottom(a, "课程详情", body, null, null);
    }

    // ---------- 手动排课 ----------

    static void arrange(final Activity a, final Data data, final int pageWeek, final int day, final int start, final int end,
                        final Runnable after) {
        Context ctx = a;
        LinearLayout body = Ui.col(ctx);

        TextView sum = Ui.text(ctx, 14, Ui.text(ctx), true);
        sum.setText("周" + "一二三四五六日".charAt(day - 1) + " · 第 " + start + (end > start ? "-" + end : "") + " 节");
        body.addView(sum);

        final EditText name = input(ctx, "如：高等数学", "");
        final EditText room = input(ctx, "如：崇德楼305", "");
        final EditText teacher = input(ctx, "如：张老师", "");
        final EditText weeks = input(ctx, "例如 3 或 3-8", String.valueOf(pageWeek));

        body.addView(label(ctx, "课程名"));
        body.addView(name);
        body.addView(label(ctx, "教室 / 教师"));
        LinearLayout two = Ui.row(ctx);
        two.addView(room, Ui.margin(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 0, 0, Ui.dp(ctx, 5), 0));
        two.addView(teacher, Ui.margin(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), Ui.dp(ctx, 5), 0, 0, 0));
        body.addView(two);
        body.addView(label(ctx, "周次"));
        body.addView(weeks);

        final Dialog[] holder = new Dialog[1];
        TextView warning = Ui.text(ctx,12,Ui.RED,true);
        body.addView(warning);
        java.util.List<Data.Course> existing = data.allCourses();
        Runnable checkRange = () -> {
            int[] range = TeachingClock.range(weeks.getText().toString(),data.totalWeeks());
            if (range==null) { warning.setText("请输入有效周次，例如 3 或 3-8"); return; }
            for (Data.Course course:existing) {
                if (course.day!=day || end<course.start || start>course.end) continue;
                for (int w=range[0];w<=range[1];w++) {
                    if (course.inWeek(w)) { warning.setText("第 "+w+" 周和已有课程冲突"); return; }
                }
            }
            warning.setText("");
        };
        weeks.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {}
            public void afterTextChanged(android.text.Editable s) { checkRange.run(); }
        });
        checkRange.run();

        LinearLayout bar = Ui.row(ctx);
        Button cancel = primary(ctx, "取消", Ui.text(ctx), v -> { if (holder[0] != null) holder[0].dismiss(); });
        cancel.setBackground(Ui.round(ctx, Ui.dark(ctx) ? 0x22FFFFFF : 0xFFF1F2F6, 13));
        Button ok = primary(ctx, "加入课表", Color.WHITE, v -> {
            String nm = name.getText().toString().trim();
            if (nm.isEmpty()) { Toast.makeText(ctx, "课程名不能为空", Toast.LENGTH_SHORT).show(); return; }
            Data.Course c = new Data.Course();
            c.id = "my" + System.currentTimeMillis();
            c.name = nm;
            c.room = room.getText().toString().trim();
            c.teacher = teacher.getText().toString().trim();
            c.day = day; c.start = start; c.end = end;
            int[] range = TeachingClock.range(weeks.getText().toString(),data.totalWeeks());
            if (range == null) { weeks.setError("周次无效"); return; }
            c.w0 = range[0];
            c.w1 = range[1];
            String[] palette = {"sky", "mint", "sand", "rose", "violet", "green"};
            c.color = palette[data.coursesJson().length() % palette.length];
            data.addCourse(c);
            data.save(ctx);
            if (holder[0] != null) holder[0].dismiss();
            if (after != null) after.run();
            Toast.makeText(ctx, "已加入课表", Toast.LENGTH_SHORT).show();
        });
        int greyBg = Ui.dark(ctx) ? 0x22FFFFFF : 0xFFF1F2F6;
        body.addView(new TwoBtn(ctx, "取消", greyBg, Ui.text(ctx), () -> cancel.performClick(),
                "加入课表", Ui.BLUE, Color.WHITE, () -> ok.performClick()),
                Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 46)), 0, Ui.dp(ctx, 14), 0, 0));

        holder[0] = bottom(a, "手动排课", body, null, null);
    }

    static TextView label(Context c, String text) {
        TextView t = Ui.text(c, 12, Ui.sub(c), false);
        t.setText(text);
        t.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 4));
        return t;
    }

    // ---------- 搜索 ----------

    static void search(final Activity a, final Data data, final Runnable after) {
        Context ctx = a;
        LinearLayout body = Ui.col(ctx);
        final EditText q = input(ctx, "课程名 / 教师 / 教室", "");
        body.addView(q);

        final LinearLayout list = Ui.col(ctx);
        body.addView(list, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(ctx, 10), 0, 0));

        final Dialog[] holder = new Dialog[1];
        final Runnable render = new Runnable() {
            @Override public void run() {
                list.removeAllViews();
                String key = q.getText().toString().trim();
                List<Data.Course> hit = new ArrayList<>();
                for (Data.Course c : data.allCourses()) {
                    String hay = (c.name + " " + c.teacher + " " + c.room).toLowerCase(Locale.CHINA);
                    if (key.isEmpty() || hay.contains(key.toLowerCase(Locale.CHINA))) hit.add(c);
                }
                hit.sort((x, y) -> x.day != y.day ? x.day - y.day : x.start - y.start);
                if (hit.isEmpty()) {
                    TextView empty = Ui.text(ctx, 13, Ui.sub(ctx), false);
                    empty.setText("没有匹配的课程");
                    empty.setPadding(0, Ui.dp(ctx, 18), 0, Ui.dp(ctx, 18));
                    list.addView(empty);
                    return;
                }
                for (final Data.Course c : hit) {
                    LinearLayout row = Ui.row(ctx);
                    TextView day = Ui.text(ctx, 13, Ui.BLUE, true);
                    day.setText("周" + "一二三四五六日".charAt(c.day - 1));
                    day.setWidth(Ui.dp(ctx, 34));
                    LinearLayout mid = Ui.col(ctx);
                    TextView nm = Ui.text(ctx, 14.5f, Ui.text(ctx), true);
                    nm.setText(c.name);
                    TextView sub = Ui.text(ctx, 11.5f, Ui.sub(ctx), false);
                    sub.setText((empty(c.teacher) ? "" : c.teacher + " · ") + (empty(c.room) ? "" : c.room + " · ")
                            + "第 " + c.start + "-" + c.end + " 节");
                    mid.addView(nm);
                    mid.addView(sub);
                    row.addView(day);
                    row.addView(mid, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                    row.setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 10));
                    row.setOnClickListener(v -> {
                        if (holder[0] != null) holder[0].dismiss();
                        if (after != null) after.run();
                        course(a, data, c, after);
                    });
                    list.addView(row);
                    list.addView(Ui.divider(ctx));
                }
            }
        };
        q.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c2, int a2) { }
            public void onTextChanged(CharSequence s, int st, int b, int c2) { render.run(); }
            public void afterTextChanged(android.text.Editable s) { }
        });
        render.run();
        holder[0] = bottom(a, "搜索课程", body, null, null);
    }

    // ---------- 学业统计 ----------

    static void stats(Activity a, final Data data) {
        Context ctx = a;
        LinearLayout body = Ui.col(ctx);

        int total = 0, done = 0;
        int week = data.currentWeek();
        for (int w = 1; w <= data.totalWeeks(); w++) {
            int n = 0;
            for (Data.Course c : data.coursesOfWeek(w)) n += c.span();
            total += n;
            if (w < week) done += n;
        }
        int pct = total == 0 ? 0 : Math.round(done * 100f / total);

        LinearLayout hero = Ui.card(ctx);
        LinearLayout t1 = Ui.row(ctx);
        TextView l = Ui.text(ctx, 15, Ui.text(ctx), true);
        l.setText("学期进度");
        TextView r = Ui.text(ctx, 12, Ui.sub(ctx), false);
        r.setText("已上 " + done + " 节 · " + pct + "%");
        t1.addView(l, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        t1.addView(r);
        hero.addView(t1);

        ProgressBar bar = new ProgressBar(ctx);
        bar.setMax(100);
        bar.setProgress(pct);
        hero.addView(bar, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 10)), 0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 4)));

        LinearLayout t2 = Ui.row(ctx);
        TextView l2 = Ui.text(ctx, 11.5f, Ui.sub(ctx), false);
        l2.setText("共 " + total + " 节");
        TextView r2 = Ui.text(ctx, 11.5f, Ui.sub(ctx), false);
        r2.setText("还剩 " + Math.max(0, total - done) + " 节");
        t2.addView(l2, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        t2.addView(r2);
        hero.addView(t2);
        body.addView(hero);

        // KPI
        LinearLayout kpis = Ui.row(ctx);
        int thisWeek = 0;
        for (Data.Course c : data.coursesOfWeek(week)) thisWeek += c.span();
        int today = 0;
        for (Data.Course c : data.coursesOfDay(week, Data.todayIndex())) today += c.span();
        int[] vals = {thisWeek, today, Math.max(0, data.totalWeeks() - week)};
        String[] labels = {"本周节数", "今天节数", "周后考试"};
        for (int i = 0; i < 3; i++) {
            LinearLayout box = Ui.card(ctx);
            TextView v = Ui.text(ctx, 22, Ui.text(ctx), true);
            v.setText(String.valueOf(vals[i]));
            v.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView lb = Ui.text(ctx, 11, Ui.sub(ctx), false);
            lb.setText(labels[i]);
            lb.setGravity(Gravity.CENTER_HORIZONTAL);
            box.addView(v);
            box.addView(lb);
            kpis.addView(box, Ui.margin(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1),
                    i == 0 ? 0 : Ui.dp(ctx, 8), Ui.dp(ctx, 10), 0, 0));
        }
        body.addView(kpis);

        TextView title = Ui.text(ctx, 12, Ui.sub(ctx), true);
        title.setText("本周每日");
        title.setPadding(0, Ui.dp(ctx, 14), 0, Ui.dp(ctx, 6));
        body.addView(title);

        LinearLayout days = Ui.row(ctx);
        int max = 1;
        int[] per = new int[7];
        for (int d = 1; d <= 7; d++) {
            for (Data.Course c : data.coursesOfDay(week, d)) per[d - 1] += c.span();
            max = Math.max(max, per[d - 1]);
        }
        for (int d = 1; d <= 7; d++) {
            LinearLayout col = Ui.col(ctx);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView dn = Ui.text(ctx, 10.5f, Ui.sub(ctx), false);
            dn.setText("周" + "一二三四五六日".charAt(d - 1));
            View barV = new View(ctx);
            int h = Math.max(Ui.dp(ctx, 6), Ui.dp(ctx, 6 + 60 * per[d - 1] / max));
            barV.setBackground(Ui.round(ctx, d == Data.todayIndex() ? Ui.BLUE : 0x332F6BDD, 6));
            TextView cnt = Ui.text(ctx, 10.5f, Ui.sub(ctx), false);
            cnt.setText(String.valueOf(per[d - 1]));
            col.addView(dn);
            col.addView(barV, Ui.margin(new LinearLayout.LayoutParams(Ui.dp(ctx, 10), h), 0, Ui.dp(ctx, 6), 0, Ui.dp(ctx, 6)));
            col.addView(cnt);
            days.addView(col, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        body.addView(days);

        bottom(a, "学业统计", body, "完成", null);
    }

    // ---------- 成绩 ----------

    static void grades(final Activity a, final Data data, final Runnable after) {
        Context ctx = a;
        LinearLayout body = Ui.col(ctx);

        JSONArray arr = data.scores();
        double sumCredit = 0, sumPoint = 0, sumGp = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            double credit = o.optDouble("credit", 0);
            double score = o.optDouble("score", 0);
            sumCredit += credit;
            sumPoint += credit * score;
            sumGp += credit * gradePoint(score);
        }
        double avg = sumCredit > 0 ? sumPoint / sumCredit : 0;
        double gpa = sumCredit > 0 ? sumGp / sumCredit : 0;

        LinearLayout kpis = Ui.row(ctx);
        String[] labels = {"加权平均", "平均绩点", "已修学分"};
        String[] vals = {avg > 0 ? String.format(Locale.CHINA, "%.1f", avg) : "—",
                gpa > 0 ? String.format(Locale.CHINA, "%.2f", gpa) : "—",
                String.format(Locale.CHINA, "%.1f", sumCredit)};
        for (int i = 0; i < 3; i++) {
            LinearLayout box = Ui.card(ctx);
            TextView v = Ui.text(ctx, 22, Ui.text(ctx), true);
            v.setText(vals[i]);
            v.setGravity(Gravity.CENTER_HORIZONTAL);
            TextView lb = Ui.text(ctx, 11, Ui.sub(ctx), false);
            lb.setText(labels[i]);
            lb.setGravity(Gravity.CENTER_HORIZONTAL);
            box.addView(v);
            box.addView(lb);
            kpis.addView(box, Ui.margin(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1),
                    i == 0 ? 0 : Ui.dp(ctx, 8), 0, 0, 0));
        }
        body.addView(kpis);

        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            final int idx = i;
            LinearLayout row = Ui.row(ctx);
            LinearLayout mid = Ui.col(ctx);
            TextView nm = Ui.text(ctx, 14.5f, Ui.text(ctx), true);
            nm.setText(o.optString("name"));
            TextView sub = Ui.text(ctx, 11.5f, Ui.sub(ctx), false);
            sub.setText(o.optString("credit") + " 学分 · 绩点 " + String.format(Locale.CHINA, "%.1f", gradePoint(o.optDouble("score", 0))));
            mid.addView(nm);
            mid.addView(sub);
            TextView sc = Ui.text(ctx, 18, Ui.BLUE, true);
            sc.setText(String.valueOf((int) o.optDouble("score", 0)));
            row.addView(mid, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row.addView(sc);
            row.setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 10));
            row.setOnLongClickListener(v -> {
                data.scores().remove(idx);
                data.save(ctx);
                Toast.makeText(ctx, "已删除", Toast.LENGTH_SHORT).show();
                if (after != null) after.run();
                return true;
            });
            body.addView(row);
            body.addView(Ui.divider(ctx));
        }

        if (arr.length() == 0) {
            TextView empty = Ui.text(ctx, 13, Ui.sub(ctx), false);
            empty.setText("还没有成绩，先录一门试试");
            empty.setPadding(0, Ui.dp(ctx, 16), 0, Ui.dp(ctx, 8));
            body.addView(empty);
        }

        LinearLayout bar = Ui.row(ctx);
        Button add = primary(ctx, "＋ 录入", Color.WHITE, v -> addScore(a, data, after));
        Button imp = primary(ctx, "从教务导入", Ui.text(ctx), v ->
                importGrades(a, data, after));
        imp.setBackground(Ui.round(ctx, Ui.dark(ctx) ? 0x22FFFFFF : 0xFFF1F2F6, 13));
        int greyBg2 = Ui.dark(ctx) ? 0x22FFFFFF : 0xFFF1F2F6;
        body.addView(new TwoBtn(ctx, "＋ 录入", Ui.BLUE, Color.WHITE, () -> add.performClick(),
                "从教务导入", greyBg2, Ui.text(ctx), () -> imp.performClick()),
                Ui.margin(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(ctx, 46)), 0, Ui.dp(ctx, 14), 0, 0));

        bottom(a, "成绩与绩点", body, null, null);
    }

    /** 从教务接口导入成绩（jsxsd cjcx_list），不走 WebView */
    static void importGrades(final Activity a, final Data data, final Runnable after) {
        final String u = Creds.user(a, Creds.PORTAL);
        final String p = Creds.pass(a, Creds.PORTAL);
        if (u == null || u.isEmpty() || p == null || p.isEmpty()) {
            Toast.makeText(a, "先在我的 → 登录教务", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(a, "正在通过接口导入成绩…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                try {
                    PortalApi.get().login(u, p);
                    String html = PortalApi.get().gradesHtml("2026-2027-1");
                    final JSONArray arr = PortalApi.get().parseGrades(html);
                    a.runOnUiThread(new Runnable() {
                        public void run() {
                            try {
                                JSONArray cur = data.scores();
                                java.util.Set<String> have = new java.util.HashSet<>();
                                for (int i = 0; i < cur.length(); i++) {
                                    JSONObject o = cur.optJSONObject(i);
                                    if (o != null) have.add(o.optString("name", ""));
                                }
                                int added = 0;
                                for (int i = 0; i < arr.length(); i++) {
                                    JSONObject o = arr.optJSONObject(i);
                                    if (o == null) continue;
                                    if (!have.contains(o.optString("name", ""))) { cur.put(o); added++; }
                                }
                                data.save(a);
                                Toast.makeText(a, "网关成绩导入：" + arr.length() + " 条（新增 " + added + "）", Toast.LENGTH_SHORT).show();
                                if (after != null) after.run();
                            } catch (Throwable t) {
                                Toast.makeText(a, "成绩写入失败：" + t.getMessage(), Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                } catch (final Throwable t) {
                    a.runOnUiThread(new Runnable() {
                        public void run() {
                            Toast.makeText(a, "接口导入失败：" + t.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }).start();
    }

    static void addScore(final Activity a, final Data data, final Runnable after) {
        Context ctx = a;
        LinearLayout body = Ui.col(ctx);
        final EditText name = input(ctx, "如：高等数学", "");
        final EditText credit = input(ctx, "学分，如 4", "");
        final EditText score = input(ctx, "成绩，如 92", "");
        body.addView(label(ctx, "课程名"));
        body.addView(name);
        LinearLayout two = Ui.row(ctx);
        two.addView(credit, Ui.margin(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 0, 0, Ui.dp(ctx, 5), 0));
        two.addView(score, Ui.margin(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), Ui.dp(ctx, 5), 0, 0, 0));
        body.addView(label(ctx, "学分 / 成绩"));
        body.addView(two);

        final Dialog[] holder = new Dialog[1];
        Button ok = primary(ctx, "保存", Color.WHITE, v -> {
            String nm = name.getText().toString().trim();
            if (nm.isEmpty()) { Toast.makeText(ctx, "课程名不能为空", Toast.LENGTH_SHORT).show(); return; }
            try {
                JSONObject o = new JSONObject();
                o.put("name", nm);
                o.put("credit", Double.parseDouble(credit.getText().toString().trim()));
                o.put("score", Double.parseDouble(score.getText().toString().trim()));
                data.scores().put(o);
                data.save(ctx);
                if (holder[0] != null) holder[0].dismiss();
                if (after != null) after.run();
            } catch (Throwable t) {
                Toast.makeText(ctx, "学分和成绩要填数字", Toast.LENGTH_SHORT).show();
            }
        });
        body.addView(ok, Ui.margin(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, Ui.dp(ctx, 14), 0, 0));
        holder[0] = bottom(a, "录入成绩", body, null, null);
    }

    /** 百分制 → 4.0 绩点（学校常用映射） */
    static double gradePoint(double score) {
        if (score >= 90) return 4.0;
        if (score >= 85) return 3.7;
        if (score >= 82) return 3.3;
        if (score >= 78) return 3.0;
        if (score >= 75) return 2.7;
        if (score >= 72) return 2.3;
        if (score >= 68) return 2.0;
        if (score >= 64) return 1.5;
        if (score >= 60) return 1.0;
        return 0;
    }

    static boolean empty(String s) { return s == null || s.trim().isEmpty(); }
}
