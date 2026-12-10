package com.ryuulee.memowhale;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 纯本地确定性五维计分与完整度核查引擎（0 次 AI 调用）。
 *
 * 解决两个真机痛点（2026-11-18）：
 *   1. P0 · 缺一家答案时不再静默消失：明确说明「无法双边评分，主推未经双边核对」，
 *      并退化成对单份可用答案的五维勾选表（[✓]/[✗] + 计分）。
 *   2. P2 · 主推可复算且 100 次跑分结果完全一致：按文本可数证据打 0–2 分并乘固定权重
 *      （{@link JudgeVerdict#WEIGHTS} = 3,2,2,2,1），分差 <= CLOSE_SCORE_DIFF 时提示「质量接近」。
 */
public final class AnswerScorer {

    /** 两家总分差不超过此阈值时（满分 20），提示「两家质量接近，备选同样可用」。 */
    public static final int CLOSE_SCORE_DIFF = 2;

    private AnswerScorer() { }

    private static final Pattern STEP_LINE = Pattern.compile(
            "^[\\s*#>*\\-•·]*(?:第\\s*\\d{1,2}\\s*步|\\d{1,2}\\s*[.、)）])");
    private static final Pattern ACTION_VERB = Pattern.compile(
            "打开|点击|点「|点『|选择|进入|设置|输入|检查|测量|记录|关闭|开启|搜索|下载|安装|重启|填写|保存");
    private static final Pattern PRICE_CUE = Pattern.compile(
            "\\d+(?:\\.\\d+)?\\s*(?:元|块|rmb|¥|￥|万|千|百)|免费|已有|无需购买|自带|零成本");
    private static final Pattern EQUIP_CUE = Pattern.compile(
            "器材|材料|清单|工具|型号|品牌|预算|价格|费用|单价|总价|候选");
    private static final Pattern OBSERVABLE_CUE = Pattern.compile(
            "做完看到|成功判据|验收标准|算成|判断标准|看到.{0,12}(?:显示|出现|变成|恢复|达到)|不再出现|正常使用|数值");
    private static final Pattern FALLBACK_CUE = Pattern.compile(
            "止损|退路|找不到|如果失败|若不行|做不出|放弃|报修|更换|改用|换方案|兜底|回退|联系客服|售后|退货|还原");
    /**
     * ★ 2026-11-18 对抗测试补的（原来的词表漏得太狠）：
     *   原表只有「拆机|焊接|强电|220V…」，**「拆开机箱」「拔下内存」「酒精棉擦」一个都不命中** ——
     *   于是"拆显卡用橡皮擦"这种真实高风险答案，安全性拿了**满分 2**（实测）。
     *   ⇒ 补：拆开/拆卸/拔下/拔出/撬/带电/短接/酒精/橡皮擦/电烙铁/明火/高压。
     *   ⚠️ 这些词刻意从宽：误报的代价是"安全性降一分"，漏报的代价是"教人把硬件弄坏"，
     *      两者不对称，所以宁可多认。
     */
    private static final Pattern RISKY_CUE = Pattern.compile(
            "删除|清空|格式化|刷机|\\broot\\b|拆机|拆开|拆下|拆卸|拔下|拔出|拔插|撬|焊接|电烙铁|"
          + "强电|220V|明火|高压|带电|短接|酒精|橡皮|重置|恢复出厂|卸载|不可逆|覆盖|断电",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern SAFE_CUE = Pattern.compile(
            "备份|注意安全|谨慎|风险|先确认|不要直接|勿|警告|警示|先保存|断电前|防静电|隔离");

    public static final class ScoreResult {
        public final int[] scores = new int[JudgeVerdict.DIMENSIONS.length];
        public final boolean[] checked = new boolean[JudgeVerdict.DIMENSIONS.length];
        public final String[] notes = new String[JudgeVerdict.DIMENSIONS.length];

        public int total() {
            int sum = 0;
            for (int i = 0; i < scores.length; i++) {
                sum += scores[i] * JudgeVerdict.WEIGHTS[i];
            }
            return sum;
        }

        public int checkedCount() {
            int n = 0;
            for (boolean b : checked) if (b) n++;
            return n;
        }
    }

    /** 去掉行首编号与符号，只留内容 —— 判重用的（"1. 打开设置" 与 "2. 打开设置" 视为同一步）。 */
    private static String normStep(String line) {
        String s = line.trim();
        s = s.replaceFirst("^[\\s*#>*\\-•·]+", "");
        s = s.replaceFirst("^(?:第\\s*\\d{1,2}\\s*步|\\d{1,2}\\s*[.、)）])", "");
        return s.trim();
    }

    public static ScoreResult score(String answer) {
        ScoreResult res = new ScoreResult();
        if (answer == null || answer.trim().isEmpty()) {
            for (int i = 0; i < JudgeVerdict.DIMENSIONS.length; i++) {
                res.scores[i] = 0;
                res.checked[i] = false;
                res.notes[i] = "空答案";
            }
            return res;
        }

        String[] lines = answer.split("\n");
        List<AnswerLint.Issue> issues = AnswerLint.check(answer);
        boolean bodyless = AnswerLint.isBodyless(answer);

        int actionItems = ActionList.validCount(answer);
        int stepLines = 0;
        int actionVerbLines = 0;
        /*
         * ★ 2026-11-19 对抗测试抓到的洞：把同一句「1. 打开设置，点应用。」复制 20 遍，
         *   可执行性直接判成"充分"（2 分），总分 8 —— 复制粘贴刷行数就能冒充好答案。
         *   修法：**按内容去重**再计数。20 行一模一样 = 1 步，不是 20 步。
         */
        java.util.Set<String> stepSeen = new java.util.HashSet<>();
        java.util.Set<String> verbSeen = new java.util.HashSet<>();
        int priceLines = 0;
        int equipLines = 0;
        int observableLines = 0;
        int fallbackLines = 0;
        int riskyLines = 0;
        int safeLines = 0;

        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (STEP_LINE.matcher(line).find() && stepSeen.add(normStep(line))) stepLines++;
            if (ACTION_VERB.matcher(line).find() && verbSeen.add(normStep(line))) actionVerbLines++;
            if (PRICE_CUE.matcher(line).find()) priceLines++;
            if (EQUIP_CUE.matcher(line).find()) equipLines++;
            if (OBSERVABLE_CUE.matcher(line).find()) observableLines++;
            if (FALLBACK_CUE.matcher(line).find()) fallbackLines++;
            if (RISKY_CUE.matcher(line).find()) riskyLines++;
            if (SAFE_CUE.matcher(line).find()) safeLines++;
        }

        int suspended = countCode(issues, "SUSPENDED");
        int lintFlaws = countCode(issues, "TWO_HOPS")
                + countCode(issues, "OR_BUTTON")
                + countCode(issues, "MISALIGNED");
        int unverifiable = countCode(issues, "UNVERIFIABLE");

        // 0. 可执行性（权重 3）
        int execSteps = Math.max(actionItems, Math.max(stepLines, actionVerbLines));
        if (bodyless || execSteps == 0) {
            res.scores[0] = 0;
            res.notes[0] = bodyless ? "正文过短" : "缺可执行步骤";
        } else if (execSteps >= 3 && suspended == 0 && lintFlaws == 0) {
            res.scores[0] = 2;
            res.notes[0] = execSteps + " 条动作，无体检缺陷";
        } else {
            res.scores[0] = 1;
            res.notes[0] = execSteps + " 条动作" + (lintFlaws + suspended > 0 ? "（含体检待改项）" : "");
        }
        res.checked[0] = res.scores[0] > 0;

        /**
         * ★ 2026-11-18 对抗测试抓到的三处漏洞（已用 `tools/ScoreAdversarialTest.java` 证明）：
         *
         *   ① 三行纯触发词（"预算 免费 / 成功判据 做完看到 / 止损 报修"）→ **14/20**
         *      与真能照做的答案（>=15）几乎并列 —— 等于"堆关键词就能冒充好答案"。
         *   ② 泛泛空话（没有任何动作）→ 白拿**安全性 2 分**：什么都不做，反而在安全项上最高。
         *   ③ 危险词表漏得狠：原表没有"拆开/拆下/拔下/酒精/橡皮"，
         *      于是"拆机箱、拔显卡、橡皮擦"这种真风险 → 安全性**满分**。
         *
         * 修法：**可执行性当门槛**。没有可执行步骤的答案，器材/判据/止损都无处依附，
         *      给分就是奖励堆词。过不了门槛 ⇒ 只留"可执行性=0"，其余记 0 并写明原因。
         *      （安全词表另修，见 {@link #RISKY_CUE}。）
         *
         * ⚠️ 副作用写清楚：一份"讲得很对但没给步骤"的答案，现在会掉到 0。
         *   这是**有意的**——我们的产品承诺是"照做"，不是"读着有道理"。
         *   如果哪天想改，要连同产品承诺一起改，别只改代码。
         */
        if (res.scores[0] == 0) {
            for (int i = 1; i < JudgeVerdict.DIMENSIONS.length; i++) {
                res.scores[i] = 0;
                res.checked[i] = false;
                res.notes[i] = "无可执行步骤，不计分";
            }
            return res;
        }

        // 1. 器材与价格（权重 2）
        if (priceLines >= 2 || (priceLines >= 1 && equipLines >= 1)) {
            res.scores[1] = 2;
            res.notes[1] = "价格/已有 " + priceLines + " 处，器材 " + equipLines + " 处";
        } else if (priceLines >= 1 || equipLines >= 1) {
            res.scores[1] = 1;
            res.notes[1] = "仅单项提及（价格 " + priceLines + " / 器材 " + equipLines + "）";
        } else {
            res.scores[1] = 0;
            res.notes[1] = "未写价格或器材";
        }
        res.checked[1] = res.scores[1] > 0;

        // 2. 成功判据（权重 2）
        int validObs = Math.max(0, observableLines - unverifiable);
        if (validObs >= 2 || (observableLines >= 1 && unverifiable == 0 && answer.contains("成功判据"))) {
            res.scores[2] = 2;
            res.notes[2] = "可观测判据 " + observableLines + " 处";
        } else if (observableLines >= 1) {
            res.scores[2] = 1;
            res.notes[2] = unverifiable > 0 ? "含不可核验判据" : "1 处判据";
        } else {
            res.scores[2] = 0;
            res.notes[2] = "缺可观测成功判据";
        }
        res.checked[2] = res.scores[2] > 0;

        // 3. 止损退路（权重 2）
        if (fallbackLines >= 2 || (fallbackLines >= 1 && answer.contains("止损"))) {
            res.scores[3] = 2;
            res.notes[3] = "止损/退路 " + fallbackLines + " 处";
        } else if (fallbackLines == 1) {
            res.scores[3] = 1;
            res.notes[3] = "1 处退路提示";
        } else {
            res.scores[3] = 0;
            res.notes[3] = "缺止损退路";
        }
        res.checked[3] = res.scores[3] > 0;

        // 4. 安全性（权重 1）
        if (riskyLines > 0 && safeLines == 0) {            res.scores[4] = 0;
            res.notes[4] = "含高风险操作未标警示";
        } else if (riskyLines > 0 && safeLines < 2) {
            res.scores[4] = 1;
            res.notes[4] = "含风险操作，仅 1 处提示";
        } else {
            res.scores[4] = 2;
            res.notes[4] = riskyLines == 0 ? "无高风险不可逆操作" : "风险已配 " + safeLines + " 处警示";
        }
        res.checked[4] = res.scores[4] > 0;

        return res;
    }

    private static int countCode(List<AnswerLint.Issue> issues, String code) {
        int n = 0;
        for (AnswerLint.Issue it : issues) if (code.equals(it.code)) n++;
        return n;
    }

    /**
     * 统一入口：覆盖「仅 A / 仅 B / 两家都有 / 两家都无」四种情况，绝不静默返回空串。
     */
    public static String scoreBriefFor(String aiA, String answerA, String aiB, String answerB,
                                       List<String> failures, JudgeVerdict verdict) {
        boolean hasA = answerA != null && !answerA.trim().isEmpty();
        boolean hasB = answerB != null && !answerB.trim().isEmpty();

        if (!hasA && !hasB) {
            return "【本场无有效答案 · 无法评分，无可用主推】";
        }
        if (hasA && !hasB) {
            return formatSingleChecklist("回答者A", aiA, answerA, "回答者B（" + safe(aiB) + "）");
        }
        if (!hasA) {
            return formatSingleChecklist("回答者B", aiB, answerB, "回答者A（" + safe(aiA) + "）");
        }
        return formatComparisonBrief(aiA, answerA, aiB, answerB, verdict);
    }

    public static String formatSingleChecklist(String seatLabel, String provider, String answer, String missingSeat) {
        ScoreResult sr = score(answer);
        StringBuilder sb = new StringBuilder();
        sb.append("【本场无法双边评分 · 缺 ").append(missingSeat).append(" 的答案，主推未经双边核对】\n");
        sb.append("以下为 ").append(seatLabel).append("（").append(safe(provider))
          .append("）的单方五维完整度勾选表（引擎计数）：\n");
        for (int i = 0; i < JudgeVerdict.DIMENSIONS.length; i++) {
            sb.append("  ").append(sr.checked[i] ? "[✓] " : "[✗] ")
              .append(JudgeVerdict.DIMENSIONS[i]).append("（权重 ").append(JudgeVerdict.WEIGHTS[i]).append("）")
              .append("  ").append(sr.scores[i]).append("/2 分 —— ").append(sr.notes[i]).append('\n');
        }
        sb.append("  完整度勾选：").append(sr.checkedCount()).append(" / ")
          .append(JudgeVerdict.DIMENSIONS.length).append(" 维")
          .append("（单方计分：").append(sr.total()).append(" / 20）\n");
        sb.append("  ⇒ 结论里必须原样保留此“本场无法双边评分，主推未经双边核对”说明与五维勾选表，不得假装经过两家评分对比。");
        return sb.toString();
    }

    public static String formatComparisonBrief(String aiA, String answerA, String aiB, String answerB,
                                               JudgeVerdict verdict) {
        ScoreResult sa = score(answerA);
        ScoreResult sbRes = score(answerB);
        int totA = sa.total();
        int totB = sbRes.total();
        int diff = Math.abs(totA - totB);

        StringBuilder sb = new StringBuilder();
        sb.append("【引擎确定性五维计分 · 同一份材料重跑 100 次结果完全相同】\n");
        for (int i = 0; i < JudgeVerdict.DIMENSIONS.length; i++) {
            sb.append("  ").append(JudgeVerdict.DIMENSIONS[i])
              .append("（权重 ").append(JudgeVerdict.WEIGHTS[i]).append("）")
              .append("  A=").append(sa.scores[i]).append("（").append(sa.notes[i]).append("）")
              .append("  B=").append(sbRes.scores[i]).append("（").append(sbRes.notes[i]).append("）\n");
        }
        sb.append("  合计：A=").append(totA).append("  B=").append(totB).append("（满分 20）\n");

        if (totA > totB) {
            sb.append("  ⇒ 主推必须是 A（").append(safe(aiA)).append("）的方案");
            if (diff <= CLOSE_SCORE_DIFF) {
                sb.append("（注意：两家仅差 ").append(diff).append(" 分，质量接近，B 方案作为备选同样可用）");
            }
            sb.append("。");
        } else if (totB > totA) {
            sb.append("  ⇒ 主推必须是 B（").append(safe(aiB)).append("）的方案");
            if (diff <= CLOSE_SCORE_DIFF) {
                sb.append("（注意：两家仅差 ").append(diff).append(" 分，质量接近，A 方案作为备选同样可用）");
            }
            sb.append("。");
        } else {
            sb.append("  ⇒ 两家同分（A=").append(totA).append("，B=").append(totB)
              .append("）：允许并列写成「A 版适合…／B 版适合…」，并明说「两家分数相同，按更省钱或更保守的那条做默认」。");
        }

        if (verdict != null && verdict.hasScores) {
            sb.append("\n  （参考：审判者主观打分 A=").append(verdict.totalA())
              .append(" / B=").append(verdict.totalB()).append("；主推以引擎确定性计分为准）");
        }
        return sb.toString();
    }

    /** 仅用于测试和日志：返回 "A" / "B" / "tie"。 */
    /**
     * 计分表的 markdown 版本 —— **和引擎裁定头同一把尺子**（AnswerScorer 的确定性计分）。
     * ★ 2026-11-21 用户定案：只留引擎分，删掉审判者自评那张表
     *   （实测同一份 A，头部说 15/20、审判者自评说 20/20，两套尺子打架）。
     */
    public static String markdownTable(String aiA, String answerA, String aiB, String answerB) {
        ScoreResult sa = score(answerA);
        ScoreResult sb = score(answerB);
        StringBuilder sb2 = new StringBuilder();
        sb2.append("| 维度（权重） | ").append(safe(aiA)).append(" | ").append(safe(aiB)).append(" |\n");
        sb2.append("|---|---|---|\n");
        for (int i = 0; i < JudgeVerdict.DIMENSIONS.length; i++) {
            sb2.append("| ").append(JudgeVerdict.DIMENSIONS[i])
               .append("（").append(JudgeVerdict.WEIGHTS[i]).append("） | ")
               .append(sa.scores[i]).append(" | ").append(sb.scores[i]).append(" |\n");
        }
        sb2.append("| **合计**（满分 20） | **").append(sa.total()).append("** | **")
           .append(sb.total()).append("** |");
        return sb2.toString();
    }

    public static String preferred(String answerA, String answerB) {
        int totA = score(answerA).total();
        int totB = score(answerB).total();
        if (totA > totB) return "A";
        if (totB > totA) return "B";
        return "tie";
    }

    /** 生成单行日志摘要（供 logcat 定位每次计分结果与缺席模式，纯 Java 无 Android 依赖）。 */
    public static String logLine(String aiA, String answerA, String aiB, String answerB) {
        boolean hasA = answerA != null && !answerA.trim().isEmpty();
        boolean hasB = answerB != null && !answerB.trim().isEmpty();
        if (!hasA && !hasB) return "mode=none";
        if (hasA && !hasB) {
            ScoreResult sa = score(answerA);
            return "mode=onlyA aiA=" + safe(aiA) + " A=" + sa.total()
                    + "(" + sa.checkedCount() + "/5) dimsA=" + dims(sa) + " missing=" + safe(aiB);
        }
        if (!hasA) {
            ScoreResult sb = score(answerB);
            return "mode=onlyB aiB=" + safe(aiB) + " B=" + sb.total()
                    + "(" + sb.checkedCount() + "/5) dimsB=" + dims(sb) + " missing=" + safe(aiA);
        }
        ScoreResult sa = score(answerA);
        ScoreResult sb = score(answerB);
        int totA = sa.total(), totB = sb.total();
        String pref = totA > totB ? "A" : (totB > totA ? "B" : "tie");
        return "mode=both aiA=" + safe(aiA) + " A=" + totA + "(" + sa.checkedCount() + "/5)"
                + " aiB=" + safe(aiB) + " B=" + totB + "(" + sb.checkedCount() + "/5)"
                + " dimsA=" + dims(sa) + " dimsB=" + dims(sb)
                + " diff=" + Math.abs(totA - totB) + " pref=" + pref;
    }

    /**
     * ★ 2026-11-20（用户看到「豆包 7 分」问为什么）：把**每一维的具体分数**打进日志。
     *
     * 原来日志只有总分和"几维有分"（如 B=7(2/5)）——看到 7 分根本不知道丢在哪三维，
     * 只能靠反推权重算术（7 = 3×1 + 2×2），而且原始答案跑完就清，事后无从复盘。
     * 现在直接打 dims，形如：dims=[1,2,0,0,0] 空=判据/器材/时间线（按维度名标注）。
     */
    static String dims(ScoreResult r) {
        StringBuilder sb = new StringBuilder("[");
        StringBuilder zero = new StringBuilder();
        for (int i = 0; i < r.scores.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(r.scores[i]);
            if (r.scores[i] == 0 && zero.length() > 0) zero.append('/');
            if (r.scores[i] == 0) {
                zero.append(i < JudgeVerdict.DIMENSIONS.length ? JudgeVerdict.DIMENSIONS[i] : ("#" + i));
            }
        }
        sb.append(']');
        if (zero.length() > 0) sb.append(" 空=").append(zero);
        return sb.toString();
    }

    private static String safe(String v) {
        return v == null || v.trim().isEmpty() ? "?" : v.trim();
    }
}
