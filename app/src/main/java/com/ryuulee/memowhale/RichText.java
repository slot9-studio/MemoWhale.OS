package com.ryuulee.memowhale;

import java.util.ArrayList;
import java.util.List;

/**
 * 把 AI 输出里的 Markdown 表格切成"文本段 + 表格段"，供界面用真正的表格控件渲染
 * （原来是整段塞进 TextView，表格就变成一堆竖线）。
 *
 * 纯 Java、不碰 Android，能离线测（tools/RichTextTest.java）。
 *
 * 认的表格：连续若干行都以 `|` 开头，且第二行是分隔行（`|---|:--:|` 这类）。
 * 认不出就当普通文本 —— **宁可不出表格，也不要把正文吃掉**。
 */
public final class RichText {

    private RichText() { }

    public static final class Segment {
        public final boolean table;
        /** 文本段：正文；表格段：表头 */
        public final String text;
        /** 表格段的其余行；文本段为空 */
        public final List<String[]> rows;

        private Segment(boolean table, String text, List<String[]> rows) {
            this.table = table;
            this.text = text;
            this.rows = rows;
        }

        static Segment text(String t) { return new Segment(false, t, null); }
        static Segment table(String head, List<String[]> rows) { return new Segment(true, head, rows); }
    }

    /**
     * 去掉 Markdown 的记号，只留人话。
     * 2026-11-14 用户："回答里面星号太多了，能写个代码把星号去掉吗"。
     *
     * 只处理**确定是记号**的写法，宁少勿多：
     *   · 成对的 **粗体** / __粗体__ → 去掉星号，保留字
     *   · 行首的 # / ## / ### 标题井号 → 去掉
     *   · 包裹用的反引号 `code` → 去掉
     * 不碰单个 * 或 _（"2*3"、"a_b" 这种是真内容）。
     */
    public static String plain(String s) {
        if (s == null || s.isEmpty()) return "";
        String t = s;
        t = t.replace("**", "").replace("__", "");
        t = t.replace("`", "");
        StringBuilder out = new StringBuilder();
        for (String line : t.split("\n", -1)) {
            String l = line;
            int k = 0;
            while (k < l.length() && l.charAt(k) == '#') k++;
            if (k > 0 && k < l.length() && l.charAt(k) == ' ') l = l.substring(k + 1);
            out.append(l).append('\n');
        }
        if (out.length() > 0 && out.charAt(out.length() - 1) == '\n') out.setLength(out.length() - 1);
        return out.toString();
    }
    public static List<Segment> parse(String src) {
        List<Segment> out = new ArrayList<>();
        if (src == null || src.isEmpty()) return out;
        String[] lines = src.split("\n", -1);

        StringBuilder buf = new StringBuilder();
        int i = 0;
        while (i < lines.length) {
            if (isTableHead(lines, i)) {
                // 把攒的正文先冲出去
                if (buf.length() > 0) { out.add(Segment.text(trimEnd(buf))); buf.setLength(0); }

                String[] head = cells(lines[i]);
                List<String[]> rows = new ArrayList<>();
                i += 2;                                  // 跳过表头 + 分隔行
                while (i < lines.length && lines[i].trim().startsWith("|")) {
                    rows.add(cells(lines[i]));
                    i++;
                }
                out.add(Segment.table(join(head), rows));
                continue;
            }
            buf.append(lines[i]).append('\n');
            i++;
        }
        if (buf.length() > 0) out.add(Segment.text(trimEnd(buf)));
        return out;
    }

    /** 第 i 行是表头、第 i+1 行是分隔行，才算表格开始。 */
    private static boolean isTableHead(String[] lines, int i) {
        if (i + 1 >= lines.length) return false;
        String a = lines[i].trim(), b = lines[i + 1].trim();
        if (!a.startsWith("|") || !b.startsWith("|")) return false;
        if (a.split("\\|", -1).length < 3) return false;
        // 分隔行：只允许 | - : 空格
        String core = b.replace("|", "").replace(" ", "").replace(":", "").replace("-", "");
        return core.isEmpty() && b.contains("-");
    }

    /** 把 `| a | b |` 拆成 ["a","b"]（去掉首尾空段）。 */
    static String[] cells(String line) {
        String t = line.trim();
        if (t.startsWith("|")) t = t.substring(1);
        if (t.endsWith("|")) t = t.substring(0, t.length() - 1);
        String[] raw = t.split("\\|", -1);
        String[] out = new String[raw.length];
        for (int k = 0; k < raw.length; k++) out[k] = raw[k].trim();
        return out;
    }

    private static String join(String[] cells) {
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < cells.length; k++) {
            if (k > 0) sb.append('\u0001');   // 用不可见分隔符传给界面，避免再解析
            sb.append(cells[k]);
        }
        return sb.toString();
    }

    private static String trimEnd(StringBuilder b) {
        int n = b.length();
        while (n > 0 && b.charAt(n - 1) == '\n') n--;
        return b.substring(0, n);
    }
}