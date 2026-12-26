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
        if (end == 0 || (minutes != lastMinutes && (end <= now || Math.abs(end - target) >= 45000)))
            end = target;
        lastMinutes = minutes;
    }

    /** 订单详情的预计完成时间，忽略秒级抖动 */
    void setEnd(long target, long now) {
        if (target <= now || target - now > 86400000L) {
            end = 0;
            lastMinutes = 0;
            return;
        }
        if (end > now && Math.abs(end - target) < 5000) return;
        end = target;
        lastMinutes = Math.max(1, (int) Math.ceil((target - now) / 60000.0));
    }

    String remaining(long now) {
        long seconds = (end - now + 999) / 1000;
        if (seconds <= 0 || seconds > 86400) return "";
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }
}
