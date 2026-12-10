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
 * 提醒（B3，2026-11-29）：一条备忘 + 一个时间点，到点弹通知。
 *
 * <p>单独一个文件 `reminders.json`，**不往 MemoStore 里加字段** —— 这样备忘的序列化
 * （两条写盘路径）完全不用动，风险最小。
 */
public final class ReminderStore {

    public static final class Item {
        public long id;
        public long memoId;
        public String title = "";
        public long at;          // 触发时刻（epoch ms）
        public boolean done;     // 已触发/已关闭
    }

    private ReminderStore() { }

    private static File file(Context ctx) {
        return new File(ctx.getFilesDir(), "reminders.json");
    }

    public static List<Item> list(Context ctx) {
        List<Item> out = new ArrayList<>();
        File f = file(ctx);
        if (!f.exists() || f.length() == 0) return out;
        try {
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            JSONArray arr = new JSONArray(new String(b, StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Item it = new Item();
                it.id = o.optLong("id", 0);
                it.memoId = o.optLong("memo", 0);
                it.title = o.optString("title", "");
                it.at = o.optLong("at", 0);
                it.done = o.optBoolean("done", false);
                if (it.id > 0) out.add(it);
            }
        } catch (Throwable ignored) { }
        java.util.Collections.sort(out, (a, b2) -> Long.compare(a.at, b2.at));
        return out;
    }

    public static Item add(Context ctx, long memoId, String title, long at) {
        List<Item> all = list(ctx);
        Item it = new Item();
        it.id = System.currentTimeMillis();
        it.memoId = memoId;
        it.title = title == null ? "" : title;
        it.at = at;
        all.add(it);
        save(ctx, all);
        return it;
    }

    public static boolean remove(Context ctx, long id) {
        List<Item> all = list(ctx);
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id == id) { all.remove(i); save(ctx, all); return true; }
        }
        return false;
    }

    public static boolean markDone(Context ctx, long id) {
        List<Item> all = list(ctx);
        for (Item it : all) {
            if (it.id == id) { it.done = true; save(ctx, all); return true; }
        }
        return false;
    }

    public static Item findById(Context ctx, long id) {
        for (Item it : list(ctx)) if (it.id == id) return it;
        return null;
    }

    private static void save(Context ctx, List<Item> all) {
        try {
            JSONArray arr = new JSONArray();
            for (Item it : all) {
                JSONObject o = new JSONObject();
                o.put("id", it.id);
                o.put("memo", it.memoId);
                o.put("title", it.title);
                o.put("at", it.at);
                o.put("done", it.done);
                arr.put(o);
            }
            File dst = file(ctx);
            File tmp = new File(dst.getParentFile(), "reminders.json.tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(arr.toString(2).getBytes(StandardCharsets.UTF_8));
                fos.flush();
                fos.getFD().sync();
            }
            if (tmp.renameTo(dst)) return;
            if (dst.exists() && !dst.delete()) return;
            tmp.renameTo(dst);
        } catch (Throwable ignored) { }
    }
}
