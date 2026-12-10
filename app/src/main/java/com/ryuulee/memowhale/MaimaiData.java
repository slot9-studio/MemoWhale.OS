package com.ryuulee.memowhale;

import android.content.Context;
import android.content.res.AssetManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 舞萌 DX 曲库（2026-12-01，数据来自 adxdls.saop.cc，由若离离线爬取后内置 assets）。
 *
 * <p>数据文件：`assets/maimai/charts.json`（紧凑短键，1941 条）；
 * 封面：`assets/maimai/covers/{id}.jpg`（128px 模糊版，4.4 MB）。
 *
 * <p>**只读**：这里不做任何写盘。用户的"打过"状态在 {@link MaimaiStore} 里。
 */
public final class MaimaiData {

    /** 一首曲目。levels 顺序固定：Basic / Advanced / Expert / Master / Re:Master，0 表示没有该难度。 */
    public static final class Song {
        public String id = "";
        public String title = "";
        public String artist = "";
        public String version = "";
        public int versionIndex;
        public String cabinet = "";
        public String genre = "";
        public int bpm;
        public final int[] levels = new int[5];
        /** 真实浮点定数（如 14.6），与 levels 兼容并存，0 表示没有该难度。 */
        public final float[] constants = new float[5];

        public static final String[] LEVEL_NAMES = { "Basic", "Advanced", "Expert", "Master", "Re:Master" };

        /** 0-based 难度下标用名字。 */
        public static String levelName(int i) {
            return (i >= 0 && i < LEVEL_NAMES.length) ? LEVEL_NAMES[i] : "?";
        }

        /** 这首最高整数等级（0 表示一条都没有）。 */
        public int maxLevel() {
            int best = 0;
            for (int v : levels) if (v > best) best = v;
            return best;
        }

        /** 这首最高真实浮点定数（0 表示一条都没有）。 */
        public float maxConstant() {
            float best = 0f;
            for (float v : constants) if (v > best) best = v;
            return best;
        }

        public static String formatConstant(float c) {
            if (c <= 0f) return "-";
            return String.format(java.util.Locale.US, "%.1f", c);
        }

        public boolean has(int difficultyIndex) {
            return difficultyIndex >= 0 && difficultyIndex < levels.length && levels[difficultyIndex] > 0;
        }
    }

    private static List<Song> cache;

    private MaimaiData() { }

    /** 全部曲目（进程内只解析一次）。 */
    public static synchronized List<Song> all(Context ctx) {
        if (cache == null) {
            try {
                cache = parse(readAsset(ctx, "maimai/charts.json"));
            } catch (Throwable t) {
                cache = new ArrayList<>();
            }
        }
        return cache;
    }

    /** 纯函数：把 JSON 文本解析成歌曲列表（离线单测直接调这个）。 */
    public static List<Song> parse(String json) {
        List<Song> out = new ArrayList<>();
        if (json == null || json.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Song s = new Song();
                s.id = o.optString("i", "");
                s.title = o.optString("t", "");
                s.artist = o.optString("a", "");
                s.version = o.optString("v", "");
                s.versionIndex = o.optInt("vi", 0);
                s.cabinet = o.optString("c", "");
                s.genre = o.optString("g", "");
                s.bpm = o.optInt("b", 0);
                JSONArray lv = o.optJSONArray("lv");
                if (lv != null) {
                    for (int k = 0; k < s.levels.length && k < lv.length(); k++) {
                        double raw = lv.optDouble(k, 0);
                        s.constants[k] = (float) raw;
                        s.levels[k] = (int) Math.round(raw);
                    }
                }
                if (!s.id.isEmpty()) out.add(s);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    /**
     * 封面的 assets 路径（给 UI 用，别自己拼）。
     *
     * <p>规则：id 里除了 `[A-Za-z0-9_-]` 以外的字符都换成 `_`，
     * 例如 `10-love-joy` → `maimai/covers/10-love-joy.jpg`；`x.y` → `x_y.jpg`。
     */
    public static String coverAsset(String id) {
        String safe = (id == null ? "" : id).replaceAll("[^A-Za-z0-9_-]", "_");
        return "maimai/covers/" + safe + ".jpg";
    }

    /** 版本列表（按 versionIndex 升序，新版本在后），用于筛选栏。 */
    public static List<String> versions(List<Song> songs) {
        Map<String, Integer> order = new LinkedHashMap<>();
        List<String> names = new ArrayList<>();
        for (Song s : songs) {
            if (!order.containsKey(s.version)) {
                order.put(s.version, s.versionIndex);
                names.add(s.version);
            }
        }
        Collections.sort(names, (a, b) -> Integer.compare(
                order.get(a) == null ? 0 : order.get(a),
                order.get(b) == null ? 0 : order.get(b)));
        return names;
    }

    /** 分类列表（按数量从多到少）。 */
    public static List<String> genres(List<Song> songs) {
        Map<String, Integer> cnt = new LinkedHashMap<>();
        for (Song s : songs) {
            Integer c = cnt.get(s.genre);
            cnt.put(s.genre, c == null ? 1 : c + 1);
        }
        List<String> names = new ArrayList<>(cnt.keySet());
        Collections.sort(names, (a, b) -> {
            int ca = cnt.get(a) == null ? 0 : cnt.get(a);
            int cb = cnt.get(b) == null ? 0 : cnt.get(b);
            return cb - ca;
        });
        return names;
    }

    private static String readAsset(Context ctx, String path) throws Exception {
        AssetManager am = ctx.getAssets();
        try (InputStream in = am.open(path)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
