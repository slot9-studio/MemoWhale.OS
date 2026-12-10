package com.ryuulee.memowhale;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 本机数据自检（B5，2026-11-29）。
 *
 * <p>用户最怕的是「数据悄悄坏了但界面看不出来」。这里把四件 store、画篓子、文件夹归属、
 * AUTO 快照全扫一遍，给每条一个明确结论（OK / 注意 / 出错）。
 *
 * <p>**只读，不改任何东西**：修不修由用户看完决定。
 */
public final class HealthCheck {

    public static final int OK = 0, WARN = 1, FAIL = 2;

    public static final class Item {
        public final int level;
        public final String title;
        public final String detail;
        public Item(int level, String title, String detail) {
            this.level = level; this.title = title; this.detail = detail;
        }
    }

    private HealthCheck() { }

    public static List<Item> run(Context ctx) {
        List<Item> out = new ArrayList<>();
        File dir = ctx.getFilesDir();

        // ---- ① 四个单一 JSON：能不能解析 + 条数 ----
        checkJsonArray(ctx, dir, "memos.json", "备忘", out);
        checkJsonArray(ctx, dir, "meetings.json", "圆桌", out);
        checkJsonArray(ctx, dir, "folders.json", "文件夹", out);
        checkJsonArray(ctx, dir, "presets.json", "预设", out);
        checkJsonArray(ctx, dir, "trash.json", "回收站", out);

        checkJsonArray(ctx, dir, "reminders.json", "提醒", out);
        checkJsonArray(ctx, dir, "shooter.json", "雷霆战机", out);

        // ---- ② 文件夹归属有没有悬空 ----
        Set<Long> folderIds = new HashSet<>();
        for (FolderStore.Folder f : FolderStore.list(ctx)) folderIds.add(f.id);
        int dangling = 0;
        for (MemoStore.Memo m : new MemoStore(ctx).load()) {
            if (m.folderId > 0 && !folderIds.contains(m.folderId)) dangling++;
        }
        for (MeetingStore.Meeting m : new MeetingStore(ctx).load()) {
            if (m.folderId > 0 && !folderIds.contains(m.folderId)) dangling++;
        }
        if (dangling == 0) {
            out.add(new Item(OK, "文件夹归属", "没有悬空引用（" + folderIds.size() + " 个文件夹）"));
        } else {
            out.add(new Item(WARN, "文件夹归属", dangling + " 张卡片指向已不存在的文件夹（会显示在「未分类」）"));
        }

        // ---- ③ 画篓子：索引 + 每张画的图层文件 ----
        File paintRoot = new File(dir, "paint_basket");
        File index = new File(paintRoot, "index.json");
        int arts = 0, missingLayers = 0, missingThumb = 0;
        if (!index.exists()) {
            out.add(new Item(OK, "画篓子", "还没有画作"));
        } else {
            try {
                byte[] buf = java.nio.file.Files.readAllBytes(index.toPath());
                JSONArray arr = new JSONObject(new String(buf, StandardCharsets.UTF_8)).optJSONArray("items");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        arts++;
                        String id = o.optString("id", "");
                        File artDir = new File(paintRoot, id);
                        JSONArray layers = o.optJSONArray("layers");
                        if (layers != null) {
                            for (int j = 0; j < layers.length(); j++) {
                                JSONObject lo = layers.optJSONObject(j);
                                if (lo == null) continue;
                                File lf = new File(artDir, lo.optString("file", ""));
                                if (!lf.exists() || lf.length() == 0) missingLayers++;
                            }
                        }
                        File thumb = new File(artDir, "thumb.png");
                        if (!thumb.exists() || thumb.length() == 0) missingThumb++;
                        if (!artDir.isDirectory()) missingLayers++;
                    }
                }
                int level = (missingLayers == 0 && missingThumb == 0) ? OK : WARN;
                StringBuilder d = new StringBuilder();
                d.append(arts).append(" 张画");
                if (missingLayers > 0) d.append("；缺图层文件 ").append(missingLayers).append(" 个");
                if (missingThumb > 0) d.append("；缺缩略图 ").append(missingThumb).append(" 张");
                if (level == OK) d.append("，图层与缩略图都在");
                out.add(new Item(level, "画篓子", d.toString()));
            } catch (Throwable t) {
                out.add(new Item(FAIL, "画篓子", "index.json 解析失败：" + t.getClass().getSimpleName()));
            }
        }

        // ---- ④ AUTO 快照：有没有同画号重复的（会让 AUTO 越堆越多） ----
        try {
            if (index.exists()) {
                byte[] buf = java.nio.file.Files.readAllBytes(index.toPath());
                JSONArray arr = new JSONObject(new String(buf, StandardCharsets.UTF_8)).optJSONArray("items");
                java.util.Map<Integer, Integer> autoBySerial = new java.util.HashMap<>();
                int autoCount = 0;
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null || !o.optBoolean("auto", false)) continue;
                        autoCount++;
                        int s = o.optInt("serial", 0);
                        autoBySerial.put(s, autoBySerial.containsKey(s) ? autoBySerial.get(s) + 1 : 1);
                    }
                }
                int dup = 0;
                for (int v : autoBySerial.values()) if (v > 1) dup++;
                if (autoCount == 0) out.add(new Item(OK, "AUTO 快照", "没有残留的 AUTO"));
                else if (dup == 0) out.add(new Item(OK, "AUTO 快照", autoCount + " 份，无重复画号"));
                else out.add(new Item(WARN, "AUTO 快照", dup + " 个画号有多份 AUTO（可能是中断留下的，可删）"));
            }
        } catch (Throwable ignored) { }

        // ---- ⑤ 体积 ----
        long total = 0;
        String[] names = { "memos.json", "meetings.json", "folders.json", "presets.json", "trash.json" };
        for (String n : names) {
            File f = new File(dir, n);
            if (f.exists()) total += f.length();
        }
        total += sizeOf(paintRoot);
        out.add(new Item(OK, "数据体积", BackupOps.humanSize(total) + "（不含皮肤包）"));

        return out;
    }

    /**
     * 检查一个 JSON 文件能不能解析。
     *
     * <p>⚠️ 2026-11-29 踩过的坑：**不能只认数组**。`presets.json` 的根是对象
     * （`{"v":1,"presets":[...]}`），只按 JSONArray 解析会把好文件报成「解析失败」——
     * 自检的第一条负控制就抓到了我自己这个误判。
     */
    private static void checkJsonArray(Context ctx, File dir, String name, String label, List<Item> out) {
        File f = new File(dir, name);
        if (!f.exists() || f.length() == 0) {
            out.add(new Item(OK, label, name + " 还没有内容"));
            return;
        }
        try {
            byte[] buf = java.nio.file.Files.readAllBytes(f.toPath());
            String text = new String(buf, StandardCharsets.UTF_8).trim();
            String count;
            if (text.startsWith("[")) {
                count = new JSONArray(text).length() + " 条";
            } else {
                JSONObject root = new JSONObject(text);
                // 尽量给出个体面的条数：常见容器键依次尝试
                int n = -1;
                for (String key : new String[]{ "presets", "items", "records", "list" }) {
                    JSONArray arr = root.optJSONArray(key);
                    if (arr != null) { n = arr.length(); break; }
                }
                count = n >= 0 ? (n + " 条") : "1 个对象";
            }
            out.add(new Item(OK, label, count + " · " + BackupOps.humanSize(f.length())));
        } catch (Throwable t) {
            out.add(new Item(FAIL, label, name + " 解析失败（" + t.getClass().getSimpleName() + "）"));
        }
    }

    private static long sizeOf(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long t = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) t += sizeOf(k);
        return t;
    }
}
