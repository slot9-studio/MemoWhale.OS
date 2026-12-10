import com.ryuulee.memowhale.AnswerLint;

import java.util.List;

/** AnswerLint 的离线测试：正控制（真问题要抓出来）+ 负控制（干净答案不许乱报）。 */
public class AnswerLintTest {

    static int pass = 0, fail = 0;

    public static void main(String[] a) {
        suspendedStep();
        twoHops();
        orButtons();
        unverifiable();
        misaligned();
        noFallback();
        cleanAnswerIsClean();
        emptyAnswer();
        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }

    static boolean has(List<AnswerLint.Issue> xs, String code) {
        for (AnswerLint.Issue x : xs) if (x.code.equals(code)) return true;
        return false;
    }

    static void must(String name, boolean cond, String detail) {
        if (cond) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name + "  " + detail); }
    }

    /** 答案 A 第 4–5 步那种占位 */
    static void suspendedStep() {
        String ans = "1. 打开设置，点「关于手机」。\n"
                + "2. （暂时先不操作这一步，等上面信息给到再做）\n"
                + "3. 回到设置首页点「存储」。";
        List<AnswerLint.Issue> xs = AnswerLint.check(ans);
        must("悬置步骤被抓出来", has(xs, "SUSPENDED"), xs.toString());
    }

    /** 答案 B 第 5 步那种一步两跳 */
    static void twoHops() {
        String ans = "1. 打开设置。\n"
                + "2. 点「电池」，再找「电池健康」把百分比念出来。";
        List<AnswerLint.Issue> xs = AnswerLint.check(ans);
        must("一步两跳被抓出来", has(xs, "TWO_HOPS"), xs.toString());
    }

    static void orButtons() {
        String ans = "1. 点「存储」或「存储空间」，看可用空间。";
        List<AnswerLint.Issue> xs = AnswerLint.check(ans);
        must("并列按钮名被抓出来", has(xs, "OR_BUTTON"), xs.toString());
    }

    static void unverifiable() {
        String ans = "1. 打开设置。\n2. 关于手机 ｜ 动作：等待 ｜ 做完看到：保持当前页面不动";
        List<AnswerLint.Issue> xs = AnswerLint.check(ans);
        must("不可核验的「做完看到」被抓出来", has(xs, "UNVERIFIABLE"), xs.toString());
    }

    static void misaligned() {
        String ans = "1. 打开设置。\n2. 点「关于手机」。\n3. 点「系统版本」。\n"
                + "【动作清单】\n"
                + "1. 地点：桌面 ｜ 动作：点设置 ｜ 做完看到：设置页\n"
                + "2. 地点：设置页 ｜ 动作：点关于手机 ｜ 做完看到：关于手机页";
        List<AnswerLint.Issue> xs = AnswerLint.check(ans);
        must("步骤与动作清单条数不对齐被抓出来", has(xs, "MISALIGNED"), xs.toString());
    }

    static void noFallback() {
        String ans = "1. 打开设置。\n2. 点「电池」，把百分比念出来。";
        String q = "缺电池信息的情况下，第 5 步改为：在搜索框输入电池；如果找不到就说明没有这个页面。";
        List<AnswerLint.Issue> xs = AnswerLint.check(ans, q);
        must("题给了退路却没写兜底 → 被抓出来", has(xs, "NO_FALLBACK"), xs.toString());
    }

    /** ⭐ 负控制：一份写法干净的答案，一条都不许报 */
    static void cleanAnswerIsClean() {
        String ans = "1. 打开设置，点「关于手机」。\n"
                + "2. 在「关于手机」页找到「系统版本」，把后面那串数字念出来。\n"
                + "3. 找不到「关于手机」的话，就在设置顶部搜索框输入「关于」，点第一条结果。\n"
                + "【动作清单】\n"
                + "1. 地点：桌面 ｜ 动作：点「设置」 ｜ 做完看到：设置主页面\n"
                + "2. 地点：设置页 ｜ 动作：点「关于手机」 ｜ 做完看到：写着系统版本号的一页\n"
                + "3. 地点：设置页 ｜ 动作：点搜索框输入「关于」 ｜ 做完看到：搜索结果第一条";
        List<AnswerLint.Issue> xs = AnswerLint.check(ans, "缺入口就搜索。找不到就说明没有。");
        must("干净答案零误报", xs.isEmpty(), xs.toString());
    }

    static void emptyAnswer() {
        List<AnswerLint.Issue> xs = AnswerLint.check("   ");
        must("空答案报 EMPTY", has(xs, "EMPTY"), xs.toString());
    }
}