import com.ryuulee.memowhale.MeetingRunner;

/**
 * 验收测试：任务 1「暂停等用户补充」的次数上限。
 *
 * 写这个的原因：协作者声称写了 MaxInfoPausesTest（PASS 15/FAIL 0），
 * 但全盘搜索**找不到该文件**。所以我自己补一个，带负控制。
 *
 * 判据：
 *   正控 maxInfoPauses=2：审判者连续 3 次要补充 ⇒ 前 2 次停在 AWAIT_INFO，第 3 次直接 CONCLUDE
 *   负控 maxInfoPauses=3：第 3 次必须仍能停在 AWAIT_INFO（证明截断确实由上限触发，不是别的原因）
 *   边界 maxInfoPauses=0：第 1 次就该直接出结论
 */
public class InfoPausesCapTest {
    static int pass = 0, fail = 0;

    static final String TOPIC = "手机用了两年最近很卡";
    static final String A = "先打开设置。\n【动作清单】\n1. 地点：设置 ｜ 动作：点应用 ｜ 做完看到：应用列表";
    static final String B = "再确认型号。\n【动作清单】\n1. 地点：设置 ｜ 动作：点关于手机 ｜ 做完看到：型号";

    /** 审判者：每次都说"要补充信息 + 两个具体问题"（最容易被无限重复的形态） */
    static final String ASK = "问题定义：不清楚 —— 依据：缺型号\n"
            + "答案A：有致命问题\n答案B：通过\n"
            + "【A】1. 原文\"点那个\" → 病灶：指代不明 → 验收标准：写出按钮名\n"
            + "【缺口】1. 缺手机型号\n【共识】无\n【反驳】无\n"
            + "两答是否在答同一问题：是\n"
            + "需要补充信息：是\n"
            + "要问用户：1. 你手机是什么牌子？ 2. 存储还剩多少？";

    static class Clock implements MeetingRunner.Clock {
        long t = 1_000L;
        @Override public long now() { return t; }
    }

    static void ok(String what, boolean cond) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what); }
    }

    static MeetingRunner.Config cfg(int maxInfoPauses) {
        MeetingRunner.Config c = new MeetingRunner.Config();
        c.optimizer = "deepseek";
        c.answererA = "doubao";
        c.answererB = "kimi";
        c.judge = "glm";
        c.maxRounds = 2;
        c.timeLimitMs = 12 * 60 * 1000L;
        c.maxInfoPauses = maxInfoPauses;
        return c;
    }

    /** 推到「等审判」的稳定点：优化→A→B 都答完。 */
    static MeetingRunner toJudge(MeetingRunner.Config c, Clock clock) {
        MeetingRunner r = new MeetingRunner(c, TOPIC, "", clock);
        r.next();  r.complete("优化后的题：手机卡怎么排查");
        r.next();  r.complete(A);
        r.next();  r.complete(B);
        return r;
    }

    /**
     * 让审判者连续要同一批补充，看它停几次。
     * 返回实际停了多少次（每次停下后补一句再继续）。
     */
    static int countPauses(MeetingRunner.Config c) {
        Clock clock = new Clock();
        MeetingRunner r = toJudge(c, clock);
        int pauses = 0;
        for (int i = 0; i < 12; i++) {         // 最多试 12 步
            if (r.state() == MeetingRunner.State.DONE) break;
            if (r.awaitingInfo()) {            // 停下来了：计数，补一句再继续
                pauses++;
                r.supplyInfo("补一句：牌子是 iQOO，256G");
                continue;
            }
            MeetingRunner.Step s = r.next();
            if (s == null) break;
            // 按角色喂文本（审判者给"要补充"，其它给普通内容）
            if (s.state == MeetingRunner.State.JUDGE) r.complete(ASK);
            else r.complete("优化后的题：手机卡怎么排查");
        }
        return pauses;
    }

    public static void main(String[] args) {
        System.out.println("=== 正控：maxInfoPauses=2，应当只停 2 次 ===");
        int p2 = countPauses(cfg(2));
        ok("停了 2 次（实际 " + p2 + "）", p2 == 2);

        System.out.println("\n=== 负控：maxInfoPauses=3，第 3 次必须仍能停下 ===");
        int p3 = countPauses(cfg(3));
        ok("停了 3 次（实际 " + p3 + "）", p3 == 3);
        ok("上限设 3 时确实比设 2 多停一次（说明截断真由上限触发）", p3 == p2 + 1);

        System.out.println("\n=== 边界：maxInfoPauses=0，一次都不该停 ===");
        int p0 = countPauses(cfg(0));
        ok("停了 0 次（实际 " + p0 + "）", p0 == 0);

        System.out.println("\n结果: PASS=" + pass + "  FAIL=" + fail);
        if (fail > 0) System.exit(1);
    }
}