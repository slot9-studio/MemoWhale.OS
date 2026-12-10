package com.ryuulee.memowhale;

/**
 * 阈值标注 —— **引擎层保证，不依赖 AI**（2026-11-24 用户拍板）。
 *
 * <h3>为什么要它</h3>
 * 结论里凡是"拿数字做判定"的句子（体重 ≥90kg 就选 8kg、每天 1200 千卡、疲劳分超过 8），
 * 用户容易当成标准或医嘱照抄。所以引擎在这些句子后面统一加一句「（此值需以你的实际情况为准）」，
 * 把它降级成"参考线"。
 *
 * <h3>为什么不让模型写</h3>
 * 提示词里要求过，但实测不执行（2026-11-23 B3 是 0/4，2026-11-24 那场 0/8）。
 * 这类"格式保证"属于引擎该做的事 —— 和免责句、计分表一样，模型写不写都不影响结果。
 *
 * <h3>口径与评分器一致</h3>
 * roundtable-score.py 的 score_thresholds() 认的是：同一行里同时有
 * 「≥ ≤ &lt; &gt; 达到 超过」之一 + 数字；标注认「需以你 / 以你自 / 需在你机器」。
 * 这里必须用同一把尺子，否则"引擎加了标注、评分器仍判 0"。
 */
public final class ThresholdNote {

    public static final String NOTE = "（此值需以你的实际情况为准）";

    private static final String[] SYMBOLS = { "≥", "≤", "<", ">", "达到", "超过" };
    private static final String[] MARKERS = { "需以你", "以你自", "需在你机器" };
    private static final String PUNCT = "。．.！!？?";

    private ThresholdNote() { }

    /** 这一行是不是"带数字的判定句"（与评分器同口径）。 */
    public static boolean isJudgement(String line) {
        if (line == null || line.trim().isEmpty()) return false;
        boolean sym = false;
        for (String s : SYMBOLS) { if (line.contains(s)) { sym = true; break; } }
        if (!sym) return false;
        for (int i = 0; i < line.length(); i++) {
            if (Character.isDigit(line.charAt(i))) return true;
        }
        return false;
    }

    /** 已经标过了吗。 */
    public static boolean marked(String line) {
        if (line == null) return false;
        for (String m : MARKERS) { if (line.contains(m)) return true; }
        return false;
    }

    /**
     * 整篇补标注。幂等：标过的行不再动；表格行、标题行、代码块一律不碰
     * （往 markdown 表格单元格里塞字会把表弄坏）。
     */
    public static String annotate(String text) {
        if (text == null || text.isEmpty()) return text;
        String[] lines = text.split("\n", -1);
        boolean inCode = false;
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i];
            String t = raw.trim();
            if (t.startsWith("```")) { inCode = !inCode; continue; }
            if (inCode) continue;
            if (t.isEmpty()) continue;
            if (t.startsWith("|")) continue;          // markdown 表格
            if (t.startsWith("#")) continue;          // 标题
            if (!isJudgement(t)) continue;
            if (marked(t)) continue;
            lines[i] = insertNote(raw);
        }
        return String.join("\n", lines);
    }

    /** 把 NOTE 插到这一行最后一个字符之前（若它是句末标点），否则直接接在后面。 */
    private static String insertNote(String raw) {
        int end = raw.length();
        while (end > 0 && Character.isWhitespace(raw.charAt(end - 1))) end--;
        if (end == 0) return raw;
        String tail = raw.substring(end);
        char last = raw.charAt(end - 1);
        if (PUNCT.indexOf(last) >= 0) {
            return raw.substring(0, end - 1) + NOTE + last + tail;
        }
        return raw.substring(0, end) + NOTE + tail;
    }
}