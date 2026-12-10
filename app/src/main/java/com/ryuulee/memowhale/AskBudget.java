package com.ryuulee.memowhale;

/**
 * 每轮提问预算（纯逻辑，可离线测）。
 *
 * <p><b>2026-11-25 用户定的一条硬规矩</b>：DeepSeek 一轮只能问 <b>1 次</b>。
 * 那天晚上 DS 在一轮里被问了两次（审判一次 + 追问探针一次，探针默认用审判那家），
 * 第二天那个号就被封了 7 天。所以宁可由别家顶上，也绝不在一轮里问 DS 第二遍。
 *
 * <p>其余家不限（GLM 游客、豆包、元宝都是网页侧，一轮多问几次不会封号）。
 */
public final class AskBudget {

    /** 这一家每轮最多问几次。 */
    public static int cap(String key) {
        return Providers.DEEPSEEK.equals(key) ? 1 : Integer.MAX_VALUE;
    }

    /** 这一轮已经问了 {@code usedThisRound} 次的情况下，还能不能再问。 */
    public static boolean canAsk(String key, int usedThisRound) {
        return usedThisRound < cap(key);
    }

    /** 给界面/日志用的一句话（超预算时说明为什么换人）。 */
    public static String why(String key) {
        return "本轮已经问过 " + key + " 一次了，换一家顶上（免得被封）";
    }
}