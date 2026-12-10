import com.ryuulee.memowhale.MeetingRunner;

/** 第二刀（会议存档 / 断点续跑）的离线验证。纯逻辑，不需要 Android。 */
public class MeetingSnapshotTest {
    static int pass = 0, fail = 0;

    static final String TOPIC = "手机用了两年最近很卡";
    static final String A = "先打开设置。\n【动作清单】\n1. 地点：设置 ｜ 动作：点应用 ｜ 做完看到：应用列表";
    static final String B = "再确认型号。\n【动作清单】\n1. 地点：设置 ｜ 动作：点关于手机 ｜ 做完看到：型号";

    /** 审判者要用户补充信息 */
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

    static MeetingRunner.Config cfg() {
        MeetingRunner.Config c = new MeetingRunner.Config();
        c.optimizer = "deepseek";
        c.answererA = "doubao";
        c.answererB = "kimi";
        c.judge = "glm";
        c.maxRounds = 2;
        c.timeLimitMs = 12 * 60 * 1000L;
        return c;
    }

    /** 推到「回答者B 还没答」的稳定点。 */
    static MeetingRunner atAnswerB(MeetingRunner.Config c, Clock clock) {
        MeetingRunner r = new MeetingRunner(c, TOPIC, "", clock);
        r.next();
        r.complete("优化后的题：手机卡怎么排查");
        r.next();
        r.complete(A);
        return r;
    }

    public static void main(String[] args) {
        System.out.println("=== ① 基本往返 ===");
        Clock c1 = new Clock();
        MeetingRunner r1 = atAnswerB(cfg(), c1);
        ok("初始状态是 ANSWER_B", r1.state() == MeetingRunner.State.ANSWER_B);
        ok("已有两段发言", r1.turns().size() == 2);

        String json = r1.snapshot();
        ok("快照非空且够长", json != null && json.length() > 50);

        MeetingRunner r2 = MeetingRunner.restore(cfg(), json, c1);
        ok("能恢复", r2 != null);
        ok("状态一致", r2 != null && r2.state() == MeetingRunner.State.ANSWER_B);
        ok("A 答案一致", r2 != null && A.equals(r2.answerA()));
        ok("发言条数一致", r2 != null && r2.turns().size() == 2);

        System.out.println("=== ② 恢复后能接着问同一句 ===");
        MeetingRunner.Step n1 = r1.next();
        MeetingRunner.Step n2 = r2.next();
        ok("角色一致", n1 != null && n2 != null && n1.role.equals(n2.role));
        ok("prompt 逐字一致", n1 != null && n2 != null && n1.prompt.equals(n2.prompt));

        System.out.println("=== ③ 时间墙要接着算，不能重置 ===");
        MeetingRunner.Config shortCfg = cfg();
        shortCfg.timeLimitMs = 10_000L;
        Clock c3 = new Clock();
        c3.t = 50_000L;
        MeetingRunner r3 = atAnswerB(shortCfg, c3);
        c3.t = 50_000L + 20_000L;          // 已用 20 秒 > 时限 10 秒
        String j3 = r3.snapshot();
        MeetingRunner r4 = MeetingRunner.restore(shortCfg, j3, c3);
        MeetingRunner.Step s4 = r4 == null ? null : r4.next();
        ok("超时后转成 CONCLUDE", r4 != null && r4.state() == MeetingRunner.State.CONCLUDE);
        ok("仍能产出结论步骤", s4 != null);

        System.out.println("=== ④ 坏存档 ===");
        ok("乱码返回 null", MeetingRunner.restore(cfg(), "not a json at all", c1) == null);
        ok("空串返回 null", MeetingRunner.restore(cfg(), "", c1) == null);
        ok("null 返回 null", MeetingRunner.restore(cfg(), null, c1) == null);

        System.out.println("=== ⑤ 停在等补充时存档 ===");
        Clock c5 = new Clock();
        MeetingRunner r5 = new MeetingRunner(cfg(), TOPIC, "", c5);
        r5.next(); r5.complete("优化后的题");
        r5.next(); r5.complete(A);
        r5.next(); r5.complete(B);
        r5.next(); r5.complete(ASK);
        ok("确实停在 AWAIT_INFO", r5.state() == MeetingRunner.State.AWAIT_INFO);
        String j5 = r5.snapshot();
        MeetingRunner r6 = MeetingRunner.restore(cfg(), j5, c5);
        ok("恢复后仍在等补充", r6 != null && r6.awaitingInfo());
        ok("要问用户的问题还在", r6 != null && !r6.askUser().isEmpty());

        System.out.println("=== ⑥ 补充后能继续走完 ===");
        if (r6 != null) {
            r6.supplyInfo("华为 P40，8GB，存储剩 12GB");
            MeetingRunner.Step s6 = r6.next();
            ok("补完后能拿到下一步", s6 != null);
        }

        System.out.println();
        System.out.println("结果: PASS=" + pass + "  FAIL=" + fail);
        if (fail > 0) System.exit(1);
    }
}
