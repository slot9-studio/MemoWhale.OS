import com.ryuulee.memowhale.JudgeSubstitution;
import java.util.HashSet;
import java.util.Set;

/** 补位选人规则 —— 2026-11-25 用户拍板后重写：元宝 → 豆包 → GLM → Kimi → 千问；DS 不进补位池。 */
public class JudgeSubstitutionTest {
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
    static Set<String> set(String... xs) {
        Set<String> s = new HashSet<>();
        for (String x : xs) s.add(x);
        return s;
    }
    static final String[] SEATS = { "yuanbao", "doubao", "glm", "deepseek" };

    public static void main(String[] args) {
        // ① 元宝优先
        eq("元宝优先顶上", JudgeSubstitution.pick("glm", SEATS, set("yuanbao", "doubao", "glm")), "yuanbao");
        // ② 元宝不在 → 豆包
        eq("元宝不在用豆包", JudgeSubstitution.pick("glm", SEATS, set("doubao", "glm")), "doubao");
        // ③ 前两家都不在 → GLM
        eq("再往下用 GLM", JudgeSubstitution.pick("kimi", SEATS, set("glm")), "glm");
        // ④ 千问也能补（排最后）
        eq("千问排最后", JudgeSubstitution.pick("glm", SEATS, set("qwen")), "qwen");
        // ⑤ 刚失败那家要跳过
        eq("跳过刚失败的那家", JudgeSubstitution.pick("yuanbao", SEATS, set("yuanbao", "doubao")), "doubao");
        // ⑥ 新规则：豆包允许补位（旧规则"不许豆包坐第二个位置"作废）
        eq("只剩豆包也用它", JudgeSubstitution.pick("glm", SEATS, set("doubao")), "doubao");
        // ⑦ DS 永不补位（它是审判，一轮只许问 1 次）
        eq("只有 DS 可用 → 不换人", JudgeSubstitution.pick("glm", SEATS, set("deepseek")), null);
        // ⑧ 负控制
        eq("ready 为空 → null", JudgeSubstitution.pick("glm", SEATS, set()), null);
        eq("ready 为 null → null", JudgeSubstitution.pick("glm", SEATS, null), null);
        eq("没人可代 → null", JudgeSubstitution.pick("glm", SEATS, set("glm")), null);
        eq("seats 为 null 也能挑", JudgeSubstitution.pick("glm", null, set("yuanbao")), "yuanbao");

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}