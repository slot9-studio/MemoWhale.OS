package com.ryuulee.memowhale;

/** 三家网页共用的字符串工具：JS 转义、去掉网页垃圾、还原 JSON 字符串。 */
public final class AiRunnerUtil {

    private AiRunnerUtil() { }

    static String jsStr(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\');
            if (c == '\n') { sb.append("\\n"); continue; }
            sb.append(c);
        }
        return sb.append("\"").toString();
    }

    /** 去掉序号碎片、孤立的符号、句尾残留的列表点；段落之间空一行。 */
    static String tidy(String s) {
        if (s == null) return null;
        StringBuilder sb = new StringBuilder();
        for (String line : s.split("\n")) {
            String tr = line.trim();
            if (tr.isEmpty()) { sb.append("\n"); continue; }
            if (tr.matches("^-{0,2}\\s*\\d{1,2}$")) continue;
            if (tr.equals("-") || tr.equals("·") || tr.equals("*")) continue;
            tr = tr.replaceAll("[\\s\\-·*]+$", "");     // 句尾残留的列表符号
            tr = tr.replaceAll("^[\\-·*]\\s*", "");     // 行首的符号
            if (tr.isEmpty()) continue;
            sb.append(tr).append("\n\n");
        }
        String out = sb.toString().trim();
        out = out.replaceAll("(\r?\n){3,}", "\n\n");
        return out;
    }

    static String unquote(String r) {
        if (r == null) return null;
        String s = r.trim();
        if (s.equals("null")) return null;
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
        s = s.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\");
        s = s.replace("\\u003c", "<").replace("\\u003e", ">").replace("\\u0026", "&");
        return s.trim();
    }
}
