import com.ryuulee.memowhale.MeetingRunner;

import java.util.ArrayList;
import java.util.List;

public class MeetingRunnerTest {
    static int pass = 0, fail = 0;

    static final String ANSWER_A = "先打开设置。\n【动作清单】\n1. 地点：设置 ｜ 动作：点应用 ｜ 做完看到：应用列表";
    static final String ANSWER_B = "再确认型号。\n【动作清单】\n1. 地点：设置 ｜ 动作：点关于手机 ｜ 做完看到：型号";

    static final String PASS = "问题定义：清楚 —— 依据：三块都有\n"
            + "答案A：通过\n答案B：通过\n"
            + "【共识】1. 打开设置\n【缺口】无\n【反驳】无\n"
            + "两答是否在答同一问题：是 —— 依据：同主题";

    static final String FAIL = "问题定义：不清楚 —— 依据：缺做完的样子\n"
            + "答案A：有致命问题\n答案B：通过\n"
            + "【A】1. 原文\"点那个\" → 病灶：指代不明 → 验收标准：写出按钮名\n"
            + "【缺口】1. 两家都没写怎么确认成功\n【共识】无\n【反驳】无\n"
            + "两答是否在答同一问题：是 —— 依据：同主题";

    /** 裁定：不通过 + 要用户补充两条 */
    static final String ASK = "问题定义：不清楚 —— 依据：缺型号\n"
            + "答案A：有致命问题\n答案B：通过\n"
            + "【A】1. 原文\"点那个\" → 病灶：指代不明 → 验收标准：写出按钮名\n"
            + "【缺口】1. 缺手机型号\n【共识】无\n【反驳】无\n"
            + "两答是否在答同一问题：是\n"
            + "需要补充信息：是\n"
            + "要问用户：1. 你手机是什么牌子？ 2. 存储还剩多少？";

    static class Clock implements MeetingRunner.Clock {
        long t = 0;
        @Override public long now() { return t; }
    }

    interface Script { String out(MeetingRunner.Step s); }

    static List<MeetingRunner.State> drive(MeetingRunner r, Script script) {
        List<MeetingRunner.State> visited = new ArrayList<>();
        int guard = 0;
        while (true) {
            MeetingRunner.Step s = r.next();
            if (s == null) break;
            if (++guard > 30) throw new AssertionError("状态机没有停止");
            visited.add(s.state);
            String out = script.out(s);
            if (out == null) throw new AssertionError("脚本没有覆盖 " + s.state);
            r.complete(out);
        }
        return visited;
    }

    static MeetingRunner.Config config() {
        MeetingRunner.Config c = new MeetingRunner.Config();
        // 2026-11-24：默认座位里 DS 兼了优化者与审判者（重复），而 Config.allowDuplicateSeats 默认是 false
        // （安全阀）。App 侧 CircleDetailActivity 建会时置 true，测试这边也必须对齐，否则构造即抛。
        // 守卫本身仍由 negativeControls 里那份显式 false 的用例覆盖。
        c.allowDuplicateSeats = true;
        c.maxRounds = 2;
        c.timeLimitMs = 100000;
        c.acceptance = false;
        return c;
    }

    static Script normalScript(String verdict) {
        return s -> {
            switch (s.state) {
                case OPTIMIZE: return "一份合格的测试题";
                case REWRITE: return "改写后的测试题";
                case ANSWER_A:
                case REVISE_A: return ANSWER_A;
                case ANSWER_B:
                case REVISE_B: return ANSWER_B;
                case JUDGE: return verdict;
                case CONCLUDE: return "①该怎么做\n②没有\n③这是两家 AI 的判断，不是查证过的事实。";
                case ACCEPT: return "漏没漏：无\n踩没踩旧坑：无";
                default: throw new AssertionError(s.state.toString());
            }
        };
    }

    public static void main(String[] args) {
        happyPathFreezes();
        rewriteUsesOwnedFatalOnly();
        roundLimitStops();
        stagnationStops();
        timeLimitStops();
        acceptanceAndTranscript();
        supplementPausesAndRunsAgain();
        pausedTimeExcludedFromWall();
        longPauseTwiceDoesNotEatWall();
        realWorkStillHitsWall();
        emptySupplementDoesNotAddRound();
        seatFailureStillConcludes();
        seatFailureWithoutMaterialStops();
        failStepNeedsPending();
        attributionCorrectedWhenSeatFailed();
        concludeFailureEndsMeeting();
        negativeControls();
        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }

    static void happyPathFreezes() {
        MeetingRunner r = new MeetingRunner(config(), "手机卡", "", new Clock());
        List<MeetingRunner.State> seen = drive(r, normalScript(PASS));
        must("一轮通过能结束", r.state() == MeetingRunner.State.DONE, r.state().toString());
        eq("通过时只跑 5 次", seen.size(), 5, seen.toString());
        must("冻结不经过改写", !seen.contains(MeetingRunner.State.REWRITE), seen.toString());
        eq("停止原因=PASSED", r.stopReason(), MeetingRunner.StopReason.PASSED, "");
    }

    static void rewriteUsesOwnedFatalOnly() {
        final boolean[] firstPass = {true};
        Script script = s -> {
            if (s.state == MeetingRunner.State.JUDGE) {
                if (firstPass[0]) { firstPass[0] = false; return FAIL; }
                return PASS;
            }
            if (s.state == MeetingRunner.State.REVISE_A) {
                must("A 只拿到自己的病灶", s.prompt.contains("指代不明"), s.prompt);
                must("返修不要求写上一版差异", !s.prompt.contains("与上一版的差异"), "");
            }
            return normalScript(PASS).out(s);
        };
        MeetingRunner r = new MeetingRunner(config(), "手机卡", "", new Clock());
        List<MeetingRunner.State> seen = drive(r, script);
        must("失败后进入第二轮", seen.contains(MeetingRunner.State.REWRITE), seen.toString());
        eq("第二轮编号=2", r.round(), 2, "");
        eq("最终=PASSED", r.stopReason(), MeetingRunner.StopReason.PASSED, "");
    }

    static void roundLimitStops() {
        MeetingRunner.Config c = config(); c.maxRounds = 1;
        MeetingRunner r = new MeetingRunner(c, "手机卡", "", new Clock());
        List<MeetingRunner.State> seen = drive(r, normalScript(FAIL));
        eq("到轮数仍能给结论", r.state(), MeetingRunner.State.DONE, "");
        eq("停止原因=ROUND_LIMIT", r.stopReason(), MeetingRunner.StopReason.ROUND_LIMIT, "");
        must("到上限不再改写", !seen.contains(MeetingRunner.State.REWRITE), seen.toString());
    }

    static void stagnationStops() {
        MeetingRunner.Config c = config(); c.maxRounds = 3;
        MeetingRunner r = new MeetingRunner(c, "手机卡", "", new Clock());
        List<MeetingRunner.State> seen = drive(r, normalScript(FAIL));
        eq("相同缺口两轮后停", r.stopReason(), MeetingRunner.StopReason.STAGNANT, "");
        eq("僵局发生在第2轮", r.round(), 2, "");
        must("僵局后仍产出结论", r.conclusion().contains("该怎么做"), r.conclusion());
    }

    static void timeLimitStops() {
        MeetingRunner.Config c = config(); c.timeLimitMs = 50;
        Clock clock = new Clock();
        MeetingRunner r = new MeetingRunner(c, "手机卡", "", clock);
        MeetingRunner.Step first = r.next();
        eq("时间墙前是开题", first.state, MeetingRunner.State.OPTIMIZE, "");
        r.complete("一份题");
        // ★ 2026-11-10：先让它有材料 —— 一条答案都没有时，引擎不会再叫 AI 现编结论
        MeetingRunner.Step a = r.next();
        r.complete(ANSWER_A);
        clock.t = 100;
        MeetingRunner.Step next = r.next();
        eq("超时直接进结论", next.state, MeetingRunner.State.CONCLUDE, "");
        eq("停止原因=TIME_LIMIT", r.stopReason(), MeetingRunner.StopReason.TIME_LIMIT, "");
        r.complete("结论");
        eq("时间墙后能结束", r.state(), MeetingRunner.State.DONE, "");
    }

    static void acceptanceAndTranscript() {
        MeetingRunner.Config c = config(); c.acceptance = true;
        MeetingRunner r = new MeetingRunner(c, "手机卡", "", new Clock());
        List<MeetingRunner.State> seen = drive(r, normalScript(PASS));
        must("较真档会验收", seen.contains(MeetingRunner.State.ACCEPT), seen.toString());
        must("验收结果已保存", r.acceptance().contains("漏没漏：无"), r.acceptance());
        boolean allSent = true;
        for (MeetingRunner.Turn t : r.turns()) if (t.sent == null || t.sent.isEmpty()) allSent = false;
        must("每轮都保存发出去的原文", allSent, "turns=" + r.turns().size());
        eq("透明记录条数=6", r.turns().size(), 6, "");
    }

    /** 走到审判者那一步。 */
    static MeetingRunner driveToJudge(MeetingRunner.Config c, Clock clock) {
        MeetingRunner r = new MeetingRunner(c, "手机卡", "", clock);
        Script base = normalScript(ASK);
        int guard = 0;
        while (r.state() != MeetingRunner.State.JUDGE) {
            if (++guard > 20) throw new AssertionError("没走到审判者");
            MeetingRunner.Step s = r.next();
            r.complete(base.out(s));
        }
        return r;
    }

    /** 审判者说「需要补充」⇒ 停住等用户；补完之后强制再开一轮（哪怕已到轮数上限）。 */
    static void supplementPausesAndRunsAgain() {
        MeetingRunner.Config c = config(); c.maxRounds = 1;      // 已到上限
        Clock clock = new Clock();
        MeetingRunner r = driveToJudge(c, clock);
        MeetingRunner.Step j = r.next();
        eq("轮到审判者", j.state, MeetingRunner.State.JUDGE, "");
        r.complete(ASK);
        must("审判者要补充 ⇒ 会议停下", r.awaitingInfo(), r.state().toString());
        eq("要问用户 2 条", r.askUser().size(), 2, r.askUser().toString());

        boolean blocked = false;
        try { r.next(); } catch (IllegalStateException e) { blocked = true; }
        must("等待期间不许推进", blocked, "");

        r.supplyInfo("我妈的手机是华为 P30，存储还剩 2G");
        must("补完立刻能继续", !r.awaitingInfo(), "");
        must("补充内容已存下", r.supplement().contains("华为 P30"), r.supplement());
        MeetingRunner.Step s = r.next();
        eq("补完走改题（不是收尾）", s.state, MeetingRunner.State.REWRITE, "");
        must("改题 prompt 带上补充内容", s.prompt.contains("华为 P30"), s.prompt);
    }

    /** 用户在等的时候想多久都不该烧掉时间墙。 */
    static void pausedTimeExcludedFromWall() {
        MeetingRunner.Config c = config(); c.timeLimitMs = 60; c.maxRounds = 2;
        Clock clock = new Clock();
        MeetingRunner r = driveToJudge(c, clock);
        r.next();
        clock.t = 30;                       // 还在墙内
        r.complete(ASK);
        must("要补充时优先停下", r.awaitingInfo(), r.state().toString());
        clock.t = 30 + 600000;              // 用户想了 10 分钟
        r.supplyInfo("华为 P30");
        clock.t = 30 + 600000 + 5;
        MeetingRunner.Step s = r.next();
        eq("暂停不计入时间墙", s.state, MeetingRunner.State.REWRITE, "");
    }

    /**
     * ★ 2026-11-11 真机事故：两轮补充一共停了五六分钟，时间墙照样在 12 分钟处截断。
     *   原因找不到（记账式算法只要漏一处就漏一片），所以换成"只累计干活时间"。
     *   这条测试专门盯**连着停两次**、每次都远超上限，仍然不许判超时。
     */
    static void longPauseTwiceDoesNotEatWall() {
        MeetingRunner.Config c = config(); c.timeLimitMs = 60; c.maxRounds = 4;
        Clock clock = new Clock();
        MeetingRunner r = driveToJudge(c, clock);
        r.next();
        clock.t = 30;
        r.complete(ASK);
        must("[长停1] 停下等补充", r.awaitingInfo(), r.state().toString());
        clock.t = 30 + 600000;              // 第一段停 10 分钟
        r.supplyInfo("华为 P30");
        MeetingRunner.Step s1 = r.next();
        must("[长停1] 不判超时", r.stopReason() != MeetingRunner.StopReason.TIME_LIMIT,
                "stop=" + r.stopReason());
        eq("[长停1] 回到改写", s1.state, MeetingRunner.State.REWRITE, "");

        // 一路走到审判者，再来第二段长停
        Script base = normalScript(ASK);
        MeetingRunner.Step cur = s1;
        int guard = 0;
        while (cur != null) {
            if (++guard > 20) throw new AssertionError("[长停2] 没走到审判者");
            if (cur.state == MeetingRunner.State.JUDGE) { r.complete(ASK); break; }
            r.complete(base.out(cur));
            cur = r.next();
        }
        if (r.awaitingInfo()) {
            clock.t += 600000;              // 第二段停 10 分钟
            r.supplyInfo("晚上八九点");
            must("[长停2] 不判超时", r.stopReason() != MeetingRunner.StopReason.TIME_LIMIT,
                    "stop=" + r.stopReason());
        } else {
            must("[长停2] 走到审判者后应停下等补充", false, r.state().toString());
        }
    }

    /** 负控制：真的连着干活超过上限，必须判超时 —— 否则上面那条只是在证明"时间墙坏了"。 */
    static void realWorkStillHitsWall() {
        MeetingRunner.Config c = config(); c.timeLimitMs = 60; c.maxRounds = 4;
        Clock clock = new Clock();
        MeetingRunner r = new MeetingRunner(c, "手机卡", "", clock);
        r.next();
        r.complete("一份题");
        clock.t = 30;
        r.next();
        r.complete(ANSWER_A);
        clock.t = 90;                       // 一直在干活，累计超了
        MeetingRunner.Step s = r.next();
        eq("[负控制] 真干活超时进结论", s.state, MeetingRunner.State.CONCLUDE, "");
        eq("[负控制] 停止原因=TIME_LIMIT", r.stopReason(), MeetingRunner.StopReason.TIME_LIMIT, "");
    }

    /** 用户什么都没填：不许白多跑一轮，原规则该怎么收尾就怎么收尾。 */
    static void emptySupplementDoesNotAddRound() {
        MeetingRunner.Config c = config(); c.maxRounds = 1;
        MeetingRunner r = driveToJudge(c, new Clock());
        r.next();
        r.complete(ASK);
        must("先停下等填", r.awaitingInfo(), "");
        r.supplyInfo("   ");
        must("空补充不卡住", !r.awaitingInfo(), "");
        MeetingRunner.Step s = r.next();
        eq("空补充按原规则收尾", s.state, MeetingRunner.State.CONCLUDE, "");
    }

    /** 一个座位失败不再毁掉整场：用已有材料出结论，并在提示里说明缺了谁。 */
    static void seatFailureStillConcludes() {
        // ★ 2026-11-18 修：这条原来依赖 Config 的**默认座位**，而默认 B 位从 kimi 换成了 doubao
        //   （kimi 额度用完暂时不用）⇒ 断言「提示里写 kimi」就红了。
        //   **不是代码回归，是测试没钉住前提。** 现在显式钉住 B 位。
        //   断言用 provider 键（kimi）而不是显示名（Kimi）：MeetingRunner 是**纯 Java**，
        //   调不到 Settings.label()，提示词里带键是设计如此；给人看的名字由 fixAttribution 负责。
        MeetingRunner.Config c = config();
        c.answererB = "kimi";
        MeetingRunner r = new MeetingRunner(c, "手机卡", "", new Clock());
        r.next(); r.complete("一份题");            // OPTIMIZE
        r.next(); r.complete(ANSWER_A);           // ANSWER_A
        MeetingRunner.Step b = r.next();          // ANSWER_B
        eq("轮到 B", b.state, MeetingRunner.State.ANSWER_B, "");
        r.failStep("Kimi 超过 300 秒没有回答");
        // 失败后先停下问一句：用户可能知道关键事实（型号/版本）
        must("失败后停下等补充", r.awaitingInfo(), r.state().toString());
        must("有材料就能写结论", r.canConclude(), "");
        r.supplyInfo("我妈的手机是华为 P30");
        eq("补完进结论（不多跑一轮）", r.state(), MeetingRunner.State.CONCLUDE, "");
        MeetingRunner.Step s = r.next();
        eq("下一步是写结论", s.state, MeetingRunner.State.CONCLUDE, "");
        must("结论提示里说明缺了谁", s.prompt.contains("回答者B") && s.prompt.contains("kimi"), s.prompt);
        must("补充内容进了结论提示", s.prompt.contains("华为 P30"), s.prompt);
    }

    /** 一条回答都没有：不许硬让 AI 现编，直接结束。 */
    static void seatFailureWithoutMaterialStops() {
        MeetingRunner r = new MeetingRunner(config(), "手机卡", "", new Clock());
        r.next(); r.complete("一份题");
        r.next();                                  // ANSWER_A
        r.failStep("没登录");
        must("没有材料就不写结论", !r.canConclude(), "");
        eq("没材料直接结束（不白等用户填）", r.state(), MeetingRunner.State.DONE, "");
        must("next() 返回空", r.next() == null, "");
        eq("记下了缺谁", r.failures().size(), 1, r.failures().toString());
    }

    /** 没有待办步骤时不许随便记失败。 */
    static void failStepNeedsPending() {
        MeetingRunner r = new MeetingRunner(config(), "x", "", new Clock());
        boolean blocked = false;
        try { r.failStep("野失败"); } catch (IllegalStateException e) { blocked = true; }
        must("没有待办时不许记失败", blocked, "");
    }

    /** 有座位没答上时，「两家 AI 的判断」那句必须被引擎改掉，不能交给模型。 */
    static void attributionCorrectedWhenSeatFailed() {
        // ★ 2026-11-18 同一条毛病：这条也依赖 Config 的默认 B 位（现在是 doubao）。
        //   **钉住前提，不放宽断言** —— 断言仍然是"必须说清缺了谁"，只是不再靠默认值。
        MeetingRunner.Config c = config();
        c.answererB = "kimi";
        MeetingRunner r = new MeetingRunner(c, "手机卡", "", new Clock());
        r.next(); r.complete("一份题");
        r.next(); r.complete(ANSWER_A);
        r.next();
        r.failStep("Kimi 超时");
        String fixed = r.fixAttribution("正文\n\n这是两家 AI 的判断，不是查证过的事实。");
        must("不再说两家", !fixed.contains("这是两家 AI 的判断"), fixed);
        must("说清缺了谁", fixed.contains("缺 回答者B（kimi）"), fixed);
        MeetingRunner clean = new MeetingRunner(config(), "x", "", new Clock());
        eq("没缺座位时原样返回", clean.fixAttribution("x"), "x", "");
        eq("空结论不硬塞", r.fixAttribution("   "), "", "");
    }

    /** 结论步自己失败：必须直接结束，不许回到 CONCLUDE（否则死循环重试同一个结论）。 */
    static void concludeFailureEndsMeeting() {
        MeetingRunner r = new MeetingRunner(config(), "手机卡", "", new Clock());
        MeetingRunner.Step s = r.next();
        int guard = 0;
        while (s != null && s.state != MeetingRunner.State.CONCLUDE) {
            if (++guard > 20) throw new AssertionError("没走到结论步");
            r.complete(normalScript(FAIL).out(s));
            s = r.next();
        }
        must("到了结论步", s != null && s.state == MeetingRunner.State.CONCLUDE, "");
        r.failStep("DeepSeek 没发出去");
        eq("结论步失败直接结束", r.state(), MeetingRunner.State.DONE, "");
        must("不再重试", r.next() == null, "");
    }

    static void negativeControls() {
        MeetingRunner r = new MeetingRunner(config(), "x", "", new Clock());
        r.next();
        boolean duplicateBlocked = false;
        try { r.next(); } catch (IllegalStateException expected) { duplicateBlocked = true; }
        must("未完成任务不许重复发", duplicateBlocked, "");

        boolean orphanBlocked = false;
        try { new MeetingRunner(config(), "x", "", new Clock()).complete("野回答"); }
        catch (IllegalStateException expected) { orphanBlocked = true; }
        must("没有待办时不许塞答案", orphanBlocked, "");

        MeetingRunner.Config dup = config(); dup.judge = dup.optimizer;
        dup.allowDuplicateSeats = false;   // 2026-11-23：默认已改 true，这里显式关掉来验守卫本身
        boolean duplicateSeatBlocked = false;
        try { new MeetingRunner(dup, "x", "", new Clock()); }
        catch (IllegalArgumentException expected) { duplicateSeatBlocked = true; }
        must("同一 AI 兼任优化者和审判者会被拦", duplicateSeatBlocked, "");
    }

    static void eq(String name, int got, int want, String extra) {
        if (got == want) { pass++; System.out.println("PASS " + name + " (= " + got + ")"); }
        else { fail++; System.out.println("FAIL " + name + " got=" + got + " want=" + want + " " + extra); }
    }
    static void eq(String name, Object got, Object want, String extra) {
        boolean ok = got == null ? want == null : got.equals(want);
        if (ok) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name + " got=" + got + " want=" + want + " " + extra); }
    }
    static void must(String name, boolean cond, String detail) {
        if (cond) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name + " detail=" + detail); }
    }
}
