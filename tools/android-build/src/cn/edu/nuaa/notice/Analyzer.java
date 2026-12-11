package cn.edu.nuaa.notice;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 分类 / 摘要 / 截止时间 / 重要度：与网页端 lib/analyze.mjs 同一套规则，纯 Java 实现。 */
public final class Analyzer {

    public static class Category {
        public final String key;
        public final String color;
        public final String icon;
        public final String[] pat;

        Category(String key, String color, String icon, String... pat) {
            this.key = key;
            this.color = color;
            this.icon = icon;
            this.pat = pat;
        }
    }

    public static final Category[] CATEGORIES = {
            new Category("考试考务", "#e5484d", "📝",
                    "考试", "监考", "四六级", "四级", "六级", "CET", "口语考试", "补考", "缓考", "重修", "考场",
                    "考务", "试卷", "停课考试", "等级考试", "雅思", "成绩录入", "成绩复核", "违纪", "作弊"),
            new Category("选课学籍", "#3e63dd", "🎓",
                    "选课", "退课", "选课系统", "学分认定", "学分替代", "学籍", "注册", "转专业", "辅修", "微专业",
                    "毕业审核", "预审核", "学位", "退学", "休学", "复学", "信息变更", "成绩单", "第二学士学位",
                    "培养计划"),
            new Category("教学运行", "#12a594", "🗓️",
                    "课表", "调课", "停课", "调停课", "教室", "借用教室", "上课", "教学安排", "校历", "班车",
                    "开学", "教学周", "作息", "节假日", "课程调整", "线下教学", "线上教学", "教学秩序"),
            new Category("教材课程", "#8e4ec6", "📚",
                    "教材", "选用", "预订", "课程建设", "一流课程", "培养方案修订", "通识", "课程思政", "慕课",
                    "在线课程", "金课", "课程大纲", "教学大纲", "课程评估", "新开课", "开课", "课程简介",
                    "课程设置", "课程资源"),
            new Category("实践毕设", "#f76b15", "🔬",
                    "毕业设计", "毕设", "毕业论文", "实习", "实验", "实践", "创新创业", "大创", "创新训练",
                    "竞赛", "大赛", "比赛", "数学建模", "挑战杯", "电子设计", "学科竞赛", "创新大赛", "学术论坛",
                    "开放实验", "卓越工程师", "产教融合", "基地", "答辩", "开题", "科研训练", "科创"),
            new Category("教改质量", "#0d9488", "🏅",
                    "教改", "教学改革", "教学成果", "教学团队", "项目申报", "立项", "验收", "结题", "中期检查",
                    "评估", "认证", "专业建设", "质量工程", "评审", "推荐", "遴选", "示范中心", "教学名师",
                    "青年教师"),
            new Category("国际交流", "#5b5bd6", "🌏",
                    "出国", "出境", "境外", "交流项目", "留学", "交换生", "国际", "联合培养", "海外", "托福",
                    "访学"),
            new Category("公示公告", "#64748b", "📢",
                    "公示", "名单", "结果公布", "拟推荐", "拟立项", "获奖", "通报", "评选结果", "征求意见")
    };

    private static final String[] URGENT =
            {"务必", "紧急", "尽快", "截止", "逾期", "最后", "抓紧", "立即", "不可", "未按时"};
    private static final String[] ACTION =
            {"请", "须", "需要", "应", "登录", "登陆", "提交", "填报", "申请", "报名", "确认", "查询", "下载", "联系"};

    private Analyzer() {}

    // ---------------------------------------------------------------- 分类

    public static void classify(Notice n) {
        String title = n.title == null ? "" : n.title;
        String body = (n.listAbstract == null ? "" : n.listAbstract) + "\n"
                + (n.text == null ? "" : n.text);
        if (body.length() > 4000) body = body.substring(0, 4000);

        String bestKey = "其他通知";
        String bestColor = "#8b8b8b";
        String bestIcon = "📄";
        int bestScore = 0;

        for (Category c : CATEGORIES) {
            int score = 0;
            for (String kw : c.pat) {
                int count = countOccurrences(title, kw);
                score += count * 3;
                if (body.contains(kw)) score += 1;
            }
            if (score > bestScore) {
                bestScore = score;
                bestKey = c.key;
                bestColor = c.color;
                bestIcon = c.icon;
            }
        }
        if (bestScore < 2) {
            bestKey = "其他通知";
            bestColor = "#8b8b8b";
            bestIcon = "📄";
        }
        n.category = bestKey;
        n.categoryColor = bestColor;
        n.categoryIcon = bestIcon;
    }

    private static int countOccurrences(String haystack, String needle) {
        if (haystack.isEmpty() || needle.isEmpty()) return 0;
        int count = 0;
        int idx = -1;
        while ((idx = haystack.indexOf(needle, idx + 1)) > -1) count++;
        return count;
    }

    // ---------------------------------------------------------------- 摘要

    private static List<String> splitSentences(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            cur.append(ch);
            if (ch == '。' || ch == '！' || ch == '？' || ch == '；' || ch == ';'
                    || ch == '!' || ch == '?' || ch == '\n') {
                addSentence(out, cur.toString());
                cur.setLength(0);
            }
        }
        addSentence(out, cur.toString());
        return out;
    }

    private static void addSentence(List<String> out, String raw) {
        String s = raw.replaceAll("^[\\s　•·\\-—\\d.、()（）]+", "").trim();
        if (s.length() >= 6) out.add(s);
    }

    private static boolean isHeading(String s) {
        boolean startsWithNum = s.matches("^(一|二|三|四|五|六|七|八|九|十)[、.].*")
                || s.matches("^\\d+[、.]\\s*$");
        return startsWithNum && s.length() < 24;
    }

    private static Set<Character> charSet(String s) {
        Set<Character> set = new LinkedHashSet<>();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) set.add(c);
        }
        return set;
    }

    private static double similarity(String a, String b) {
        Set<Character> A = charSet(a);
        Set<Character> B = charSet(b);
        if (A.isEmpty() || B.isEmpty()) return 0;
        int inter = 0;
        for (Character c : A) if (B.contains(c)) inter++;
        return (double) inter / Math.min(A.size(), B.size());
    }

    /** 联系人 / 附件清单 / 落款一类句子，摘要和要点里价值低。 */
    private static boolean isNoise(String s) {
        if (s == null) return false;
        if (s.contains("联系人") || s.contains("联系电话") || s.contains("@")) return true;
        if (s.startsWith("附件") || s.matches("^[一二三四五六七八九十]{1,2}[、.．]?\\s*联系人.*")) return true;
        if (s.matches("^(教务部|教务处|特此通知).*")) return true;
        if (s.matches(".*(教务部|教务处)\\s*\\d{4}年\\d{1,2}月\\d{1,2}日.*")) return true;
        return false;
    }

    private static boolean containsAny(String s, String[] words) {        for (String w : words) if (s.contains(w)) return true;
        return false;
    }

    private static final Pattern DATE_IN_SENTENCE =
            Pattern.compile("(\\d{1,2}月\\d{1,2}日|\\d{1,2}[:：]\\d{2}|\\d{4}年)");
    private static final Pattern SYSTEM_HINT =
            Pattern.compile("(系统|平台|网址|邮箱|附件|群|二维码|公众号)");

    /** 生成一句话摘要 + 要点 + 关键词。 */
    public static void summarize(Notice n) {
        String text = n.text == null ? "" : n.text.trim();
        List<String> pool = new ArrayList<>();
        for (String s : splitSentences(text)) if (!isHeading(s)) pool.add(s);

        n.points.clear();
        n.keywords.clear();

        if (pool.isEmpty()) {
            String fallback = n.listAbstract == null || n.listAbstract.isEmpty() ? n.title : n.listAbstract;
            n.abstractText = Html.truncate(fallback, 100);
            return;
        }

        int size = pool.size();
        int[] score = new int[size];
        String[] core = new String[size];
        for (int i = 0; i < size; i++) {
            String s = pool.get(i);
            String c = s.replaceAll("[。；，、\\s]+$", "");
            c = c.replaceFirst("^[一二三四五六七八九十]{1,2}[、.．]\\s*", "");
            c = c.replaceFirst("^[^，。；：、]{2,10}\\s+(?=请|各|根据|为|按|于)", "");
            core[i] = c;
            int sc = 0;
            if (containsAny(s, ACTION)) sc += 2;
            if (containsAny(s, URGENT)) sc += 2;
            if (s.matches(".*\\d.*")) sc += 1;
            if (DATE_IN_SENTENCE.matcher(s).find()) sc += 3;
            if (SYSTEM_HINT.matcher(s).find()) sc += 1;
            if (s.length() >= 16 && s.length() <= 90) sc += 2;
            else if (s.length() > 130) sc -= 1;
            if (i < 3) sc += 1;
            if (s.startsWith("各学院") || s.startsWith("各教学单位") || s.startsWith("各位同学")
                    || s.startsWith("各部门") || s.startsWith("各单位")) sc -= 2;
            if (s.startsWith("特此通知") || s.startsWith("联系人") || s.startsWith("联系电话")) sc -= 1;
            if (c.endsWith("：") || c.endsWith(":")) sc -= 3;
            if (c.matches(".*(如下|以下|有关事项|具体安排|通知如下)$")) sc -= 4;
            if (c.matches("^[一二三四五六七八九十][、.].*")) sc -= 3;
            if (c.matches("^\\d+[、.．].*") && c.length() < 20) sc -= 2;
            if (c.matches("^[《（(“\"].*")) sc -= 3;
            if (c.startsWith("附件")) sc -= 4;
            if (s.contains("联系人") || s.contains("联系电话") || s.contains("邮箱") || s.contains("@")) sc -= 6;
            if (s.matches(".*附件\\s*\\d*[：:].*")) sc -= 3;
            if (s.matches(".*(教务部|教务处)\\s*$") || s.matches(".*\\d{4}年\\d{1,2}月\\d{1,2}日\\s*$")) sc -= 2;
            if (s.endsWith("；") || s.endsWith(";")) sc -= 1;
            if (c.length() < 14) sc -= 1;
            score[i] = sc;
        }

        Integer[] order = new Integer[size];
        for (int i = 0; i < size; i++) order[i] = i;
        final int[] scoreRef = score;
        java.util.Arrays.sort(order, (a, b) -> scoreRef[b] != scoreRef[a]
                ? Integer.compare(scoreRef[b], scoreRef[a]) : Integer.compare(a, b));

        List<Integer> picked = new ArrayList<>();
        for (int idx : order) {
            if (picked.size() >= 3) break;
            String cand = pool.get(idx);
            boolean skip = false;
            for (int p : picked) {
                String prev = pool.get(p);
                if (similarity(prev, cand) > 0.72 || prev.contains(cand) || cand.contains(prev)) {
                    skip = true;
                    break;
                }
            }
            if (!skip) picked.add(idx);
        }
        java.util.Collections.sort(picked);

        int bestPick = -1;
        int bestScore = Integer.MIN_VALUE;
        for (int p : picked) {
            String c = core[p];
            boolean ok = c.length() >= 20 && !c.matches("^[《（(附件“‘\\\"].*");
            int s = score[p] + (ok ? 100 : 0);
            if (isNoise(pool.get(p))) s -= 200;
            if (s > bestScore) {
                bestScore = s;
                bestPick = p;
            }
        }
        for (int p : picked) {
            if (isNoise(pool.get(p))) continue;
            n.points.add(Html.truncate(core[p], 78));
        }

        String abstractSrc = bestPick >= 0 ? core[bestPick]
                : (n.listAbstract != null && !n.listAbstract.isEmpty() ? n.listAbstract : n.title);
        String compact = abstractSrc.replaceAll("\\s", "");
        if (compact.length() < 18 && n.listAbstract != null && n.listAbstract.length() > 20) {
            abstractSrc = n.listAbstract;
        }

        extractDeadlines(n, text);
        String abstractText = Html.truncate(abstractSrc.trim(), 110);
        if (abstractText.isEmpty()) abstractText = Html.truncate(n.title, 60);
        n.abstractText = abstractText;

        String[] kwPool = {"选课", "考试", "监考", "教材", "毕业设计", "实习", "创新创业", "竞赛", "教改",
                "申报", "评审", "公示", "学籍", "学分", "成绩", "课表", "教室", "四六级", "培养方案"};
        for (String k : kwPool) {
            if (text.contains(k) && n.keywords.size() < 5) n.keywords.add(k);
        }
    }

    // ---------------------------------------------------------------- 截止时间

    private static final String BRACKET = "(?:\\s*[（(][^）)\\n]{1,10}[）)])?";
    private static final String MERIDIEM = "(上午|下午|晚上|中午)?";
    private static final String HHMM = "(\\d{1,2})\\s*[:：]\\s*(\\d{2})";

    private static final Pattern D1 = Pattern.compile(
            "(\\d{4})\\s*[年\\-/.]\\s*(\\d{1,2})\\s*[月\\-/.]\\s*(\\d{1,2})\\s*日?"
                    + BRACKET + MERIDIEM + "\\s*" + HHMM);
    private static final Pattern D2 = Pattern.compile(
            "(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*日" + BRACKET + MERIDIEM + "\\s*" + HHMM);
    private static final Pattern D3 = Pattern.compile("(\\d{4})\\s*[年\\-/.]\\s*(\\d{1,2})\\s*[月\\-/.]\\s*(\\d{1,2})\\s*日");
    private static final Pattern D4 = Pattern.compile("(\\d{1,2})\\s*月\\s*(\\d{1,2})\\s*日");
    private static final Pattern D5 = Pattern.compile("(\\d{4})-(\\d{1,2})-(\\d{1,2})");
    private static final Pattern DEADLINE_HINT =
            Pattern.compile("(截止|之前|前完成|报名时间|申请时间|提交时间|上报|报送|受理|选课时间|开放|结束|至)");

    private static class RawDate {
        String iso;
        String time;
        String raw;
        int idx;
    }

    private static String iso(int y, int m, int d) {
        return y + "-" + (m < 10 ? "0" + m : "" + m) + "-" + (d < 10 ? "0" + d : "" + d);
    }

    private static int fixHour(int h, String mer) {
        if (mer == null) return h;
        if ((mer.contains("下午") || mer.contains("晚上")) && h < 12) return h + 12;
        if (mer.contains("中午") && h < 11) return h + 12;
        return h;
    }

    private static List<RawDate> extractDates(String text, String baseISO) {
        List<RawDate> out = new ArrayList<>();
        Calendar base = baseISO != null && baseISO.length() >= 7 ? cal(baseISO) : now();
        int by = base.get(Calendar.YEAR);
        int bm = base.get(Calendar.MONTH) + 1;

        Matcher m = D1.matcher(text);
        while (m.find()) {
            int h = fixHour(Integer.parseInt(m.group(5)), m.group(4)) % 24;
            out.add(make(iso(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3))), two(h) + ":" + m.group(6), m.group(), m.start()));
        }
        m = D2.matcher(text);
        while (m.find()) {
            int mon = Integer.parseInt(m.group(1));
            int year = bm - mon >= 7 ? by + 1 : by;
            int h = fixHour(Integer.parseInt(m.group(4)), m.group(3)) % 24;
            out.add(make(iso(year, mon, Integer.parseInt(m.group(2))),
                    two(h) + ":" + m.group(5), m.group(), m.start()));
        }
        m = D5.matcher(text);
        while (m.find()) {
            out.add(make(iso(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3))), "", m.group(), m.start()));
        }
        m = D3.matcher(text);
        while (m.find()) {
            out.add(make(iso(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3))), "", m.group(), m.start()));
        }
        m = D4.matcher(text);
        while (m.find()) {
            int mon = Integer.parseInt(m.group(1));
            int year = bm - mon >= 7 ? by + 1 : by;
            out.add(make(iso(year, mon, Integer.parseInt(m.group(2))), "", m.group(), m.start()));
        }

        Set<String> seen = new LinkedHashSet<>();
        List<RawDate> uniq = new ArrayList<>();
        for (RawDate d : out) {
            if (seen.add(d.iso + d.time)) uniq.add(d);
        }
        java.util.Collections.sort(uniq, (a, b) -> (a.iso + a.time).compareTo(b.iso + b.time));
        return uniq;
    }

    private static RawDate make(String iso, String time, String raw, int idx) {
        RawDate d = new RawDate();
        d.iso = iso;
        d.time = time;
        d.raw = raw;
        d.idx = idx;
        return d;
    }

    private static String two(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    /** 抽取关键截止时间（最多 3 个）。 */
    public static void extractDeadlines(Notice n, String text) {
        n.deadlines.clear();
        if (text == null || text.isEmpty()) return;
        List<RawDate> dates = extractDates(text, n.date);

        List<RawDate> keep = new ArrayList<>();
        List<Integer> scores = new ArrayList<>();
        for (RawDate d : dates) {
            String around = text.substring(Math.max(0, d.idx - 26), Math.min(text.length(), d.idx + 26));
            int s = 0;
            if (DEADLINE_HINT.matcher(around).find()) s += 3;
            if (!d.time.isEmpty()) s += 2;
            if (around.contains("至") || around.contains("到")) s += 1;
            if (around.matches(".*(前|截止).*")) s += 2;
            if (s > 0 || !d.time.isEmpty()) {
                keep.add(d);
                scores.add(s);
            }
        }

        Integer[] order = new Integer[keep.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> scores.get(b).equals(scores.get(a))
                ? (keep.get(a).iso + keep.get(a).time).compareTo(keep.get(b).iso + keep.get(b).time)
                : Integer.compare(scores.get(b), scores.get(a)));

        List<Notice.Deadline> picked = new ArrayList<>();
        for (int k = 0; k < order.length && picked.size() < 3; k++) {
            RawDate d = keep.get(order[k]);
            String around = text.substring(Math.max(0, d.idx - 26), Math.min(text.length(), d.idx + 26));
            picked.add(new Notice.Deadline(d.iso, d.time, d.raw.replaceAll("\\s+", ""),
                    Html.truncate(around.replaceAll("\\s+", " "), 46)));
        }
        java.util.Collections.sort(picked, (a, b) -> (a.iso + a.time).compareTo(b.iso + b.time));
        n.deadlines.addAll(picked);
    }

    // ---------------------------------------------------------------- 重要度 / 标签

    private static Calendar now() {
        return Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
    }

    private static Calendar cal(String isoDate) {
        Calendar c = now();
        try {
            String[] parts = isoDate.split("-");
            c.set(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]) - 1, Integer.parseInt(parts[2]),
                    0, 0, 0);
            c.set(Calendar.MILLISECOND, 0);
        } catch (Exception ignored) {
        }
        return c;
    }

    /** iso 日期距今天数（正数 = 未来）。 */
    public static int daysBetweenToday(String isoDate) {
        if (isoDate == null || isoDate.length() < 10) return Integer.MAX_VALUE;
        Calendar today = now();
        Calendar target = cal(isoDate);
        long diff = target.getTimeInMillis() - today.getTimeInMillis();
        return (int) Math.round(diff / 86400000.0);
    }

    public static void importance(Notice n) {
        int s = 40;
        String title = n.title == null ? "" : n.title;
        if (title.matches(".*(公示|名单|结果).*")) s -= 6;
        if (title.matches(".*(务必|紧急|最后|逾期|截止).*")) s += 14;
        if (n.text != null && containsAny(n.text, URGENT)) s += 6;
        if (title.matches(".*(选课|考试|四六级|毕业|学籍|注册|申报|报名).*")) s += 10;

        if (!n.deadlines.isEmpty()) {
            int days = daysBetweenToday(n.deadlines.get(0).iso);
            if (days >= 0 && days <= 3) s += 22;
            else if (days <= 7) s += 16;
            else if (days <= 20) s += 8;
            else if (days < 0) s -= 12;
        }
        int age = n.date == null || n.date.isEmpty() ? 30 : -daysBetweenToday(n.date);
        if (age <= 3 && age >= 0) s += 8;
        else if (age <= 10 && age >= 0) s += 3;
        else if (age > 60) s -= 10;

        if (n.clicks > 3000) s += 6;
        else if (n.clicks > 800) s += 3;

        n.importance = Math.max(5, Math.min(99, s));
    }

    public static void tags(Notice n) {
        n.tags.clear();
        String all = (n.title == null ? "" : n.title) + "\n" + (n.text == null ? "" : n.text);
        if (all.toLowerCase().matches(".*(教务系统|jwxt|教务管理系统).*")) n.tags.add("教务系统");
        if (all.contains("附件")) n.tags.add("含附件");
        if (n.title != null && n.title.contains("公示")) n.tags.add("公示");
        if (all.matches(".*(各学院|各教学单位|教师).*") && !all.contains("各位同学")) n.tags.add("面向教师");
        if (all.matches(".*(各位同学|学生|本科生).*")) n.tags.add("面向学生");
        if (all.contains("天目湖")) n.tags.add("天目湖");
        if (all.contains("将军路")) n.tags.add("将军路");
        if (!n.attachments.isEmpty()) n.tags.add("附件" + n.attachments.size());
        while (n.tags.size() > 5) n.tags.remove(n.tags.size() - 1);
    }

    /** 主入口：补全一条通知的分析字段。 */
    public static void analyze(Notice n) {
        summarize(n);
        classify(n);
        tags(n);
        importance(n);
    }
}
