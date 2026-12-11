package cn.edu.nuaa.notice;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/** 抓取编排：四个栏目列表 → 详情补全 → 分类/摘要/截止时间。纯 Java，PC 与手机共用。 */
public final class Crawl {

    public interface Progress {
        /** 进度回调，在后台线程触发，实现方自行切主线程。 */
        void onStep(String message, int done, int total);
    }

    public static class Result {
        public final List<Notice> notices = new ArrayList<>();
        public int columnsOk = 0;
        public int columnsFailed = 0;
        public int detailOk = 0;
        public int detailFailed = 0;
        public long startedAt = System.currentTimeMillis();
        public long finishedAt = 0;
        public String error = "";
    }

    private Crawl() {}

    public static class Options {
        public int pagesPerColumn = 2;
        public int detailLimit = 30;
        public int detailThreads = 4;
    }

    /** 全量抓取。会阻塞，调用方放到后台线程。 */
    public static Result crawl(Options opt, Progress progress) {
        Result result = new Result();
        progress(progress, "正在连接教务处站点…", 0, 1);

        List<Notice> raw = new ArrayList<>();
        for (Source.Column c : Source.COLUMNS) {
            progress(progress, "读取栏目：" + c.name, 0, 1);
            try {
                List<Notice> items = Source.crawlColumn(c, Math.max(1, opt.pagesPerColumn));
                if (items.isEmpty()) result.columnsFailed++;
                else {
                    result.columnsOk++;
                    raw.addAll(items);
                }
            } catch (Exception e) {
                result.columnsFailed++;
            }
        }

        List<Notice> merged = dedupe(raw);
        Collections.sort(merged, new Comparator<Notice>() {
            @Override
            public int compare(Notice a, Notice b) {
                int c = safe(b.date).compareTo(safe(a.date));
                return c != 0 ? c : Integer.compare(b.clicks, a.clicks);
            }
        });

        int detailCount = Math.min(opt.detailLimit, merged.size());
        result.notices.addAll(merged);
        if (merged.isEmpty()) {
            result.error = "没有拿到任何通知，检查手机网络能否打开 aao.nuaa.edu.cn";
            result.finishedAt = System.currentTimeMillis();
            return result;
        }

        progress(progress, "读取正文 0/" + detailCount, 0, detailCount);
        final AtomicInteger done = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, opt.detailThreads));
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < detailCount; i++) {
            final Notice n = merged.get(i);
            futures.add(pool.submit(new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    boolean ok = false;
                    try {
                        Source.fillDetail(n);
                        ok = true;
                    } catch (Exception ignored) {
                        ok = false;
                    }
                    int d = done.incrementAndGet();
                    progress(progress, "读取正文 " + d + "/" + detailCount, d, detailCount);
                    return ok;
                }
            }));
        }
        for (Future<Boolean> f : futures) {
            try {
                if (Boolean.TRUE.equals(f.get())) result.detailOk++;
                else result.detailFailed++;
            } catch (Exception e) {
                result.detailFailed++;
            }
        }
        pool.shutdownNow();

        progress(progress, "本地分类与摘要…", detailCount, detailCount);
        for (Notice n : merged) Analyzer.analyze(n);

        result.finishedAt = System.currentTimeMillis();
        return result;
    }

    private static void progress(Progress p, String msg, int done, int total) {
        if (p != null) {
            try {
                p.onStep(msg, done, total);
            } catch (Exception ignored) {
            }
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    /** 同一篇通知可能出现在多个栏目，按 url 去重。 */
    public static List<Notice> dedupe(List<Notice> in) {
        Map<String, Notice> map = new LinkedHashMap<>();
        for (Notice n : in) {
            String key = n.url != null && !n.url.isEmpty() ? n.url : n.key();
            Notice old = map.get(key);
            if (old == null) {
                map.put(key, n);
            } else {
                if (old.listAbstract.isEmpty() && !n.listAbstract.isEmpty()) old.listAbstract = n.listAbstract;
                if (old.date.isEmpty() && !n.date.isEmpty()) old.date = n.date;
                if (old.clicks < n.clicks) old.clicks = n.clicks;
            }
        }
        return new ArrayList<>(map.values());
    }
}
