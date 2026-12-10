package com.ryuulee.memowhale;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 提示词体检：纯本地规则，**0 次 AI 调用**。
 *
 * 为什么需要它：圆桌会议里"优化者"每轮都在改题，而它最自然的坏习惯是
 * ① 越改越长（垫枕头）② 替用户编设备型号。
 * 这两件事都能用规则查出来，不必再开第五个 AI 座位。
 *
 * 它同时是"检测器"和"闸门"：报告直接喂回优化者当修改依据。
 *
 * 纯 Java，不引 Android —— 所以能在电脑上直接 javac + 跑测试（见 tools/PromptLintTest.java）。
 */
public final class PromptLint {

    /** 约束条数上限：超了就说明在垫枕头 */
    public static final int MAX_CONSTRAINTS = 8;
    /** 太长 */
    public static final int MAX_CHARS = 1200;
    /** 太短（一句话的题基本等于没优化） */
    public static final int MIN_CHARS = 30;

    private PromptLint() { }

    // ---------- 词表 ----------

    /** "给谁看"的线索 */
    private static final String[] AUDIENCE = {
            "不懂技术", "普通人", "小白", "外行", "老人", "爸妈", "室友", "家人",
            "朋友", "新手", "家里人", "没学过", "不会用",
            // v3 起，受众改成"三条行为假设"，Lint 必须跟着认，否则合规的题会被误判
            "从没装过", "没装过", "只会用", "不认识", "行为假设", "超出这个假设"
    };

    /** 场景锚点：品牌 */
    private static final String[] BRANDS = {
            "华为", "小米", "苹果", "iPhone", "OPPO", "vivo", "荣耀", "三星",
            "红米", "realme", "一加", "魅族", "努比亚", "中兴", "传音"
    };

    /** 场景锚点：系统 / 已试过 / 预算时间 */
    private static final String[] ANCHOR_EXTRA = {
            "安卓", "Android", "iOS", "鸿蒙", "HarmonyOS", "Windows", "macOS",
            "MIUI", "EMUI", "OriginOS", "ColorOS", "HyperOS", "澎湃",
            "试过", "已经试", "重启过", "更新过", "重装过", "还是不行",
            "预算", "多少钱", "多久", "几天", "几年"
    };

    /** 输出形状：分步 */
    private static final Pattern STEP = Pattern.compile(
            "分.{0,4}步|步骤|第[一二三四五六七八九十0-9]{1,2}步|^\\s*\\d{1,2}[.、)]",
            Pattern.MULTILINE);

    /** 输出形状：入口（"去哪儿、点哪儿"） */
    private static final Pattern ENTRY = Pattern.compile(
            "点|设置|按钮|菜单|界面|页面|搜索框|开关|选项");

    /** 禁止项：说人话 / 别编 / 别列一堆 */
    private static final String[] BAN = {
            "不用专业词", "别用", "不要用", "说人话", "别用术语",
            "不确定就说", "不知道就说", "别编", "不要编", "别列", "不要列",
            "别写", "不要写", "别假设", "不要假设"
    };

    /** 多意图的痕迹 */
    private static final String[] MULTI_HINT = {
            "顺便", "另外", "还有一件事", "同时想问", "再顺便"
    };

    /** 型号类 token：P50 / Mate 60 / iPhone13 / Note12 */
    private static final Pattern MODEL = Pattern.compile("[A-Za-z]{2,}[\\-\\s]?\\d{1,5}[A-Za-z]*");

    // ---------- 结果 ----------

    public static final class Result {
        /** 缺的要素，人话 */
        public final List<String> missing = new ArrayList<>();
        /** 疑似替用户编的词（原话里没有） */
        public final List<String> invented = new ArrayList<>();
        /** 冗长 / 多意图 / 过短等 */
        public final List<String> warnings = new ArrayList<>();

        public int constraints;
        public int chars;
        public int questions;
        /** 没写锚点，但诚实地写了「需要确认：……」—— 这是对的，不算缺失 */
        public boolean anchorPending;

        public boolean ok() {
            return missing.isEmpty() && invented.isEmpty() && warnings.isEmpty();
        }

        public int issueCount() {
            return missing.size() + invented.size() + warnings.size();
        }

        /** 喂回优化者的人话报告 */
        public String report() {
            StringBuilder sb = new StringBuilder(ok() ? "体检通过。" : ("体检（" + issueCount() + " 处要改）："));
            if (ok() && !anchorPending) return sb.toString();
            for (String s : missing) sb.append("\n· 缺「").append(s).append("」");
            for (String s : invented) {
                sb.append("\n· 编造：「").append(s)
                  .append("」不是你给的 —— 改成「需要确认：……」，或者删掉");
            }
            for (String s : warnings) sb.append("\n· ").append(s);
            return sb.toString();
        }

        @Override public String toString() {
            return "ok=" + ok() + " constraints=" + constraints
                    + " chars=" + chars + " q=" + questions + " " + report().replace("\n", " | ");
        }
    }

    // ---------- 入口 ----------

    /**
     * @param prompt   优化者写出来的题
     * @param rawInput 用户原话（用来查"有没有替用户编东西"）。null/空 = 放弃这一项检查
     */
    public static Result check(String prompt, String rawInput) {
        Result r = new Result();
        String p = prompt == null ? "" : prompt;
        String raw = rawInput == null ? "" : rawInput;
        String lower = p.toLowerCase(Locale.ROOT);

        r.chars = p.length();
        r.questions = countQuestions(p);
        r.constraints = countConstraints(p);

        // 1. 受众
        if (!anyOf(p, AUDIENCE)) {
            r.missing.add("受众：没说这份回答是给谁看的");
        }

        // 2. 场景锚点
        // ★ 这里有个反向陷阱：优化者如果诚实写下「需要确认：型号」，它当然没有具体锚点。
        //   罚它 = 逼它去编一个型号，正好是我们最想防的事。所以只标记，不算缺失。
        if (!hasAnchor(p)) {
            if (p.contains("需要确认")) {
                r.anchorPending = true;
            } else {
                r.missing.add("场景锚点：没提设备/系统/已经试过什么，回答只能泛泛而谈");
            }
        }

        // 3. 输出形状
        // ★ 2026-11-13：题里带【题型】的就是《圆桌方案 v1》的新格式（澄清者产出），
        //   它**故意不要求分步**——按题型走不同的契约。老格式（无题型）还是按老规矩查。
        boolean typed = p.contains("题型") || p.contains("题型=");
        boolean typeB = typed && (p.contains("题型=B") || p.contains("有解但复杂"));
        boolean hasStep = STEP.matcher(p).find();
        boolean hasEntry = ENTRY.matcher(p).find();
        if (!typed) {
            if (!hasStep) r.missing.add("输出形状：没要求分步");
            if (!hasEntry) r.missing.add("入口：没要求说到「去哪儿、点哪儿」，用户照着做会卡住");
        } else if (typeB) {
            // B 类题：澄清者该给"能判成功"的东西。
            // ⚠️ 器材清单、时间线是**作答者**的契约，不是题的——拿它们罚题会把澄清者逼去越权。
            if (!p.contains("成功判据")) r.missing.add("B 类：缺「成功判据」");
            if (!p.contains("边界") && !p.contains("约束")) r.missing.add("B 类：缺「边界与约束」");
        } else {
            // A 类：该有的是取舍依据，不是分步
            if (!p.contains("成功判据")) r.missing.add("A 类：缺「成功判据」");
            if (!p.contains("边界") && !p.contains("约束")) r.missing.add("A 类：缺「边界与约束」");
        }

        // 4. 禁止项（至少 2 条）—— 新格式里这类要求交给作答者契约，不再要求题里写
        int bans = 0;
        for (String b : BAN) if (p.contains(b)) bans++;
        if (!typed && bans < 2) {
            r.missing.add("禁止项：至少要有两条（说人话 / 不确定就说不知道 / 别列一堆可能），现在 " + bans + " 条");
        }

        // 5. 编造（拿原话对照）
        if (raw.trim().isEmpty()) {
            r.warnings.add("没有原始输入，查不了「有没有替用户编东西」");
        } else {
            Set<String> hit = new LinkedHashSet<>();
            for (String b : BRANDS) {
                if (p.contains(b) && !raw.contains(b)) hit.add(b);
            }
            Matcher m = MODEL.matcher(p);
            while (m.find()) {
                String t = m.group();
                // 纯英文单词（如 Android）不算型号
                if (!t.matches(".*\\d.*")) continue;
                if (!raw.toLowerCase(Locale.ROOT).contains(t.toLowerCase(Locale.ROOT))) hit.add(t.trim());
            }
            r.invented.addAll(hit);
        }

        // 6. 冗长闸门
        if (r.constraints > MAX_CONSTRAINTS) {
            r.warnings.add("约束 " + r.constraints + " 条，超过 " + MAX_CONSTRAINTS
                    + " 条 —— 砍掉 " + (r.constraints - MAX_CONSTRAINTS) + " 条，别再加");
        }
        if (r.chars > MAX_CHARS) {
            r.warnings.add("太长了（" + r.chars + " 字 > " + MAX_CHARS + "），回答者会开始忽略其中几条");
        }
        if (r.chars < MIN_CHARS) {
            r.warnings.add("太短了（" + r.chars + " 字 < " + MIN_CHARS + "），基本等于没优化");
        }

        // 7. 单一意图
        if (r.questions > 1) {
            r.warnings.add("问了 " + r.questions + " 个问题 —— 一次只问一件，多意图会答成一半");
        }
        for (String h : MULTI_HINT) {
            if (p.contains(h)) {
                r.warnings.add("出现「" + h + "」，像在塞第二个问题");
                break;
            }
        }

        return r;
    }

    // ---------- 内部 ----------

    private static boolean anyOf(String s, String[] words) {
        for (String w : words) if (s.contains(w)) return true;
        return false;
    }

    private static boolean hasAnchor(String p) {
        if (anyOf(p, BRANDS)) return true;
        if (anyOf(p, ANCHOR_EXTRA)) return true;
        // 版本号 / 数字 + 单位
        return Pattern.compile("\\d+(\\.\\d+)*\\s*(版|版本|岁|天|年|小时|分钟|块|元|GB|G|寸)").matcher(p).find()
                || Pattern.compile("版本\\s*\\d").matcher(p).find();
    }

    /**
     * 数"真问题"：含「需要确认」的行不算 —— 那些是缺口清单，不是多意图。
     * （豆姐 2026-11-08 指出：v1 的"问号 ≤ 1"会和缺口机制打架，逼模型去猜。）
     */
    private static int countQuestions(String s) {
        int n = 0;
        for (String line : s.split("\n")) {
            if (line.contains("需要确认")) continue;
            n += count(line, '?') + count(line, '？');
        }
        return n;
    }

    private static int count(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    /** 数"要求/约束"条数：优先数 ①-⑳，没有就数列表行 */
    private static int countConstraints(String s) {
        int marks = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            if (cp >= 0x2460 && cp <= 0x2473) marks++;   // ①..⑳
            i += Character.charCount(cp);
        }
        if (marks > 0) return marks;

        int lines = 0;
        for (String line : s.split("\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (t.matches("\\d{1,2}[.、)].*") || t.matches("[-·•*]\\s+.*")) lines++;
        }
        return lines;
    }
}
