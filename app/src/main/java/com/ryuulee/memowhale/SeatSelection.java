package com.ryuulee.memowhale;

import java.util.HashSet;
import java.util.Set;

/** 纯座位规则，方便离线测试，不依赖 Android。 */
public final class SeatSelection {
    private SeatSelection() { }

    /** 用户确认的默认座位：优化者 / A / B / 审判者。 */
    /**
     * 默认座位。★ 2026-11-15 用户拍板：**按延迟排，不按名字排**。
     *   A 位在关键路径上（A 不回来 B 也不发），所以放**快的**（元宝实测 23s）；
     *   B 位是预取的，慢没关系（豆包实测 63s，返修还超时过 186s），放**慢的**。
     *   同一组 AI，只调位置，一轮就能省约 40 秒。
     */
    public static String[] defaults() {
        // ★ 2026-11-24 用户拍板：**四家齐全，元宝进排班**（元宝直连当晚打通，不再受"只有网页驱动"限制）。
        //   排法理由：
        //   · 优化者 = 元宝：它这一步最快（实测 ~12s），产出【题型】/受众/边界/成功判据够用；
        //   · A = 豆包、B = GLM：两家作答风格差得开，对比才有意义（GLM 429 时由补位逻辑顶）；
        //   · 审判 = DeepSeek：把 DS 只在最值钱的一步用 —— 一轮只吃 **1 次** DS，
        //     而不是过去"优化者 + 审判者"两次（DS 限流是 11-23 夜被打到结论步连续 0 字的直接原因）。
        //   四家各不相同 ⇒ 也不再需要 allowDuplicateSeats 兜底（那个开关仍留着给"三家时"用）。
        return new String[]{ "yuanbao", "doubao", "glm", "deepseek" };
    }

    /**
     * ★ 2026-11-24 用户拍板：**禁止同家并行**。
     * 回答者 A 与 B 若是同一家，两个 ask 会落到同一个 provider 实例（CircleDetailActivity 按名字缓存），
     * 后一问会覆盖前一问的连接、甚至读到前一问的答案（实测日志 parallel: yuanbao 已回来 591 字）。
     * 所以这一种组合不许预取/并发，只能串行。
     */
    public static boolean sameAnswerFamily(String[] seats) {
        return seats != null && seats.length > 2
                && seats[1] != null && !seats[1].isEmpty()
                && seats[1].equals(seats[2]);
    }

    /**
     * 某个 AI 能否坐进这个位子。
     *
     * ★ 2026-11-21 用户拍板改了规则：**同一家可以坐两个位置**。
     *   起因：千问被行为风控拒答后只能撤掉，剩三家（deepseek/glm/doubao）凑不齐四个不同的人；
     *   而"同一家兼两职"在工程上是安全的 —— 每次 ask 都会新开一次会话（DeepSeek 的 createSession、
     *   豆包的 need_create_conversation、千问的新 session_id），两份任务的上下文互不串。
     *   ⇒ 不再拦重复。
     */
    public static boolean available(String key, int seat, String[] seats) {
        return true;   // 允许重复；空位（key 为空）也允许
    }

    /** 四个座位都选了（**允许重复**，见 {@link #available}）。 */
    public static boolean complete(String[] seats) {
        if (seats == null || seats.length != 4) return false;
        for (String s : seats) {
            if (s == null || s.isEmpty()) return false;
        }
        return true;
    }
}
