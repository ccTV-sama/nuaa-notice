package cn.edu.nuaa.notice;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 直接访问教务处站点：列表解析、详情解析、分页抓取。纯 Java，无 Android 依赖。 */
public final class Source {

    public static final String BASE = "https://aao.nuaa.edu.cn";

    public static class Column {
        public final String id;
        public final String name;
        public final String path;

        Column(String id, String name, String path) {
            this.id = id;
            this.name = name;
            this.path = path;
        }
    }

    public static final Column[] COLUMNS = {
            new Column("8230", "教学服务", "/8230/list.htm"),
            new Column("8231", "学生培养", "/8231/list.htm"),
            new Column("8232", "教学建设", "/8232/list.htm"),
            new Column("8233", "教学资源", "/8233/list.htm")
    };

    private static final String UA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36";

    private Source() {}

    // ---------------------------------------------------------------- 网络

    public static String fetchText(String url) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(20000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestProperty("User-Agent", UA);
                conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*;q=0.8");
                conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
                conn.setRequestProperty("Connection", "close");
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code + " " + url);
                String charset = charsetOf(conn.getContentType());
                InputStream in = conn.getInputStream();
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                in.close();
                return new String(bos.toByteArray(), charset);
            } catch (IOException e) {
                last = e;
                if (attempt < 2) {
                    try {
                        Thread.sleep(500L * (attempt + 1));
                    } catch (InterruptedException ignored) {
                        Thread.currentThread().interrupt();
                    }
                }
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        throw last != null ? last : new IOException("unknown error " + url);
    }

    private static String charsetOf(String contentType) {
        if (contentType != null) {
            Matcher m = Pattern.compile("charset=([\\w-]+)", Pattern.CASE_INSENSITIVE).matcher(contentType);
            if (m.find()) {
                String cs = m.group(1).toLowerCase();
                if (cs.contains("gb")) return "GB18030";
                return cs;
            }
        }
        return "UTF-8";
    }

    // ---------------------------------------------------------------- 列表

    private static final Pattern ITEM_START = Pattern.compile("<div class=\"p-list-item[^\"]*\">");
    private static final Pattern HREF = Pattern.compile("<a[^>]+href=\"([^\"]+)\"");
    private static final Pattern H3 = Pattern.compile("<h3 class=\"title\">([\\s\\S]*?)</h3>");
    private static final Pattern DATE =
            Pattern.compile("<div class=\"date[^\"]*\">\\s*<span>(\\d{1,2})</span>\\s*<em>([\\d-]{6,7})</em>",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern CLICKS = Pattern.compile("点击[：:]?\\s*\\(?(\\d+)\\)?");
    private static final Pattern SOURCE_SPAN = Pattern.compile("<span>来源[：:]\\s*([^<]*)</span>");
    private static final Pattern DES = Pattern.compile("<div class=\"des\">([\\s\\S]*?)</div>");
    private static final Pattern ID_IN_HREF = Pattern.compile("c\\d+a(\\d+)");

    public static List<Notice> parseList(String html, Column column) {
        List<Notice> items = new ArrayList<>();
        if (html == null) return items;
        Matcher m = ITEM_START.matcher(html);
        List<Integer> starts = new ArrayList<>();
        while (m.find()) starts.add(m.start());
        for (int i = 0; i < starts.size(); i++) {
            int from = starts.get(i);
            int to = i + 1 < starts.size() ? starts.get(i + 1) : Math.min(html.length(), from + 4000);
            String chunk = html.substring(from, to);

            Matcher hm = HREF.matcher(chunk);
            String href = hm.find() ? hm.group(1) : "";
            Matcher tm = H3.matcher(chunk);
            String title = tm.find() ? Html.cleanText(tm.group(1)) : "";
            if (title.isEmpty() || href.isEmpty()) continue;

            Notice n = new Notice();
            n.column = column.id;
            n.columnName = column.name;
            n.title = title;
            n.url = absUrl(href);

            Matcher dm = DATE.matcher(chunk);
            if (dm.find()) n.date = joinListDate(dm.group(2), dm.group(1));

            Matcher cm = CLICKS.matcher(chunk);
            if (cm.find()) {
                try {
                    n.clicks = Integer.parseInt(cm.group(1));
                } catch (NumberFormatException ignored) {
                    n.clicks = 0;
                }
            }
            Matcher sm = SOURCE_SPAN.matcher(chunk);
            if (sm.find()) n.source = Html.cleanText(sm.group(1));

            Matcher des = DES.matcher(chunk);
            String desText = des.find() ? Html.cleanText(des.group(1)) : "";
            n.listAbstract = Html.truncate(desText.replaceAll("^各[^：:]{0,12}[：:]", ""), 160);

            Matcher idm = ID_IN_HREF.matcher(href);
            n.id = idm.find() ? idm.group(1) : href;
            items.add(n);
        }
        return items;
    }

    private static String pad2(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    private static String joinListDate(String yearMonth, String day) {
        Matcher m = Pattern.compile("(\\d{4})-(\\d{1,2})").matcher(yearMonth == null ? "" : yearMonth);
        if (!m.find()) return "";
        int dayNum;
        try {
            dayNum = Integer.parseInt(day);
        } catch (Exception e) {
            dayNum = 1;
        }
        return m.group(1) + "-" + pad2(Integer.parseInt(m.group(2))) + "-" + pad2(dayNum);
    }

    public static String absUrl(String href) {
        if (href == null || href.isEmpty()) return "";
        try {
            return new URL(new URL(BASE + "/"), href).toString();
        } catch (Exception e) {
            return href;
        }
    }

    // ---------------------------------------------------------------- 详情

    private static final Pattern ATTACH_A =
            Pattern.compile("<a[^>]+href=\"([^\"]+)\"[^>]*>([\\s\\S]*?)</a>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTACH_HINT =
            Pattern.compile("(_upload|attach|\\.(pdf|docx?|xlsx?|pptx?|zip|rar))(\\?|$)", Pattern.CASE_INSENSITIVE);
    private static final Pattern PUB_DATE = Pattern.compile("时间[:：]\\s*(\\d{4}-\\d{1,2}-\\d{1,2})");

    /** 抓详情页并解析正文/附件/发布时间。 */
    public static void fillDetail(Notice n) throws IOException {
        String html = fetchText(n.url);
        int idx = indexOfIgnoreCase(html, "<div class='wp_articlecontent'");
        if (idx < 0) idx = indexOfIgnoreCase(html, "<div class=\"wp_articlecontent\"");
        String body;
        if (idx > -1) {
            body = Html.sliceBalancedDiv(html, idx);
        } else {
            int alt = html.indexOf("v_news_content");
            body = alt > -1 ? Html.sliceBalancedDiv(html, html.lastIndexOf("<div", alt)) : html;
        }
        n.text = Html.cleanText(body);

        List<Notice.Attach> found = new ArrayList<>();
        Matcher am = ATTACH_A.matcher(body);
        while (am.find()) {
            String href = am.group(1);
            if (!ATTACH_HINT.matcher(href).find()) continue;
            String label = Html.cleanText(am.group(2));
            if (label.isEmpty()) {
                int slash = href.lastIndexOf('/');
                label = slash >= 0 ? href.substring(slash + 1) : href;
            }
            found.add(new Notice.Attach(label, absUrl(href)));
        }
        Set<String> seen = new LinkedHashSet<>();
        n.attachments.clear();
        for (Notice.Attach a : found) {
            if (seen.add(a.url) && n.attachments.size() < 8) n.attachments.add(a);
        }

        Matcher pm = PUB_DATE.matcher(html);
        if (pm.find()) n.pubDate = pm.group(1);
    }

    private static int indexOfIgnoreCase(String haystack, String needle) {
        int max = haystack.length() - needle.length();
        for (int i = 0; i <= max; i++) {
            if (haystack.regionMatches(true, i, needle, 0, needle.length())) return i;
        }
        return -1;
    }

    // ---------------------------------------------------------------- 分页

    public static String listUrl(Column c, int page) {
        if (page <= 1) return BASE + c.path;
        return BASE + c.path.replace("list.htm", "list" + page + ".htm");
    }

    /** 抓一个栏目的前 pages 页。 */
    public static List<Notice> crawlColumn(Column column, int pages) {
        List<Notice> out = new ArrayList<>();
        for (int p = 1; p <= pages; p++) {
            try {
                List<Notice> items = parseList(fetchText(listUrl(column, p)), column);
                if (items.isEmpty()) break;
                out.addAll(items);
            } catch (IOException e) {
                break;
            }
        }
        return out;
    }
}
