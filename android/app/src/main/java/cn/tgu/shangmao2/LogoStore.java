package cn.tgu.shangmao2;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * 自定义 Logo 的存取。
 *
 * 默认用学校校徽（drawable-nodpi/school_crest.png）；用户在「我的」里换过之后，
 * 图片会复制到 files/logo.png，之后欢迎页、登录页、我的页都优先用它。
 */
final class LogoStore {

    private static final String NAME = "logo.png";

    private LogoStore() { }

    static File file(Context ctx) {
        return new File(ctx.getFilesDir(), NAME);
    }

    static boolean has(Context ctx) {
        File f = file(ctx);
        return f != null && f.exists() && f.length() > 0;
    }

    /** 读出自定义 logo；没设置或解码失败返回 null */
    static Bitmap load(Context ctx) {
        if (!has(ctx)) return null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 2;
            return BitmapFactory.decodeFile(file(ctx).getAbsolutePath(), o);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 把用户选中的图片复制进私有目录（缩放交给 ImageView，这里只保证不太大） */
    static boolean save(Context ctx, InputStream in) {
        File tmp = new File(ctx.getFilesDir(), NAME + ".tmp");
        try {
            FileOutputStream out = new FileOutputStream(tmp);
            byte[] buf = new byte[8192];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                total += n;
                if (total > 8L * 1024 * 1024) break;   // 8MB 上限，别把用户几十兆的图塞进来
            }
            out.close();
            File dst = file(ctx);
            if (dst.exists()) dst.delete();
            return tmp.renameTo(dst);
        } catch (Throwable t) {
            try { tmp.delete(); } catch (Throwable ignored) { }
            return false;
        } finally {
            try { in.close(); } catch (Throwable ignored) { }
        }
    }

    static void clear(Context ctx) {
        try { file(ctx).delete(); } catch (Throwable ignored) { }
    }
}
