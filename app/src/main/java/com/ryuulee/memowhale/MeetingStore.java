package com.ryuulee.memowhale;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** 圆桌的本地列表与座位。文件和 memos.json 分开，圆桌坏了不污染备忘。 */
public final class MeetingStore {
    private final File file;

    public static final class Meeting {
        public long id;

        /**
         * ★ 2026-11-20（外部评审若依定案 B1）：**哪几步收下的是残答，必须落盘。**
         * 原来它只在内存里（先放 Activity、后搬 MeetingRunner），可是 Activity 会重建、进程会被杀，
         * 一切"只活在内存里的事实"都会丢 —— 这就是残答闸门偶尔失效的原因。
         * 取值是 MeetingRunner.State 的名字（如 "ANSWER_B"）。
         */
        public final java.util.List<String> degenerate = new java.util.ArrayList<>();
        public String title = "";
        public long created;
        public String topic = "";      // 会议主题，用户输入
        public String result = "";     // 以后会议结论写在这里
        public String supplement = ""; // 用户补充的信息（审判者要补充时填，整场会议累积）
    /**
     * 追问开关（2026-11-17 用户定的）：**要么开、要么关，不许随机。**
     *   true  = 审判者要补充时，停下来问（最多 maxInfoPauses 轮）
     *   false = 全程不问，审判者直接出结论
     *
     * 为什么要有这个：同题两跑的实测里，一场停了 2 次、一场一次都没停。
     * 内容质量都在，但**用户面对的是两件完全不同的事**。随机问比不问更糟，
     * 因为用户没法预期自己要不要中途回来填东西。
     */
    public boolean askInfo = true;
        /** MeetingRunner.snapshot() 的 JSON。空 = 没有未跑完的会。跑完就清空。 */
        public String progress = "";
        public final String[] seats = new String[4];
        /** 归到哪个文件夹（0 = 未分类）；2026-11-27 收藏夹功能。 */
        public long folderId = 0;
        /** 局外改名：只改显示名，不动 title/topic/result；空 = 用原 title。 */
        public String customTitle = "";
        /** 本场账单（"yuanbao=2;doubao=1;glm=1;deepseek=1;sub=1"）—— B4 圆桌账单用；空=老数据没记录。 */
        public String bill = "";
    }

    public MeetingStore(Context c) {
        file = new File(c.getFilesDir(), "meetings.json");
    }

    public synchronized List<Meeting> load() {
        List<Meeting> out = new ArrayList<>();
        if (!file.exists()) return out;
        try {
            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            if (text.trim().isEmpty()) return out;
            JSONArray arr = new JSONArray(text);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Meeting m = new Meeting();
                m.id = o.getLong("id");
                m.title = o.optString("title", "圆桌");
                m.folderId = o.optLong("folder", 0);
                m.customTitle = o.optString("ctitle", "");
                m.bill = o.optString("bill", "");
                m.created = o.optLong("created", m.id);
                m.topic = o.optString("topic", "");
                m.result = o.optString("result", "");
                m.supplement = o.optString("supplement", "");
            m.askInfo = o.optBoolean("askInfo", true);   // 老数据没有这个字段 → 默认开（保持原行为）
                m.progress = o.optString("progress", "");
                JSONArray dg = o.optJSONArray("degenerate");
                if (dg != null) for (int k = 0; k < dg.length(); k++) {
                    String v = dg.optString(k, "");
                    if (v != null && !v.isEmpty()) m.degenerate.add(v);
                }
                JSONArray ss = o.optJSONArray("seats");
                for (int k = 0; k < 4; k++) m.seats[k] = ss == null ? "" : ss.optString(k, "");
                out.add(m);
            }
        } catch (Exception e) {
            android.util.Log.e("MeetingStore", "load failed", e);
        }
        out.sort((a, b) -> Long.compare(b.created, a.created));
        return out;
    }

    /** 新建并默认按用户确认的四个座位入座。编号只增不回收。 */
    public synchronized Meeting create() {
        List<Meeting> all = load();
        int next = 1;
        for (Meeting m : all) {
            String digits = m.title.replaceAll("\\D", "");
            if (!digits.isEmpty()) next = Math.max(next, Integer.parseInt(digits) + 1);
        }
        Meeting m = new Meeting();
        m.id = System.currentTimeMillis();
        m.created = m.id;
        m.title = "圆桌 " + next;
        String[] def = SeatSelection.defaults();
        System.arraycopy(def, 0, m.seats, 0, 4);
        all.add(0, m);
        save(all);
        return m;
    }

    public synchronized void updateSeats(long id, String[] seats) {
        List<Meeting> all = load();
        for (Meeting m : all) {
            if (m.id == id) {
                System.arraycopy(seats, 0, m.seats, 0, 4);
                break;
            }
        }
        save(all);
    }

    public synchronized void updateTopic(long id, String topic) {
        List<Meeting> all = load();
        for (Meeting m : all) {
            if (m.id == id) { m.topic = topic == null ? "" : topic; break; }
        }
        save(all);
    }

    /** 追问开关：true = 停下来问，false = 直接出结论。改完立刻落盘。 */
    public synchronized void updateAskInfo(long id, boolean on) {
        List<Meeting> all = load();
        for (Meeting m : all) {
            if (m.id == id) { m.askInfo = on; break; }
        }
        save(all);
    }

    /** 用户补充的信息：整场会议里累积，退出再进还在。 */
    public synchronized void updateSupplement(long id, String text) {
        List<Meeting> all = load();
        for (Meeting m : all) {
            if (m.id == id) { m.supplement = text == null ? "" : text; break; }
        }
        save(all);
    }

    /**
     * 存会议进度（MeetingRunner.snapshot() 的结果）。
     * 传空字符串 = 清掉存档（会跑完了 / 用户要重开）。
     */
    public synchronized void updateProgress(long id, String json) {
        List<Meeting> all = load();
        for (Meeting m : all) {
            if (m.id == id) { m.progress = json == null ? "" : json; break; }
        }
        save(all);
    }

    /** 以后 MeetingRunner 写结论时调用。 */
    public synchronized void updateResult(long id, String result) {
        List<Meeting> all = load();
        for (Meeting m : all) {
            if (m.id == id) { m.result = result == null ? "" : result; break; }
        }
        save(all);
    }

    /**
     * 记录"某一步收下的是残答"，并**立刻落盘**（进程被杀也不丢）。重复调用不会重复记录。
     */
    public void markDegenerate(long id, String stateName) {
        if (stateName == null || stateName.isEmpty()) return;
        List<Meeting> all = load();
        for (Meeting m : all) {
            if (m.id != id) continue;
            if (!m.degenerate.contains(stateName)) {
                m.degenerate.add(stateName);
                save(all);
                android.util.Log.i("MeetingStore", "markDegenerate: " + stateName + " -> " + id);
            }
            return;
        }
    }

    /** 归到某个文件夹（0 = 未分类）；2026-11-27 收藏夹功能。 */
    public synchronized boolean updateFolder(long id, long folderId) {
        List<Meeting> all = load();
        for (Meeting m : all) {
            if (m.id == id) { m.folderId = folderId; save(all); return true; }
        }
        return false;
    }

    /** 局外改名（不动 title/topic/result）；传空 = 恢复原名。 */
    public synchronized boolean updateCustomTitle(long id, String title) {
        List<Meeting> all = load();
        for (Meeting m : all) {
            if (m.id == id) { m.customTitle = title == null ? "" : title; save(all); return true; }
        }
        return false;
    }

    /** 落盘本场账单（B4）。 */
    public synchronized boolean updateBill(long id, String bill) {
        List<Meeting> all = load();
        for (Meeting m : all) {
            if (m.id == id) { m.bill = bill == null ? "" : bill; save(all); return true; }
        }
        return false;
    }

    /** 把某个文件夹里的圆桌全部移回「未分类」，返回受影响条数（删文件夹用）。 */
    public synchronized int clearFolder(long folderId) {
        if (folderId == 0) return 0;
        List<Meeting> all = load();
        int n = 0;
        for (Meeting m : all) if (m.folderId == folderId) { m.folderId = 0; n++; }
        if (n > 0) save(all);
        return n;
    }

    private void save(List<Meeting> all) {
        try {
            JSONArray arr = new JSONArray();
            for (Meeting m : all) {
                JSONObject o = new JSONObject();
                o.put("id", m.id);
                o.put("title", m.title);
                if (m.folderId > 0) o.put("folder", m.folderId);
                if (m.customTitle != null && !m.customTitle.isEmpty()) o.put("ctitle", m.customTitle);
                if (m.bill != null && !m.bill.isEmpty()) o.put("bill", m.bill);
                o.put("created", m.created);
                o.put("topic", m.topic);
                o.put("result", m.result);
                o.put("supplement", m.supplement);
            o.put("askInfo", m.askInfo);
                if (m.progress != null && !m.progress.isEmpty()) o.put("progress", m.progress);
                if (m.degenerate != null && !m.degenerate.isEmpty()) {
                    o.put("degenerate", new JSONArray(m.degenerate));
                }
                o.put("seats", new JSONArray(m.seats));
                arr.put(o);
            }
            String text = arr.toString(2);
            if (text.length() < 20) throw new IllegalStateException("refuse to write empty meetings");
            File tmp = new File(file.getParentFile(), "meetings.json.tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(text.getBytes(StandardCharsets.UTF_8));
                fos.getFD().sync();
            }
            if (!tmp.renameTo(file)) throw new IllegalStateException("rename meetings failed");
        } catch (Exception e) {
            android.util.Log.e("MeetingStore", "save failed", e);
        }
    }
}
