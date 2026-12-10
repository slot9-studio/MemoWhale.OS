import com.ryuulee.memowhale.AskBudget;

public class AskBudgetTest {
    static int pass = 0, fail = 0;
    static void must(String name, boolean cond) {
        if (cond) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }
    public static void main(String[] args) {
        // DS：一轮 1 次
        must("DS 上限=1", AskBudget.cap("deepseek") == 1);
        must("DS 没用过 → 可以问", AskBudget.canAsk("deepseek", 0));
        must("DS 用过 1 次 → 不许再问", !AskBudget.canAsk("deepseek", 1));
        must("DS 用过 2 次 → 更不许", !AskBudget.canAsk("deepseek", 2));

        // 其他家不限
        must("元宝不限", AskBudget.canAsk("yuanbao", 99));
        must("豆包不限", AskBudget.canAsk("doubao", 99));
        must("GLM 不限", AskBudget.canAsk("glm", 99));
        must("Kimi 不限", AskBudget.canAsk("kimi", 99));
        must("未知家不限（负控制：别误伤）", AskBudget.canAsk("nope", 99));

        must("换人理由非空", AskBudget.why("deepseek") != null && AskBudget.why("deepseek").length() > 4);

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}