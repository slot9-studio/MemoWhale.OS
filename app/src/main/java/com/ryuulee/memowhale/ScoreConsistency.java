package com.ryuulee.memowhale;

/**
 * 结论 ↔ 引擎打分 的一致性检测（**只测不改**，2026-11-18 夜）。
 *
 * 为什么要有它：alpha40 两场同题实测发现——
 *   · 引擎侧是稳的：两场都判 `pref=B`（豆包 20/20），元宝 19→18；
 *   · 但 **B 场的结论写"主推 yuanbao"，比引擎判定的豆包低 2 分**，而且**整张打分表没抄进结论**。
 *
 * 也就是说：「主推不稳」的真身不是打分器漂，是**模型不听话**。
 * 所以在**不改输出**的前提下，先把这件事变成**可统计的信号**：
 *   · 一致 → logcat `score-consistency: ok side=B`
 *   · 相反 → logcat `score-mismatch: engine=B A=18 B=20 claimed=A`
 *   · 没写主推/看不出来 → **不报错**（unknown 不等于 mismatch，fail-safe）
 *
 * 只看数据，不改结论一个字。等攒够样本再决定要不要让引擎把裁定写进正文。
 *
 * 纯 Java，不引 Android —— 可离线测试（`tools/ScoreConsistencyTest.java`）。
 */
public final class ScoreConsistency {

    private ScoreConsistency() { }

    /** 引擎判定：-1 = A 高，1 = B 高，0 = 打平。 */
    public static int side(int totalA, int totalB) {
        if (totalA > totalB) return -1;
        if (totalB > totalA) return 1;
        return 0;
    }

    /** 把 side 转成可读的 "A" / "B" / "tie"。 */
    public static String sideName(int s) {
        return s < 0 ? "A" : (s > 0 ? "B" : "tie");
    }

    /**
     * 从结论正文里解析"它是谁在主推"。
     *
     * 认这些写法（都在真实结论里出现过）：
     *   - 主推 yuanbao 的「一晚两段法」
     *   - 主推 doubao 的方案（三维对比 A=19、B=20）
     *   - 主推（yuanbao）
     *   - 主推 A 方案 / 主推 B
     *
     * **认不出来就返回 null**（不许猜）——"没写主推"和"主推错了"是两件事。
     */
    public static String claimedSide(String conclusion, String aiA, String aiB) {
        if (conclusion == null || conclusion.isEmpty()) return null;
        int from = 0;
        while (true) {
            int i = conclusion.indexOf("主推", from);
            if (i < 0) return null;
            // 往后看 48 个字，够覆盖 "主推 yuanbao 的「一晚两段法」"
            int end = Math.min(conclusion.length(), i + 48);
            String win = conclusion.substring(i, end);

            // 先认 provider 名字（比单字母可靠）
            if (aiA != null && !aiA.isEmpty() && win.contains(aiA)) return "A";
            if (aiB != null && !aiB.isEmpty() && win.contains(aiB)) return "B";

            // 再认 "主推 A" / "主推（B）" 这种
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("主推\\s*[（(【\\[]?\\s*([AB])\\b")
                    .matcher(win);
            if (m.find()) return m.group(1);

            from = i + 2;
        }
    }

    /**
     * 比对。返回 null = **一致或无法判定**（别报警）；返回非 null = 不一致，内容可直接进日志。
     *
     * ⚠️ 三种情况都返回 null，这是有意的：
     *   ① claimed == null（结论没写主推 / 认不出来）
     *   ② 两边打平（tie）——打平时结论写谁都不算"违背引擎"
     *   ③ 认出来的和引擎一致
     */
    public static String check(int totalA, int totalB, String claimed) {
        if (claimed == null) return null;
        int s = side(totalA, totalB);
        if (s == 0) return null;
        String engine = sideName(s);
        if (engine.equals(claimed)) return null;
        return "engine=" + engine + " A=" + totalA + " B=" + totalB + " claimed=" + claimed;
    }
}
