package cn.tgu.shangmao2;

final class TeachingClock {
    // Times are epoch millis measured from the first Monday at Shanghai midnight.
    static int week(long time, long start) {
        return (int)Math.floor((time-start)/604800000.0) + 1;
    }
    static int[] range(String input,int total) {
        String[] parts = input.trim().split("-",-1);
        if (parts.length > 2) return null;
        try {
            int first = Integer.parseInt(parts[0].trim());
            int last = parts.length == 1 ? first : Integer.parseInt(parts[1].trim());
            return first > 0 && last >= first && last <= total ? new int[]{first,last} : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }
    static boolean live(int now, int start, int end) {
        return start <= now && now < end;
    }
    static int swipe(int page,int count,float offset,float width,float density) {
        int next = page + (offset < 0 ? 1 : -1);
        return next >= 1 && next <= count && Math.abs(offset) >= Math.min(64*density,width*0.22f)
                ? next : page;
    }
}
