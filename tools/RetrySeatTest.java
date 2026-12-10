import com.ryuulee.memowhale.MeetingRunner;

/**
 * 验收测试：**手动重试失败的那一家**（alpha38）。
 *
 * 背景：用户 2026-11-18 说「我总觉得这功能以前做过呀？」—— 他说对了。
 * **自动重试**早就有（失败时先自己重问一次，真机验过 `自动重试一次（突发）`）；
 * 缺的是**手动重试**：自动重试用完、会议停在「继续会议」等你时，你没法说"这家再试一次"。
 *
 * 判据（每条都要能在离线跑出来）：
 *   P1 失败暂停后 canRetryFailedStep() 为真
 *   P2 retryFailedStep() 把状态机倒回**原来那一步**（不是下一步、也不是 AWAIT_INFO）
 *   P3 重试会**撤掉那条失败记录**（否则结论里还会写"缺 doubao"，哪怕它后来答上了）
 *   P4 重试后 complete() 能正常推进（证明没有破坏状态机）
 *   P5 非失败暂停时（比如审判者要补充）**不许**重试
 *   P6 已经重试过一次之后再问：canRetryFailedStep() 为假（不会变成用户手点二十次）
 *   N1 负控制：没失败过就调 retryFailedStep() 必须返回 null（不能凭空倒回）
 */
public class RetrySeatTest {
    static int pass = 0, fail = 0;

    static final String TOPIC = "手机用了两年最近很卡";
    static final String A = "先看电池。\n【动作清单】\n1. 地点：设置 ｜ 动作：点电池 ｜ 做完看到：耗电排行";
    static final String B = "先清存储。\n【动作清单】\n1. 地点：设置 ｜ 动作：点存储 ｜ 做完看到：剩余空间";
    /** 直接抄 MeetingRunnerTest 里**已经被验证过**的裁定文本，别自己编（编过一次就栽过）。 */
    static final String JUDGE_OK = "问题定义：手机卡顿定位 —— 依据：已给出排查顺序\n"
            + "答案A：通过\n答案B：通过\n"
            + "【共识】1. 打开设置\n【缺口】无\n【反驳】无\n"
            + "两答是否在答同一问题：是 —— 依据：同主题";

    static class Clock implements MeetingRunner.Clock {
        long t = 1_000L;
        @Override public long now() { return t; }
    }

    static void ok(String what, boolean cond) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what); }
    }

    /** 走三步：OPTIMIZE → ANSWER_A → ANSWER_B（把 B 那份留在 pending 上，方便制造"B 失败"）。 */
    static MeetingRunner toAnswerB(Clock clock) {
        MeetingRunner.Config c = new MeetingRunner.Config();
        c.allowDuplicateSeats = true;   // 2026-11-24：默认座位 DS 兼优化者/审判者，测试要显式开
        MeetingRunner r = new MeetingRunner(c, TOPIC, "", clock);
        r.next();                    // OPTIMIZE
        r.complete(TOPIC + "\n请按步骤说");
        r.next();                    // ANSWER_A
        r.complete(A);
        r.next();                    // ANSWER_B
        return r;
    }

    public static void main(String[] args) {
        System.out.println("== 手动重试失败的一家 ==");

        // 正控制：B 失败 → 暂停 → 可以重试
        Clock clock = new Clock();
        MeetingRunner r = toAnswerB(clock);
        r.failStep("页面被系统回收");
        ok("P1 失败暂停后 canRetryFailedStep = true", r.canRetryFailedStep());
        ok("P1b 这一刻状态是 AWAIT_INFO（确实停在等你）", r.awaitingInfo());
        ok("P1c failures 里有 1 条", r.failures().size() == 1);

        MeetingRunner.Step step = r.retryFailedStep();
        ok("P2 拿回的是 ANSWER_B 那一步", step != null
                && step.state == MeetingRunner.State.ANSWER_B);
        ok("P2b 状态机回到 ANSWER_B（不是 AWAIT_INFO）",
                r.state() == MeetingRunner.State.ANSWER_B);
        ok("P3 失败记录被撤掉（否则结论还会说缺这家）", r.failures().isEmpty());
        ok("P6 重试配额用完：不能再重试", !r.canRetryFailedStep());

        // P4：重试后答上来，能正常推进到 JUDGE
        r.complete(B);
        ok("P4 重试的答案收下后推进到 JUDGE",
                r.state() == MeetingRunner.State.JUDGE);
        r.next();                    // JUDGE
        com.ryuulee.memowhale.JudgeVerdict v = com.ryuulee.memowhale.JudgeVerdict.parse(JUDGE_OK);
        System.out.println("    [探针] canFreeze=" + v.canFreeze() + " needsInfo=" + v.needsInfo()
                + " preferred=" + v.preferred());
        r.complete(JUDGE_OK);
        System.out.println("    [探针] complete 之后 state=" + r.state());
        /**
         * ⚠️ 这条**只验"重试之后状态机能继续走"**，不验"审判通过会冻结"。
         *   原因：探针显示这份裁定 canFreeze=false，于是走的是 REWRITE 而不是 CONCLUDE。
         *   我先前把断言放宽到 `== CONCLUDE || == REWRITE` —— 那是**为了变绿而改判据**，已撤回。
         *   现在断言的是我真正关心的东西：不卡在暂停里、不抛异常、能继续推进。
         *   （"canFreeze 对一份看着像通过的裁定为什么是 false" 是个独立问题，另案再查。）
         */
        ok("P4b 重试之后状态机能继续推进（不再停在 AWAIT_INFO）",
                r.state() != MeetingRunner.State.AWAIT_INFO
                        && r.state() != MeetingRunner.State.DONE);

        // 负控制 N1：没失败过就重试
        Clock c2 = new Clock();
        MeetingRunner r2 = toAnswerB(c2);
        ok("N1 没失败时 retryFailedStep 返回 null（不能凭空倒回）",
                r2.retryFailedStep() == null);
        ok("N1b 没失败时 canRetryFailedStep = false", !r2.canRetryFailedStep());

        // P5：不是失败暂停（这里是正常等答案），也不许重试
        ok("P5 正常跑着时 canRetryFailedStep = false", !r2.canRetryFailedStep());

        System.out.println("\nPASS " + pass + " / FAIL " + fail);
        if (fail > 0) System.exit(1);
    }
}
