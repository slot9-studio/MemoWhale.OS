package com.ryuulee.memowhale;

import java.util.Set;

/**
 * 审判者掉线后由谁代判。
 *
 * 用户 2026-11-11 定的规矩：**脏活累活让 ds 做**，因为它是唯一能直连的，
 * 不依赖隐藏网页，也就不会被系统回收。所以 DeepSeek 优先，其次从已入座的三家里挑。
 *
 * 纯逻辑、不引 Android，可离线做正/负控制。
 */
public final class JudgeSubstitution {

    private JudgeSubstitution() { }

    /**
     * @param judgeKey 原审判者的 key
     * @param seats    四个座位（0 优化者 / 1 回答者A / 2 回答者B / 3 审判者）
     * @param ready    当前可用的 AI（调用方传 Settings.isReady 的结果）
     * @return 代判者 key；null = 没人可代（那就只能降级出结论）
     */
    /** 豆包：用户 2026-11-21 明确要求「不能让豆包回答两次」⇒ 它最多只坐一个位置。 */
    private static final String NO_MULTI = "doubao";

    /**
     * 选人规则（2026-11-21 用户拍板）：
     *   ① **DeepSeek 绝对优先**（它最稳，也最不容易被风控）；
     *   ② DS 自己挂了 / 不可用 ⇒ **GLM 顶上**，允许它一人多职（用户原话："如果 ds 炸了，就是 GLM 一人做三件事"）；
     *   ③ 其余家按座位顺序挑，但 **豆包不能被选中第二次**（不许它答两次）；
     *   ④ 实在没人 ⇒ null（退回原来的失败流程，宁可停下也不让豆包重复）。
     *
     * @param failedKey 刚失败那家的 key
     * @param seats     四个座位（0 优化者 / 1 回答者A / 2 回答者B / 3 审判者）
     * @param ready     当前可用的 AI（调用方传 Settings.isReady 的结果）
     * @return 顶上的人；null = 没人可代
     */
    public static String pick(String failedKey, String[] seats, Set<String> ready) {
        if (ready == null || ready.isEmpty()) return null;

        /*
         * ★ 2026-11-25 用户拍板改的规则（覆盖下面注释里 11-21 的旧规则）：
         *   「就让 ds 当审判者，补位用元宝和豆包」
         *   ① 补位顺序固定：元宝 → 豆包 → GLM → Kimi → 千问；
         *   ② **DeepSeek 不进补位池** —— 它是审判，而且一轮只许问 1 次（AskBudget），
         *      让它来补位就等于同一轮第二次问它，正是封号的原因；
         *   ③ 豆包现在允许补位（旧规则"豆包不许坐第二个位置"作废）。
         */
        for (String k : new String[]{ "yuanbao", "doubao", "glm", "kimi", "qwen" }) {
            if (k.equals(failedKey)) continue;
            if (ready.contains(k)) return k;
        }
        return null;
    }
}
