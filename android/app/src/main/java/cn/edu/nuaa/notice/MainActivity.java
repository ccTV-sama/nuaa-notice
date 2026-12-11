package cn.edu.nuaa.notice;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 主界面：本机直连教务处四个栏目，本地解析 + 分类 + 摘要。 */
public class MainActivity extends Activity {

    private static final String PREFS = "nuaa_notice";
    private static final String KEY_UPDATED = "updatedAt";
    private static final long STALE_MS = 30 * 60 * 1000L;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Notice> notices = new ArrayList<Notice>();
    private final List<Notice> shown = new ArrayList<Notice>();

    private LinearLayout root;
    private LinearLayout chipBar;
    private ListView list;
    private ProgressBar bar;
    private TextView statusText;
    private TextView subText;
    private TextView refreshText;

    private String filter = "全部";
    private boolean onlyDeadline = false;
    private boolean loading = false;
    private long updatedAt = 0L;

    private final NoticeAdapter adapter = new NoticeAdapter();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        loadCache();
        boolean stale = updatedAt <= 0 || System.currentTimeMillis() - updatedAt > STALE_MS;
        if (notices.isEmpty() || stale) refresh();
        else status("上次抓取：" + timeText(updatedAt) + " · 可下拉刷新");
    }

    // ------------------------------------------------------------------ 界面

    private void buildUi() {
        root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);

        // 顶部标题栏
        LinearLayout header = Ui.column(this);
        header.setBackgroundColor(Ui.PRIMARY);
        int hp = Ui.dp(this, 16);
        header.setPadding(hp, Ui.dp(this, 14), hp, Ui.dp(this, 14));

        LinearLayout topRow = Ui.row(this);
        TextView title = Ui.text(this, "南航教务通知", 20, 0xFFFFFFFF, true);
        topRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        refreshText = Ui.text(this, "刷新", 13, 0xFFFFFFFF, false);
        refreshText.setBackground(Ui.round(this, 0x33FFFFFF, 14));
        refreshText.setPadding(Ui.dp(this, 14), Ui.dp(this, 6), Ui.dp(this, 14), Ui.dp(this, 6));
        refreshText.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refresh();
            }
        });
        topRow.addView(refreshText);

        TextView more = Ui.text(this, "关于", 13, 0xD9FFFFFF, false);
        more.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6));
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAbout();
            }
        });
        topRow.addView(more);
        header.addView(topRow);

        subText = Ui.text(this, "本机直连 aao.nuaa.edu.cn，无需服务器", 11, 0xCCFFFFFF, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(this, 4);
        header.addView(subText, subLp);
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 分类筛选
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setBackgroundColor(0xFFFFFFFF);
        chipBar = Ui.row(this);
        int cbp = Ui.dp(this, 10);
        chipBar.setPadding(cbp, Ui.dp(this, 8), cbp, Ui.dp(this, 8));
        hs.addView(chipBar);
        root.addView(hs, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 状态条
        LinearLayout statusRow = Ui.row(this);
        int sp = Ui.dp(this, 14);
        statusRow.setPadding(sp, Ui.dp(this, 6), sp, Ui.dp(this, 6));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        bar.setVisibility(View.GONE);
        statusRow.addView(bar, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
        statusText = Ui.text(this, "", 11.5f, Ui.SUB, false);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        stLp.leftMargin = Ui.dp(this, 8);
        statusRow.addView(statusText, stLp);
        root.addView(statusRow);

        // 列表
        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setCacheColorHint(0);
        list.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 16));
        list.setClipToPadding(false);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (position < 0 || position >= shown.size()) return;
                openDetail(shown.get(position));
            }
        });
        list.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (position < 0 || position >= shown.size()) return false;
                Notice n = shown.get(position);
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("url", n.url));
                toast("已复制链接，可在浏览器打开");
                return true;
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private void rebuildChips() {
        chipBar.removeAllViews();
        final Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
        counts.put("全部", notices.size());
        for (Notice n : notices) {
            Integer c = counts.get(n.category);
            counts.put(n.category, c == null ? 1 : c + 1);
        }
        List<String> order = new ArrayList<String>();
        order.add("全部");
        for (Analyzer.Category cat : Analyzer.CATEGORIES) {
            if (counts.containsKey(cat.key)) order.add(cat.key);
        }
        if (counts.containsKey("其他通知")) order.add("其他通知");

        for (String key : order) {
            int count = counts.get(key) == null ? 0 : counts.get(key);
            final String cat = key;
            boolean active = filter.equals(key);
            TextView chip = Ui.text(this, key + " " + count, 12,
                    active ? 0xFFFFFFFF : 0xFF4B5563, active);
            chip.setBackground(Ui.round(this, active ? Ui.PRIMARY : 0xFFF1F3F8, 14));
            chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    filter = cat;
                    render();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 6);
            chipBar.addView(chip, lp);
        }

        // 只看有截止
        TextView dlChip = Ui.text(this, "只看有截止", 12,
                onlyDeadline ? 0xFFFFFFFF : 0xFF4B5563, onlyDeadline);
        dlChip.setBackground(Ui.round(this, onlyDeadline ? Ui.WARN : 0xFFF1F3F8, 14));
        dlChip.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        dlChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onlyDeadline = !onlyDeadline;
                render();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(this, 6);
        chipBar.addView(dlChip, lp);
    }

    // ------------------------------------------------------------------ 数据

    private void loadCache() {
        Store.Cached cached = Store.load(this);
        updatedAt = cached.updatedAt;
        if (updatedAt <= 0) {
            SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
            updatedAt = p.getLong(KEY_UPDATED, 0L);
        }
        notices.clear();
        notices.addAll(cached.list);
        Store.memory = notices;
        render();
    }

    private void refresh() {
        if (loading) return;
        if (!networkReady()) {
            status("当前没有网络连接，先显示上次抓到的内容");
            toast("没有网络，稍后可在有网时点右上角刷新");
            return;
        }
        loading = true;
        bar.setVisibility(View.VISIBLE);
        refreshText.setText("抓取中");
        status("正在连接教务处站点…");

        final Crawl.Options opt = new Crawl.Options();
        opt.pagesPerColumn = 2;
        opt.detailLimit = 40;
        opt.detailThreads = 5;

        new Thread(new Runnable() {
            @Override
            public void run() {
                final Crawl.Result result = Crawl.crawl(opt, new Crawl.Progress() {
                    @Override
                    public void onStep(final String message, int done, int total) {
                        ui.post(new Runnable() {
                            @Override
                            public void run() {
                                status(message);
                            }
                        });
                    }
                });
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        applyResult(result);
                    }
                });
            }
        }, "nuaa-crawl").start();
    }

    private void applyResult(Crawl.Result result) {
        loading = false;
        bar.setVisibility(View.GONE);
        refreshText.setText("刷新");

        if (!result.notices.isEmpty()) {
            notices.clear();
            notices.addAll(result.notices);
            updatedAt = result.finishedAt;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putLong(KEY_UPDATED, updatedAt).apply();
            Store.memory = notices;
            Store.save(this, notices, updatedAt);
            render();
            status("更新完成 · " + notices.size() + " 条 · 正文 " + result.detailOk + " 篇");
            if (result.detailFailed > 0) {
                toast("有 " + result.detailFailed + " 篇正文没取到，已按列表摘要展示");
            }
        } else {
            status(TextUtils.isEmpty(result.error) ? "没有取到通知，晚点再试" : result.error);
            toast("抓取失败，先看缓存内容");
        }
    }

    private void render() {
        shown.clear();
        for (Notice n : notices) {
            if (!"全部".equals(filter) && !filter.equals(n.category)) continue;
            if (onlyDeadline && n.deadlines.isEmpty()) continue;
            shown.add(n);
        }
        Collections.sort(shown, new Comparator<Notice>() {
            @Override
            public int compare(Notice a, Notice b) {
                String da = a.date == null ? "" : a.date;
                String db = b.date == null ? "" : b.date;
                int c = db.compareTo(da);
                if (c != 0) return c;
                return Integer.compare(b.importance, a.importance);
            }
        });
        rebuildChips();
        adapter.notifyDataSetChanged();
        if (notices.isEmpty()) {
            subText.setText("本机直连 aao.nuaa.edu.cn，无需服务器");
        } else {
            subText.setText("共 " + notices.size() + " 条 · 更新于 " + timeText(updatedAt));
        }
    }

    private void status(String s) {
        statusText.setText(s);
    }

    private String timeText(long ts) {
        if (ts <= 0) return "—";
        return new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(ts));
    }

    private boolean networkReady() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Exception e) {
            return true;
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private void openDetail(Notice n) {
        Intent i = new Intent(this, DetailActivity.class);
        i.putExtra("key", n.key());
        startActivity(i);
    }

    private void showAbout() {
        String msg = "南航教务通知 v2.0\n\n"
                + "· 手机直接访问四个栏目：教学服务 / 学生培养 / 教学建设 / 教学资源\n"
                + "· 抓取、正文解析、分类和摘要全部在本机完成，不经过任何服务器\n"
                + "· 支持分类筛选、截止时间提醒、附件直达、链接复制\n"
                + "· 内容版权归南京航空航天大学教务部所有";
        new android.app.AlertDialog.Builder(this)
                .setTitle("关于")
                .setMessage(msg)
                .setPositiveButton("好", null)
                .show();
    }

    // ------------------------------------------------------------------ 列表

    private class NoticeAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (position < 0 || position >= shown.size()) return Ui.column(MainActivity.this);
            Notice n = shown.get(position);

            LinearLayout wrap = Ui.column(MainActivity.this);
            wrap.setPadding(0, 0, 0, Ui.dp(MainActivity.this, 9));

            LinearLayout card = Ui.column(MainActivity.this);
            card.setBackground(Ui.round(MainActivity.this, Ui.CARD, 12));
            int p = Ui.dp(MainActivity.this, 13);
            card.setPadding(p, Ui.dp(MainActivity.this, 12), p, Ui.dp(MainActivity.this, 12));

            int catColor = Ui.color(n.categoryColor, 0xFF6B7280);

            LinearLayout r1 = Ui.row(MainActivity.this);
            TextView cat = Ui.chip(MainActivity.this, n.category, Ui.lighten(catColor, 0.86), catColor, 10.5f);
            r1.addView(cat);

            TextView col = Ui.text(MainActivity.this, n.columnName, 10.5f, Ui.SUB, false);
            LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            colLp.leftMargin = Ui.dp(MainActivity.this, 7);
            r1.addView(col, colLp);

            r1.addView(new View(MainActivity.this), new LinearLayout.LayoutParams(
                    0, 1, 1f));

            if (n.importance >= 70) {
                TextView hot = Ui.chip(MainActivity.this, "重要", 0x14E5484D, Ui.URGENT, 10.5f);
                LinearLayout.LayoutParams hotLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                hotLp.rightMargin = Ui.dp(MainActivity.this, 6);
                r1.addView(hot, hotLp);
            }
            TextView date = Ui.text(MainActivity.this, n.date == null ? "" : n.date, 10.5f, Ui.SUB, false);
            r1.addView(date);
            card.addView(r1);

            TextView title = Ui.text(MainActivity.this, n.title, 15f, Ui.TEXT, true);
            title.setMaxLines(3);
            title.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.topMargin = Ui.dp(MainActivity.this, 7);
            card.addView(title, tLp);

            if (!TextUtils.isEmpty(n.abstractText)) {
                TextView abs = Ui.text(MainActivity.this, n.abstractText, 12.5f, 0xFF4B5563, false);
                abs.setMaxLines(3);
                abs.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                aLp.topMargin = Ui.dp(MainActivity.this, 6);
                card.addView(abs, aLp);
            }

            LinearLayout r3 = Ui.row(MainActivity.this);
            LinearLayout.LayoutParams r3Lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            r3Lp.topMargin = Ui.dp(MainActivity.this, 9);

            if (!n.deadlines.isEmpty()) {
                Notice.Deadline d = n.deadlines.get(0);
                int days = Analyzer.daysBetweenToday(d.iso);
                String label;
                int fill;
                int fg;
                if (days < 0) {
                    label = "已截止 " + d.shortLabel();
                    fill = 0xFFF1F3F8;
                    fg = 0xFF8B93A3;
                } else if (days == 0) {
                    label = "今天 " + (d.time.isEmpty() ? "" : d.time);
                    fill = 0x1AE5484D;
                    fg = Ui.URGENT;
                } else if (days <= 3) {
                    label = days == 1 ? "明天 " + d.shortLabel() : "还有 " + days + " 天 · " + d.shortLabel();
                    fill = 0x14E5484D;
                    fg = Ui.URGENT;
                } else {
                    label = days + " 天后 · " + d.shortLabel();
                    fill = 0x14F76707;
                    fg = Ui.WARN;
                }
                TextView dl = Ui.chip(MainActivity.this, "⏰ " + label, fill, fg, 10.5f);
                r3.addView(dl);
            }

            if (!n.attachments.isEmpty()) {
                TextView att = Ui.chip(MainActivity.this, "📎 " + n.attachments.size(), 0xFFF1F3F8, Ui.SUB, 10.5f);
                LinearLayout.LayoutParams attLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                attLp.leftMargin = Ui.dp(MainActivity.this, 6);
                r3.addView(att, attLp);
            }

            if (n.clicks > 0) {
                TextView ck = Ui.text(MainActivity.this, n.clicks + " 次浏览", 10.5f, 0xFF9AA1AE, false);
                LinearLayout.LayoutParams ckLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                ck.setGravity(Gravity.END);
                r3.addView(ck, ckLp);
            }
            card.addView(r3, r3Lp);

            wrap.addView(card, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return wrap;
        }
    }
}
