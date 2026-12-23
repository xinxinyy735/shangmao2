package cn.tgu.shangmao2;

public final class TeachingClockTest {
    public static void main(String[] args) throws Exception {
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Los_Angeles"));
        java.util.Calendar start = Data.schoolNow();
        int today = Data.todayIndex();
        start.add(java.util.Calendar.DATE,1-today);
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyy-MM-dd",java.util.Locale.ROOT);
        fmt.setTimeZone(start.getTimeZone());
        org.json.JSONObject semester = new org.json.JSONObject().put("start",fmt.format(start.getTime())).put("totalWeeks",18);
        org.json.JSONArray lessons = new org.json.JSONArray();
        for (int i=1;i<=2;i++) {
            lessons.put(new org.json.JSONObject().put("day",today).put("name","W"+i)
                    .put("ranges",new org.json.JSONArray().put(new org.json.JSONArray().put(i).put(i))));
        }
        java.lang.reflect.Constructor<Data> ctor = Data.class.getDeclaredConstructor(org.json.JSONObject.class);
        ctor.setAccessible(true);
        Data data = ctor.newInstance(new org.json.JSONObject().put("semester",semester).put("courses",lessons));
        if (data.coursesOfWeek(2).size()!=1 || !"W2".equals(data.coursesOfWeek(2).get(0).name) ||
            data.todayCourses().size()!=1 || !"W1".equals(data.todayCourses().get(0).name))
            throw new AssertionError("preview leaked into agenda");
        if (data.weekAt(data.dateOf(2,1).getTimeInMillis())!=2) throw new AssertionError("timezone");
        start.add(java.util.Calendar.DATE,7);
        semester.put("start",fmt.format(start.getTime()));
        if (!data.todayCourses().isEmpty()) throw new AssertionError("outside term");
        long monday = 1788710400000L, week = 604800000L;
        if (TeachingClock.week(monday-1,monday)!=0 || TeachingClock.week(monday,monday)!=1 ||
            TeachingClock.week(monday+week-1,monday)!=1 || TeachingClock.week(monday+week,monday)!=2)
            throw new AssertionError("Monday midnight");
        if (TeachingClock.live(469,470,560) || !TeachingClock.live(470,470,560) ||
            !TeachingClock.live(559,470,560) || TeachingClock.live(560,470,560))
            throw new AssertionError("period");
        if (TeachingClock.range("3",18)[1] != 3 || TeachingClock.range("3-8",18)[1] != 8 ||
            TeachingClock.range("3-",18)!=null || TeachingClock.range("3-2",18)!=null ||
            TeachingClock.range("19",18)!=null) throw new AssertionError("manual range");
        int preview = TeachingClock.swipe(1,18,-80,350,1);
        if (preview!=2 || TeachingClock.week(monday,monday)!=1 ||
            TeachingClock.swipe(2,18,80,350,1)!=1 || TeachingClock.swipe(1,18,80,350,1)!=1 ||
            TeachingClock.swipe(18,18,-80,350,1)!=18 || TeachingClock.swipe(2,18,20,350,1)!=2)
            throw new AssertionError("pager");
        System.out.println("Week isolation, live interval, paging and bounds passed");
    }
}
