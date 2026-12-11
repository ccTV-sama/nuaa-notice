import cn.edu.nuaa.notice.Analyzer;
import cn.edu.nuaa.notice.Crawl;
import cn.edu.nuaa.notice.Notice;

/** PC 端自测：不依赖 Android，直接跑真实站点抓取 + 分类摘要。 */
public class SelfTest {

    public static void main(String[] args) throws Exception {
        int pages = args.length > 0 ? Integer.parseInt(args[0]) : 1;
        int details = args.length > 1 ? Integer.parseInt(args[1]) : 6;

        Crawl.Options opt = new Crawl.Options();
        opt.pagesPerColumn = pages;
        opt.detailLimit = details;

        long t0 = System.currentTimeMillis();
        Crawl.Result r = Crawl.crawl(opt, new Crawl.Progress() {
            @Override
            public void onStep(String message, int done, int total) {
                System.out.println("[progress] " + message + " (" + done + "/" + total + ")");
            }
        });
        long ms = System.currentTimeMillis() - t0;

        System.out.println("\n=== 抓取结果 ===");
        System.out.println("栏目成功 " + r.columnsOk + " / 失败 " + r.columnsFailed);
        System.out.println("通知总数 " + r.notices.size() + "，正文成功 " + r.detailOk + "，失败 " + r.detailFailed);
        System.out.println("耗时 " + ms + " ms，error=" + r.error);

        int withText = 0, withPoints = 0, withDeadline = 0, withAttach = 0;
        for (Notice n : r.notices) {
            if (n.text != null && n.text.length() > 40) withText++;
            if (!n.points.isEmpty()) withPoints++;
            if (!n.deadlines.isEmpty()) withDeadline++;
            if (!n.attachments.isEmpty()) withAttach++;
        }
        System.out.println("有正文 " + withText + "，有要点 " + withPoints + "，有截止时间 " + withDeadline
                + "，有附件 " + withAttach);

        System.out.println("\n=== 前 12 条 ===");
        int i = 0;
        for (Notice n : r.notices) {
            if (i++ >= 12) break;
            System.out.println("---");
            System.out.println("[" + n.category + "|" + n.importance + "] " + n.columnName + " " + n.date
                    + " 点击" + n.clicks);
            System.out.println("标题: " + n.title);
            System.out.println("摘要: " + n.abstractText);
            if (!n.points.isEmpty()) System.out.println("要点: " + n.points);
            if (!n.deadlines.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (Notice.Deadline d : n.deadlines) sb.append(d.shortLabel()).append(" (").append(d.label).append(") ");
                System.out.println("时间: " + sb);
            }
            if (!n.attachments.isEmpty()) System.out.println("附件: " + n.attachments.size() + " 个 -> "
                    + n.attachments.get(0).name);
            System.out.println("正文长度: " + (n.text == null ? 0 : n.text.length()));
        }

        System.out.println("\n=== 分类分布 ===");
        java.util.Map<String, Integer> dist = new java.util.TreeMap<>();
        for (Notice n : r.notices) {
            Integer c = dist.get(n.category);
            dist.put(n.category, c == null ? 1 : c + 1);
        }
        System.out.println(dist);

        System.out.println("\n=== 今日/未来截止 ===");
        for (Notice n : r.notices) {
            if (n.deadlines.isEmpty()) continue;
            int d = Analyzer.daysBetweenToday(n.deadlines.get(0).iso);
            if (d >= 0 && d <= 14) {
                System.out.println("D-" + d + " " + n.deadlines.get(0).shortLabel() + " " + n.title);
            }
        }
    }
}
