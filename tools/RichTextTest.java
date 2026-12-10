package com.ryuulee.memowhale;

import java.util.List;

/** RichText 的离线测试：正控制（真表格要切出来）+ 负控制（不该切的别乱切）。 */
public class RichTextTest {
    static int pass = 0, fail = 0;

    public static void main(String[] a) {
        normalTable();
        tableInMiddle();
        noTable();
        brokenTable();
        oneColumn();
        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }

    static void must(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name + "  " + detail); }
    }

    static void normalTable() {
        String s = "**对比**\n\n| 维度 | A | B |\n|---|---|---|\n| 价格 | 10 | 20 |\n| 重量 | 1 | 2 |\n\n后面的话";
        List<RichText.Segment> segs = RichText.parse(s);
        must("切出 3 段（文-表-文）", segs.size() == 3, "size=" + segs.size());
        must("中间是表格", segs.size() == 3 && segs.get(1).table, "");
        must("表头两列以上", segs.size() == 3 && segs.get(1).text.split("\u0001", -1).length == 3, segs.size() == 3 ? segs.get(1).text : "");
        must("数据行 2 行", segs.size() == 3 && segs.get(1).rows.size() == 2, segs.size() == 3 ? "" + segs.get(1).rows.size() : "");
        must("表后文字保留", segs.size() == 3 && segs.get(2).text.contains("后面的话"), "");
    }

    static void tableInMiddle() {
        String s = "开头\n| a | b |\n|---|---|\n| 1 | 2 |\n结尾";
        List<RichText.Segment> segs = RichText.parse(s);
        must("表前表后都保留", segs.size() == 3
                && segs.get(0).text.contains("开头") && segs.get(2).text.contains("结尾"), "size=" + segs.size());
    }

    /** 负控制：没有表格的正文，必须原样一段，一个字都不许丢 */
    static void noTable() {
        String s = "第一行\n第二行\n第三行";
        List<RichText.Segment> segs = RichText.parse(s);
        must("无表格时只有 1 段", segs.size() == 1, "size=" + segs.size());
        must("文字完整", segs.get(0).text.equals(s), segs.get(0).text);
    }

    /** 负控制：像表格但第二行不是分隔行 → 不许当表格（否则会吃掉正文） */
    static void brokenTable() {
        String s = "| 这不是表格 | 因为下一行不是分隔 |\n普通的一行";
        List<RichText.Segment> segs = RichText.parse(s);
        boolean anyTable = false;
        for (RichText.Segment x : segs) if (x.table) anyTable = true;
        must("残缺表格不当表格", !anyTable, "segs=" + segs.size());
    }

    static void oneColumn() {
        String s = "| 单列 |\n|---|\n| 值 |";
        List<RichText.Segment> segs = RichText.parse(s);
        must("单列表也能切", segs.size() == 1 && segs.get(0).table, "size=" + segs.size());
    }
}