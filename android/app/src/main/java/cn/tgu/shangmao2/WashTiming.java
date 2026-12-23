package cn.tgu.shangmao2;

import java.util.Locale;

final class WashTiming {
    long end;
    int lastMinutes;

    void update(int minutes, long now) {
        if (minutes <= 0 || minutes > 1440) {
            end = 0;
            lastMinutes = 0;
            return;
        }
        long target = now + minutes * 60000L;
        if (end <= now || (minutes != lastMinutes && Math.abs(end - target) >= 45000))
            end = target;
        lastMinutes = minutes;
    }

    String remaining(long now) {
        long seconds = (end - now + 999) / 1000;
        if (seconds <= 0 || seconds > 86400) return "";
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }
}
