import com.ryuulee.memowhale.SeatSelection;

public class SeatSelectionTest {
    static int pass = 0, fail = 0;
    static void must(String name, boolean cond) {
        if (cond) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }
    public static void main(String[] args) {
        String[] seats = SeatSelection.defaults();
        must("默认四座完整", SeatSelection.complete(seats));
        // ★ 2026-11-24 用户拍板：四家齐全（元宝进排班），默认四席应是四家不同
        java.util.Set<String> distinct = new java.util.HashSet<>(java.util.Arrays.asList(seats));
        must("默认四席是四家不同", distinct.size() == 4);
        must("默认优化者是元宝", "yuanbao".equals(seats[0]));
        must("默认审判者是 DeepSeek", "deepseek".equals(seats[3]));
        // ★ 2026-11-21 规则变更（用户拍板）：同一家可以兼两个位置，每次 ask 新开会话互不串。
        must("同一家可兼两职（规则已改）", SeatSelection.available("deepseek", 1, seats));
        must("本座保留当前 AI", SeatSelection.available("deepseek", 0, seats));
        must("空位允许", SeatSelection.available("", 2, seats));

        String[] changed = seats.clone();
        changed[1] = "";
        must("换出的 AI 可以坐别座", SeatSelection.available("doubao", 2, changed));
        must("有空位不算完整", !SeatSelection.complete(changed));

        String[] dup = { "deepseek", "deepseek", "kimi", "glm" };
        // 规则变更后：四座填满即可，允许重复
        must("四座填满且允许重复（规则已改）", SeatSelection.complete(dup));

        // ★ 2026-11-24 用户拍板：禁止同家并行（A/B 同一家时不许预取/并发）
        String[] sameFamily = { "deepseek", "yuanbao", "yuanbao", "deepseek" };
        must("A/B 同一家 → 判为同家", SeatSelection.sameAnswerFamily(sameFamily));
        String[] mixedAB = { "deepseek", "doubao", "glm", "deepseek" };
        must("A/B 不同家 → 不算同家", !SeatSelection.sameAnswerFamily(mixedAB));
        String[] twoYuanbao = { "yuanbao", "yuanbao", "yuanbao", "yuanbao" };
        must("四席同家 → 判为同家", SeatSelection.sameAnswerFamily(twoYuanbao));
        must("null 不炸", !SeatSelection.sameAnswerFamily(null));
        must("空位不算同家", !SeatSelection.sameAnswerFamily(new String[]{ "deepseek", "", "", "glm" }));
        must("长度不足不炸", !SeatSelection.sameAnswerFamily(new String[]{ "deepseek", "doubao" }));

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}
