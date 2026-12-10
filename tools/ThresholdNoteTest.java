import com.ryuulee.memowhale.ThresholdNote;

public class ThresholdNoteTest {
    static int pass = 0, fail = 0;
    static void must(String name, boolean cond) {
        if (cond) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }
    static void eq(String name, String got, String want) {
        boolean ok = got == null ? want == null : got.equals(want);
        if (!ok) System.out.println("  got=[" + got + "] want=[" + want + "]");
        must(name, ok);
    }

    public static void main(String[] args) {
        String N = ThresholdNote.NOTE;

        // ---- 正控制：该加的都加上 ----
        eq("判定句加标注", ThresholdNote.annotate("体重 ≥90kg 就选 8kg 波轮"), "体重 ≥90kg 就选 8kg 波轮" + N);
        eq("句末句号：插在标点前", ThresholdNote.annotate("体重 ≥90kg 就选 8kg 波轮。"), "体重 ≥90kg 就选 8kg 波轮" + N + "。");
        eq("超过 也算判定句", ThresholdNote.annotate("疲劳分超过 8 就停"), "疲劳分超过 8 就停" + N);
        eq("达到 也算判定句", ThresholdNote.annotate("每天达到 1200 千卡"), "每天达到 1200 千卡" + N);
        eq("多行只改该改的", ThresholdNote.annotate("说明\n体重 ≥90kg 选 8kg\n完"),
           "说明\n体重 ≥90kg 选 8kg" + N + "\n完");

        // ---- 负控制：不该动的一个都不动 ----
        eq("已经标过不再加（幂等）", ThresholdNote.annotate("体重 ≥90kg 选 8kg" + N), "体重 ≥90kg 选 8kg" + N);
        eq("两次调用结果相同", ThresholdNote.annotate(ThresholdNote.annotate("体重 ≥90kg 选 8kg")),
           ThresholdNote.annotate("体重 ≥90kg 选 8kg"));
        eq("没有符号不加", ThresholdNote.annotate("每天 1200 千卡"), "每天 1200 千卡");
        eq("没有数字不加", ThresholdNote.annotate("体重大于标准就换"), "体重大于标准就换");
        eq("表格行不碰", ThresholdNote.annotate("| 型号 | 价格 ≥1000 |"), "| 型号 | 价格 ≥1000 |");
        eq("标题行不碰", ThresholdNote.annotate("## 1) 体重 ≥90kg 的人"), "## 1) 体重 ≥90kg 的人");
        eq("空串不炸", ThresholdNote.annotate(""), "");
        must("null 不炸", ThresholdNote.annotate(null) == null);
        eq("已含 需在你机器 也算标过", ThresholdNote.annotate("体重 ≥90kg 选 8kg（需在你机器上核对）"),
           "体重 ≥90kg 选 8kg（需在你机器上核对）");

        // ---- 与评分器同口径 ----
        must("isJudgement 认 ≥ + 数字", ThresholdNote.isJudgement("a ≥ 3"));
        must("isJudgement 不认纯文字", !ThresholdNote.isJudgement("体重大于标准"));
        must("isJudgement 不认无数字", !ThresholdNote.isJudgement("价格 ≥ 高"));

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}