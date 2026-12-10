package com.ryuulee.memowhale;

import java.util.ArrayList;
import java.util.List;

/**
 * 解析审判者（③）的结构化裁定块。
 *
 * ★ 为什么有它：豆姐 2026-11-08 —— "冻结"不该让模型判断（优化者的天然偏好是零工作量）。
 *   引擎解析这三行，命中就跳过优化者。
 *
 * ★ 失败一律往"不冻结"倒（fail-closed）：任何一项没解析到，canFreeze() 都是 false。
 *
 * ★ 2026-11-08 23:1x 加固（豆姐"能不能跑"审查抓到的接线事故）：
 *   ① 原来的前缀匹配只认「答案A」，而 ③ 的输入区写的是「答案 A（…）」带空格
 *      ⇒ 模型镜像输入 ⇒ 永远 null ⇒ 永远不冻结。现在用 head() 去标记、ls() 去空格。
 *   ② 认 **加粗**、「1. 」编号、「- 」项目符号。
 *   ③ 【共同】改成两组：【共识】=两家都提到的动作（引擎数行），【缺口】=两家都没写。
 *      —— 语义判断留给判官，计数留给引擎（豆姐："在自由文本上数不可枚举的东西"是死路）。
 *
 * 纯 Java，不引 Android —— 可离线编译测试（tools/MeetingCoreTest.java）。
 */
public final class JudgeVerdict {

    // ---------------------------------------------------------------- 打分表
    /**
     * 2026-11-17 用户定的：**主推必须可复算，不许是"审判者这次觉得"**。
     *
     * 背景：同题四场实测，主推在 doubao / yuanbao 之间来回跳（run3 doubao、run4 yuanbao），
     * 字数差 37%。用户是照着做的人，"两次给两套主推"比"结论短一点"严重得多。
     *
     * 做法：五个**固定维度**、**固定权重**（权重写在我们这边，不由模型给），
     * 审判者只对每家打 0–2 分；引擎算总分，主推 = 分数高的那家。
     * ⇒ 结论里那张打分表用户能看、我们能复算，不稳的时候能指着它说哪里不对。
     */
    public static final String[] DIMENSIONS = {
            "可执行性", "器材与价格", "成功判据", "止损退路", "安全性"
    };
    /** 与 {@link #DIMENSIONS} 一一对应。加起来 10 分。 */
    public static final int[] WEIGHTS = { 3, 2, 2, 2, 1 };

    /** A/B 各自的维度分（0–2）；没解析出来时 {@link #hasScores} 为 false。 */
    public final int[] scoreA = new int[DIMENSIONS.length];
    public final int[] scoreB = new int[DIMENSIONS.length];
    public boolean hasScores = false;

    public int totalA() { return total(scoreA); }
    public int totalB() { return total(scoreB); }

    private int total(int[] s) {
        int sum = 0;
        for (int i = 0; i < s.length; i++) sum += s[i] * WEIGHTS[i];
        return sum;
    }

    /**
     * @return "A" / "B" / "tie"；没有打分表时返回 null（**不许假装有结论**）。
     */
    public String preferred() {
        if (!hasScores) return null;
        int a = totalA(), b = totalB();
        if (a > b) return "A";
        if (b > a) return "B";
        return "tie";
    }

    /**
     * 计分表的 **markdown 版本**，由引擎直接拼进结论末尾（用户 2026-11-21：计分表也做成表格）。
     * 以前是让模型"原样抄"——实测它会抄成一行流水账、还插错位置。引擎自己做，稳定。
     */
    public String markdownTable() {
        if (!hasScores) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("| 维度（权重） | A | B |\n|---|---|---|\n");
        for (int i = 0; i < DIMENSIONS.length; i++) {
            sb.append("| ").append(DIMENSIONS[i]).append("（").append(WEIGHTS[i]).append("） | ")
              .append(scoreA[i]).append(" | ").append(scoreB[i]).append(" |\n");
        }
        sb.append("| **合计**（满分 20） | **").append(totalA()).append("** | **")
          .append(totalB()).append("** |");
        return sb.toString();
    }

    /** 给「写结论」那一步的一段话：分数 + 谁该当主推。没分就明说没分。 */
    public String scoreBrief() {
        if (!hasScores) {
            return "（这场没有打出分数表 —— 主推按你自己读完两份答案后的判断给，并在 ④ 里写明"
                    + "「本次没有打分表，主推未经评分核对」。）";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("【引擎算出来的分数 · 不是你说的，是你打的分乘固定权重】\n");
        for (int i = 0; i < DIMENSIONS.length; i++) {
            sb.append("  ").append(DIMENSIONS[i]).append("（权重 ").append(WEIGHTS[i]).append("）")
              .append("  A=").append(scoreA[i]).append("  B=").append(scoreB[i]).append('\n');
        }
        sb.append("  合计：A=").append(totalA()).append("  B=").append(totalB()).append("（满分 20）\n");
        String p = preferred();
        if ("A".equals(p)) sb.append("  ⇒ 主推必须是 A 的方案。");
        else if ("B".equals(p)) sb.append("  ⇒ 主推必须是 B 的方案。");
        else sb.append("  ⇒ 两家同分：这时才允许并列，写成「A 版适合…／B 版适合…」，"
                + "并明说「两家分数相同，我按更省钱的那条做默认」。");
        return sb.toString();
    }

    /** null = 没解析到（等价于"不通过"） */
    public Boolean questionClear;
    public String gapsUncovered = "";
    public Boolean answerAOk;
    public Boolean answerBOk;
    public Boolean sameQuestion;
    /**
     * 用户要不要补一句关键信息（型号、系统版本、愿不愿备份…）。
     * null = 没解析到 ⇒ 当作「不需要」。
     * ⚠️ 这里和 canFreeze 的 fail-closed 方向**相反**：解析失败时宁可少问一次，
     *    也不能把会议卡在"等用户填"，那样用户什么都没填就一直停着。
     */
    public Boolean needInfo;
    /** 审判者要问用户的 1～2 个问题（问法已经是普通人能懂的） */
    public final List<String> askUser = new ArrayList<>();

    public final List<String> fatalA = new ArrayList<>();
    public final List<String> fatalB = new ArrayList<>();
    /** 【共识】两家都提到的动作 —— 每条算 1 个共识动作 */
    public final List<String> agreed = new ArrayList<>();
    /** 【缺口】两家都没写 —— 改题时优先级最高 */
    public final List<String> gaps = new ArrayList<>();
    /** 【反驳】裁回答者的"不认同" */
    public final List<String> rebuttals = new ArrayList<>();

    public String raw = "";

    /** 三件都明确成立才能冻结。任何一项 null/false 都不行。 */
    public boolean canFreeze() {
        return Boolean.TRUE.equals(questionClear)
                && Boolean.TRUE.equals(answerAOk)
                && Boolean.TRUE.equals(answerBOk);
    }

    /** 诊断用：解释为什么 canFreeze() 为 false（方便测试与日志定位，不靠猜）。 */
    public String freezeFailureReason() {
        if (canFreeze()) return "ok";
        StringBuilder sb = new StringBuilder();
        if (!Boolean.TRUE.equals(questionClear)) sb.append("questionClear=").append(questionClear);
        if (!Boolean.TRUE.equals(answerAOk)) {
            if (sb.length() > 0) sb.append(", ");
            sb.append("answerAOk=").append(answerAOk);
        }
        if (!Boolean.TRUE.equals(answerBOk)) {
            if (sb.length() > 0) sb.append(", ");
            sb.append("answerBOk=").append(answerBOk);
        }
        return sb.toString();
    }

    /** 只有明确写「是」才算需要补充。 */
    public boolean needsInfo() { return Boolean.TRUE.equals(needInfo); }

    /** 去掉「无」这种占位，拿到真正要问用户的问题。 */
    public List<String> questions() {
        List<String> out = new ArrayList<>();
        for (String s : askUser) {
            if (s == null) continue;
            String t = s.trim();
            if (t.isEmpty() || t.equals("无") || t.equals("没有")) continue;
            out.add(t);
        }
        return out;
    }

    /** 共识动作数 = 【共识】的行数（引擎只数行，不猜语义） */
    public int agreedCount() { return countNonEmpty(agreed); }

    public int gapCount() { return countNonEmpty(gaps); }

    public int fatalCount() {
        return countNonEmpty(fatalA) + countNonEmpty(fatalB);
    }

    /** 改题优先级：缺口（两家都没写）> A 的致命 > B 的致命 */
    public List<String> priorityForRewrite() {
        List<String> out = new ArrayList<>();
        for (String s : gaps) if (!s.trim().isEmpty()) out.add("【缺口】" + s);
        for (String s : fatalA) if (!s.trim().isEmpty()) out.add("【A】" + s);
        for (String s : fatalB) if (!s.trim().isEmpty()) out.add("【B】" + s);
        return out;
    }

    // ---------- 解析 ----------

    public static JudgeVerdict parse(String text) {
        JudgeVerdict v = new JudgeVerdict();
        if (text == null) return v;
        v.raw = text;

        List<String> bucket = null;
        for (String rawLine : text.split("\n")) {
            String h = head(rawLine);
            if (h.isEmpty()) continue;
            String l = squeeze(h);

            if (l.startsWith("【A】")) { bucket = v.fatalA; bucket.add(after(h, "【A】")); continue; }
            if (l.startsWith("【B】")) { bucket = v.fatalB; bucket.add(after(h, "【B】")); continue; }
            if (l.startsWith("【共识】") || l.startsWith("【两家一致】")) {
                bucket = v.agreed; bucket.add(after(h, l.startsWith("【共识】") ? "【共识】" : "【两家一致】")); continue;
            }
            if (l.startsWith("【缺口】") || l.startsWith("【两家都没覆盖】")) {
                bucket = v.gaps; bucket.add(after(h, l.startsWith("【缺口】") ? "【缺口】" : "【两家都没覆盖】")); continue;
            }
            if (l.startsWith("【反驳】")) { bucket = v.rebuttals; bucket.add(after(h, "【反驳】")); continue; }
            if (l.startsWith("【")) { bucket = null; continue; }   // 其它块（如【空转】）忽略

            if (l.startsWith("问题定义")) {
                String val = valueOf(h);
                // ★ 必须先判「不清楚」——否则「清楚」会把它也匹配上
                v.questionClear = val.contains("不清楚") ? Boolean.FALSE
                        : (val.contains("清楚") ? Boolean.TRUE : null);
                int gi = val.indexOf("未覆盖缺口");
                if (gi >= 0) {
                    v.gapsUncovered = val.substring(gi + "未覆盖缺口".length()).replaceFirst("^[：:\\s]+", "").trim();
                }
                bucket = null;
                continue;
            }
            if (l.startsWith("答案A")) { v.answerAOk = judgeAnswer(valueOf(h)); bucket = null; continue; }
            if (l.startsWith("答案B")) { v.answerBOk = judgeAnswer(valueOf(h)); bucket = null; continue; }
            if (l.startsWith("需要补充信息")) {
                String val = valueOf(h);
                // 先判「否」——「不需要补充信息」里也有「是」字的歧义没有，但「否」必须先判
                v.needInfo = val.contains("否") ? Boolean.FALSE
                        : (val.contains("是") ? Boolean.TRUE : null);
                bucket = null;
                continue;
            }
            if (l.startsWith("要问用户")) {
                bucket = v.askUser;
                addAsked(v.askUser, after(h, "要问用户"));
                continue;
            }
            if (l.startsWith("两答是否")) {
                String val = valueOf(h);
                v.sameQuestion = val.contains("否") ? Boolean.FALSE
                        : (val.contains("是") ? Boolean.TRUE : null);
                bucket = null;
                continue;
            }

            if (bucket != null) bucket.add(h);
        }
        readScores(v, text);
        return v;
    }

    /**
     * 读「【打分】可执行性 A=2 B=1」这种行。
     *
     * 五条**全部**读到才算 {@code hasScores}：缺一条就当没有打分表。
     * 理由：半张表算出来的总分是错的，比没有更糟——它会让人以为主推可复算。
     */
    private static void readScores(JudgeVerdict v, String text) {
        int got = 0;
        for (int i = 0; i < DIMENSIONS.length; i++) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                    "【打分】\\s*" + java.util.regex.Pattern.quote(DIMENSIONS[i])
                    + "\\s*A\\s*[=＝]\\s*([0-2])\\s*B\\s*[=＝]\\s*([0-2])").matcher(text);
            if (m.find()) {
                v.scoreA[i] = Integer.parseInt(m.group(1));
                v.scoreB[i] = Integer.parseInt(m.group(2));
                got++;
            }
        }
        v.hasScores = got == DIMENSIONS.length;
    }

    /** 判「答案A：通过 / 有致命问题」——排除「无致命/没有致命」的否定式，再判致命 */
    private static Boolean judgeAnswer(String val) {
        if (val == null) return null;
        boolean negatedFatal = val.contains("无致命") || val.contains("没有致命") || val.contains("不存在致命");
        if (val.contains("不通过") || (!negatedFatal && val.contains("致命"))) return Boolean.FALSE;
        if (val.contains("通过")) return Boolean.TRUE;
        return null;
    }

    /** 去掉 markdown 标记与列表编号，保留正文（含内部空格） */
    static String head(String line) {
        String s = line == null ? "" : line.trim();
        s = s.replaceFirst("^#{1,6}\\s*", "");          // ### 标题
        s = s.replaceFirst("^>\\s*", "");               // > 引用
        s = s.replaceFirst("^[-*+•·]\\s+", "");         // - 项目符号
        s = s.replaceFirst("^\\d{1,2}\\s*[.、)．]\\s*", ""); // 1. 编号
        s = s.replace("*", "");                         // **加粗**
        return s.trim();
    }

    /** 标签匹配用：去空格，避免「答案 A」和「答案A」对不上 */
    static String squeeze(String s) {
        return s.replace(" ", "").replace("\u3000", "").replace("\t", "");
    }

    private static String after(String h, String marker) {
        int i = h.indexOf(marker);
        String s = i >= 0 ? h.substring(i + marker.length()) : h;
        return s.replaceFirst("^[：:\\s]+", "").trim();
    }

    private static String valueOf(String h) {
        int c = h.indexOf('：');
        int e = h.indexOf(':');
        int i = c >= 0 ? c : e;
        return i >= 0 ? h.substring(i + 1).trim() : h;
    }

    /** 「要问用户：1. … 2. …」拆成条；写「无」就一条都不留。 */
    /**
     * 编号切分。★ 2026-11-14 修：原来是 split("\\s*\\d{1,2}\\s*[.、)．]\\s*")，
     * 会把 **"2.4G"** 这类小数切开 —— 路由器那场真实发生：
     * 「…改连 2.4G 这步…」被切成「…改连 」+「G 这步…」两个"问题"。
     * 现在要求：编号**前面是行首/空白/分号**，**后面必须跟空白**。
     * 这样 "2.4G"（点后紧跟数字）不会命中，"1. 问题" 照样命中。
     */
    private static final java.util.regex.Pattern ASK_NUM =
            java.util.regex.Pattern.compile("(^|[\\s；;。？！!?：:])(\\d{1,2})\\s*[.、)．]\\s+");

    private static void addAsked(List<String> out, String val) {
        if (val == null) return;
        String s = val.trim();
        if (s.isEmpty() || s.equals("无") || s.equals("没有")) return;
        java.util.regex.Matcher m = ASK_NUM.matcher(s);
        int last = 0;
        boolean sawNum = false;
        while (m.find()) {
            if (sawNum) {
                String part = s.substring(last, m.start()).trim();
                if (!part.isEmpty()) out.add(part);
            } else {
                String head = s.substring(0, m.start()).trim();   // 编号前的引言
                if (!head.isEmpty() && !head.equals("无") && !head.equals("没有")) out.add(head);
            }
            sawNum = true;
            last = m.end();
        }
        String tail = s.substring(last).trim();
        if (!tail.isEmpty() && !tail.equals("无") && !tail.equals("没有")) out.add(tail);
    }

    private static int countNonEmpty(List<String> l) {
        int n = 0;
        for (String s : l) if (s != null && !s.trim().isEmpty()) n++;
        return n;
    }

    @Override public String toString() {
        return "clear=" + questionClear + " A=" + answerAOk + " B=" + answerBOk
                + " 同一问题=" + sameQuestion
                + " [共识=" + agreed.size() + " 缺口=" + gaps.size()
                + " A=" + fatalA.size() + " B=" + fatalB.size() + "]"
                + " canFreeze=" + canFreeze();
    }
}
