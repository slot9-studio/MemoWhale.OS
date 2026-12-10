import com.ryuulee.memowhale.DirectStatus;
import com.ryuulee.memowhale.Settings;

public class DirectStatusTest {
    static int pass = 0, fail = 0;
    static void must(String name, boolean cond) {
        if (cond) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }
    static void eq(String name, Object got, Object want) {
        boolean ok = got == null ? want == null : got.equals(want);
        if (!ok) System.out.println("  got=[" + got + "] want=[" + want + "]");
        must(name, ok);
    }
    public static void main(String[] args) {
        String[] fam = DirectStatus.families();
        eq("六家", fam.length, 6);
        eq("顺序与 Settings.ORDER 一致", java.util.Arrays.toString(fam), java.util.Arrays.toString(Settings.ORDER));
        must("含千问", java.util.Arrays.asList(fam).contains("qwen"));

        // 有直连的五家
        for (String k : new String[]{ "deepseek", "glm", "kimi", "doubao", "yuanbao" }) {
            must("有直连: " + k, DirectStatus.hasDirect(k));
        }
        // 负控制
        must("千问没有直连", !DirectStatus.hasDirect("qwen"));
        must("未知 key 不炸且 false", !DirectStatus.hasDirect("no-such-ai"));
        must("null 不炸且 false", !DirectStatus.hasDirect(null));

        eq("DS 启用直连 = READY", DirectStatus.state("deepseek", true), DirectStatus.READY);
        eq("豆包走网页 = WEB_ONLY", DirectStatus.state("doubao", false), DirectStatus.WEB_ONLY);
        eq("千问 = NOT_IMPLEMENTED", DirectStatus.state("qwen", true), DirectStatus.NOT_IMPLEMENTED);
        eq("未知 = NOT_IMPLEMENTED", DirectStatus.state("nope", true), DirectStatus.NOT_IMPLEMENTED);

        eq("未开通文案", DirectStatus.notImplementedLine(), "前面的道路以后再来探索吧");

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}