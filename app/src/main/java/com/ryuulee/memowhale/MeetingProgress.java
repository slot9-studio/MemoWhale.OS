package com.ryuulee.memowhale;

/**
 * 会议进度：按"已完成发言 / 预计总发言数"算，不做假动画。
 *
 * 预计总步数按档位估算：
 *   最快 5 次（开题 → A → B → 审判 → 结论）
 *   每多一轮返修 +3 次（改题 → A → B → 审判 其实 4 次，保守按 3 计）
 * 进度到 100% 只有一种情况：状态机真的进入 DONE。
 * 所以中途卡住时进度条会停住 —— 那是信号，不是 bug。
 */
public final class MeetingProgress {

    private MeetingProgress() { }

    /** 这档最少要跑几次发言 */
    public static int minSteps(int maxRounds) {
        if (maxRounds <= 1) return 5;
        return 5 + (maxRounds - 1) * 3;
    }

    /**
     * @param finished 已完成的发言条数
     * @param maxRounds 配置的轮数上限
     * @param done 状态机是否已结束
     */
    public static int percent(int finished, int maxRounds, boolean done) {
        if (done) return 100;
        int total = minSteps(maxRounds);
        if (total <= 0) return 0;
        int p = finished * 100 / total;
        // 未结束时最多显示 95%，避免"进度 100% 但还没出结论"的误导
        return Math.max(0, Math.min(95, p));
    }

    /** 给用户看的一行字：第几步、谁在说 */
    public static String label(int finished, MeetingRunner.State state) {
        if (state == null) return "还没开始";
        switch (state) {
            case OPTIMIZE:  return "第" + (finished + 1) + "步 · 优化者在出题";
            case ANSWER_A:  return "第" + (finished + 1) + "步 · 回答者 A 作答";
            case ANSWER_B:  return "第" + (finished + 1) + "步 · 回答者 B 作答";
            case JUDGE:     return "第" + (finished + 1) + "步 · 审判者在裁定";
            case REWRITE:   return "第" + (finished + 1) + "步 · 优化者在改题";
            case REVISE_A:  return "第" + (finished + 1) + "步 · 回答者 A 返修";
            case REVISE_B:  return "第" + (finished + 1) + "步 · 回答者 B 返修";
            case CONCLUDE:  return "第" + (finished + 1) + "步 · 正在写结论";
            case ACCEPT:    return "第" + (finished + 1) + "步 · 验收结论";
            case DONE:      return "已结束";
            default:        return "进行中";
        }
    }

    /** 停止原因翻成人话 */
    public static String stopText(MeetingRunner.StopReason r) {
        if (r == null) return "";
        switch (r) {
            case PASSED:     return "审判者判定全部通过，提前结束";
            case ROUND_LIMIT:return "到达设定轮数，用现有材料出结论";
            case TIME_LIMIT: return "到达时间上限，用现有材料出结论";
            case SEAT_FAILED:return "有座位没答上，用已有材料出结论";
            case STAGNANT:   return "连续两轮问题没变化，判定卡住，出结论";
            default:         return "进行中";
        }
    }
}
