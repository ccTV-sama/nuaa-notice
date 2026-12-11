package cn.edu.nuaa.notice;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** 详情：摘要、要点、关键时间、附件、正文全文。 */
public class DetailActivity extends Activity {

    private Notice notice;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String key = getIntent().getStringExtra("key");
        for (Notice n : Store.memory) {
            if (n.key().equals(key)) {
                notice = n;
                break;
            }
        }
        if (notice == null) {
            finish();
            return;
        }
        setContentView(build());
    }

    private View build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);

        LinearLayout body = Ui.column(this);
        int p = Ui.dp(this, 16);
        body.setPadding(p, p, p, Ui.dp(this, 28));
        int catColor = Ui.color(notice.categoryColor, 0xFF6B7280);

        // 顶部：分类 + 日期
        LinearLayout top = Ui.row(this);
        TextView cat = Ui.chip(this, notice.categoryIcon + " " + notice.category,
                Ui.lighten(catColor, 0.86), catColor, 11);
        top.addView(cat);
        TextView meta = Ui.text(this, notice.columnName + " · " + notice.date, 11.5f, Ui.SUB, false);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        metaLp.leftMargin = Ui.dp(this, 8);
        meta.setGravity(android.view.Gravity.END);
        top.addView(meta, metaLp);
        body.addView(top);

        TextView title = Ui.text(this, notice.title, 19, Ui.TEXT, true);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = Ui.dp(this, 12);
        body.addView(title, tLp);

        // 摘要卡
        LinearLayout absCard = Ui.column(this);
        absCard.setBackground(Ui.round(this, 0xFFFFFFFF, 12));
        int cp = Ui.dp(this, 14);
        absCard.setPadding(cp, cp, cp, cp);
        TextView absTitle = Ui.text(this, "一句话摘要", 12, Ui.PRIMARY, true);
        absCard.addView(absTitle);
        TextView abs = Ui.text(this, TextUtils.isEmpty(notice.abstractText) ? notice.listAbstract : notice.abstractText,
                14f, Ui.TEXT, false);
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aLp.topMargin = Ui.dp(this, 6);
        absCard.addView(abs, aLp);
        LinearLayout.LayoutParams absLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        absLp.topMargin = Ui.dp(this, 12);
        body.addView(absCard, absLp);

        // 要点
        if (!notice.points.isEmpty()) {
            body.addView(section("重点内容"), marginTop(8));
            LinearLayout box = Ui.column(this);
            box.setBackground(Ui.round(this, 0xFFFFFFFF, 12));
            box.setPadding(cp, cp, cp, cp);
            int i = 0;
            for (String pt : notice.points) {
                i++;
                TextView line = Ui.text(this, i + ". " + pt, 13.5f, 0xFF374151, false);
                LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lLp.topMargin = Ui.dp(this, i == 1 ? 0 : 8);
                box.addView(line, lLp);
            }
            body.addView(box, marginTop(6));
        }

        // 关键时间
        if (!notice.deadlines.isEmpty()) {
            body.addView(section("关键时间"), marginTop(14));
            LinearLayout box = Ui.column(this);
            box.setBackground(Ui.round(this, 0xFFFFFFFF, 12));
            box.setPadding(cp, cp, cp, cp);
            int idx = 0;
            for (Notice.Deadline d : notice.deadlines) {
                idx++;
                int days = Analyzer.daysBetweenToday(d.iso);
                LinearLayout row = Ui.row(this);
                TextView when = Ui.text(this, d.iso + (TextUtils.isEmpty(d.time) ? "" : " " + d.time),
                        13.5f, Ui.TEXT, true);
                row.addView(when, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                String badge;
                int fg;
                if (days < 0) {
                    badge = "已过";
                    fg = 0xFF9AA1AE;
                } else if (days == 0) {
                    badge = "今天";
                    fg = Ui.URGENT;
                } else {
                    badge = "还有 " + days + " 天";
                    fg = days <= 3 ? Ui.URGENT : Ui.WARN;
                }
                row.addView(Ui.chip(this, badge, Ui.lighten(fg, 0.88), fg, 11));
                LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rowLp.topMargin = Ui.dp(this, idx == 1 ? 4 : 10);
                box.addView(row, rowLp);

                if (!TextUtils.isEmpty(d.context)) {
                    TextView ctx = Ui.text(this, "…" + d.context + "…", 11.5f, Ui.SUB, false);
                    LinearLayout.LayoutParams ctxLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    ctxLp.topMargin = Ui.dp(this, 3);
                    box.addView(ctx, ctxLp);
                }
            }
            body.addView(box, marginTop(6));
        }

        // 附件
        if (!notice.attachments.isEmpty()) {
            body.addView(section("附件"), marginTop(14));
            LinearLayout box = Ui.column(this);
            box.setBackground(Ui.round(this, 0xFFFFFFFF, 12));
            box.setPadding(cp, Ui.dp(this, 6), cp, Ui.dp(this, 6));
            for (final Notice.Attach a : notice.attachments) {
                TextView item = Ui.text(this, "📎 " + a.name, 13f, Ui.PRIMARY, false);
                item.setPadding(0, Ui.dp(this, 9), 0, Ui.dp(this, 9));
                item.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        openUrl(a.url);
                    }
                });
                box.addView(item);
                box.addView(Ui.divider(this));
            }
            body.addView(box, marginTop(6));
        }

        // 标签 / 关键词
        if (!notice.tags.isEmpty() || !notice.keywords.isEmpty()) {
            LinearLayout tags = Ui.row(this);
            tags.setPadding(0, 0, 0, 0);
            for (String t : notice.tags) {
                TextView chip = Ui.chip(this, t, 0xFFEAF0FF, Ui.PRIMARY, 10.5f);
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                l.rightMargin = Ui.dp(this, 6);
                l.topMargin = Ui.dp(this, 6);
                tags.addView(chip, l);
            }
            body.addView(tags, marginTop(12));
        }

        // 正文
        body.addView(section("通知全文"), marginTop(14));
        LinearLayout textBox = Ui.column(this);
        textBox.setBackground(Ui.round(this, 0xFFFFFFFF, 12));
        textBox.setPadding(cp, cp, cp, cp);
        String content = TextUtils.isEmpty(notice.text) ? notice.listAbstract : notice.text;
        if (TextUtils.isEmpty(content)) content = "（这篇没有取到正文，可以点下面的按钮到原网页查看）";
        TextView tv = Ui.text(this, content, 13.5f, 0xFF374151, false);
        tv.setTextIsSelectable(true);
        textBox.addView(tv);
        body.addView(textBox, marginTop(6));

        // 打开原网页
        TextView open = Ui.text(this, "在浏览器中打开原网页", 14, 0xFFFFFFFF, true);
        open.setGravity(android.view.Gravity.CENTER);
        open.setBackground(Ui.round(this, Ui.PRIMARY, 10));
        open.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl(notice.url);
            }
        });
        body.addView(open, marginTop(18));

        scroll.addView(body);
        return scroll;
    }

    private TextView section(String s) {
        TextView t = Ui.text(this, s, 13, 0xFF111827, true);
        return t;
    }

    private LinearLayout.LayoutParams marginTop(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, dp);
        return lp;
    }

    private void openUrl(String url) {
        if (TextUtils.isEmpty(url)) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "没有可用的浏览器", Toast.LENGTH_SHORT).show();
        }
    }
}
