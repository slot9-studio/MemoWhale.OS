package com.ryuulee.memowhale;

/**
 * 打分表的测试（2026-11-17）。
 *
 * 用户的决定：主推不许是"审判者这次觉得"，要**可复算**。
 * 所以：五个固定维度、固定权重（权重写在我们这边），审判者只打 0–2 分，
 * 主推 = 引擎算出来的分高的那家。
 *
 * 这里验的是"算得对不对"和"算不出来时别装算出来了"：
 *   · 分数进得去、总分按权重乘对；
 *   · 差一分就该换主推（按权重，差 1 分×权重1=1 分也可能翻）；
 *   · **半张表 = 没有表**（这是最要紧的负控制：缺一条却算总分，比没有更糟）。
 */
public class ScoreTableTest {

    static int pass = 0, fail = 0;

    static void ok(String what, boolean cond) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what); }
    }

    /** 造一份完整裁定：五条打分 + 必要行。 */
    static String verdict(int[] a, int[] b) {
        StringBuilder sb = new StringBuilder();
        sb.append("问题定义：清楚 —— 依据：有目标有场景\n");
        sb.append("答案A：通过\n答案B：通过\n");
        sb.append("【A】无\n【B】无\n【共识】无\n【缺口】无\n【反驳】无\n");
        sb.append("两答是否在答同一问题：是 —— 依据：都在答同一个\n");
        String[] d = JudgeVerdict.DIMENSIONS;
        for (int i = 0; i < d.length; i++) {
            sb.append("【打分】").append(d[i]).append(" A=").append(a[i]).append(" B=").append(b[i]).append('\n');
        }
        sb.append("需要补充信息：否\n要问用户：无\n");
        return sb.toString();
    }

    static final int[] FULL = { 2, 2, 2, 2, 2 };
    static final int[] ZERO = { 0, 0, 0, 0, 0 };

    public static void main(String[] x) {
        System.out.println("=== 满分 20，权重乘对 ===");
        JudgeVerdict v = JudgeVerdict.parse(verdict(FULL, ZERO));
        ok("解析到了打分表", v.hasScores);
        ok("A 总分 = 2*(3+2+2+2+1) = 20（实际 " + v.totalA() + "）", v.totalA() == 20);
        ok("B 总分 = 0（实际 " + v.totalB() + "）", v.totalB() == 0);
        ok("主推 A", "A".equals(v.preferred()));

        System.out.println("=== 分数高的是 B 就推 B ===");
        JudgeVerdict v2 = JudgeVerdict.parse(verdict(ZERO, FULL));
        ok("主推 B", "B".equals(v2.preferred()));

        System.out.println("=== 权重真的在起作用（不是简单加总）===");
        // A 只在「安全性」(权重1) 拿 2 分 → 2；B 只在「可执行性」(权重3) 拿 1 分 → 3
        JudgeVerdict v3 = JudgeVerdict.parse(verdict(
                new int[] { 0, 0, 0, 0, 2 },
                new int[] { 1, 0, 0, 0, 0 }));
        ok("A=2 B=3（加权后，不是条数比）", v3.totalA() == 2 && v3.totalB() == 3);
        ok("主推 B", "B".equals(v3.preferred()));

        System.out.println("=== 同分 → tie（这时才允许并列）===");
        // A: 可执行性(权3)=2 → 6
        // B: 器材与价格(权2)=1 →2 ，成功判据(权2)=2 →4 ，合计 6
        JudgeVerdict v4 = JudgeVerdict.parse(verdict(
                new int[] { 2, 0, 0, 0, 0 },
                new int[] { 0, 1, 2, 0, 0 }));
        ok("A=6 B=6（实际 A=" + v4.totalA() + " B=" + v4.totalB() + "）",
                v4.totalA() == 6 && v4.totalB() == 6);
        ok("判为 tie", "tie".equals(v4.preferred()));

        System.out.println("=== 负控制：缺一条 = 没有表（不许算半个分）===");
        String partial = verdict(FULL, FULL);
        String cut = partial.substring(0, partial.lastIndexOf("【打分】"));
        JudgeVerdict v5 = JudgeVerdict.parse(cut + "需要补充信息：否\n要问用户：无\n");
        ok("缺一条 → hasScores=false", !v5.hasScores);
        ok("缺一条 → preferred()=null（不假装有结论）", v5.preferred() == null);
        ok("scoreBrief 会明说没有打分表", v5.scoreBrief().contains("没有打出分数表"));

        System.out.println("=== 负控制：分数越界（3 分）不算数 ===");
        String bad = verdict(FULL, FULL).replace("【打分】可执行性 A=2 B=2", "【打分】可执行性 A=3 B=2");
        JudgeVerdict v6 = JudgeVerdict.parse(bad);
        ok("3 分那条读不到 → 整张表作废", !v6.hasScores);

        System.out.println("=== 负控制：维度名写错也不算 ===");
        String wrong = verdict(FULL, FULL).replace("【打分】安全性", "【打分】安全");
        JudgeVerdict v7 = JudgeVerdict.parse(wrong);
        ok("维度名不许改 → 整张表作废", !v7.hasScores);

        System.out.println("=== 全角等号/空格也要认（模型常打）===");
        String full = verdict(FULL, FULL).replace("A=2 B=2", "A ＝ 2  B ＝ 2");
        JudgeVerdict v8 = JudgeVerdict.parse(full);
        ok("全角等号 + 多空格仍能读", v8.hasScores);

        System.out.println("=== 没有打分表的老裁定：不能崩 ===");
        JudgeVerdict v9 = JudgeVerdict.parse("问题定义：清楚\n答案A：通过\n答案B：通过\n需要补充信息：否\n");
        ok("v9 不崩且 hasScores=false", !v9.hasScores);
        ok("v9 preferred=null", v9.preferred() == null);

        System.out.println("=== scoreBrief 内容检查 ===");
        String brief = v.scoreBrief();
        ok("有合计行", brief.contains("合计：A=20") && brief.contains("B=0"));
        ok("有主推指令", brief.contains("主推必须是 A"));

        System.out.println("=== ScoreTableTest PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}