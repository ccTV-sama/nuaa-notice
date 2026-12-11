package cn.edu.nuaa.notice;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** 本机缓存：抓取结果整体落盘，冷启动/断网时直接展示上次内容。 */
public final class Store {

    private static final String FILE = "notices-cache.json";

    /** 进程内共享的一份数据，详情页直接按 key 取。 */
    public static List<Notice> memory = new ArrayList<Notice>();

    public static class Cached {
        public List<Notice> list = new ArrayList<Notice>();
        public long updatedAt = 0L;
    }

    private Store() {}

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), FILE);
    }

    public static void save(Context ctx, List<Notice> list, long updatedAt) {
        try {
            JSONObject root = new JSONObject();
            root.put("updatedAt", updatedAt);
            root.put("version", 2);
            JSONArray arr = new JSONArray();
            for (Notice n : list) arr.put(toJson(n));
            root.put("notices", arr);
            byte[] data = root.toString().getBytes("UTF-8");
            FileOutputStream out = new FileOutputStream(file(ctx));
            try {
                out.write(data);
                out.flush();
            } finally {
                out.close();
            }
        } catch (Exception ignored) {
        }
    }

    public static Cached load(Context ctx) {
        Cached c = new Cached();
        File f = file(ctx);
        if (!f.exists()) return c;
        try {
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            JSONObject root = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
            c.updatedAt = root.optLong("updatedAt", 0L);
            JSONArray arr = root.optJSONArray("notices");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    try {
                        c.list.add(fromJson(arr.getJSONObject(i)));
                    } catch (Exception ignored) {
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return c;
    }

    private static JSONObject toJson(Notice n) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", n.id);
        o.put("column", n.column);
        o.put("columnName", n.columnName);
        o.put("title", n.title);
        o.put("url", n.url);
        o.put("date", n.date);
        o.put("source", n.source);
        o.put("clicks", n.clicks);
        o.put("listAbstract", n.listAbstract);
        o.put("text", n.text);
        o.put("pubDate", n.pubDate);
        o.put("category", n.category);
        o.put("categoryColor", n.categoryColor);
        o.put("categoryIcon", n.categoryIcon);
        o.put("abstractText", n.abstractText);
        o.put("importance", n.importance);

        JSONArray att = new JSONArray();
        for (Notice.Attach a : n.attachments) {
            JSONObject j = new JSONObject();
            j.put("name", a.name);
            j.put("url", a.url);
            att.put(j);
        }
        o.put("attachments", att);

        JSONArray pts = new JSONArray();
        for (String p : n.points) pts.put(p);
        o.put("points", pts);

        JSONArray kws = new JSONArray();
        for (String k : n.keywords) kws.put(k);
        o.put("keywords", kws);

        JSONArray dls = new JSONArray();
        for (Notice.Deadline d : n.deadlines) {
            JSONObject j = new JSONObject();
            j.put("iso", d.iso);
            j.put("time", d.time);
            j.put("label", d.label);
            j.put("context", d.context);
            dls.put(j);
        }
        o.put("deadlines", dls);

        JSONArray tags = new JSONArray();
        for (String t : n.tags) tags.put(t);
        o.put("tags", tags);
        return o;
    }

    private static Notice fromJson(JSONObject o) throws Exception {
        Notice n = new Notice();
        n.id = o.optString("id", "");
        n.column = o.optString("column", "");
        n.columnName = o.optString("columnName", "");
        n.title = o.optString("title", "");
        n.url = o.optString("url", "");
        n.date = o.optString("date", "");
        n.source = o.optString("source", "");
        n.clicks = o.optInt("clicks", 0);
        n.listAbstract = o.optString("listAbstract", "");
        n.text = o.optString("text", "");
        n.pubDate = o.optString("pubDate", "");
        n.category = o.optString("category", "其他通知");
        n.categoryColor = o.optString("categoryColor", "#8b8b8b");
        n.categoryIcon = o.optString("categoryIcon", "📄");
        n.abstractText = o.optString("abstractText", "");
        n.importance = o.optInt("importance", 40);

        JSONArray att = o.optJSONArray("attachments");
        if (att != null) {
            for (int i = 0; i < att.length(); i++) {
                JSONObject j = att.getJSONObject(i);
                n.attachments.add(new Notice.Attach(j.optString("name", "附件"), j.optString("url", "")));
            }
        }
        JSONArray pts = o.optJSONArray("points");
        if (pts != null) for (int i = 0; i < pts.length(); i++) n.points.add(pts.optString(i, ""));
        JSONArray kws = o.optJSONArray("keywords");
        if (kws != null) for (int i = 0; i < kws.length(); i++) n.keywords.add(kws.optString(i, ""));
        JSONArray dls = o.optJSONArray("deadlines");
        if (dls != null) {
            for (int i = 0; i < dls.length(); i++) {
                JSONObject j = dls.getJSONObject(i);
                n.deadlines.add(new Notice.Deadline(j.optString("iso", ""), j.optString("time", ""),
                        j.optString("label", ""), j.optString("context", "")));
            }
        }
        JSONArray tags = o.optJSONArray("tags");
        if (tags != null) for (int i = 0; i < tags.length(); i++) n.tags.add(tags.optString(i, ""));
        return n;
    }
}
