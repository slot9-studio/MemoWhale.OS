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
 * 收藏夹（文件夹）—— 2026-11-27 用户需求：备忘 / 圆桌的卡片都能分类。
 *
 * <p><b>三条设计决策</b>（详见 `计划-收藏夹分类-2026-11-27.md`）：
 * <ol>
 *   <li>关联存在**卡片**上（`Memo.folderId` / `Meeting.folderId`），文件夹只存元数据 ——
 *       卡片被删不会在文件夹里留下悬空 id；</li>
 *   <li>文件夹**全局唯一**，但每个页面只显示"本页用得上"的（由 UI 调 {@link CardOps#countIn} 过滤）；</li>
 *   <li>这里是纯数据层，**不含任何 UI**；移动/改名都走 {@link CardOps}。</li>
 * </ol>
 *
 * <p>存储：`files/folders.json`，与其他 Store 同规矩（tmp + getFD().sync() + 原子 rename）。
 * 文件不存在 = 还没有任何文件夹，不报错。
 */
public final class FolderStore {

    public static final String FILE_NAME = "folders.json";

    public static final class Folder {
        public long id;
        public String name = "";
        /** 预留给皮肤/UI 的上色 key（空 = 默认色）。 */
        public String color = "";
        public int order = 0;
        public long createdAt;
        public long updatedAt;
    }

    private FolderStore() { }

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), FILE_NAME);
    }

    /** 读出全部文件夹（按 order 升序，order 相同按创建时间）。 */
    public static List<Folder> list(Context ctx) {
        List<Folder> out = new ArrayList<>();
        File f = file(ctx);
        if (!f.exists() || f.length() == 0) return out;
        try {
            byte[] buf = java.nio.file.Files.readAllBytes(f.toPath());
            JSONArray arr = new JSONArray(new String(buf, StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Folder d = new Folder();
                d.id = o.optLong("id", 0);
                if (d.id <= 0) continue;
                d.name = o.optString("name", "文件夹");
                d.color = o.optString("color", "");
                d.order = o.optInt("order", 0);
                d.createdAt = o.optLong("createdAt", 0);
                d.updatedAt = o.optLong("updatedAt", d.createdAt);
                out.add(d);
            }
        } catch (Throwable ignored) { }
        java.util.Collections.sort(out, (a, b) -> a.order != b.order
                ? Integer.compare(a.order, b.order) : Long.compare(a.createdAt, b.createdAt));
        return out;
    }

    public static Folder findById(Context ctx, long id) {
        for (Folder f : list(ctx)) if (f.id == id) return f;
        return null;
    }

    /** 新建文件夹；name 空则给默认名。 */
    public static Folder create(Context ctx, String name) {
        List<Folder> all = list(ctx);
        Folder f = new Folder();
        long now = System.currentTimeMillis();
        f.id = now;
        f.name = (name == null || name.trim().isEmpty()) ? ("文件夹 " + (all.size() + 1)) : name.trim();
        f.order = all.isEmpty() ? 0 : (all.get(all.size() - 1).order + 1);
        f.createdAt = now;
        f.updatedAt = now;
        all.add(f);
        save(ctx, all);
        return f;
    }

    public static boolean rename(Context ctx, long id, String name) {
        if (name == null || name.trim().isEmpty()) return false;
        List<Folder> all = list(ctx);
        for (Folder f : all) {
            if (f.id == id) {
                f.name = name.trim();
                f.updatedAt = System.currentTimeMillis();
                return save(ctx, all);
            }
        }
        return false;
    }

    /** 只删文件夹本身；卡片归属由 {@link CardOps#deleteFolder} 一并清 0。 */
    public static boolean delete(Context ctx, long id) {
        List<Folder> all = list(ctx);
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id == id) {
                all.remove(i);
                return save(ctx, all);
            }
        }
        return false;
    }

    /** 上移/下移（delta = -1 / +1），返回是否真的动了。 */
    public static boolean move(Context ctx, long id, int delta) {
        List<Folder> all = list(ctx);
        int idx = -1;
        for (int i = 0; i < all.size(); i++) if (all.get(i).id == id) { idx = i; break; }
        if (idx < 0) return false;
        int to = idx + delta;
        if (to < 0 || to >= all.size()) return false;
        Folder a = all.get(idx);
        Folder b = all.get(to);
        int tmp = a.order;
        a.order = b.order;
        b.order = tmp;
        a.updatedAt = System.currentTimeMillis();
        return save(ctx, all);
    }

    /** 单条 Folder → JSON（纯函数，离线单测用）。 */
    public static JSONObject folderToJson(Folder d) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", d.id);
        o.put("name", d.name);
        if (d.color != null && !d.color.isEmpty()) o.put("color", d.color);
        o.put("order", d.order);
        o.put("createdAt", d.createdAt);
        o.put("updatedAt", d.updatedAt);
        return o;
    }

    /** JSON → 单条 Folder（纯函数；缺字段走默认值，id<=0 返回 null）。 */
    public static Folder folderFromJson(JSONObject o) {
        if (o == null) return null;
        Folder d = new Folder();
        d.id = o.optLong("id", 0);
        if (d.id <= 0) return null;
        d.name = o.optString("name", "文件夹");
        d.color = o.optString("color", "");
        d.order = o.optInt("order", 0);
        d.createdAt = o.optLong("createdAt", 0);
        d.updatedAt = o.optLong("updatedAt", d.createdAt);
        return d;
    }

    private static boolean save(Context ctx, List<Folder> all) {
        try {
            JSONArray arr = new JSONArray();
            for (Folder f : all) {
                JSONObject o = new JSONObject();
                o.put("id", f.id);
                o.put("name", f.name);
                if (f.color != null && !f.color.isEmpty()) o.put("color", f.color);
                o.put("order", f.order);
                o.put("createdAt", f.createdAt);
                o.put("updatedAt", f.updatedAt);
                arr.put(o);
            }
            File dst = file(ctx);
            File tmp = new File(dst.getParentFile(), FILE_NAME + ".tmp");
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
