package com.ryuulee.memowhale;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 舞萌出勤记录（独立 `maimai_log.json`，**不碰 MemoStore/PresetStore**）。
 *
 * <p>每条记录 = 一次"打了某首"：曲目 id + 时间 + 自评（好 / 一般 / 翻车）。
 */
public final class MaimaiStore {

    public static final int RATING_NONE = 0, RATING_GOOD = 1, RATING_OK = 2, RATING_BAD = 3;

    public static final class Play {
        public String songId = "";
        public long at;
        public int rating = RATING_NONE;
        public Play() { }
        public Play(String id, long at, int rating) {
            this.songId = id; this.at = at; this.rating = rating;
        }
    }

    private static final String FILE = "maimai_log.json";

    private final Context ctx;

    public MaimaiStore(Context ctx) { this.ctx = ctx; }

    public List<Play> load() {
        List<Play> out = new ArrayList<>();
        File f = new File(ctx.getFilesDir(), FILE);
        if (!f.exists() || f.length() == 0) return out;
        try {
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            JSONArray arr = new JSONArray(new String(b, StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Play p = new Play();
                p.songId = o.optString("id", "");
                p.at = o.optLong("at", 0);
                p.rating = o.optInt("r", 0);
                if (!p.songId.isEmpty()) out.add(p);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    public boolean add(String songId, int rating) {
        if (songId == null || songId.isEmpty()) return false;
        List<Play> all = load();
        all.add(new Play(songId, System.currentTimeMillis(), rating));
        return save(all);
    }

    /** 删掉最近一条（点错了用）。 */
    public boolean removeLast() {
        List<Play> all = load();
        if (all.isEmpty()) return false;
        all.remove(all.size() - 1);
        return save(all);
    }

    public java.util.Set<String> playedIds() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Play p : load()) ids.add(p.songId);
        return ids;
    }

    private boolean save(List<Play> all) {
        try {
            JSONArray arr = new JSONArray();
            for (Play p : all) {
                JSONObject o = new JSONObject();
                o.put("id", p.songId);
                o.put("at", p.at);
                if (p.rating != RATING_NONE) o.put("r", p.rating);
                arr.put(o);
            }
            File dst = new File(ctx.getFilesDir(), FILE);
            File tmp = new File(dst.getParentFile(), FILE + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(arr.toString(2).getBytes(StandardCharsets.UTF_8));
                fos.flush();
                fos.getFD().sync();
            }
            if (tmp.renameTo(dst)) return true;
            if (dst.exists() && !dst.delete()) return false;
            return tmp.renameTo(dst);
        } catch (Throwable t) {
            return false;
        }
    }
}
