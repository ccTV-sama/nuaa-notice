package cn.edu.nuaa.notice;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 纯代码建界面的小工具（不依赖任何 UI 库）。 */
final class Ui {

    static final int BG = 0xFFF3F5F9;
    static final int CARD = 0xFFFFFFFF;
    static final int PRIMARY = 0xFF2F6FED;
    static final int TEXT = 0xFF1B2333;
    static final int SUB = 0xFF6B7280;
    static final int LINE = 0xFFE5E8EF;
    static final int URGENT = 0xFFE5484D;
    static final int WARN = 0xFFF76707;

    private Ui() {}

    static int dp(Context c, float v) {
        return (int) (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()) + 0.5f);
    }

    static GradientDrawable round(Context c, int fillColor, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fillColor);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    static GradientDrawable roundStroke(Context c, int fillColor, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable d = round(c, fillColor, radiusDp);
        d.setStroke(dp(c, strokeDp), strokeColor);
        return d;
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(dp(c, 2), 1f);
        return t;
    }

    /** 小圆角标签。 */
    static TextView chip(Context c, String label, int fill, int textColor, float sp) {
        TextView t = text(c, label, sp, textColor, false);
        t.setBackground(round(c, fill, 6));
        t.setPadding(dp(c, 7), dp(c, 2), dp(c, 7), dp(c, 2));
        t.setSingleLine(true);
        return t;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(android.view.Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.7f)));
        v.setLayoutParams(lp);
        return v;
    }

    static void space(View v, Context c, int h) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(c, h));
        v.setLayoutParams(lp);
    }

    /** #rrggbb → int，失败返回兜底色。 */
    static int color(String hex, int fallback) {
        try {
            return Color.parseColor(hex);
        } catch (Exception e) {
            return fallback;
        }
    }

    static int lighten(int color, double ratio) {
        int r = (int) (Color.red(color) + (255 - Color.red(color)) * ratio);
        int g = (int) (Color.green(color) + (255 - Color.green(color)) * ratio);
        int b = (int) (Color.blue(color) + (255 - Color.blue(color)) * ratio);
        return Color.rgb(Math.min(255, r), Math.min(255, g), Math.min(255, b));
    }
}
