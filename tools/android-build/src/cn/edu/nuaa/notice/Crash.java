package cn.edu.nuaa.notice;

import android.content.Context;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 崩溃现场记录：把异常写到 filesDir/last-crash.txt，
 * 下次启动时在首页顶部显示、可一键复制，这样没有 adb 也能定位问题。
 */
public final class Crash {

    private static final String NAME = "last-crash.txt";
    private static boolean installed = false;

    private Crash() {}

    public static String format(Thread t, Throwable e) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        pw.println("时间: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date()));
        pw.println("设备: " + Build.MANUFACTURER + " " + Build.MODEL
                + " / Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        pw.println("线程: " + (t == null ? "?" : t.getName()));
        pw.println("版本: " + version());
        if (e != null) {
            pw.println();
            e.printStackTrace(pw);
        }
        pw.flush();
        return sw.toString();
    }

    private static String version() {
        try {
            return "2.2";
        } catch (Throwable ignored) {
            return "?";
        }
    }

    public static void write(Context ctx, Thread t, Throwable e) {
        if (ctx == null || e == null) return;
        try {
            File f = new File(ctx.getFilesDir(), NAME);
            FileOutputStream out = new FileOutputStream(f);
            try {
                out.write(format(t, e).getBytes("UTF-8"));
                out.flush();
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    public static String last(Context ctx) {
        if (ctx == null) return null;
        try {
            File f = new File(ctx.getFilesDir(), NAME);
            if (!f.exists() || f.length() <= 0) return null;
            FileInputStream in = new FileInputStream(f);
            try {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                return new String(bos.toByteArray(), "UTF-8");
            } finally {
                in.close();
            }
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static void clear(Context ctx) {
        if (ctx == null) return;
        try {
            new File(ctx.getFilesDir(), NAME).delete();
        } catch (Throwable ignored) {
        }
    }

    /** 装在 Application 启动时，任何线程的未捕获异常都会落盘。 */
    public static void install(final Context ctx) {
        if (installed) return;
        installed = true;
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread t, Throwable e) {
                try {
                    write(ctx.getApplicationContext(), t, e);
                } catch (Throwable ignored) {
                }
                if (prev != null && prev != this) {
                    try {
                        prev.uncaughtException(t, e);
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }
}
