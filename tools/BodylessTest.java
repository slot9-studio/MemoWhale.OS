package com.ryuulee.memowhale;

/**
 * AnswerLint「没有正文」判据的测试（2026-11-16）。
 *
 * 现场：豆包回 93 字 / 0.2 秒，只有标题没有正文，却被当有效答案收下。
 * 这里要保证两件事：
 *   ① 残篇必须判成 bodyless
 *   ② **正常答案绝不能被误判**（负控制）—— 误杀会把好答案丢掉重问
 */
public class BodylessTest {
    static int pass = 0, fail = 0;

    static void ok(String what, boolean cond) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what); }
    }

    /** 只看去空白后的字数，便于在测试里断言 */
    static int body(String s) { return s.replaceAll("\\s", "").length(); }

    public static void main(String[] a) {
        System.out.println("=== 应当判为 bodyless ===");
        // 尽量贴近现场：原始 93 字，去掉空白约 80 字 —— 只有标题和两句空话，没有可执行内容
        String real = "手机卡顿排查方案\n\n这个问题比较常见，通常和存储、后台、系统版本都有关系。"
                + "下面给出排查思路，按顺序做即可，如果都不行建议送修。";
        System.out.println("  现场残篇：原始 " + real.length() + " 字 / 去空白 " + body(real) + " 字");
        ok("现场那份 93 字残篇", AnswerLint.isBodyless(real));
        ok("空串", AnswerLint.isBodyless(""));
        ok("null", AnswerLint.isBodyless(null));
        ok("只有标题加一句空话", AnswerLint.isBodyless("排查方案\n这个问题很常见，需要一步步来。"));

        System.out.println("\n=== 负控制：正常答案绝不能被误判 ===");
        String goodB = "先看存储还剩多少。\n"
                + "**第 1 步** 打开「设置」。\n"
                + "**第 2 步** 点「存储」，记下可用空间和占用百分比。\n"
                + "**第 3 步** 点「电池」，看最大容量是多少。\n"
                + "**第 4 步** 点「应用」，按占用排序，记下前三名的名字和大小。\n"
                + "**第 5 步** 长按缓存最大的那个应用，点「清除缓存」（不要点清除数据）。\n"
                + "【动作清单】\n"
                + "1. 地点：设置 ｜ 动作：点存储 ｜ 做完看到：可用 32GB / 占用 68%\n"
                + "2. 地点：设置 ｜ 动作：点电池 ｜ 做完看到：最大容量 87%\n"
                + "3. 地点：设置 ｜ 动作：点应用 ｜ 做完看到：前三名名字和大小\n"
                + "止损：安全模式下仍然卡，且电池最大容量低于 80% → 走官方售后换电池。";
        System.out.println("  正常 B 类字数 = " + body(goodB));
        ok("标准编号+动作清单的答案", !AnswerLint.isBodyless(goodB));

        String goodA = "就选 A：绿联 CD137。\n"
                + "理由：19.9 元、100W、编织线，价格和规格都够用，长度 1.5 米适合床头。\n"
                + "对比维度：价格 19.9 ｜ 功率 100W ｜ 长度 1.5m ｜ 质保 1 年 ｜ 是否支持数据传输。\n"
                + "什么情况下别选它：你需要 2 米以上，或者你只需要充电不需要数据线。\n"
                + "成本：19.9 元，预算 1000 元内，还剩 980 元。";
        System.out.println("  正常 A 类字数 = " + body(goodA));
        ok("A 类纯推荐（没有步骤、但有实质内容）", !AnswerLint.isBodyless(goodA));

        String justAbove = new String(new char[AnswerLint.MIN_BODY_CHARS]).replace('\0', '好');
        ok("字数刚好等于阈值（" + AnswerLint.MIN_BODY_CHARS + "）不算残篇",
                !AnswerLint.isBodyless(justAbove));

        String justBelow = new String(new char[AnswerLint.MIN_BODY_CHARS - 1]).replace('\0', '好');
        ok("字数差一个（" + (AnswerLint.MIN_BODY_CHARS - 1) + "）就算残篇",
                AnswerLint.isBodyless(justBelow));

        System.out.println("\n结果: PASS=" + pass + "  FAIL=" + fail);
        if (fail > 0) System.exit(1);
    }
}