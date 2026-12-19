package cn.tgu.shangmao2;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;

import java.io.File;

/**
 * 统一管理「公开文件夹」的位置：
 *
 *   /storage/emulated/0/Yxin助手/日志存放/run-YYYYMMDD.log
 *   /storage/emulated/0/Yxin助手/问题报告/report-*.tgu
 *
 * Android 11+ 要写共享存储根目录，必须拿到「所有文件访问」权限
 * （MANAGE_EXTERNAL_STORAGE，用户在系统设置里授权）；没授权时退回 App 私有外部目录，
 * 功能不至于失败。
 */
final class Storage {

    static final String ROOT_NAME = "Yxin助手";
    static final String DIR_LOGS = "日志存放";
    static final String DIR_REPORTS = "问题报告";

    private Storage() { }

    /** 是否已经有「所有文件访问」权限 */
    static boolean granted(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                return Environment.isExternalStorageManager();
            }
            return ctx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 公开根目录 /storage/emulated/0/Yxin助手（没有权限或建不出来时返回 null） */
    static File publicRoot(Context ctx) {
        if (!granted(ctx)) return null;
        try {
            File root = new File(Environment.getExternalStorageDirectory(), ROOT_NAME);
            if (!root.exists() && !root.mkdirs()) return null;
            return root;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 目标子目录；拿不到公开目录时退回 Android/data/<pkg>/files/<fallback> */
    static File dir(Context ctx, String child, String fallback) {
        File root = publicRoot(ctx);
        if (root != null) {
            File d = new File(root, child);
            if (d.exists() || d.mkdirs()) return d;
        }
        File base = ctx.getExternalFilesDir(null);
        File d = new File(base, fallback);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File logDir(Context ctx) {
        return dir(ctx, DIR_LOGS, "logs");
    }

    static File reportDir(Context ctx) {
        return dir(ctx, DIR_REPORTS, "reports");
    }

    /** 跳系统设置让用户授权「所有文件访问」 */
    static void request(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                i.setData(Uri.parse("package:" + ctx.getPackageName()));
                ctx.startActivity(i);
            } else if (Build.VERSION.SDK_INT >= 23) {
                Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + ctx.getPackageName()));
                ctx.startActivity(i);
            }
        } catch (Throwable t) {
            try {
                Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                ctx.startActivity(i);
            } catch (Throwable ignored) { }
        }
    }
}
