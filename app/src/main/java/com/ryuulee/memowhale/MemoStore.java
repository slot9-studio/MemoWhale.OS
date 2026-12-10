package com.ryuulee.memowhale;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 全部本地：一个 JSON 文件，原子写入。
 *
 * ⭐ 轮次用「稳定编号 rid」标识，不是位置：
 *   - rid 一旦分配终身不变、删除后也不回收；
 *   - 屏幕上的「第几轮」只是存活轮次里的先后顺序（第 i+1 个）；
 *   - 所以删掉中间几轮、恢复其中一轮，都不会让别的轮次"变成另一个号"。
 */
public class MemoStore {

    /** 文件格式版本：2 = 答案里的 "r" 存的是轮次 rid（旧版本存的是位置，读的时候换算）。 */
    private static final int VERSION = 2;

    public static class Round {
        public long rid;          // 稳定编号
        public String text = "";
        public long created;
        /**
         * 这一轮的图片（2026-12-03 v1.2，指挥官定：只在备忘里，文字和图片可以同时加、同时问）。
         * 只存**相对文件名**（MemoImageStore 里的 img_xxx.jpg），绝不存 content:// 或绝对路径。
         * 老数据没有这个键 ⇒ 读成空列表，JSON 里为空时也不写。
         */
        public final List<String> images = new ArrayList<>();
    }

    public static class Answer {
        public long rid;          // 属于哪一轮（Round.rid，不是位置）
        public String text = "";
        public long created;
        public boolean summary = false;                    // true = 总结出来的
        public String ai = "";              // 哪个 AI 答的：deepseek / glm / kimi
        public boolean withTheme = false;   // 提问时带没带主题
        public boolean withCtx = false;     // 提问时带没带上下文
        public final List<Src> srcs = new ArrayList<>();   // 总结用：由哪几条回答合成
        public final List<Ref> refs = new ArrayList<>();   // 溯源用：这一条是基于哪几轮问出来的

        public static class Src {
            public String label = "";
            public long id;
        }

        /** 轮次引用：label 是提问那一刻的显示名，rid 是轮次编号（删了也认得出）。 */
        public static class Ref {
            public String label = "";
            public long rid;
        }

        /** 老数据用"【总结】"前缀标记，读的时候转成 flag 并把前缀剥掉。 */
        public void normalize() {
            if (text != null && text.startsWith("【总结】")) {
                summary = true;
                text = text.substring(4).trim();
            }
        }
    }

    public static class Memo {
        public long id;
        public long created;
        public String scenario = "";
        public boolean starred = false;
        /** 收藏时刻（用于"收藏置顶"的排序：先收的在前）。0=没收藏。 */
        public long starredAt = 0;
        /** 来源标记：空=普通备忘；"circle"=从圆桌归档（2026-11-27 用户要求）。卡片靠它画参会小人。 */
        public String origin = "";
        public long circleId = 0;
        public String seats = "";
        /** 归到哪个文件夹（0 = 未分类）；2026-11-27 收藏夹功能。 */
        public long folderId = 0;
        /** 局外改名：只看显示，不动 rounds/answers 任何内容；空 = 用第一轮文本。 */
        public String customTitle = "";
        public long nextRid = 1;      // 下一个要分配的编号（删掉的号码不复用）
        public final List<Round> rounds = new ArrayList<>();
        public final List<Answer> answers = new ArrayList<>();

        public String firstText() { return rounds.isEmpty() ? "" : rounds.get(0).text; }

        public String lastAnswer() {
            return answers.isEmpty() ? "" : answers.get(answers.size() - 1).text;
        }

        public Round roundAt(int pos) {
            return pos >= 0 && pos < rounds.size() ? rounds.get(pos) : null;
        }

        public Round byRid(long rid) {
            for (Round r : rounds) if (r.rid == rid) return r;
            return null;
        }

        public int positionOf(long rid) {
            for (int i = 0; i < rounds.size(); i++) if (rounds.get(i).rid == rid) return i;
            return -1;
        }

        /** 按编号升序插回去，返回插入位置。 */
        public int insertByRid(Round r) {
            int i = 0;
            while (i < rounds.size() && rounds.get(i).rid < r.rid) i++;
            rounds.add(i, r);
            return i;
        }

        /** 分配一个新编号（比现有最大编号还大）。 */
        public long allocateRid() {
            long use = Math.max(1, nextRid);
            for (Round r : rounds) if (r.rid >= use) use = r.rid + 1;
            nextRid = use + 1;
            return use;
        }

        public void sortAnswers() {
            Collections.sort(answers, new Comparator<Answer>() {
                @Override public int compare(Answer a, Answer b) {
                    if (a.rid != b.rid) return Long.compare(a.rid, b.rid);
                    return Long.compare(a.created, b.created);
                }
            });
        }
    }

    private final File file;

    /** 答案 → JSON（回收站也要用，抽出来避免两份格式跑偏）。 */
    public static JSONObject answerToJson(Answer a) throws Exception {
        JSONObject ao = new JSONObject();
        ao.put("r", a.rid);
        ao.put("t", a.text);
        ao.put("c", a.created);
        ao.put("s", a.summary);
        if (!a.ai.isEmpty()) ao.put("ai", a.ai);
        ao.put("th", a.withTheme);
        ao.put("cx", a.withCtx);
        if (!a.srcs.isEmpty()) {
            JSONArray sa = new JSONArray();
            for (Answer.Src s : a.srcs) {
                JSONObject so = new JSONObject();
                so.put("l", s.label);
                so.put("i", s.id);
                sa.put(so);
            }
            ao.put("src", sa);
        }
        if (!a.refs.isEmpty()) {
            JSONArray ra = new JSONArray();
            for (Answer.Ref r : a.refs) {
                JSONObject ro = new JSONObject();
                ro.put("l", r.label);
                ro.put("r", r.rid);
                ra.put(ro);
            }
            ao.put("rf", ra);
        }
        return ao;
    }

    /** JSON → 答案（"r" 原样读进 rid；旧格式的换算由 load 负责）。 */
    public static Answer answerFromJson(JSONObject ao) throws Exception {
        Answer a = new Answer();
        a.rid = ao.optLong("r");
        a.text = ao.optString("t");
        a.created = ao.optLong("c");
        a.summary = ao.optBoolean("s", false);
        a.ai = ao.optString("ai", "");
        a.withTheme = ao.optBoolean("th", false);
        a.withCtx = ao.optBoolean("cx", false);
        a.normalize();
        JSONArray srcArr = ao.optJSONArray("src");
        if (srcArr != null) {
            for (int k = 0; k < srcArr.length(); k++) {
                JSONObject so = srcArr.getJSONObject(k);
                Answer.Src src = new Answer.Src();
                src.label = so.optString("l");
                src.id = so.optLong("i");
                a.srcs.add(src);
            }
        }
        JSONArray refArr = ao.optJSONArray("rf");
        if (refArr != null) {
            for (int k = 0; k < refArr.length(); k++) {
                JSONObject ro = refArr.getJSONObject(k);
                Answer.Ref ref = new Answer.Ref();
                ref.label = ro.optString("l");
                ref.rid = ro.optLong("r");
                a.refs.add(ref);
            }
        }
        return a;
    }

    /** 造一条答案；总结记来源回答，任何一条都记"基于哪几轮"。 */
    public static Answer make(long rid, String text, boolean summary,
                              List<String> srcLabels, List<Long> srcIds,
                              List<String> refLabels, List<Long> refRids,
                              String ai, boolean withTheme, boolean withCtx) {
        Answer a = new Answer();
        a.rid = rid;
        a.text = text;
        a.summary = summary;
        a.ai = ai == null ? "" : ai;
        a.withTheme = withTheme;
        a.withCtx = withCtx;
        a.created = System.currentTimeMillis();
        if (summary && srcLabels != null && srcIds != null && srcLabels.size() == srcIds.size()) {
            for (int i = 0; i < srcLabels.size(); i++) {
                Answer.Src s = new Answer.Src();
                s.label = srcLabels.get(i);
                s.id = srcIds.get(i);
                a.srcs.add(s);
            }
        }
        if (refLabels != null && refRids != null && refLabels.size() == refRids.size()) {
            for (int i = 0; i < refLabels.size(); i++) {
                Answer.Ref r = new Answer.Ref();
                r.label = refLabels.get(i);
                r.rid = refRids.get(i);
                a.refs.add(r);
            }
        }
        return a;
    }

    /** 单条备忘 → JSON（删除整条时要把原文存进回收站）。 */
    public static JSONObject memoToJson(Memo m) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", m.id);
        o.put("created", m.created);
        o.put("scenario", m.scenario);
        if (m.starred) { o.put("star", true); if (m.starredAt > 0) o.put("starAt", m.starredAt); }
        if (m.origin != null && !m.origin.isEmpty()) {
            o.put("origin", m.origin);
            o.put("circle", m.circleId);
            if (m.seats != null && !m.seats.isEmpty()) o.put("seats", m.seats);
        }
        o.put("v", VERSION);
        o.put("nr", m.nextRid);
        JSONArray rs = new JSONArray();
        for (Round r : m.rounds) {
            JSONObject ro = new JSONObject();
            ro.put("rid", r.rid);
            ro.put("t", r.text);
            ro.put("c", r.created);
            if (r.images != null && !r.images.isEmpty()) {
                JSONArray im = new JSONArray();
                for (String n : r.images) if (n != null && !n.isEmpty()) im.put(n);
                if (im.length() > 0) ro.put("imgs", im);
            }
            rs.put(ro);
        }
        o.put("rounds", rs);
        JSONArray as = new JSONArray();
        for (Answer a : m.answers) as.put(answerToJson(a));
        o.put("answers", as);
        return o;
    }

    /** 把一段现成的 JSON 追加回文件（恢复整条备忘用，不用走对象模型）。 */
    public boolean appendRaw(JSONObject o) {
        try {
            List<JSONObject> all = new ArrayList<>();
            if (file.exists()) {
                String s = new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8");
                JSONArray arr = new JSONArray(s);
                for (int i = 0; i < arr.length(); i++) all.add(arr.getJSONObject(i));
            }
            all.add(0, o);                       // 恢复到最上面，用户一眼能看到
            JSONArray out = new JSONArray();
            for (JSONObject x : all) out.put(x);
            File tmp = new File(file.getParentFile(), "memos.json.tmp");
            java.nio.file.Files.write(tmp.toPath(), out.toString(2).getBytes("UTF-8"));
            if (file.exists() && !file.delete()) return false;
            return tmp.renameTo(file);
        } catch (Exception e) { return false; }
    }
    public MemoStore(Context ctx) { file = new File(ctx.getFilesDir(), "memos.json"); }

    public List<Memo> load() {
        List<Memo> out = new ArrayList<>();
        if (!file.exists()) return out;
        try {
            String s = new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8");
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Memo m = new Memo();
                m.id = o.optLong("id");
                m.created = o.optLong("created");
                m.scenario = o.optString("scenario");
                m.starred = o.optBoolean("star", false);
            m.starredAt = o.optLong("starAt", 0L);
            if (m.starred && m.starredAt <= 0) m.starredAt = m.created;   // 老数据：用创建时间兜底
        m.origin = o.optString("origin", "");
        m.circleId = o.optLong("circle", 0);
        m.seats = o.optString("seats", "");
        m.folderId = o.optLong("folder", 0);
        m.customTitle = o.optString("ctitle", "");
                int ver = o.optInt("v", 1);

                JSONArray rs = o.optJSONArray("rounds");
                if (rs != null) {
                    for (int j = 0; j < rs.length(); j++) {
                        JSONObject ro = rs.getJSONObject(j);
                        Round r = new Round();
                        r.text = ro.optString("t");
                        r.created = ro.optLong("c");
                        r.rid = ro.has("rid") ? ro.optLong("rid") : (j + 1);   // 旧数据：位置即编号
                        JSONArray im = ro.optJSONArray("imgs");                 // v1.2：图文混排（老数据没有 = 空）
                        if (im != null) {
                            for (int k = 0; k < im.length(); k++) {
                                String n = im.optString(k, "");
                                if (n != null && !n.isEmpty()) r.images.add(n);
                            }
                        }
                        m.rounds.add(r);
                    }
                }
                if (m.rounds.isEmpty()) {                       // 更老的格式：单条 memo
                    Round r = new Round();
                    r.text = o.optString("text");
                    r.created = m.created;
                    r.rid = 1;
                    if (!r.text.isEmpty()) m.rounds.add(r);
                }
                Collections.sort(m.rounds, new Comparator<Round>() {
                    @Override public int compare(Round a, Round b) { return Long.compare(a.rid, b.rid); }
                });

                JSONArray as = o.optJSONArray("answers");
                if (as != null) {
                    for (int j = 0; j < as.length(); j++) {
                        JSONObject ao = as.getJSONObject(j);
                        Answer a = answerFromJson(ao);
                        if (ver < 2) {                          // 旧数据里 "r" 是位置
                            Round r = m.roundAt((int) a.rid - 1);
                            a.rid = r == null ? 0 : r.rid;
                        }
                        m.answers.add(a);
                    }
                }
                String legacy = o.optString("answer", "");
                if (m.answers.isEmpty() && !legacy.isEmpty()) {
                    Answer a = new Answer();
                    a.rid = m.rounds.isEmpty() ? 0 : m.rounds.get(m.rounds.size() - 1).rid;
                    a.text = legacy;
                    a.created = m.created;
                    m.answers.add(a);
                }

                long maxRid = 0;
                for (Round r : m.rounds) if (r.rid > maxRid) maxRid = r.rid;
                m.nextRid = Math.max(o.optLong("nr", 1), maxRid + 1);
                m.sortAnswers();
                out.add(m);
            }
        } catch (Exception e) { }
        return out;
    }

    /** 上下调换备忘位置（纯逻辑，返回新下标；已在边界或找不到返回 -1）。 */
    public static int moveMemo(List<Memo> list, long id, int delta) {
        if (list == null || (delta != -1 && delta != 1)) return -1;
        int idx = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id == id) { idx = i; break; }
        }
        int target = idx + delta;
        if (idx < 0 || target < 0 || target >= list.size()) return -1;
        Collections.swap(list, idx, target);
        return target;
    }

    public boolean save(List<Memo> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Memo m : list) {
                JSONObject o = new JSONObject();
                o.put("id", m.id);
                o.put("created", m.created);
                o.put("scenario", m.scenario);
                if (m.starred) { o.put("star", true); if (m.starredAt > 0) o.put("starAt", m.starredAt); }
                if (m.origin != null && !m.origin.isEmpty()) { o.put("origin", m.origin); o.put("circle", m.circleId); if (m.seats != null && !m.seats.isEmpty()) o.put("seats", m.seats); }
                if (m.folderId > 0) o.put("folder", m.folderId);
                if (m.customTitle != null && !m.customTitle.isEmpty()) o.put("ctitle", m.customTitle);
        if (m.folderId > 0) o.put("folder", m.folderId);
        if (m.customTitle != null && !m.customTitle.isEmpty()) o.put("ctitle", m.customTitle);
                o.put("v", VERSION);
                o.put("nr", m.nextRid);
                JSONArray rs = new JSONArray();
                for (Round r : m.rounds) {
                    JSONObject ro = new JSONObject();
                    ro.put("rid", r.rid);
                    ro.put("t", r.text);
                    ro.put("c", r.created);
                    if (r.images != null && !r.images.isEmpty()) {
                        JSONArray im = new JSONArray();
                        for (String n : r.images) if (n != null && !n.isEmpty()) im.put(n);
                        if (im.length() > 0) ro.put("imgs", im);
                    }
                    rs.put(ro);
                }
                o.put("rounds", rs);
                JSONArray as = new JSONArray();
                for (Answer a : m.answers) {
                    as.put(answerToJson(a));
                }
                o.put("answers", as);
                arr.put(o);
            }
            File tmp = new File(file.getParentFile(), "memos.json.tmp");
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
}
