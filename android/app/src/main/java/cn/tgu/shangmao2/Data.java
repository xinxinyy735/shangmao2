package cn.tgu.shangmao2;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * 原生版的数据层：整份状态存成一段 JSON（prefs: state_json），字段和 H5 版保持一致，
 * 这样 H5/原生两边能互导入导出，抓取（extract.js）返回的结构也能直接吃。
 */
final class Data {

    private static final String PREFS = "tgu";
    private static final String KEY = "state_json";

    JSONObject root;

    private Data(JSONObject o) { root = o; }

    static Data load(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY, "");
        JSONObject o = null;
        if (raw != null && !raw.isEmpty()) {
            try { o = new JSONObject(raw); } catch (Throwable ignored) { }
        }
        if (o == null) o = seed();
        Data d = new Data(o);
        d.ensure();
        if (d.nick().trim().isEmpty()) {
            String nick = c.getSharedPreferences("tgu",Context.MODE_PRIVATE)
                    .getString(WelcomeActivity.PREF_NICK,"");
            if (!nick.isEmpty()) {
                try { d.profile().put("name",nick); d.save(c); }
                catch (org.json.JSONException ignored) {}
            }
        }
        return d;
    }

    void save(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, root.toString()).apply();
    }

    private static JSONObject seed() {
        JSONObject o = new JSONObject();
        try {
            JSONObject p = new JSONObject();
            p.put("name", "");
            p.put("school", "江苏商贸职业学院");
            p.put("city", "南通市");
            o.put("profile", p);

            JSONObject sem = new JSONObject();
            sem.put("label", "2026-2027学年 第1学期");
            sem.put("start", "2026-09-07");
            sem.put("totalWeeks", 18);
            o.put("semester", sem);

            JSONObject st = new JSONObject();
            st.put("glass", 50);
            st.put("remind", true);
            st.put("notifyBefore", true);
            st.put("remindMinutes", 10);
            o.put("settings", st);

            o.put("courses", new JSONArray());
            o.put("dorm", new JSONArray());
            o.put("scores", new JSONArray());
            o.put("courseNotes", new JSONObject());
            o.put("lastSync", 0);
        } catch (Throwable ignored) { }
        return o;
    }

    private void ensure() {
        try {
            if (!root.has("courses")) root.put("courses", new JSONArray());
            if (!root.has("dorm")) root.put("dorm", new JSONArray());
            if (!root.has("scores")) root.put("scores", new JSONArray());
            if (!root.has("courseNotes")) root.put("courseNotes", new JSONObject());
            if (!root.has("profile")) root.put("profile", new JSONObject());
            if (!root.has("semester")) root.put("semester", seed().getJSONObject("semester"));
            if (!root.has("settings")) root.put("settings", seed().getJSONObject("settings"));
        } catch (Throwable ignored) { }
    }

    // ---------- 读 ----------

    JSONObject profile() { return root.optJSONObject("profile") == null ? new JSONObject() : root.optJSONObject("profile"); }
    JSONObject semester() { return root.optJSONObject("semester") == null ? new JSONObject() : root.optJSONObject("semester"); }
    JSONObject settings() { return root.optJSONObject("settings") == null ? new JSONObject() : root.optJSONObject("settings"); }
    JSONArray dorm() { return root.optJSONArray("dorm") == null ? new JSONArray() : root.optJSONArray("dorm"); }
    JSONArray scores() { return root.optJSONArray("scores") == null ? new JSONArray() : root.optJSONArray("scores"); }
    JSONArray coursesJson() { return root.optJSONArray("courses") == null ? new JSONArray() : root.optJSONArray("courses"); }

    String nick() { return profile().optString("name", ""); }
    String school() { return profile().optString("school", "江苏商贸职业学院"); }
    String city() { return profile().optString("city", "南通市"); }
    long lastSync() { return root.optLong("lastSync", 0); }

    // ---------- 课程 ----------

    static final class Course {
        String id, name, teacher, room, color = "sky";
        int day = 1, start = 1, end = 1, w0 = 1, w1 = 18;
        int[][] ranges;

        boolean inWeek(int week) {
            if (ranges != null && ranges.length > 0) {
                for (int[] r : ranges) if (week >= r[0] && week <= r[1]) return true;
                return false;
            }
            return week >= w0 && week <= w1;
        }
        int span() { return Math.max(1, end - start + 1); }
    }

    List<Course> allCourses() {
        List<Course> out = new ArrayList<>();
        JSONArray arr = coursesJson();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Course c = new Course();
            c.id = o.optString("id", "c" + i);
            c.name = o.optString("name", "未命名");
            c.teacher = o.optString("teacher", "");
            c.room = o.optString("room", "");
            c.color = o.optString("color", "sky");
            c.day = Math.max(1, Math.min(7, o.optInt("day", 1)));
            c.start = Math.max(1, o.optInt("start", 1));
            c.end = Math.max(c.start, o.optInt("end", c.start));
            JSONArray w = o.optJSONArray("weeks");
            if (w != null && w.length() >= 2) { c.w0 = w.optInt(0, 1); c.w1 = w.optInt(1, 18); }
            JSONArray rg = o.optJSONArray("ranges");
            if (rg != null && rg.length() > 0) {
                java.util.List<int[]> rs = new java.util.ArrayList<>();
                for (int k = 0; k < rg.length(); k++) {
                    JSONArray one = rg.optJSONArray(k);
                    if (one != null && one.length() >= 2) rs.add(new int[]{one.optInt(0), one.optInt(1)});
                }
                if (!rs.isEmpty()) c.ranges = rs.toArray(new int[0][]);
                JSONArray first = rg.optJSONArray(0);
                if (first != null && first.length() >= 2) { c.w0 = first.optInt(0, c.w0); c.w1 = first.optInt(1, c.w1); }
            }
            out.add(c);
        }
        return out;
    }

    List<Course> coursesOfWeek(int week) {
        List<Course> out = new ArrayList<>();
        for (Course c : allCourses()) if (c.inWeek(week)) out.add(c);
        return out;
    }

    List<Course> coursesOfDay(int week, int day) {
        List<Course> out = new ArrayList<>();
        for (Course c : coursesOfWeek(week)) if (c.day == day) out.add(c);
        out.sort((a, b) -> Integer.compare(a.start, b.start));
        return out;
    }

    Course byId(String id) {
        for (Course c : allCourses()) if (c.id.equals(id)) return c;
        return null;
    }

    void addCourse(Course c) {
        try {
            JSONObject o = new JSONObject();
            o.put("id", c.id);
            o.put("name", c.name);
            o.put("teacher", c.teacher);
            o.put("room", c.room);
            o.put("color", c.color);
            o.put("day", c.day);
            o.put("start", c.start);
            o.put("end", c.end);
            JSONArray w = new JSONArray();
            w.put(c.w0); w.put(c.w1);
            o.put("weeks", w);
            JSONArray rg = new JSONArray();
            JSONArray r0 = new JSONArray();
            r0.put(c.w0); r0.put(c.w1);
            rg.put(r0);
            o.put("ranges", rg);
            coursesJson().put(o);
        } catch (Throwable ignored) { }
    }

    void removeCourse(String id) {
        JSONArray arr = coursesJson();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && id.equals(o.optString("id"))) { arr.remove(i); return; }
        }
    }

    // ---------- 笔记 ----------

    String note(String courseId) {
        JSONObject n = root.optJSONObject("courseNotes");
        return n == null ? "" : n.optString(courseId, "");
    }

    void setNote(String courseId, String text) {
        try {
            JSONObject n = root.optJSONObject("courseNotes");
            if (n == null) { n = new JSONObject(); root.put("courseNotes", n); }
            if (text == null || text.trim().isEmpty()) n.remove(courseId);
            else n.put(courseId, text.trim());
        } catch (Throwable ignored) { }
    }

    // ---------- 时间 ----------

    /** 学期起始日（周一） */
    static Calendar schoolNow() {
        return Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Shanghai"));
    }

    Calendar semesterStart() {
        Calendar c = schoolNow();
        String s = semester().optString("start", "");
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
            f.setTimeZone(c.getTimeZone());
            java.util.Date d = f.parse(s);
            if (d != null) { c.setTime(d); }
        } catch (Throwable ignored) { }
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    int totalWeeks() { return Math.max(1, semester().optInt("totalWeeks", 18)); }

    /** 现在是第几周（1..totalWeeks） */
    int currentWeek() {
        return Math.max(1, Math.min(totalWeeks(), weekAt(System.currentTimeMillis())));
    }

    int weekAt(long time) {
        return TeachingClock.week(time,semesterStart().getTimeInMillis());
    }

    int teachingWeek() {
        int current = weekAt(System.currentTimeMillis());
        return current >= 1 && current <= totalWeeks() ? current : 0;
    }

    List<Course> todayCourses() {
        int actual = teachingWeek();
        return actual == 0 ? new ArrayList<>() : coursesOfDay(actual,todayIndex());
    }

    /** 今天周几（1=周一 … 7=周日） */
    static int todayIndex() {
        int d = schoolNow().get(Calendar.DAY_OF_WEEK);
        return d == Calendar.SUNDAY ? 7 : d - 1;
    }

    /** 某一周某一天的公历日期 */
    Calendar dateOf(int week, int day) {
        Calendar c = (Calendar) semesterStart().clone();
        c.add(Calendar.DAY_OF_MONTH, (week - 1) * 7 + (day - 1));
        return c;
    }
}
