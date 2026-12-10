package com.ryuulee.memowhale;

public class MaxInfoPausesTest {
    static int pass = 0, fail = 0;

    static class Clock implements MeetingRunner.Clock {
        long t = 0;
        @Override public long now() { return t; }
    }

    static final String ASK = "问题定义：不清楚 —— 依据：缺型号\n"
            + "答案A：有致命问题\n答案B：通过\n"
            + "【A】1. 原文\"点那个\" → 病灶：指代不明 → 验收标准：写出按钮名\n"
            + "【缺口】1. 缺手机型号\n【共识】无\n【反驳】无\n"
            + "两答是否在答同一问题：是\n"
            + "需要补充信息：是\n"
            + "要问用户：1. 你手机是什么牌子？";

    static final String ANSWER_A = "先打开设置。\n【动作清单】\n1. 地点：设置 ｜ 动作：点应用 ｜ 做完看到：应用列表";
    static final String ANSWER_B = "再确认型号。\n【动作清单】\n1. 地点：设置 ｜ 动作：点关于手机 ｜ 做完看到：型号";

    public static void main(String[] args) {
        testMaxInfoPausesLimit();
        testNegativeControl();
        System.out.println("=== MaxInfoPausesTest PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }

    static void driveToNextJudge(MeetingRunner r) {
        int guard = 0;
        while (r.state() != MeetingRunner.State.JUDGE && r.state() != MeetingRunner.State.CONCLUDE && r.state() != MeetingRunner.State.DONE) {
            if (++guard > 30) throw new AssertionError("循环超限: state=" + r.state());
            MeetingRunner.Step s = r.next();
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
                default:
                    throw new AssertionError("意外状态: " + s.state);
            }
        }
    }

    static void testMaxInfoPausesLimit() {
        MeetingRunner.Config c = new MeetingRunner.Config();
        c.allowDuplicateSeats = true;   // 2026-11-24：默认座位 DS 兼优化者/审判者，测试要显式开
        c.maxRounds = 10;
        c.maxInfoPauses = 2; // 上限 2 次
        MeetingRunner r = new MeetingRunner(c, "手机卡", "", new Clock());

        // 第 1 轮
        driveToNextJudge(r);
        eq("第1次到审判者", r.state(), MeetingRunner.State.JUDGE);
        r.next();
        r.complete(ASK);
        must("第1次触发暂停", r.awaitingInfo());
        eq("infoPauses=1", r.infoPauses(), 1);

        // 用户补充
        r.supplyInfo("华为 P30");
        must("补完退出暂停", !r.awaitingInfo());
        eq("supplyInfo后不重置infoPauses", r.infoPauses(), 1);

        // 第 2 轮
        driveToNextJudge(r);
        eq("第2次到审判者", r.state(), MeetingRunner.State.JUDGE);
        r.next();
        r.complete(ASK);
        must("第2次触发暂停", r.awaitingInfo());
        eq("infoPauses=2", r.infoPauses(), 2);

        // 用户补充
        r.supplyInfo("存储剩 2G");
        must("补完退出暂停", !r.awaitingInfo());

        // 第 3 轮：审判者还想问，但已达 maxInfoPauses(2) 次上限
        driveToNextJudge(r);
        eq("第3次到审判者", r.state(), MeetingRunner.State.JUDGE);
        r.next();
        r.complete(ASK);
        must("第3次不再暂停，直接进结论", !r.awaitingInfo());
        eq("状态为CONCLUDE", r.state(), MeetingRunner.State.CONCLUDE);
        eq("停止原因为ROUND_LIMIT", r.stopReason(), MeetingRunner.StopReason.ROUND_LIMIT);
    }

    static void testNegativeControl() {
        // 负控制：如果 maxInfoPauses = 3，则第 3 次必须仍能暂停（不能提前被截断）
        MeetingRunner.Config c = new MeetingRunner.Config();
        c.allowDuplicateSeats = true;   // 2026-11-24：默认座位 DS 兼优化者/审判者，测试要显式开
        c.maxRounds = 10;
        c.maxInfoPauses = 3;
        MeetingRunner r = new MeetingRunner(c, "手机卡", "", new Clock());

        // 轮 1
        driveToNextJudge(r);
        r.next(); r.complete(ASK);
        r.supplyInfo("1");

        // 轮 2
        driveToNextJudge(r);
        r.next(); r.complete(ASK);
        r.supplyInfo("2");

        // 轮 3：maxInfoPauses=3 时必须仍能暂停
        driveToNextJudge(r);
        r.next(); r.complete(ASK);
        must("负控制：maxInfoPauses=3时第3次必须暂停", r.awaitingInfo());
        eq("负控制：infoPauses=3", r.infoPauses(), 3);
    }

    static void eq(String name, Object got, Object want) {
        boolean ok = got == null ? want == null : got.equals(want);
        if (ok) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name + " got=" + got + " want=" + want); }
    }
    static void must(String name, boolean cond) {
        if (cond) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }
}
