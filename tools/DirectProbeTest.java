import com.ryuulee.memowhale.DirectProbe;
import com.ryuulee.memowhale.DirectStatus;

public class DirectProbeTest {
    static int pass = 0, fail = 0;
    static void must(String name, boolean cond) {
        if (cond) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }
    public static void main(String[] args) {
        // 能测的四家：blockReason 必须是 null
        for (String k : new String[]{ "deepseek", "glm", "kimi", "yuanbao" }) {
            must("可测: " + k, DirectProbe.blockReason(k) == null);
        }
        // 千问：弹那句话
        must("千问 -> 前面的道路", DirectStatus.notImplementedLine().equals(DirectProbe.blockReason("qwen")));
        // 豆包：走网页，不许说"能测"
        must("豆包不可测", DirectProbe.blockReason("doubao") != null);
        must("豆包文案提到网页", String.valueOf(DirectProbe.blockReason("doubao")).contains("网页"));
        // 负控制
        must("null 不炸", DirectProbe.blockReason(null) != null);
        must("空串不炸", DirectProbe.blockReason("") != null);
        must("未知 key 有话说", DirectProbe.blockReason("nope") != null);

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}