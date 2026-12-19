package cn.tgu.shangmao2;

/**
 * 很小的内存日志环：把关键事件（打开页面、抓取结果、失败原因）留在内存里，
 * 生成报告时一起带走。不写文件，不常驻，最多 200 条。
 */
final class LogRing {

    private static final int MAX = 200;
    private static final String[] BUF = new String[MAX];
    private static int pos = 0;
    private static int count = 0;

    private LogRing() { }

    static synchronized void add(String line) {
        if (line == null) return;
        BUF[pos] = line.length() > 300 ? line.substring(0, 300) : line;
        pos = (pos + 1) % MAX;
        if (count < MAX) count++;
    }

    static synchronized String tail() {
        StringBuilder sb = new StringBuilder();
        int start = count == MAX ? pos : 0;
        for (int i = 0; i < count; i++) {
            String s = BUF[(start + i) % MAX];
            if (s != null) sb.append(s).append('\n');
        }
        return sb.toString();
    }
}
