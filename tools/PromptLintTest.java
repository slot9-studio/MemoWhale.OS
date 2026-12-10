import com.ryuulee.memowhale.PromptLint;

/**
 * PromptLint 的离线测试：正控制 + 负控制。
 *
 * 规矩（工作区铁律）：一个只会 PASS 的检查器不算检查器。
 * 所以每条规则都必须有一条"故意喂坏数据，它必须报警"的用例。
 * 另外加两条"假阳性守卫"：该放过的必须放过。
 *
 * 纯 Java，不碰 Android —— 在电脑上直接跑，不用平板。
 */
public class PromptLintTest {

    static int pass = 0, fail = 0;

    public static void main(String[] a) {
        // ---- 正控制：一份真正合格的题 ----
        String good = "帮一个不懂技术的人解决下面这件事。\n"
                + "\n背景：他用的是华为手机，已经试过重启，还是不行。\n"
                + "\n请按这样回答：\n"
                + "① 分几步给，每步说清去哪儿、点哪个按钮\n"
                + "② 不用专业词，非用不可就加括号解释\n"
                + "③ 不确定就说不知道，不要编\n"
                + "④ 最后给一句：如果还不行该找谁\n";
        String raw = "我的华为手机卡，重启过还是不行";

        PromptLint.Result g = PromptLint.check(good, raw);
        eq("P1 good.prompt.ok", g.ok(), true, g.report());
        eq("P1 constraints", g.constraints, 4, "");
        eq("P1 invented empty", g.invented.isEmpty(), true, g.invented.toString());

        // ---- 负控制 ----
        n1_noAudience();
        n2_noAnchor();
        n2b_honestPending();
        n14_gapQuestions();
        n15_realQuestion();
        v3Audience();
        n3_inventBrand();
        n4_inventModel();
        n5_tooManyConstraints();
        n6_multiQuestion();
        n7_multiHint();
        n8_noBan();
        n9_noSteps();
        n10_noEntry();
        n11_tooLong();
        n12_tooShort();
        n13_noRaw();

        // ---- 假阳性守卫 ----
        fp1_brandInRaw();
        fp2_plainEnglish();

        realSample();

        System.out.println("");
        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
        System.out.println("--- \u6837\u4f8b\u62a5\u544a ---");
        System.out.println(PromptLint.check(good.replace("\u4e0d\u61c2\u6280\u672f", "\u7528\u6237"), raw).report());
    }

    // ---------- 负控制 ----------

    static void n1_noAudience() {
        String p = "背景：华为手机，重启过。\n请分几步说，每步点哪儿。\n不用专业词。不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "华为手机");
        must("N1 missing audience", r.missing.toString().contains("受众"), r.missing.toString());
    }

    static void n2_noAnchor() {
        String p = "帮一个不懂技术的人。\n请分几步说，每步点哪儿。\n不用专业词。不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "手机卡");
        must("N2 missing anchor", r.missing.toString().contains("场景锚点"), r.missing.toString());
    }

    static void n3_inventBrand() {
        String p = "帮一个不懂技术的人。背景：红米手机，重启过。\n分几步说，点哪儿。\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "我的手机卡");
        must("N3 invented brand", r.invented.contains("红米"), r.invented.toString());
    }

    static void n4_inventModel() {
        String p = "帮一个不懂技术的人。背景：Mate 60，重启过。\n分几步说，点哪儿。\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "我的手机卡");
        boolean hit = false;
        for (String s : r.invented) if (s.toLowerCase().contains("mate")) hit = true;
        must("N4 invented model", hit, r.invented.toString());
    }

    static void n5_tooManyConstraints() {
        StringBuilder sb = new StringBuilder("帮一个不懂技术的人。背景：华为，重启过。分几步，点哪儿。\n");
        String[] marks = {"\u2460","\u2461","\u2462","\u2463","\u2464","\u2465","\u2466","\u2467","\u2468","\u2469","\u246a"};
        for (int i = 0; i < 11; i++) sb.append(marks[i]).append(" 要求第").append(i + 1).append("条\n");
        sb.append("不用专业词，不确定就说不知道。\n");
        PromptLint.Result r = PromptLint.check(sb.toString(), "华为手机");
        eq("N5 constraint count", r.constraints, 11, "");
        must("N5 warn too many", r.report().contains("11"), r.report());
    }

    static void n6_multiQuestion() {
        String p = "帮一个不懂技术的人。背景：华为，重启过。分几步，点哪儿？还有别的办法吗？\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "华为手机");
        eq("N6 questions", r.questions, 2, "");
        must("N6 warn multi question", r.report().contains("2 个问题"), r.report());
    }

    static void n7_multiHint() {
        String p = "帮一个不懂技术的人。背景：华为，重启过。分几步，点哪儿。顺便说一下怎么省电。\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "华为手机");
        must("N7 multi hint", r.report().contains("顺便"), r.report());
    }

    static void n8_noBan() {
        String p = "帮一个不懂技术的人。背景：华为，重启过。\n请分几步说，每步点哪儿。";
        PromptLint.Result r = PromptLint.check(p, "华为手机");
        must("N8 missing ban", r.missing.toString().contains("禁止项"), r.missing.toString());
    }

    static void n9_noSteps() {
        String p = "帮一个不懂技术的人。背景：华为，重启过。请说清楚点哪儿。\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "华为手机");
        must("N9 missing shape", r.missing.toString().contains("输出形状"), r.missing.toString());
    }

    static void n10_noEntry() {
        String p = "帮一个不懂技术的人。背景：华为，重启过。\n请分几步说清楚流程。\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "华为手机");
        must("N10 missing entry", r.missing.toString().contains("入口"), r.missing.toString());
    }

    static void n11_tooLong() {
        StringBuilder sb = new StringBuilder("帮一个不懂技术的人。背景：华为，重启过。分几步，点哪儿。\n不用专业词，不确定就说不知道。\n");
        for (int i = 0; i < 400; i++) sb.append("补充说明而已");
        PromptLint.Result r = PromptLint.check(sb.toString(), "华为手机");
        must("N11 too long", r.report().contains("\u592a\u957f"), r.report());
    }

    static void n12_tooShort() {
        PromptLint.Result r = PromptLint.check("修一下手机", "手机卡");
        must("N12 too short", r.report().contains("\u592a\u77ed"), r.report());
    }

    static void n13_noRaw() {
        String p = "帮一个不懂技术的人。背景：华为，重启过。分几步，点哪儿。\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, null);
        must("N13 no raw -> warn", r.report().contains("\u6ca1\u6709\u539f\u59cb\u8f93\u5165"), r.report());
    }

    /**
     * N2 的"区分对"：同样没有具体锚点，但它诚实地写了「需要确认：手机型号」。
     * 这一条必须放过 —— 否则检查器会逼优化者去编一个型号，正好是我们最想防的事。
     */
    static void n2b_honestPending() {
        String p = "帮一个不懂技术的人。背景：需要确认：手机型号。分几步，点哪儿。\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "手机卡");
        eq("N2b honest pending -> not missing", r.missing.toString().contains("场景锚点"), false, r.missing.toString());
        eq("N2b anchorPending", r.anchorPending, true, "");
        eq("N2b ok", r.ok(), true, r.report());
        eq("N2b report no nag", r.report().contains("场景锚点"), false, r.report());
    }

    /**
     * 真实样本：直接用工程里现成的 Constraints.buildConsult 生成题，再喂给新体检。
     * 测副本等于没测，所以这里调的是真实源码。
     */
    static void realSample() {
        java.util.List<String> labels = java.util.Arrays.asList("第 1 轮");
        java.util.List<String> texts = java.util.Arrays.asList("我的手机卡，重启过还是不行");
        String p = com.ryuulee.memowhale.Constraints.buildConsult(
                "手机卡", labels, texts, null, null, false, false);
        System.out.println("");
        System.out.println("--- 真实样本：现有 buildConsult 出的题，过新体检 ---");
        System.out.println(">>> " + PromptLint.check(p, texts.get(0)).report().replace("\n", "\n    "));
        System.out.println("--- 样本结束 ---");
    }

    /** 豆姐指出的自相矛盾：5 条「需要确认」写成疑问句 = 5 个问号，会被判"多意图"。 */
    static void n14_gapQuestions() {
        String p = "帮一个不懂技术的人。\n需要确认：手机型号？\n需要确认：系统版本？\n需要确认：之前试过什么？\n"
                + "请分几步说，每步点哪儿。\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "手机卡");
        eq("N14 gap questions not counted", r.questions, 0, "");
        eq("N14 no multi-intent warn", r.report().contains("个问题"), false, r.report());
    }

    /** 区分对：真问题还是要数的，别把这条规则改成一刀切。 */
    static void n15_realQuestion() {
        String p = "帮一个不懂技术的人。\n需要确认：手机型号？\n要不要先备份？\n要不要再试一次？\n"
                + "请分几步说，每步点哪儿。\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "手机卡");
        eq("N15 real questions counted", r.questions, 2, "");
    }

    /** v3 的受众写法是"三条行为假设"，Lint 必须认 —— 否则合规的题被误判（格式漂移） */
    static void v3Audience() {
        String v3 = "【第一块 · 对方是谁】\n"
                + "行为假设：① 从没装过这个 App ② 只会用手机自带的功能 ③ 界面上的英文一个都不认识。\n"
                + "超出这个假设的表述算不合格。\n"
                + "【第二块 · 具体值】\n需要确认：手机型号（影响第 2 步）\n"
                + "【第三块 · 做完的样子】看到「已是最新版本」四个字。\n"
                + "【第四块 · 回答要什么形状】\n分几步给，每步说清去哪儿、点哪个按钮。\n"
                + "不确定就说不知道，别编；别列一堆可能。\n";
        PromptLint.Result r = PromptLint.check(v3, "我的手机卡");
        eq("V3 行为假设算受众", r.missing.toString().contains("受众"), false, r.missing.toString());
        eq("V3 需要确认 → 不罚锚点", r.anchorPending, true, "");
    }

    // ---------- 假阳性守卫 ----------

    static void fp1_brandInRaw() {
        String p = "帮一个不懂技术的人。背景：华为，重启过。分几步，点哪儿。\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "我的华为手机卡");
        eq("FP1 brand in raw -> not invented", r.invented.isEmpty(), true, r.invented.toString());
    }

    static void fp2_plainEnglish() {
        String p = "帮一个不懂技术的人。背景：iPhone，重启过。分几步，点哪儿。\n不用专业词，不确定就说不知道。";
        PromptLint.Result r = PromptLint.check(p, "我的iPhone很卡");
        eq("FP2 iPhone in raw -> not invented", r.invented.isEmpty(), true, r.invented.toString());
    }

    // ---------- 断言 ----------

    static void eq(String name, int got, int want, String extra) {
        if (got == want) { pass++; System.out.println("PASS  " + name + " (= " + got + ")"); }
        else { fail++; System.out.println("FAIL  " + name + " got=" + got + " want=" + want + " " + extra); }
    }

    static void eq(String name, boolean got, boolean want, String extra) {
        if (got == want) { pass++; System.out.println("PASS  " + name); }
        else { fail++; System.out.println("FAIL  " + name + " got=" + got + " want=" + want + " " + extra); }
    }

    static void must(String name, boolean cond, String detail) {
        if (cond) { pass++; System.out.println("PASS  " + name); }
        else { fail++; System.out.println("FAIL  " + name + "  detail=" + detail); }
    }
}
