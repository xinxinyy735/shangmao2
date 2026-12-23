package cn.tgu.shangmao2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * 原生课表网格：Canvas 直接画（参考有梧/泥石的 ScheduleGrid）。
 *
 * - 左右滑动切周（跟手回弹由界面层处理，这里只上报 delta）
 * - 点课程块 → onCourse
 * - 排课模式下按住拖 → 草稿块 + onArrangeDraft(day,start,end)
 */
final class ScheduleView extends View {

    interface Listener {
        void onCourseTap(Data.Course c);
        void onWeekSwipe(int delta);
        void onArrangeDraft(int day, int start, int end);
        void onArrangeDone();
    }

    private final Data data;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boldPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int week;
    private int rows = 13;
    private final float headerH, rowH, timeCol;
    private final List<Data.Course> courses = new ArrayList<>();

    private Listener listener;
    private boolean arrangeMode;
    private int draftDay, draftStart, draftEnd;

    private float downX, downY;
    private boolean draggingWeek, draggingDraft;
    private int draftStartPeriod;
    private float slide;
    private android.animation.ValueAnimator animator;
    private List<Data.Course> previous, following;

    ScheduleView(Context c, Data data) {
        super(c);
        this.data = data;
        headerH = Ui.dpf(c, 52);
        rowH = Ui.dpf(c, 60);
        timeCol = Ui.dpf(c, 34);
        textPaint.setTypeface(Typeface.DEFAULT);
        boldPaint.setTypeface(Typeface.DEFAULT_BOLD);
        setWillNotDraw(false);
    }

    void setListener(Listener l) { listener = l; }

    void setWeek(int w) {
        cancelSlide();
        previous = following = null;
        week = w;
        courses.clear();
        courses.addAll(data.coursesOfWeek(week));
        requestLayout();
        invalidate();
    }

    void setRows(int r) { rows = Math.max(8, r); requestLayout(); invalidate(); }

    void setArrangeMode(boolean on) {
        cancelSlide();
        arrangeMode = on;
        draftStart = 0;
        draftEnd = 0;
        invalidate();
    }

    boolean isArrangeMode() { return arrangeMode; }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        int h = (int) (headerH + rows * rowH) + Ui.dp(getContext(), 8);
        setMeasuredDimension(w, h);
    }

    private float colW() { return (getWidth() - timeCol) / 7f; }

    private int periodAt(float y) {
        int p = (int) Math.floor((y - headerH) / rowH) + 1;
        return Math.max(1, Math.min(rows, p));
    }

    private int dayAt(float x) {
        int d = (int) Math.floor((x - timeCol) / colW()) + 1;
        return Math.max(1, Math.min(7, d));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        drawPage(canvas,slide,week,courses);
        if (slide < 0 && week < data.totalWeeks()) {
            if (following == null) following = data.coursesOfWeek(week+1);
            drawPage(canvas,slide+getWidth(),week+1,following);
        } else if (slide > 0 && week > 1) {
            if (previous == null) previous = data.coursesOfWeek(week-1);
            drawPage(canvas,slide-getWidth(),week-1,previous);
        }
    }

    private void drawPage(Canvas canvas,float translation,int week,List<Data.Course> courses) {
        int save = canvas.save();
        canvas.translate(translation,0);
        canvas.clipRect(0,0,getWidth(),getHeight());
        boolean dark = Ui.dark(getContext());
        int sub = Ui.sub(getContext());
        int line = Ui.line(getContext());
        int text = Ui.text(getContext());

        drawHeader(canvas, dark, sub, text, week);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1, Ui.dp(getContext(), 0.7f)));
        paint.setColor(line);

        // 行线
        for (int r = 0; r <= rows; r++) {
            float y = headerH + r * rowH;
            canvas.drawLine(timeCol, y, getWidth(), y, paint);
        }
        // 列线
        for (int c = 0; c <= 7; c++) {
            float x = timeCol + c * colW();
            canvas.drawLine(x, headerH, x, headerH + rows * rowH, paint);
        }

        // 今天的列底纹
        int today = Data.todayIndex();
        if (week == data.teachingWeek()) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(dark ? 0x14FFFFFF : 0x0A2F6BDD);
            canvas.drawRect(timeCol + (today - 1) * colW(), headerH,
                    timeCol + today * colW(), headerH + rows * rowH, paint);
        }

        // 节次时间轴
        String[] times = periodTimes();
        for (int r = 1; r <= rows; r++) {
            float top = headerH + (r - 1) * rowH;
            textPaint.setTextSize(Ui.dpf(getContext(), 12));
            textPaint.setColor(text);
            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            textPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(String.valueOf(r), timeCol / 2f, top + Ui.dpf(getContext(), 16), textPaint);

            String[] range = times[r - 1] == null ? null : times[r - 1].split("-");
            if (range != null && range.length == 2) {
                textPaint.setTypeface(Typeface.DEFAULT);
                textPaint.setTextSize(Ui.dpf(getContext(), 8.5f));
                textPaint.setColor(sub);
                canvas.drawText(range[0], timeCol / 2f, top + Ui.dpf(getContext(), 30), textPaint);
                canvas.drawText(range[1], timeCol / 2f, top + Ui.dpf(getContext(), 41), textPaint);
            }
        }

        // 课程块
        for (Data.Course c : courses) drawCourse(canvas, c, dark);

        // 排课草稿
        if (arrangeMode && draftStart > 0) {
            int s = Math.min(draftStart, draftEnd), e = Math.max(draftStart, draftEnd);
            RectF r = new RectF(timeCol + (draftDay - 1) * colW() + 3, headerH + (s - 1) * rowH + 3,
                    timeCol + draftDay * colW() - 3, headerH + e * rowH - 3);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x2A2F6BDD);
            canvas.drawRoundRect(r, Ui.dpf(getContext(), 12), Ui.dpf(getContext(), 12), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Ui.dpf(getContext(), 1.5f));
            paint.setColor(Ui.BLUE);
            canvas.drawRoundRect(r, Ui.dpf(getContext(), 6), Ui.dpf(getContext(), 6), paint);
            textPaint.setColor(Ui.BLUE);
            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(Ui.dpf(getContext(), 11));
            canvas.drawText("第 " + s + (e > s ? "-" + e : "") + " 节",
                    r.centerX(), r.top + Ui.dpf(getContext(), 16), textPaint);
        }
        canvas.restoreToCount(save);
    }

    private void drawHeader(Canvas canvas, boolean dark, int sub, int text,int week) {
        Calendar monday = data.dateOf(week, 1);

        // 左侧月份
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        textPaint.setTextSize(Ui.dpf(getContext(), 17));
        textPaint.setColor(text);
        textPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(String.valueOf(monday.get(Calendar.MONTH) + 1), Ui.dpf(getContext(), 2),
                headerH - Ui.dpf(getContext(), 22), textPaint);
        textPaint.setTypeface(Typeface.DEFAULT);
        textPaint.setTextSize(Ui.dpf(getContext(), 8.5f));
        textPaint.setColor(sub);
        canvas.drawText(monday.getDisplayName(Calendar.MONTH, Calendar.SHORT, Locale.ENGLISH).toUpperCase(),
                Ui.dpf(getContext(), 2), headerH - Ui.dpf(getContext(), 11), textPaint);

        String[] cn = {"一", "二", "三", "四", "五", "六", "日"};
        int today = Data.todayIndex();
        boolean sameWeek = week == data.teachingWeek();

        for (int d = 1; d <= 7; d++) {
            float cx = timeCol + (d - 0.5f) * colW();
            boolean isToday = sameWeek && d == today;
            if (isToday) {
                float half=colW()/2-2;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Ui.BLUE);
                canvas.drawRoundRect(cx-half,2,cx+half,headerH-3,Ui.dp(getContext(),10),Ui.dp(getContext(),10),paint);
            }

            textPaint.setTypeface(isToday ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            textPaint.setTextSize(Ui.dpf(getContext(), 10.5f));
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setColor(isToday ? 0xffffffff : sub);
            canvas.drawText(isToday ? "今" : cn[d - 1], cx, headerH - Ui.dpf(getContext(), 26), textPaint);

            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            textPaint.setTextSize(Ui.dpf(getContext(), 13));
            textPaint.setColor(isToday ? 0xffffffff : text);
            canvas.drawText(String.valueOf(data.dateOf(week, d).get(Calendar.DAY_OF_MONTH)),
                    cx, headerH - Ui.dpf(getContext(), 10), textPaint);

            if (isToday) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xffffffff);
                canvas.drawCircle(cx, headerH - Ui.dpf(getContext(), 3), Ui.dpf(getContext(), 1.8f), paint);
            }
        }
    }

    private void drawCourse(Canvas canvas, Data.Course c, boolean dark) {
        int[] colors = Ui.paletteFor(c.name);
        RectF r = new RectF(timeCol + (c.day - 1) * colW() + 2.5f,
                headerH + (c.start - 1) * rowH + 2.5f,
                timeCol + c.day * colW() - 2.5f,
                headerH + c.end * rowH - 2.5f);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(colors[0]);
        canvas.drawRoundRect(r, Ui.dpf(getContext(), 6), Ui.dpf(getContext(), 6), paint);

        float pad = Ui.dpf(getContext(), 6);
        float maxW = r.width() - pad * 2;
        float x = r.left + pad;

        int spanRows = Math.max(1, c.end - c.start + 1);
        boolean showSub = spanRows >= 2;                 // 单节格子太矮，不画教师/教室，避免挤成一团
        float subH = showSub ? Ui.dpf(getContext(), 21) : 0;

        float nameSize = Ui.dpf(getContext(), spanRows == 1 ? 10.6f : 12f);
        boldPaint.setTextSize(nameSize);
        boldPaint.setColor(colors[1]);
        boldPaint.setTypeface(Typeface.DEFAULT_BOLD);
        boldPaint.setTextAlign(Paint.Align.CENTER);

        float lineH = nameSize + Ui.dpf(getContext(), 2.8f);
        float avail = r.height() - Ui.dpf(getContext(), 8) - subH;
        int maxLines = Math.max(1, Math.min(6, (int) (avail / lineH)));
        List<String> lines = wrap(c.name, boldPaint, maxW, maxLines);
        // 名字太长被省略号截断时自动缩字号，尽量少截字
        for (int attempt = 0; attempt < 4 && !lines.isEmpty()
                && lines.get(lines.size() - 1).endsWith("…") && nameSize > Ui.dpf(getContext(), 8f); attempt++) {
            nameSize *= 0.88f;
            boldPaint.setTextSize(nameSize);
            lineH = nameSize + Ui.dpf(getContext(), 2.8f);
            maxLines = Math.max(1, Math.min(6, (int) (avail / lineH)));
            lines = wrap(c.name, boldPaint, maxW, maxLines);
        }
        float y = r.top + nameSize + Ui.dpf(getContext(), 3.5f);
        for (String ln : lines) {
            canvas.drawText(ln, r.centerX(), y, boldPaint);
            y += lineH;
        }

        // 底部教师 / 教室：半透明高亮条 + 居中文字（对齐 1.0 的 .tt-meta）
        if (showSub) {
            String tch = c.teacher == null ? "" : c.teacher.trim();
            String rm = c.room == null ? "" : shortRoom(c.room).trim();
            int n = (tch.isEmpty() ? 0 : 1) + (rm.isEmpty() ? 0 : 1);
            if (n > 0) {
                float tfs = Ui.dpf(getContext(), 9.4f);
                float lh = tfs + Ui.dpf(getContext(), 2.6f);
                float inset = Ui.dpf(getContext(), 3);
                float bh = n * lh + Ui.dpf(getContext(), 5);
                RectF band = new RectF(r.left + inset, r.bottom - inset - bh, r.right - inset, r.bottom - inset);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(dark ? 0x30FFFFFF : 0x80FFFFFF);
                canvas.drawRoundRect(band, Ui.dpf(getContext(), 6), Ui.dpf(getContext(), 6), paint);

                textPaint.setTypeface(Typeface.DEFAULT);
                textPaint.setTextSize(tfs);
                textPaint.setColor(colors[1]);
                textPaint.setAlpha(240);
                textPaint.setTextAlign(Paint.Align.CENTER);
                float maxBW = band.width() - Ui.dpf(getContext(), 4);
                float cy = band.top + Ui.dpf(getContext(), 2.2f) + tfs;
                if (!tch.isEmpty()) {
                    canvas.drawText(ellipsize(tch, textPaint, maxBW), band.centerX(), cy, textPaint);
                    cy += lh;
                }
                if (!rm.isEmpty()) {
                    canvas.drawText(ellipsize(rm, textPaint, maxBW), band.centerX(), cy, textPaint);
                }
                textPaint.setAlpha(255);
                textPaint.setTextAlign(Paint.Align.LEFT);
            }
        }
    }

    static String shortRoom(String room) {
        if (room == null) return "";
        return room.length() > 8 ? room.substring(0, 8) : room;
    }

    private static List<String> wrap(String s, Paint p, float maxW, int maxLines) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (p.measureText(cur.toString() + ch) > maxW) {
                out.add(cur.toString());
                cur.setLength(0);
                if (out.size() == maxLines - 1) {
                    // 最后一行：剩下的截断加省略号
                    String rest = s.substring(i);
                    out.add(ellipsize(rest, p, maxW));
                    return out;
                }
            }
            cur.append(ch);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private static String ellipsize(String s, Paint p, float maxW) {
        if (p.measureText(s) <= maxW) return s;
        String dots = "…";
        for (int i = s.length(); i > 0; i--) {
            String t = s.substring(0, i);
            if (p.measureText(t + dots) <= maxW) return t + dots;
        }
        return dots;
    }

    private String[] periodTimes() {
        // 13 节固定作息（学校教务的通行时间）
        return new String[]{
                "07:50-08:30", "08:40-09:20", "09:35-10:15", "10:30-11:10", "11:20-12:00",
                "13:45-14:25", "14:35-15:15", "15:35-16:15", "16:15-16:55", "18:30-19:10",
                "19:10-19:50", "20:00-20:40", "20:40-21:20"
        };
    }

    private void cancelSlide() {
        if (animator != null) {
            animator.removeAllListeners();
            animator.cancel();
            animator = null;
        }
        draggingWeek = false;
        slide = 0;
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        cancelSlide();
        super.onDetachedFromWindow();
    }

    void turn(int delta) {
        if (animator != null || week+delta < 1 || week+delta > data.totalWeeks()) return;
        draggingWeek = false;
        animator = android.animation.ValueAnimator.ofFloat(slide,-delta * getWidth());
        animator.setDuration(230);
        animator.setInterpolator(new android.view.animation.DecelerateInterpolator());
        animator.addUpdateListener(frame -> { slide = (float)frame.getAnimatedValue(); invalidate(); });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                animator = null;
                slide = 0;
                if (delta != 0 && listener != null) listener.onWeekSwipe(delta);
                invalidate();
            }
        });
        animator.start();
    }

    // ---------- 触摸 ----------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (animator != null) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX();
                downY = e.getY();
                draggingWeek = false;
                draggingDraft = false;
                if (arrangeMode && downY > headerH) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    draftDay = dayAt(downX);
                    draftStartPeriod = periodAt(downY);
                    draftStart = draftStartPeriod;
                    draftEnd = draftStartPeriod;
                    draggingDraft = true;
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_MOVE:
                if (draggingDraft) {
                    draftDay = dayAt(e.getX());
                    draftEnd = periodAt(e.getY());
                    invalidate();
                    return true;
                }
                float offset = e.getX()-downX;
                if (!arrangeMode && (draggingWeek || (Math.abs(offset)>Ui.dp(getContext(),8)
                        && Math.abs(offset)>Math.abs(e.getY()-downY)*1.25f))) {
                    draggingWeek = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    slide = Math.max(-getWidth(),Math.min(getWidth(),offset));
                    if ((week==1 && slide>0) || (week==data.totalWeeks() && slide<0)) slide *= 0.16f;
                    invalidate();
                }
                return true;

            case MotionEvent.ACTION_UP:
                if (draggingDraft) {
                    draggingDraft = false;
                    if (listener != null) listener.onArrangeDraft(draftDay,
                            Math.min(draftStart, draftEnd), Math.max(draftStart, draftEnd));
                    invalidate();
                    return true;
                }
                if (draggingWeek) {
                    int target = TeachingClock.swipe(week,data.totalWeeks(),slide,getWidth(),getResources().getDisplayMetrics().density);
                    turn(target-week);
                    return true;
                }
                // 点按：看落点是不是课程块
                if (downY > headerH) {
                    int day = dayAt(downX);
                    int per = periodAt(downY);
                    Data.Course hit = null;
                    for (Data.Course c : courses) {
                        if (c.day == day && per >= c.start && per <= c.end) { hit = c; break; }
                    }
                    if (hit != null && listener != null) listener.onCourseTap(hit);
                }
                return true;

            case MotionEvent.ACTION_CANCEL:
                if (draggingWeek) turn(0);
                draggingDraft = false;
                invalidate();
                return true;
        }
        return super.onTouchEvent(e);
    }
}
