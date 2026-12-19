package cn.tgu.shangmao2;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;

/**
 * 运行日志：按天一个文件，只保留最近 3 天，更早的自动删掉。
 *
 * 位置：Android/data/<包名>/files/logs/run-YYYYMMDD.log
 * 内容：时间 + 级别 + 一句话（不含密码，密码只在加密报告里带）
 */
final class RunLog {

    private static final int KEEP_DAYS = 3;
    private static final String DIR = "logs";

    private RunLog() { }

    static synchronized void i(String msg) {
        write("I", msg);
    }

    static synchronized void w(String msg) {
        write("W", msg);
    }

    private static void write(String level, String msg) {
        Context ctx = AppCtx.get();
        if (ctx == null || msg == null) return;
        try {
            File dir = Storage.logDir(ctx);
            if (!dir.exists()) dir.mkdirs();
            String day = new SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(new Date());
            File f = new File(dir, "run-" + day + ".log");
            if (f.length() > 512 * 1024) return;   // 单文件 512KB 上限，防刷爆
            String ts = new SimpleDateFormat("HH:mm:ss.SSS", Locale.CHINA).format(new Date());
            FileOutputStream out = new FileOutputStream(f, true);
            out.write((ts + " " + level + " " + msg + "\n").getBytes("UTF-8"));
            out.close();
            prune(dir);
        } catch (Throwable ignored) { }
    }

    /** 运行日志与崩溃日志各保留最近 KEEP_DAYS 个文件（按文件名里的日期排序） */
    private static void prune(File dir) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        prunePrefix(fs, "run-");
        prunePrefix(fs, "crash-");
    }

    private static void prunePrefix(File[] all, final String prefix) {
        java.util.List<File> list = new java.util.ArrayList<File>();
        for (File f : all) if (f.getName().startsWith(prefix)) list.add(f);
        if (list.size() <= KEEP_DAYS) return;
        java.util.Collections.sort(list, new Comparator<File>() {
            @Override
            public int compare(File a, File b) { return a.getName().compareTo(b.getName()); }
        });
        for (int i = 0; i < list.size() - KEEP_DAYS; i++) {
            try { list.get(i).delete(); } catch (Throwable ignored) { }
        }
    }
    /** 读出最近 days 天日志（给报告用） */
    static synchronized String dump(Context ctx, int days) {
        StringBuilder sb = new StringBuilder();
        try {
            File dir = Storage.logDir(ctx);
            File[] fs = dir.listFiles();
            if (fs == null) return "";
            Arrays.sort(fs, new Comparator<File>() {
                @Override
                public int compare(File a, File b) { return a.getName().compareTo(b.getName()); }
            });
            int from = Math.max(0, fs.length - days);
            for (int i = from; i < fs.length; i++) {
                sb.append("===== ").append(fs[i].getName()).append(" =====\n");
                byte[] buf = new byte[(int) fs[i].length()];
                java.io.FileInputStream in = new java.io.FileInputStream(fs[i]);
                in.read(buf);
                in.close();
                sb.append(new String(buf, "UTF-8"));
                if (sb.length() > 200000) break;
            }
        } catch (Throwable ignored) { }
        return sb.toString();
    }
}
