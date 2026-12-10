package com.ryuulee.memowhale;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 答案体检：纯本地规则，**0 次 AI 调用**。
 *
 * 为什么需要它（2026-11-12 实测）：同一份材料让同一个审判者（GLM 直连思考档）连判四次，
 * A 侧四次一致，B 侧是 **2:2 摇摆** —— 那一条恰好是"边缘项"（B 第 4 步没给搜索退路）。
 * 也就是说：**审判者对边缘项会掷硬币**，结论一半取决于运气。
 *
 * 结论：边缘项不能交给模型，要做成机械判据。这个类就是那些判据。
 * 它认的四件事，每件都能在文本里直接看出来：
 *   ① 悬置步骤：写着"暂时先不操作""等上面信息给到再做" —— 那不是步骤，是占位
 *   ② 一步两跳：一步里用"再/然后/接着"接了第二个动作（题面明令：每步只一个要点的按钮）
 *   ③ 并列按钮名：两个名字用"或"并列，用户得自己挑一个
 *   ④ 事后不可核验：「做完看到：保持当前页面不动」——"不动"不是能念出来的数字
 *   ⑤ 条数不对齐：编号步骤 N 步，动作清单却只有 M 条
 *
 * 和 {@link PromptLint} 一样：纯 Java、不引 Android，能在电脑上直接 javac + 跑测试。
 */
public final class AnswerLint {

    private AnswerLint() { }

    /** 一条问题。code 是稳定的机器标识，detail 是给人看的。 */
    public static final class Issue {
        public final String code;
        public final String where;
        public final String detail;

        Issue(String code, String where, String detail) {
            this.code = code;
            this.where = where;
            this.detail = detail;
        }

        @Override public String toString() {
            return where + " " + detail;
        }
    }

    // ---------- 结构 ----------

    /**
     * 一个编号步骤。⚠️ 2026-11-12 实测踩坑：原来只认行首 `1.`，
     * 而 GLM 写的是 markdown 加粗的 `**第 1 步**` ⇒ 整份答案根本没被检查，
     * 报出"0 处问题"这种**假干净**。现在允许前面有 markdown 标记。
     */
    private static final Pattern STEP_HEAD = Pattern.compile(
            "^[\\s*#>*\\-•·]*(?:第\\s*(\\d{1,2})\\s*步|(\\d{1,2})\\s*[.、)）]|[•·]\\s*)");

    /** 悬置：写着"先不做/等…再做"——那一步没有可执行动作 */
    private static final Pattern SUSPEND = Pattern.compile(
            "暂时先不操作|先不操作这一步|等上面信息给到|等拿到.{0,8}再(继续|做)|待补充后再");

    /** 一步两跳：逗号后接"再/然后/接着/之后" */
    private static final Pattern TWO_HOPS = Pattern.compile(
            "[，,、]\\s*(再|然后|接着|之后|随后)");

    /** 并列按钮名：「存储」或「存储空间」 / "存储"或"存储空间" */
    private static final Pattern OR_BUTTON = Pattern.compile(
            "[「“\"]([^」”\"]{1,14})[」”\"]\\s*(?:或|/|或者)\\s*[「“\"]([^」”\"]{1,14})[」”\"]");

    /** 做完看到后面跟了不可核验的表述 */
    private static final Pattern UNVERIFIABLE_AFTER = Pattern.compile(
            "做完看到[：:][^。\\n]{0,30}(不动|不要动|保持原样|等待|同上|略)");

    /** 动作清单里的条目 */
    private static final Pattern ACTION_ITEM = Pattern.compile("地点[：:]");

    /**
     * 正文最少字数（去掉所有空白后算）。
     *
     * ★ 2026-11-16 真机现场：豆包那一轮返回 **93 字 / 0.2 秒** ——
     *   预取命中的是一份**只有标题、没有正文**的残篇，却被当成有效答案收了进去，
     *   最后结论里被迫写「B 只有标题、没有可执行内容，没法照做」。
     *
     * 为什么用**长度**当唯一判据，而不是"有没有步骤"：
     *   我们历史上的正常答案都是 **500–1800 字**，93 字必然是残篇；
     *   而"没有编号步骤"会**误伤 A 类纯推荐答案**（"就选 X，理由…对比表…"可能不写步骤）。
     *   宁可漏判，不可误杀 —— 误杀会把好答案丢掉重问。
     *
     * 阈值 100 是测试反推出来的：A 类纯推荐答案实测只有 **147 字**（没有步骤），
     * 若用 150 会把它误杀；真实现场的残篇去掉空白约 **80 字**，100 能拦住。
     */
    public static final int MIN_BODY_CHARS = 100;

    // ---------- 入口 ----------

    /** 只看答案本身。question 传 null 就不查"题给的退路有没有用上"。 */
    public static List<Issue> check(String answer) {
        return check(answer, null);
    }

    /**
     * 这份答案是不是"没有正文"（只够当废票）。
     * 调用方用它决定要不要把这一步当失败来处理（重问一次）。
     */
    public static boolean isBodyless(String answer) {
        if (answer == null) return true;
        int body = answer.replaceAll("\\s", "").length();
        return body < MIN_BODY_CHARS;
    }


    public static List<Issue> check(String answer, String question) {
        List<Issue> out = new ArrayList<>();
        if (answer == null || answer.trim().isEmpty()) {
            out.add(new Issue("EMPTY", "整份", "答案为空"));
            return out;
        }
        String[] lines = answer.split("\n");

        int stepHead = 0;
        boolean inActionList = false;
        int actions = 0;

        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.contains("【动作清单】")) { inActionList = true; continue; }
            // ★ 「地点：…｜动作：…」是动作清单条目，不是步骤（豆包/Kimi 整份都是这种格式）。
            //   但**它里面的动作文字照样要查**（"点电池，再找…" 就藏在这一行里）。
            boolean isAction = ACTION_ITEM.matcher(line).find();
            if (isAction) {
                actions++;
            } else {
                if (inActionList) continue;
                Matcher h = STEP_HEAD.matcher(line);
                if (!h.find()) continue;
                stepHead++;
            }
            String where = isAction ? ("动作清单第 " + actions + " 条") : ("第 " + stepHead + " 步");

            if (SUSPEND.matcher(line).find()) {
                out.add(new Issue("SUSPENDED", where,
                        "是占位不是步骤（原文：" + cut(line) + "）"));
            }
            if (TWO_HOPS.matcher(line).find()) {
                out.add(new Issue("TWO_HOPS", where,
                        "一步里接了两个动作，拆开（原文：" + cut(line) + "）"));
            }
            Matcher om = OR_BUTTON.matcher(line);
            while (om.find()) {
                out.add(new Issue("OR_BUTTON", where,
                        "「" + om.group(1) + "」或「" + om.group(2) + "」并列，用户得自己挑"));
            }
        }

        Matcher um = UNVERIFIABLE_AFTER.matcher(answer);
        while (um.find()) {
            out.add(new Issue("UNVERIFIABLE", "做完看到",
                    "「" + cut(um.group(0)) + "」不可核验，要能念出的数字或状态"));
        }

        if (inActionList && stepHead > 0 && actions > 0 && actions != stepHead) {
            out.add(new Issue("MISALIGNED", "动作清单",
                    "步骤 " + stepHead + " 条，动作清单只有 " + actions + " 条"));
        }

        // ★ 2026-11-16：把"根本没有正文"做成机械判据（见 MIN_BODY_CHARS 的注释）
        int bodyChars = answer.replaceAll("\\s", "").length();
        if (bodyChars < MIN_BODY_CHARS) {
            out.add(new Issue("BODY_TOO_SHORT", "整份",
                    "去掉空白只有 " + bodyChars + " 字，几乎没有正文（标题不是答案，可能被抓断）"));
        }

        // 题里明确给了退路（"缺 X 改成 Y"），答案却一次没提"找不到/没有/搜不到"这类兜底
        if (question != null && question.contains("找不到") && !answer.contains("找不到")
                && !answer.contains("没有这个") && !answer.contains("搜不到")) {
            out.add(new Issue("NO_FALLBACK", "整份",
                    "题里给了「找不到…就…」的退路，答案里一次没出现兜底动作"));
        }

        return out;
    }

    /** 给人看的一行式报告；没问题就返回 null（调用方据此决定要不要塞进审判者 prompt）。 */
    public static String report(List<Issue> issues) {
        if (issues == null || issues.isEmpty()) return null;
        StringBuilder sb = new StringBuilder("【机械体检】本地规则查出 ")
                .append(issues.size()).append(" 处（不要争辩，这些是文本事实）：\n");
        int i = 1;
        for (Issue x : issues) sb.append(i++).append(". ").append(x.toString()).append('\n');
        return sb.toString().trim();
    }

    private static String cut(String s) {
        String t = s.replace("\n", " ").trim();
        return t.length() <= 46 ? t : t.substring(0, 46) + "…";
    }
}