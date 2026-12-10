package com.ryuulee.memowhale;

/**
 * 结论第一行的「引擎裁定」文本（2026-11-19 从 CircleDetailActivity 抽出来的）。
 *
 * 为什么要有它：alpha40 四场实测发现——**引擎算的分和模型写的主推会不一致**
 * （B 场引擎判豆包高 2 分，结论却主推元宝，而且整张打分表没抄进结论）。
 * 所以这一行**由引擎写，不经模型的手**，用户第一眼看到的就是可复算的裁定。
 *
 * 三档规则（用户 2026-11-18 拍板"别钻牛角尖"）：
 *   · 分差 ≥ 3 → **强裁**：主推 X（多 N 分），若下文不符以本行为准
 *   · 分差 1~2 → **老实**：只差 N 分（在误差内），两套都能照做，我按分数选 X
 *   · 同分     → **挑顺手的**：两家同分，两套都能照做
 *   · 有一家没答上 → **不写**（单方分数没有比较意义，返回 null）
 *
 * 抽出来是为了**可测**：这段文字用户天天看，写错不会崩、不会报错，
 * 只会悄悄误导人（比如把"只差 1 分"写成"就它"）。纯 Java，不引 Android。
 */
public final class EngineVerdict {

    private EngineVerdict() { }

    /** 强裁阈值：分差达到这个数才敢说"就它"。 */
    public static final int STRONG_DIFF = 3;

    /**
     * 生成裁定头。**不需要裁定头时返回 null**（不是空串 —— 调用方据此决定加不加）。
     *
     * @param labelA 回答者 A 的显示名（如「元宝」）
     * @param labelB 回答者 B 的显示名（如「豆包」）
     * @param totalA A 的总分（0~20）
     * @param totalB B 的总分
     * @param bothAnswered 两家是否都有答案；false 时直接返回 null
     */
    public static String head(String labelA, String labelB, int totalA, int totalB, boolean bothAnswered) {
        if (!bothAnswered) return null;
        if (labelA == null) labelA = "A";
        if (labelB == null) labelB = "B";

        int diff = Math.abs(totalA - totalB);
        String scoreLine = "打分 " + labelA + "(A)=" + totalA + "/20、" + labelB + "(B)=" + totalB + "/20";

        if (diff >= STRONG_DIFF) {
            String lead = totalA > totalB ? labelA : labelB;
            return "【引擎裁定】" + scoreLine + "，主推 " + lead + "（多 " + diff
                    + " 分）。若下文与此不符，以本行为准。";
        }
        if (diff == 0) {
            return "【引擎裁定】" + scoreLine + "：两家同分，两套都能照做，挑你手上工具更顺手的那套。";
        }
        String lead = totalA > totalB ? labelA : labelB;
        return "【引擎裁定】" + scoreLine + "：只差 " + diff
                + " 分（在误差内），两套都能照做。我按分数选 " + lead
                + "，但差别很小，别当成唯一正解。";
    }
}
