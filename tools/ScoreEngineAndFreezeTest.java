import com.ryuulee.memowhale.AnswerScorer;
import com.ryuulee.memowhale.JudgeVerdict;
import com.ryuulee.memowhale.MeetingRunner;

/**
 * 2026-11-18 alpha39 验收测试：
 *   P0 · 缺一家回答时打分表不静默（覆盖 仅A / 仅B / 两家都有 / 都无 四象限）
 *   P1 · canFreeze=false 根因正反控制（questionClear 缺失 / 11-17 打分表不影响冻结 / "无致命"不误杀）
 *   P2 · 确定性计分与主推（同材料连续跑 100 次逐字完全一致）
 */
public class ScoreEngineAndFreezeTest {

    static int pass = 0, fail = 0;

    static void ok(String what, boolean cond) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what); }
    }

    static class Clock implements MeetingRunner.Clock {
        long t = 1_000L;
        @Override public long now() { return t; }
    }

    static final String GOOD_ANSWER =
            "目标：解决手机存储空间爆满。\n"
            + "1. 打开设置 > 存储，查看占用排行。\n"
            + "2. 点击清理微信缓存（免费，已有工具无需购买，预算 0 元）。\n"
            + "3. 重启手机后检查剩余空间。\n"
            + "成功判据：做完看到可用空间变为大于 5GB。\n"
            + "止损线：如果清理后还是不够，就改用电脑备份照片并报修/更换存储卡。\n"
            + "注意安全：操作前先备份重要聊天记录，不要直接清空未知系统目录。\n"
            + "【动作清单】\n"
            + "1. 地点：设置 > 存储 ｜ 动作：点击清理缓存 ｜ 做完看到：可用空间增加\n"
            + "2. 地点：微信 > 设置 ｜ 动作：点击存储空间 ｜ 做完看到：缓存数归零\n"
            + "3. 地点：桌面 ｜ 动作：长按电源重启 ｜ 做完看到：开机后空间大于 5GB\n";

    static final String WEAK_ANSWER =
            "你可以考虑自己刷机或者格式化一下手机，可能也许会变快吧。"
            + "网上说有很多工具都可以试试看，先这么办。";

    public static void main(String[] args) {
        testP0FourQuadrants();
        testP1CanFreezeDiag();
        testP2Deterministic100Runs();
        System.out.println("\n=== ScoreEngineAndFreezeTest PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }

    static void testP0FourQuadrants() {
        System.out.println("=== P0: 四象限不静默 ===");

        // 1. 仅 A 有答案（模拟 B 座位 Kimi 失败 → 暂停 → 继续到 CONCLUDE）
        MeetingRunner.Config cfg = new MeetingRunner.Config();
        cfg.allowDuplicateSeats = true;   // 2026-11-24：默认座位 DS 兼优化者/审判者，测试要显式开
        cfg.answererB = "kimi";
        MeetingRunner r1 = new MeetingRunner(cfg, "手机存储满了怎么办", "", new Clock());
        r1.next(); r1.complete("合格问题");         // OPTIMIZE
        r1.next(); r1.complete(GOOD_ANSWER);       // ANSWER_A
        r1.next(); r1.failStep("Kimi 额度已用完");  // ANSWER_B 失败
        r1.supplyInfo("");                         // 不补充，直接进 CONCLUDE
        MeetingRunner.Step conclude1 = r1.next();
        ok("P0-1 仅A时进入CONCLUDE", conclude1 != null && conclude1.state == MeetingRunner.State.CONCLUDE);
        ok("P0-1 明确交代缺回答者B且未经双边核对",
                conclude1 != null
                        && conclude1.prompt.contains("本场无法双边评分")
                        && conclude1.prompt.contains("缺 回答者B（kimi）")
                        && conclude1.prompt.contains("主推未经双边核对"));
        ok("P0-1 给出五维勾选表",
                conclude1 != null
                        && conclude1.prompt.contains("[✓] 可执行性")
                        && conclude1.prompt.contains("完整度勾选：5 / 5 维"));

        // 2. 仅 B 有答案（模拟 A 座位失败 → B 暂用 scoreBriefFor 覆盖）
        String onlyB = AnswerScorer.scoreBriefFor("yuanbao", "", "doubao", GOOD_ANSWER, null, null);
        ok("P0-2 仅B时明确交代缺回答者A",
                onlyB.contains("本场无法双边评分") && onlyB.contains("缺 回答者A（yuanbao）"));
        ok("P0-2 仅B时给出B的单方勾选表",
                onlyB.contains("回答者B（doubao）") && onlyB.contains("完整度勾选：5 / 5 维"));

        // 3. 两家都有答案
        String both = AnswerScorer.scoreBriefFor("yuanbao", GOOD_ANSWER, "doubao", WEAK_ANSWER, null, null);
        ok("P0-3 两家都有时输出对比计分",
                both.contains("引擎确定性五维计分") && both.contains("合计：A=20") && both.contains("主推必须是 A（yuanbao）"));

        // 4. 两家都没有答案
        String none = AnswerScorer.scoreBriefFor("yuanbao", "", "doubao", "   ", null, null);
        ok("P0-4 两家都无时不返回空串", !none.trim().isEmpty() && none.contains("无有效答案"));
    }

    static void testP1CanFreezeDiag() {
        System.out.println("=== P1: canFreeze=false 根因正反控制 ===");

        // 重现 RetrySeatTest.JUDGE_OK 原文（缺「清楚」二字）
        String retrySample = "问题定义：手机卡顿定位 —— 依据：已给出排查顺序\n"
                + "答案A：通过\n答案B：通过\n"
                + "【共识】1. 打开设置\n【缺口】无\n【反驳】无\n"
                + "两答是否在答同一问题：是 —— 依据：同主题";
        JudgeVerdict vBad = JudgeVerdict.parse(retrySample);
        ok("P1-1 RetrySeatTest 原样文本确实因缺「清楚」导致 questionClear=null",
                vBad.questionClear == null && !vBad.canFreeze());
        ok("P1-1b freezeFailureReason 准确指出 questionClear=null",
                vBad.freezeFailureReason().contains("questionClear=null"));

        // 补上「清楚」后即可冻结
        String fixedSample = retrySample.replace("问题定义：手机卡顿定位", "问题定义：清楚 —— 手机卡顿定位");
        JudgeVerdict vGood = JudgeVerdict.parse(fixedSample);
        ok("P1-2 补上「清楚」后 canFreeze=true", vGood.canFreeze() && "ok".equals(vGood.freezeFailureReason()));

        // 加上 11-17 五行打分表：完全不影响 canFreeze
        StringBuilder withScores = new StringBuilder(fixedSample).append('\n');
        for (String d : JudgeVerdict.DIMENSIONS) {
            withScores.append("【打分】").append(d).append(" A=2 B=1\n");
        }
        JudgeVerdict vWithScores = JudgeVerdict.parse(withScores.toString());
        ok("P1-3 加上11-17打分表后 hasScores=true 且 canFreeze 仍为 true",
                vWithScores.hasScores && vWithScores.canFreeze());

        // "通过（无致命问题）" 不应被 "致命" 二字误杀
        JudgeVerdict vNegated = JudgeVerdict.parse(
                fixedSample.replace("答案A：通过", "答案A：通过（无致命问题）"));
        ok("P1-4 「答案A：通过（无致命问题）」判定为通过",
                Boolean.TRUE.equals(vNegated.answerAOk) && vNegated.canFreeze());

        // 负控制：真正的"有致命问题"仍不许冻结
        JudgeVerdict vFatal = JudgeVerdict.parse(
                fixedSample.replace("答案A：通过", "答案A：有致命问题"));
        ok("P1-5 负控制：「有致命问题」仍拦截冻结",
                Boolean.FALSE.equals(vFatal.answerAOk) && !vFatal.canFreeze());
    }

    static void testP2Deterministic100Runs() {
        System.out.println("=== P2: 同材料 100 次确定性测试 ===");
        String baselineBrief = AnswerScorer.scoreBriefFor("yuanbao", GOOD_ANSWER, "doubao", WEAK_ANSWER, null, null);
        String baselinePref = AnswerScorer.preferred(GOOD_ANSWER, WEAK_ANSWER);
        boolean allIdentical = true;
        for (int i = 0; i < 100; i++) {
            String curBrief = AnswerScorer.scoreBriefFor("yuanbao", GOOD_ANSWER, "doubao", WEAK_ANSWER, null, null);
            String curPref = AnswerScorer.preferred(GOOD_ANSWER, WEAK_ANSWER);
            if (!baselineBrief.equals(curBrief) || !baselinePref.equals(curPref)) {
                allIdentical = false;
                break;
            }
        }
        ok("P2-1 固定材料跑 100 次结果与主推逐字完全一致", allIdentical && "A".equals(baselinePref));

        // 反向交换 A/B 材料：主推必须翻转为 B
        ok("P2-2 对调 A/B 材料后主推稳定翻转为 B",
                "B".equals(AnswerScorer.preferred(WEAK_ANSWER, GOOD_ANSWER)));

        // 分差 <= 2 时提示质量接近（止损退路从 2 分降到 1 分 → 总分 20 vs 18，差 2 分）
        String almostGood = GOOD_ANSWER.replace(
                "止损线：如果清理后还是不够，就改用电脑备份照片并报修/更换存储卡。",
                "备选退路：实在不行先备份照片再改用其他工具。");
        String closeBrief = AnswerScorer.scoreBriefFor("yuanbao", GOOD_ANSWER, "doubao", almostGood, null, null);
        ok("P2-3 两家质量接近（分差<=2）时明确提示备选同样可用",
                closeBrief.contains("质量接近"));

        // 高风险未标警示得 0 分
        AnswerScorer.ScoreResult weakScore = AnswerScorer.score(WEAK_ANSWER);
        ok("P2-4 含刷机/格式化且无安全提示时安全性为 0 分", weakScore.scores[4] == 0);

        // 单行日志摘要覆盖四象限，供 logcat 排查（2026-11-18）
        String logOnlyA = AnswerScorer.logLine("yuanbao", GOOD_ANSWER, "kimi", "");
        String logBoth = AnswerScorer.logLine("yuanbao", GOOD_ANSWER, "doubao", WEAK_ANSWER);
        String logNone = AnswerScorer.logLine("yuanbao", "", "doubao", "");
        ok("P2-5 logLine 在缺席与双边模式输出完整定位字段",
                logOnlyA.contains("mode=onlyA") && logOnlyA.contains("missing=kimi")
                        && logBoth.contains("mode=both") && logBoth.contains("pref=A")
                        && logNone.contains("mode=none"));
    }
}
