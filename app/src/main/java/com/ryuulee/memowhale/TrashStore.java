package com.ryuulee.memowhale;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** 24 小时回收站：删掉的轮次 / 回答先放这儿，可以恢复原样。 */
public class TrashStore {

    public static final long TTL = 24L * 60 * 60 * 1000;

    public static class Item {
        public long id;
        public long memoId;
        public long deletedAt;
        public String kind = "answer";   // "round" | "answer"
        public long rid;                 // 这一轮/这条答案属于的轮次编号
        public String roundText = "";
        public long roundCreated;
        public String label = "";
        public final List<MemoStore.Answer> answers = new ArrayList<>();  // 删轮次时连带删掉的回答
        public MemoStore.Answer answer;  // kind=answer 时那一条
        public String memoJson = "";      // kind=memo 时整条备忘的 JSON
    }

    private final File file;

    public TrashStore(Context ctx) { file = new File(ctx.getFilesDir(), "trash.json"); }

    /** 读出来（已经过期的直接不返回；下次 save 时就彻底清掉）。 */
    public List<Item> load() {
        List<Item> out = new ArrayList<>();
        if (!file.exists()) return out;
        long now = System.currentTimeMillis();
        try {
            String s = new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8");
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Item it = new Item();
                it.id = o.optLong("id");
                it.memoId = o.optLong("memo");
                it.deletedAt = o.optLong("at");
                it.kind = o.optString("kind", "answer");
                it.rid = o.optLong("rid");
                it.roundText = o.optString("rt");
                it.roundCreated = o.optLong("rc");
                it.label = o.optString("label");
                it.memoJson = o.optString("mj");
                JSONArray as = o.optJSONArray("answers");
                if (as != null) {
                    for (int j = 0; j < as.length(); j++) {
                        it.answers.add(MemoStore.answerFromJson(as.getJSONObject(j)));
                    }
                }
                JSONObject ao = o.optJSONObject("answer");
                if (ao != null) it.answer = MemoStore.answerFromJson(ao);
                if (now - it.deletedAt > TTL) continue;
                out.add(it);
            }
        } catch (Exception e) { }
        return out;
    }

    public boolean save(List<Item> items) {
        try {
            JSONArray arr = new JSONArray();
            for (Item it : items) {
                JSONObject o = new JSONObject();
                o.put("id", it.id);
                o.put("memo", it.memoId);
                o.put("at", it.deletedAt);
                o.put("kind", it.kind);
                o.put("rid", it.rid);
                o.put("rt", it.roundText);
                o.put("rc", it.roundCreated);
                o.put("label", it.label);
                if (it.memoJson != null && !it.memoJson.isEmpty()) o.put("mj", it.memoJson);
                JSONArray as = new JSONArray();
                for (MemoStore.Answer a : it.answers) as.put(MemoStore.answerToJson(a));
                o.put("answers", as);
                if (it.answer != null) o.put("answer", MemoStore.answerToJson(it.answer));
                arr.put(o);
            }
            // 2026-11-27 与 MemoStore.save 对齐：先写 tmp + fsync，再原子替换。
            // 老写法（Files.write → delete → rename）在极速关机时可能留 0 字节回收站。
            File tmp = new File(file.getParentFile(), "trash.json.tmp");
            byte[] bytes = arr.toString(2).getBytes("UTF-8");
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp)) {
                fos.write(bytes);
                fos.flush();
                fos.getFD().sync();
            }
            if (tmp.renameTo(file)) return true;
            if (file.exists() && !file.delete()) return false;
            return tmp.renameTo(file);
        } catch (Exception e) { return false; }
    }

    /** 加一条（顺便把过期的清掉）。 */
    public void add(Item it) {
        List<Item> items = load();
        items.add(it);
        save(items);
    }

    public void remove(long id) {
        List<Item> items = load();
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id == id) { items.remove(i); break; }
        }
        save(items);
    }

    public List<Item> forMemo(long memoId) {
        List<Item> out = new ArrayList<>();
        for (Item it : load()) if (it.memoId == memoId) out.add(it);
        return out;
    }
}
