package com.ryuulee.memowhale;

import java.util.ArrayList;
import java.util.List;

/**
 * 解析回答者（②⑤）末尾的【动作清单】。
 *
 * ★ 引擎只做可数的事：数"三字段齐备"的行。
 *   不做跨模型文本相似度 —— 豆姐 2026-11-08 指出那是数学上不可能的
 *   （两家写"点存储""点击存储权限"，归一化后仍不同，共识恒为 0）。
 *   共识改由判官在 【共识】 里逐行列出，引擎数行（见 JudgeVerdict.agreedCount）。
 *
 * ★ "空转"触发用 min(A 有效数, B 有效数)：单边灌水拉不动。
 *
 * 2026-11-08 23:2x 加固（豆姐"能不能跑"审查，四条静默归零）：
 *   ① 认 ｜(全角) / |(半角) / 丨(U+4E28)
 *   ② 认 markdown 表格：按列位映射，表头行（含"地点""动作"字样的）跳过
 *   ③ 编号不是必需的：一行里同时出现「地点」「动作」就按条目解析
 *   ④ 表格分隔行 |---| 跳过，不当成"清单结束"
 *
 * 纯 Java，不引 Android —— 可离线编译测试。
 */
public final class ActionList {

    public static final String BLOCK = "【动作清单】";
    private static final String SEP = "\uFF5C|\\||\u4E28";

    public static final class Item {
        public String place = "";
        public String action = "";
        public String result = "";

        public boolean valid() {
            return !place.isEmpty() && !action.isEmpty() && !result.isEmpty();
        }

        @Override public String toString() {
            return (valid() ? "OK " : "XX ") + place + " / " + action + " / " + result;
        }
    }

    private ActionList() { }

    public static List<Item> parse(String answer) {
        List<Item> out = new ArrayList<>();
        if (answer == null || !answer.contains(BLOCK)) return out;
        String tail = answer.substring(answer.indexOf(BLOCK) + BLOCK.length());

        for (String rawLine : tail.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                if (!out.isEmpty()) break;        // 条目之间出现空行 = 清单结束
                continue;                         // 标题后的空行无所谓
            }
            if (line.startsWith("【")) break;      // 下一个块

            // ---- 表格行 ----
            if (line.startsWith("|") || line.startsWith("｜")) {
                String cells = line.replaceAll("^[|｜]+", "").replaceAll("[|｜]+$", "").trim();
                if (cells.matches("^[-:\\s|｜]*$")) continue;          // |---|---| 分隔行
                String[] p = cells.split("[|｜]");
                if (p.length >= 3) {
                    String c0 = p[0].trim(), c1 = p[1].trim(), c2 = p[2].trim();
                    if (c0.contains("地点") || c1.contains("动作")) continue;  // 表头行
                    Item it = new Item();
                    it.place = c0; it.action = c1; it.result = c2;
                    out.add(it);
                }
                continue;
            }

            // ---- 普通行 ----
            String body = line.replaceFirst("^\\d{1,2}\\s*[.、)．]\\s*", "").trim();
            if (body.matches("^[-:\\s]*$")) continue;

            boolean numbered = !body.equals(line);
            boolean hasFields = body.contains("地点") && body.contains("动作");
            if (!numbered && !hasFields) {
                if (!out.isEmpty()) break;
                continue;
            }
            out.add(parseItem(body));
        }
        return out;
    }

    private static Item parseItem(String body) {
        Item it = new Item();
        for (String p : body.split(SEP)) {
            String s = p.trim();
            if (s.startsWith("地点")) it.place = cut(s, "地点");
            else if (s.startsWith("动作")) it.action = cut(s, "动作");
            else if (s.startsWith("做完看到")) it.result = cut(s, "做完看到");
            else if (s.startsWith("看到")) it.result = cut(s, "看到");
        }
        return it;
    }

    private static String cut(String s, String label) {
        return s.substring(label.length()).replaceFirst("^[：:\\s]+", "").trim();
    }

    public static int validCount(String answer) {
        int n = 0;
        for (Item it : parse(answer)) if (it.valid()) n++;
        return n;
    }

    /** "空转"触发用的数：两家有效条数的较小值，单边灌水抬不起来 */
    public static int minValidCount(String answerA, String answerB) {
        return Math.min(validCount(answerA), validCount(answerB));
    }
}
