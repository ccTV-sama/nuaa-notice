package cn.edu.nuaa.notice;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** HTML 文本处理：实体解码、去标签、配对 div 截取。纯 Java，无 Android 依赖。 */
public final class Html {

    private static final Map<String, String> ENTITIES = new HashMap<>();

    static {
        String[][] pairs = {
                {"amp", "&"}, {"lt", "<"}, {"gt", ">"}, {"quot", "\""}, {"apos", "'"},
                {"nbsp", " "}, {"ldquo", "“"}, {"rdquo", "”"}, {"lsquo", "‘"}, {"rsquo", "’"},
                {"mdash", "—"}, {"ndash", "–"}, {"hellip", "…"}, {"middot", "·"},
                {"times", "×"}, {"ensp", " "}, {"emsp", " "}, {"copy", "©"}
        };
        for (String[] p : pairs) ENTITIES.put(p[0], p[1]);
    }

    private static final Pattern HEX_ENT = Pattern.compile("&#x([0-9a-fA-F]+);");
    private static final Pattern DEC_ENT = Pattern.compile("&#(\\d+);");
    private static final Pattern NAMED_ENT = Pattern.compile("&([a-zA-Z]+);");

    private Html() {}

    public static String decodeEntities(String s) {
        if (s == null || s.isEmpty()) return "";
        // 注意：不能用 Matcher.replaceAll(Function) —— 那是 Java 9 才有的方法，
        // Android 的 java.util.regex.Matcher 没有它（真机上直接 NoSuchMethodError）。
        Matcher hex = HEX_ENT.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (hex.find()) {
            String rep;
            try {
                rep = new String(Character.toChars(Integer.parseInt(hex.group(1), 16)));
            } catch (Exception e) {
                rep = hex.group();
            }
            hex.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        hex.appendTail(sb);
        s = sb.toString();

        Matcher dec = DEC_ENT.matcher(s);
        sb = new StringBuffer();
        while (dec.find()) {
            String rep;
            try {
                rep = new String(Character.toChars(Integer.parseInt(dec.group(1))));
            } catch (Exception e) {
                rep = dec.group();
            }
            dec.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        dec.appendTail(sb);
        s = sb.toString();

        Matcher m = NAMED_ENT.matcher(s);
        sb = new StringBuffer();
        while (m.find()) {
            String v = ENTITIES.get(m.group(1));
            m.appendReplacement(sb, Matcher.quoteReplacement(v != null ? v : m.group()));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static final Pattern SCRIPT = Pattern.compile("<script[\\s\\S]*?</script>", Pattern.CASE_INSENSITIVE);
    private static final Pattern STYLE = Pattern.compile("<style[\\s\\S]*?</style>", Pattern.CASE_INSENSITIVE);
    private static final Pattern BR = Pattern.compile("<br\\s*/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern BLOCK_END =
            Pattern.compile("</(p|div|li|tr|h[1-6]|table|section)>", Pattern.CASE_INSENSITIVE);
    private static final Pattern TAG = Pattern.compile("<[^>]+>");

    public static String stripTags(String html) {
        if (html == null || html.isEmpty()) return "";
        String s = SCRIPT.matcher(html).replaceAll(" ");
        s = STYLE.matcher(s).replaceAll(" ");
        s = BR.matcher(s).replaceAll("\n");
        s = BLOCK_END.matcher(s).replaceAll("\n");
        s = TAG.matcher(s).replaceAll(" ");
        return decodeEntities(s);
    }

    public static String cleanText(String html) {
        if (html == null) return "";
        String s = stripTags(html);
        s = s.replace('\u00a0', ' ').replace('\u3000', ' ');
        s = s.replaceAll("[ \\t\\f\\v]+", " ");
        s = s.replaceAll(" *\\n *", "\n");
        s = s.replaceAll("\\n{2,}", "\n");
        return s.trim();
    }

    private static final Pattern DIV_TOKEN =
            Pattern.compile("<div\\b[^>]*>|</div>", Pattern.CASE_INSENSITIVE);

    /** 从 startIdx 处的 &lt;div 开始，截取配对闭合 div 的内部 HTML。 */
    public static String sliceBalancedDiv(String html, int startIdx) {
        if (html == null || startIdx < 0 || startIdx >= html.length()) return "";
        Matcher m = DIV_TOKEN.matcher(html);
        m.region(startIdx, html.length());
        int depth = 0;
        int open = -1;
        while (m.find()) {
            if (m.group().charAt(1) != '/') {
                if (depth == 0) open = m.end();
                depth++;
            } else {
                depth--;
                if (depth == 0) return html.substring(open < 0 ? startIdx : open, m.start());
                if (depth < 0) break;
            }
        }
        int end = Math.min(html.length(), startIdx + 20000);
        return html.substring(open > 0 && open < end ? open : startIdx, end);
    }

    public static String truncate(String s, int n) {
        if (s == null) return "";
        s = s.trim();
        if (s.length() <= n) return s;
        return s.substring(0, Math.max(0, n - 1)) + "…";
    }
}
