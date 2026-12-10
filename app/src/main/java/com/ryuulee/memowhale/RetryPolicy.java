package com.ryuulee.memowhale;

import java.util.regex.Pattern;

/**
 * 重试策略：**只救助突发异常，不救助真卡死。**
 *
 * 2026-11-16 用户与协作者共同确认的规则：
 *   · 突发异常（渲染进程被回收 / 掉线 / 断网 / 发送失败）⇒ 立刻重试一次，成功率很高；
 *   · 已经死扛到超时（"超过 N 秒没有回答"）⇒ **不重试**。它真的卡住了，再等一轮就是把人晾在 240 秒里
 *     （2026-11-15 实测过 186 秒，正是这个问题）。
 *
 * 为什么单独抽一个类：
 *   这条判据原来埋在 `CircleDetailActivity.retryOrFail()` 里，是 Android 代码，**没法离线测**。
 *   而它决定了"用户要等 60 秒还是 240 秒"，属于不该靠肉眼保证的东西。
 *
 * ★ 2026-11-17 修掉一个软肋：原来靠 `why.contains("秒没有回答")` 认超时，
 *   而那句话在 **四个 provider 里各拼了一遍**（DeepSeek 两处、GLM 一处、WebAi 两处）。
 *   哪天谁改一处的措辞，这里就**静默失效** —— 超时会被当成突发异常去重试，240 秒那个坑原样回来。
 *   ⇒ 现在格式只有一份（{@link #timeoutMessage}），provider 一律调它；
 *     识别端改用**正则**，容忍"没回答 / 未回答 / 没响应"这类措辞漂移；
 *     并且测试里有一条钉子：**工厂产出必须被自己认出来**（改格式就会红）。
 *
 * 纯 Java、不引 Android。
 */
public final class RetryPolicy {

    private RetryPolicy() { }

    /**
     * 「已经耗满超时」的文案模式。
     *
     * 这是**我们自己的**失败文案，不是对方的自然语言，所以可以定格式；
     * 但对方页面上的词会漂（"没回答"/"未响应"），所以这里放宽。
     */
    private static final Pattern HARD_TIMEOUT = Pattern.compile(
            "秒\\s*(没有|没|未)\\s*(回答|响应)");

    /** 英文兜底：直连 provider 换了说法或第三方库抛的 timeout。 */
    private static final String[] ENGLISH = { "timeout", "timed out", "timed-out" };

    /**
     * 造一句标准超时文案。**所有 provider 都从这里取，别再各拼一遍。**
     *
     * @param label   给用户看的名字，如 "doubao"、"glm 直连"
     * @param seconds 实际等了多久
     */
    public static String timeoutMessage(String label, long seconds) {
        return timeoutMessage(label, seconds, "");
    }

    /**
     * 同上，带后缀（WebAiProvider 会补充"页面仍停在本地会话…"这类提示）。
     *
     * @param suffix 直接接在后面的补充说明，可为空
     */
    public static String timeoutMessage(String label, long seconds, String suffix) {
        String who = label == null || label.isEmpty() ? "这家 AI" : label;
        return who + " 超过 " + Math.max(1, seconds) + " 秒没有回答"
                + (suffix == null ? "" : suffix);
    }

    /**
     * 这次失败值得立刻重试吗？
     *
     * @param why 失败文案（来自 provider 或 watchdog）
     * @return true = 立刻重试一次；false = 直接按缺席处理
     */
    public static boolean worthRetrying(String why) {
        if (why == null) return false;              // 没有原因就别瞎试
        // 验证码与额度由调用方单独处理（它们走另一条分支），这里只兜底。
        // ★ 2026-11-16 测试抓出来的：验证码的文案可能是「人机验证」「验证码」「CAPTCHA」，
        //   只认「验证码」会漏 —— 漏了就等于对验证码重试，白等一轮。
        if (why.contains("验证码") || why.contains("人机验证") || why.contains("CAPTCHA")
                || why.contains("额度")) return false;
        return !isHardTimeout(why);
    }

    /**
     * 是不是"已经耗满超时"的硬失败。
     *
     * 认三种：
     *   · {@link #timeoutMessage} 造出来的标准文案（"… 超过 120 秒没有回答"）；
     *   · 措辞漂移版（"没回答 / 未回答 / 没响应"）；
     *   · 含"超时"二字，或英文 timeout / timed out。
     */
    public static boolean isHardTimeout(String why) {
        if (why == null) return false;
        if (HARD_TIMEOUT.matcher(why).find()) return true;
        if (why.contains("超时")) return true;
        String lower = why.toLowerCase(java.util.Locale.ROOT);
        for (String word : ENGLISH) {
            if (lower.contains(word)) return true;
        }
        return false;
    }
}