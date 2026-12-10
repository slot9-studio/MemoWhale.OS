import com.ryuulee.memowhale.ScoreConsistency;

/**
 * 一致性检测的离线测试（2026-11-18 夜）。
 *
 * 被测的东西很窄：**从结论正文里认出"谁被主推"**，然后和引擎判定比。
 * 窄的好处是能写死正负控制——而这条检测将来要拿去统计"模型听不听话"，
 * **它自己必须先把"认不出"和"认错了"分清楚**，否则统计出来的数是噪音。
 *
 * 判据：
 *   P1 "主推 yuanbao 的…" → A
 *   P2 "主推 doubao 的方案" → B
 *   P3 "主推（yuanbao）" → A
 *   P4 "主推 A 方案" → A；"主推 B" → B
 *   N1 结论里没有"主推" → **null（不许猜）**
 *   N2 只有"备选 yuanbao"没有"主推" → **null**（备选不是主推）
 *   C1 引擎 B 高、结论写 B → 一致，返回 null
 *   C2 引擎 B 高、结论写 A → **必须报**，且消息里带 engine/claimed
 *   C3 两边打平（tie）→ 结论写谁都不算违背 → null
 *   C4 结论认不出（null）→ 不报警 → null
 */
public class ScoreConsistencyTest {
    static int pass = 0, fail = 0;

    static void ok(String what, boolean cond, String detail) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what + "  detail=" + detail); }
    }

    static final String A_AI = "yuanbao";
    static final String B_AI = "doubao";

    public static void main(String[] x) {
        System.out.println("== 结论↔打分 一致性检测 ==");

        // ---- 认主推（正控）----
        ok("P1 主推 yuanbao 的「一晚两段法」",
                "A".equals(ScoreConsistency.claimedSide("就按这套做——主推 yuanbao 的「一晚两段法」，doubao 降为备选。", A_AI, B_AI)), "");
        ok("P2 主推 doubao 的方案",
                "B".equals(ScoreConsistency.claimedSide("就按这套做：主推 doubao 的方案（三维对比 A=19、B=20，B 高 1 分）。", A_AI, B_AI)), "");
        ok("P3 主推（yuanbao）",
                "A".equals(ScoreConsistency.claimedSide("主推（yuanbao）：先测三晚。", A_AI, B_AI)), "");
        ok("P4 主推 A 方案 / 主推 B",
                "A".equals(ScoreConsistency.claimedSide("主推 A 方案。", A_AI, B_AI))
                        && "B".equals(ScoreConsistency.claimedSide("主推 B。", A_AI, B_AI)), "");

        // ---- 认不出就别猜（负控）----
        ok("N1 没有「主推」二字 → null",
                ScoreConsistency.claimedSide("先测速，再决定要不要换路由。", A_AI, B_AI) == null, "");
        ok("N2 只有「备选 yuanbao」→ null（备选不是主推）",
                ScoreConsistency.claimedSide("备选（yuanbao）可以试试；主力方案是另一套。", A_AI, B_AI) == null, "");
        ok("N3 空结论 → null", ScoreConsistency.claimedSide("", A_AI, B_AI) == null, "");

        // ---- 比对（正控 + 负控）----
        ok("C1 引擎 B 高、结论写 B → 一致（null）",
                ScoreConsistency.check(18, 20, "B") == null, "");
        String bad = ScoreConsistency.check(18, 20, "A");
        ok("C2 引擎 B 高、结论写 A → 必须报", bad != null, "bad=" + bad);
        ok("C2b 报告里带 engine/claimed/分数",
                bad != null && bad.contains("engine=B") && bad.contains("claimed=A")
                        && bad.contains("A=18") && bad.contains("B=20"), "bad=" + bad);
        ok("C3 打平（20 vs 20）→ 写谁都算一致", ScoreConsistency.check(20, 20, "A") == null, "");
        ok("C4 认不出（null）→ 不报警", ScoreConsistency.check(18, 20, null) == null, "");

        // ---- 方向别搞反（这条最容易写错）----
        ok("D1 sideName(-1)=A / side(0)=tie / side(1)=B",
                "A".equals(ScoreConsistency.sideName(-1))
                        && "tie".equals(ScoreConsistency.sideName(0))
                        && "B".equals(ScoreConsistency.sideName(1)), "");
        ok("D2 A 高于 B 时报 engine=A",
                ScoreConsistency.check(20, 18, "B") != null
                        && ScoreConsistency.check(20, 18, "B").contains("engine=A"), "");

        System.out.println("\nPASS " + pass + " / FAIL " + fail);
        if (fail > 0) System.exit(1);
    }
}
