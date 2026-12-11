package cn.edu.nuaa.notice;

import java.util.ArrayList;
import java.util.List;

/** 一条通知的数据模型（纯数据类，不含 Android / JSON 依赖，方便在 PC 上跑自测）。 */
public class Notice {

    public String id = "";
    public String column = "";
    public String columnName = "";
    public String title = "";
    public String url = "";
    public String date = "";          // yyyy-MM-dd
    public String source = "";
    public int clicks = 0;
    public String listAbstract = "";
    public String text = "";          // 详情页正文
    public String pubDate = "";
    public final List<Attach> attachments = new ArrayList<>();

    // 分析结果
    public String category = "其他通知";
    public String categoryColor = "#8b8b8b";
    public String categoryIcon = "📄";
    public String abstractText = "";
    public final List<String> points = new ArrayList<>();
    public final List<String> keywords = new ArrayList<>();
    public final List<Deadline> deadlines = new ArrayList<>();
    public final List<String> tags = new ArrayList<>();
    public int importance = 40;

    public static class Attach {
        public String name = "";
        public String url = "";

        public Attach(String name, String url) {
            this.name = name;
            this.url = url;
        }
    }

    public static class Deadline {
        public String iso = "";
        public String time = "";
        public String label = "";
        public String context = "";

        public Deadline(String iso, String time, String label, String context) {
            this.iso = iso;
            this.time = time;
            this.label = label;
            this.context = context;
        }

        /** 例如 "12-09 16:00" */
        public String shortLabel() {
            String s = iso.length() >= 10 ? iso.substring(5) : iso;
            return time.isEmpty() ? s : s + " " + time;
        }
    }

    /** 距今天数；未知返回 Integer.MAX_VALUE。 */
    public int daysUntilDeadline() {
        if (deadlines.isEmpty()) return Integer.MAX_VALUE;
        return Analyzer.daysBetweenToday(deadlines.get(0).iso);
    }

    public String key() {
        return column + ":" + id;
    }
}
