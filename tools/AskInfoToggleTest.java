package com.ryuulee.memowhale;

/**
 * 追问开关的测试（2026-11-17）。
 *
 * 用户的决定：**追问要么开、要么关，不许随机。**
 * 起因是同题两跑的实测：一场停了 2 次让用户补信息，另一场一次都没停，
 * 结论质量都在，但用户面对的是两件完全不同的事 —— 不能让人猜自己要不要中途回来。
 *
 * 这里验的就是那一下：
 *   · askInfo = false → 审判者写着"要问用户 1. …"，会议**也必须**不停，直接进结论；
 *   · askInfo = true  → 同样的裁定文本，会议**必须**停在 AWAIT_INFO。
 * 两条互为负控制：只测一边的话，"永远不停"或"永远停"都能骗过测试。
 */
public class AskInfoToggleTest {

    static int pass = 0, fail = 0;

    static void ok(String what, boolean cond) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what); }
    }

    static class Clock implements MeetingRunner.Clock {
        long t = 0;
        @Override public long now() { return t; }
    }

    /** 审判者明确要问用户 —— 这是触发暂停的那种裁定。 */
    static final String ASK = "问题定义：不清楚 —— 依据：缺型号\n"
            + "答案A：有致命问题\n答案B：通过\n"
            + "【A】1. 原文\"点那个\" → 病灶：指代不明 → 验收标准：写出按钮名\n"
            + "【缺口】1. 缺手机型号\n【共识】无\n【反驳】无\n"
            + "两答是否在答同一问题：是\n"
            + "需要补充信息：是\n"
            + "要问用户：1. 你手机是什么牌子？";

    static final String ANSWER_A = "先打开设置。\n【动作清单】\n1. 地点：设置 ｜ 动作：点应用 ｜ 做完看到：应用列表";
    static final String ANSWER_B = "再确认型号。\n【动作清单】\n1. 地点：设置 ｜ 动作：点关于手机 ｜ 做完看到：型号";

    public static void main(String[] a) {
        testOffNeverPauses();
        testOnDoesPause();
        System.out.println("=== AskInfoToggleTest PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }

    /** 把会议开到 JUDGE 那一步，喂 ASK 裁定，返回之后的状态。 */
    static MeetingRunner.State driveToJudgeThenJudge(boolean askInfo) {
        MeetingRunner.Config c = new MeetingRunner.Config();
        c.maxRounds = 10;
        c.maxInfoPauses = 2;
        c.askInfo = askInfo;
        c.optimizer = "deepseek";
        c.answererA = "yuanbao";
        c.answererB = "doubao";
        c.judge = "glm";
        c.judgeFast = "deepseek";
        c.timeLimitMs = 60 * 60 * 1000L;

        MeetingRunner r = new MeetingRunner(c, "晚上网卡怎么办", "", new Clock());

        int guard = 0;
        while (true) {
            if (++guard > 40) throw new AssertionError("循环超限 state=" + r.state());
            MeetingRunner.State st = r.state();
            if (st == MeetingRunner.State.AWAIT_INFO) return st;
            if (st == MeetingRunner.State.CONCLUDE || st == MeetingRunner.State.DONE) return st;
            MeetingRunner.Step s = r.next();
            if (s == null) return r.state();
            switch (s.state) {
                case OPTIMIZE:
                case REWRITE:
                    r.complete("改写后的题");
                    break;
                case ANSWER_A:
                case REVISE_A:
                    r.complete(ANSWER_A);
                    break;
                case ANSWER_B:
                case REVISE_B:
                    r.complete(ANSWER_B);
                    break;
                case JUDGE:
                    r.complete(ASK);          // ★ 每次都喂"要问用户"的裁定
                    break;
                case CONCLUDE:
                    r.complete("结论正文");
                    break;
                case ACCEPT:
                    r.complete("验收：通过");
                    break;
                default:
                    throw new AssertionError("意外状态 " + s.state);
            }
        }
    }

    static void testOffNeverPauses() {
        System.out.println("=== askInfo = false：裁定要问，也必须不停 ===");
        MeetingRunner.State st = driveToJudgeThenJudge(false);
        ok("没有停在 AWAIT_INFO（实际 " + st + "）", st != MeetingRunner.State.AWAIT_INFO);
        ok("直接进到 CONCLUDE/DONE", st == MeetingRunner.State.CONCLUDE || st == MeetingRunner.State.DONE);
    }

    static void testOnDoesPause() {
        System.out.println("=== askInfo = true：同样的裁定，必须停下问 ===");
        MeetingRunner.State st = driveToJudgeThenJudge(true);
        ok("停在 AWAIT_INFO 等补充（实际 " + st + "）", st == MeetingRunner.State.AWAIT_INFO);
    }
}