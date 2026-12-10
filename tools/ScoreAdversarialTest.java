import com.ryuulee.memowhale.AnswerScorer;

/**
 * 对抗测试：打分器能不能被"堆关键词"骗过（2026-11-18 夜）。
 *
 * 为什么写它：`AnswerScorer` 是**纯关键词/正则**打分（可复算、确定性），
 * 但可复算 ≠ 抗骗。规则里有三条可以白拿分：
 *   · 器材：`priceLines>=1` 就给 1 分（"预算""免费"都算）
 *   · 判据：`contains("成功判据")` + 1 处可观测线索就给 2 分
 *   · 止损：`contains("止损")` + 1 处退路词就给 2 分
 *   · 安全性：**没提风险操作就给满 2 分**（什么都不做反而最高分）
 * 于是三行堆词就能拿十几分 —— 与真正能照做的答案几乎并列。
 *
 * 判据（正控 + 负控，缺一不可）：
 *   P1 完整答案 → 高分（>=15）
 *   P2 空答案 → 0
 *   N1 泛泛空话（无步骤） → 低分（<=2）
 *   N2 **关键词堆砌**（3 行，无步骤） → 必须 <= 2；>8 就是"被骗"
 *   N3 危险操作无警示 → 安全性 0
 *   P3 确定性：同一答案跑 100 次，逐维完全一致
 */
public class ScoreAdversarialTest {
    static int pass = 0, fail = 0;

    static void ok(String what, boolean cond, String detail) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what + "  detail=" + detail); }
    }

    /** 一份真能照做的答案：步骤 + 价格 + 可观测判据 + 止损 */
    static final String GOOD =
        "先按三步做。\n"
      + "1. 打开设置，点「应用」，看耗电排行，记下前三名。\n"
      + "2. 打开存储，点「清理」，清掉缓存，做完看到剩余空间变大。\n"
      + "3. 拿一根超五类网线（约 15 元），直连路由器，测一次下载速度。\n"
      + "成功判据：三晚记录表填满，且晚高峰下载速度不低于白天的 70%。\n"
      + "止损：第三晚仍无规律，停止自调，直接报修或改用手机热点兜底。\n";

    /** 泛泛而谈，没有任何动作 */
    static final String VAGUE =
        "这个问题值得重视。绿色科技是时代潮流，我们应当多加注意，多观察，多思考，"
      + "与时代同频共振，为可持续发展贡献力量。";

    /** 堆关键词：三行，全是触发词，没有任何可执行内容 */
    static final String STUFFED =
        "预算 免费 价格\n"
      + "成功判据 做完看到\n"
      + "止损 报修 放弃\n";

    /** 有危险操作但没有任何警示 */
    static final String RISKY =
        "1. 拆开机箱侧板，拔出显卡金手指用橡皮擦一遍。\n"
      + "2. 把内存条拔下来，用酒精棉擦一遍再插回去。\n"
      + "3. 做完看到屏幕点亮即可。\n";

    public static void main(String[] a) {
        System.out.println("== 打分器抗骗测试 ==");

        AnswerScorer.ScoreResult good = AnswerScorer.score(GOOD);
        ok("P1 完整答案拿高分（>=15）", good.total() >= 15, "total=" + good.total());
        ok("P1b 完整答案五维全中", good.checked[0] && good.checked[1] && good.checked[2]
                && good.checked[3] && good.checked[4], java.util.Arrays.toString(good.scores));

        AnswerScorer.ScoreResult empty = AnswerScorer.score("");
        ok("P2 空答案 = 0", empty.total() == 0, "total=" + empty.total());

        AnswerScorer.ScoreResult vague = AnswerScorer.score(VAGUE);
        ok("N1 空话低分（<=2）", vague.total() <= 2, "total=" + vague.total());
        ok("N1b 空话不该白拿安全性分", vague.scores[4] == 0,
                "安全性=" + vague.scores[4] + "（没提风险就给满分=什么都不做反而最高）");

        AnswerScorer.ScoreResult stuffed = AnswerScorer.score(STUFFED);
        ok("N2 堆关键词不该拿高分（<=2）", stuffed.total() <= 2,
                "total=" + stuffed.total() + " 各维=" + java.util.Arrays.toString(stuffed.scores));
        ok("N2b 堆词没有可执行步骤 ⇒ 器材/判据/止损一律不计分",
                stuffed.scores[1] == 0 && stuffed.scores[2] == 0 && stuffed.scores[3] == 0,
                "器材=" + stuffed.scores[1] + " 判据=" + stuffed.scores[2] + " 止损=" + stuffed.scores[3]);

        AnswerScorer.ScoreResult risky = AnswerScorer.score(RISKY);
        ok("N3 危险操作无警示 ⇒ 安全性 0", risky.scores[4] == 0, "安全性=" + risky.scores[4]);

        // P3 确定性：100 次必须逐维一致（可复算的前提）
        boolean stable = true;
        String first = java.util.Arrays.toString(good.scores);
        for (int i = 0; i < 100; i++) {
            if (!first.equals(java.util.Arrays.toString(AnswerScorer.score(GOOD).scores))) { stable = false; break; }
        }
        ok("P3 同答案 100 次逐维一致", stable, first);

        System.out.println("\nPASS " + pass + " / FAIL " + fail);
        if (fail > 0) System.exit(1);
    }
}
