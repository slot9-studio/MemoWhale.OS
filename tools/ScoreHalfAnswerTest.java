import com.ryuulee.memowhale.AnswerScorer;

/**
 * 打分器的「半截 / 灌水」对抗测试（2026-11-19）。
 *
 * 动机：昨天修了"读到残答就收工"，但**打分器**从没被喂过这些形态。
 * 一份说到一半的答案、一段复制粘贴刷行数的废话，会不会被当成好答案？
 *
 * 判据（每条的"期望"要能说清为什么）：
 *   H1 半截答案（只有一句 + 一个编号）→ 总分应该低（≤6）
 *   H2 同一句重复 20 遍 → **不能**因为行数多就被判成"步骤充分"（exec 不该是 2）
 *   H3 一大段废话 + 一个"止损"词 → 因为无步骤，门槛应归零（总分 0）
 *   H4 只有标题没有步骤 → exec 0、总分 0
 *   H5 真答案（对照组）→ 仍应拿到 ≥15（证明上面几条不是把好东西也一起压死）
 */
public class ScoreHalfAnswerTest {
    static int pass = 0, fail = 0;

    static void ok(String what, boolean cond, String detail) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what + "  detail=" + detail); }
    }

    static final String GOOD =
        "1. 打开设置，点「应用」，看耗电排行，记下前三名。\n"
      + "2. 打开存储，点「清理」，清掉缓存，做完看到剩余空间变大。\n"
      + "3. 拿一根超五类网线（约 15 元），直连路由器，测一次下载速度。\n"
      + "成功判据：三晚记录表填满，速度不低于白天的 70%。\n"
      + "止损：第三晚仍无规律，停止自调，直接报修。\n";

    static final String HALF =
        "先按三步做。\n1. 打开设置\n";

    static final String SPAM = ("1. 打开设置，点应用。\n").repeat(20);

    static final String BLAH =
        "这个问题需要从多个角度综合分析，既要考虑硬件也要考虑软件，"
      + "还要考虑用户习惯、运营商策略、以及环境因素的综合影响。"
      + "止损：如果真的不行，那就算了。\n";

    static final String TITLE_ONLY =
        "关于宿舍 Wi-Fi 卡顿问题的排查方案\n";

    public static void main(String[] a) {
        System.out.println("== 半截 / 灌水 对抗测试 ==");

        AnswerScorer.ScoreResult good = AnswerScorer.score(GOOD);
        ok("H5 对照组：真答案仍拿高分（≥15）", good.total() >= 15, "total=" + good.total());

        AnswerScorer.ScoreResult half = AnswerScorer.score(HALF);
        ok("H1 半截答案总分低（≤6）", half.total() <= 6,
                "total=" + half.total() + " 各维=" + java.util.Arrays.toString(half.scores));

        AnswerScorer.ScoreResult spam = AnswerScorer.score(SPAM);
        ok("H2 同一句刷 20 遍 → 不能被判成「步骤充分」", spam.scores[0] <= 1,
                "可执行性=" + spam.scores[0] + "（2=充分）total=" + spam.total());

        AnswerScorer.ScoreResult blah = AnswerScorer.score(BLAH);
        ok("H3 大段废话 + 一个止损词 → 门槛归零", blah.total() == 0,
                "total=" + blah.total() + " 各维=" + java.util.Arrays.toString(blah.scores));

        AnswerScorer.ScoreResult title = AnswerScorer.score(TITLE_ONLY);
        ok("H4 只有标题 → 0 分", title.total() == 0,
                "total=" + title.total() + " 各维=" + java.util.Arrays.toString(title.scores));

        System.out.println("\nPASS " + pass + " / FAIL " + fail);
        if (fail > 0) System.exit(1);
    }
}
