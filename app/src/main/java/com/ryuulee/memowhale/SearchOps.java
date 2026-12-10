package com.ryuulee.memowhale;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * 本地全文搜索（2026-11-29 用户拍板「先做 1+2」里的第 2 件）。
 *
 * <p>纯本地、零网络：在备忘（标题 / 各轮提问 / 各条回答）与圆桌（标题 / 主题 / 结论）里找，
 * 返回命中片段（前后各留一点上下文），由界面渲染。
 *
 * <p>为什么不放到 MemoStore 里：搜索是**只读视图**，不该污染存储层；而且以后要加"画作标题搜索"也走这里。
 */
public final class SearchOps {

    public static final class Hit {
        public String kind;      // "memo" | "circle"
        public long id;
        public String title;     // 卡片显示名
        public String where;     // 命中在哪（"提问" / "回答" / "结论"）
        public String snippet;   // 命中片段
        public long time;        // 排序用
    }

    private static final int MAX_HITS = 60;
    private static final int SNIPPET_PAD = 36;

    private SearchOps() { }

    public static List<Hit> search(Context ctx, String query) {
        List<Hit> out = new ArrayList<>();
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) return out;
        String lower = q.toLowerCase();

        // ---- 备忘 ----
        for (MemoStore.Memo m : new MemoStore(ctx).load()) {
            String title = CardOps.displayName(m);
            if (contains(title, lower)) {
                out.add(hit("memo", m.id, title, "标题", title, m.created));
            }
            for (MemoStore.Round r : m.rounds) {
                if (contains(r.text, lower)) {
                    out.add(hit("memo", m.id, title, "提问", snippet(r.text, lower), m.created));
                    break;
                }
            }
            for (MemoStore.Answer a : m.answers) {
                if (contains(a.text, lower)) {
                    out.add(hit("memo", m.id, title, a.summary ? "总结" : "回答", snippet(a.text, lower), m.created));
                    break;
                }
            }
            if (out.size() >= MAX_HITS) break;
        }

        // ---- 圆桌 ----
        for (MeetingStore.Meeting m : new MeetingStore(ctx).load()) {
            String title = CardOps.displayName(m);
            if (contains(title, lower)) {
                out.add(hit("circle", m.id, title, "标题", title, m.created));
            } else if (contains(m.topic, lower)) {
                out.add(hit("circle", m.id, title, "主题", snippet(m.topic, lower), m.created));
            }
            if (contains(m.result, lower)) {
                out.add(hit("circle", m.id, title, "结论", snippet(m.result, lower), m.created));
            }
            if (out.size() >= MAX_HITS * 2) break;
        }
        return out;
    }

    private static Hit hit(String kind, long id, String title, String where, String snippet, long time) {
        Hit h = new Hit();
        h.kind = kind;
        h.id = id;
        h.title = title == null ? "" : title;
        h.where = where;
        h.snippet = snippet == null ? "" : snippet;
        h.time = time;
        return h;
    }

    private static boolean contains(String text, String lowerQuery) {
        return text != null && !text.isEmpty() && text.toLowerCase().contains(lowerQuery);
    }

    /** 供离线单测使用（内部逻辑与搜索结果片段完全一致）。 */
    public static String snippetForTest(String text, String query) {
        return snippet(text, query == null ? "" : query.toLowerCase());
    }

    private static String snippet(String text, String lowerQuery) {
        if (text == null) return "";
        String flat = text.replace('\n', ' ').trim();
        String lower = flat.toLowerCase();
        int at = lower.indexOf(lowerQuery);
        if (at < 0) return flat.length() > SNIPPET_PAD * 2 ? flat.substring(0, SNIPPET_PAD * 2) + "…" : flat;
        int from = Math.max(0, at - SNIPPET_PAD);
        int to = Math.min(flat.length(), at + lowerQuery.length() + SNIPPET_PAD);
        String s = flat.substring(from, to);
        if (from > 0) s = "…" + s;
        if (to < flat.length()) s = s + "…";
        return s;
    }
}
