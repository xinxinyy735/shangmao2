package cn.tgu.shangmao2;

public final class WashTimingTest {
    public static void main(String[] args) {
        WashTiming clock = new WashTiming();
        clock.update(12, 0);
        clock.update(12, 40000);
        if (!clock.remaining(92000).equals("10:28")) throw new AssertionError("resume");
        if (!clock.remaining(720000).isEmpty()) throw new AssertionError("expired");
        clock.update(3, 100000);
        if (!clock.remaining(104000).equals("02:56")) throw new AssertionError("correction");
        clock.update(0, 105000);
        if (!clock.remaining(106000).isEmpty()) throw new AssertionError("unknown");
        System.out.println("4 wash timing checks passed");
    }
}
