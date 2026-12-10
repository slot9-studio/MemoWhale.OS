import com.ryuulee.memowhale.EngineVerdict;

/**
 * 引擎裁定头的测试（2026-11-19）。
 *
 * 为什么必须测：这段文字**用户每场都会看到第一行**，而且写错不会崩、不会报错——
 * 只会悄悄误导（把「只差 1 分」写成「就它」）。这种错只能靠断言拦。
 *
 * 判据：
 *   S1 分差 ≥ 3 → 必须说「主推 X（多 N 分）」，并且带「以本行为准」
 *   S2 分差 1~2 → 必须说「只差 N 分（在误差内）」，且**不许**出现「以本行为准」
 *   S3 同分     → 必须说「两家同分」，且**不许**指名主推谁
 *   S4 缺一家   → **返回 null**（不写裁定头）
 *   N1 方向     → A 高就点名 A，B 高就点名 B（写反了最致命）
 *   N2 边界     → 0/0、20/20、20/18 都不能崩
 *   N3 阈值边界 → 差 2 走"接近"、差 3 走"强裁"（这两档最容易写错）
 */
public class EngineVerdictTest {
    static int pass = 0, fail = 0;

    static void ok(String what, boolean cond, String detail) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what + "  detail=" + detail); }
    }

    static final String A = "元宝";
    static final String B = "豆包";

    public static void main(String[] x) {
        System.out.println("== 引擎裁定头 ==");

        // ---- S1 强裁（差 3 及以上）----
        String s5 = EngineVerdict.head(A, B, 20, 15, true);
        ok("S1 差 5 分 → 主推 A（多 5 分）", s5 != null
                && s5.contains("主推 " + A) && s5.contains("多 5 分"), s5);
        ok("S1b 强裁带「以本行为准」", s5 != null && s5.contains("以本行为准"), s5);
        ok("S1c 强裁**不**说「两套都能照做」", s5 != null && !s5.contains("两套都能照做"), s5);

        // ---- N3 阈值边界：差 2 = 接近，差 3 = 强裁 ----
        String s2 = EngineVerdict.head(A, B, 20, 18, true);
        String s3 = EngineVerdict.head(A, B, 20, 17, true);
        ok("N3 差 2 → 走「接近」档", s2 != null && s2.contains("只差 2 分"), s2);
        ok("N3b 差 3 → 走「强裁」档", s3 != null && s3.contains("主推 " + A)
                && s3.contains("以本行为准"), s3);

        // ---- S2 接近（差 1~2）----
        String s1 = EngineVerdict.head(A, B, 19, 18, true);
        ok("S2 差 1 → 说「只差 1 分（在误差内）」", s1 != null
                && s1.contains("只差 1 分") && s1.contains("误差内"), s1);
        ok("S2b 接近档必须说「两套都能照做」", s1 != null && s1.contains("两套都能照做"), s1);
        ok("S2c 接近档**不**许出现「以本行为准」", s1 != null && !s1.contains("以本行为准"), s1);

        // ---- S3 同分 ----
        String tie = EngineVerdict.head(A, B, 20, 20, true);
        ok("S3 同分 → 说「两家同分」", tie != null && tie.contains("两家同分"), tie);
        ok("S3b 同分**不**指名主推谁", tie != null
                && !tie.contains("主推 ") && !tie.contains("我按分数选"), tie);

        // ---- S4 缺一家 ----
        ok("S4 只有一家作答 → 返回 null（不写裁定头）",
                EngineVerdict.head(A, B, 20, 0, false) == null, "");
        ok("S4b 两家都没答 → null", EngineVerdict.head(A, B, 0, 0, false) == null, "");

        // ---- N1 方向（写反最致命）----
        String bHigh = EngineVerdict.head(A, B, 15, 20, true);
        ok("N1 B 高 → 点名 B（不是 A）", bHigh != null
                && bHigh.contains("主推 " + B) && !bHigh.contains("主推 " + A), bHigh);
        String bClose = EngineVerdict.head(A, B, 18, 20, true);
        ok("N1b 接近档 B 高 → 「我按分数选 豆包」", bClose != null
                && bClose.contains("我按分数选 " + B), bClose);

        // ---- N2 边界不崩 ----
        ok("N2 0/0 同分不崩", EngineVerdict.head(A, B, 0, 0, true) != null, "");
        ok("N2b 20/20 同分不崩", EngineVerdict.head(A, B, 20, 20, true) != null, "");
        ok("N2c 标签为 null 也能出文本", EngineVerdict.head(null, null, 20, 10, true) != null, "");

        // ---- 定级：这行字里必须带分数，用户才能自己复算 ----
        ok("D1 每档都带 A=x/20、B=y/20（可复算）",
                s5 != null && s5.contains("(A)=20/20") && s5.contains("(B)=15/20")
                        && s1 != null && s1.contains("(A)=19/20") && s1.contains("(B)=18/20"), s5 + " || " + s1);

        System.out.println("\nPASS " + pass + " / FAIL " + fail);
        if (fail > 0) System.exit(1);
    }
}
