import com.ryuulee.memowhale.ActionList;
import com.ryuulee.memowhale.JudgeVerdict;

/** 圆桌会议引擎侧测试：裁定解析 + 动作清单。正控制 + 负控制。 */
public class MeetingCoreTest {

    static int pass = 0, fail = 0;

    public static void main(String[] a) {
        judge();
        hardened();
        supplement();
        actions();
        System.out.println("");
        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }

    static final String FULL =
            "问题定义：清楚 —— 依据：三条假设、做完的样子、缺口都标了步数 ；未覆盖缺口：无\n"
          + "答案A：通过\n"
          + "答案B：通过\n"
          + "【A】1. 原文\"点那个\" → 病灶：指代不明 → 验收标准：写出按钮名\n"
          + "【B】1. 原文\"可能吧\" → 病灶：没动作 → 验收标准：给一条动作\n"
          + "【共识】1. 设置 > 应用 > 权限：点存储\n"
          + "【共识】2. 重新打开 App\n"
          + "【缺口】1. 两家都没写怎么确认成功\n"
          + "【反驳】1. 成立 —— 它确实给了退路\n"
          + "两答是否在答同一问题：是 —— 依据：都在讲清理缓存\n";

    static void judge() {
        JudgeVerdict v = JudgeVerdict.parse(FULL);
        must("J1 canFreeze 全通过", v.canFreeze(), v.toString());
        eq("J1 共识动作数", v.agreedCount(), 2, "");
        eq("J1 缺口数", v.gapCount(), 1, "");
        eq("J1 fatalA", v.fatalA.size(), 1, v.fatalA.toString());
        eq("J1 反驳数", v.rebuttals.size(), 1, "");
        eq("J1 sameQuestion 不被「是否」骗", v.sameQuestion, Boolean.TRUE, "");

        must("J2 不清楚 → 不冻结",
                !JudgeVerdict.parse(FULL.replace("问题定义：清楚", "问题定义：不清楚")).canFreeze(), "");
        must("J3 B 致命 → 不冻结",
                !JudgeVerdict.parse(FULL.replace("答案B：通过", "答案B：还有致命问题")).canFreeze(), "");
        must("J4 缺行 → 不冻结（fail-closed）",
                !JudgeVerdict.parse("问题定义：清楚\n答案A：通过\n").canFreeze(), "");
        must("J5 空文本 → 不冻结", !JudgeVerdict.parse("").canFreeze(), "");

        java.util.List<String> pr = v.priorityForRewrite();
        must("J6 缺口排最前", pr.get(0).startsWith("【缺口】"), pr.toString());
    }

    /** 豆姐"能不能跑"审查抓的那几条：带空格 / 加粗 / 编号 / 表格行 / 竖线变体 */
    /** 审判者要不要用户补充信息：正向 + 反向都要有。 */
    static void supplement() {
        String tail = "需要补充信息：是\n要问用户：1. 你手机是什么牌子？ 2. 存储还剩多少？\n";
        JudgeVerdict v = JudgeVerdict.parse(FULL + tail);
        must("S1 要补充 = true", v.needsInfo(), v.toString());
        eq("S2 问用户 2 条", v.questions().size(), 2, v.questions().toString());
        must("S2b 第一问是手机牌子", v.questions().get(0).contains("牌子"), v.questions().toString());

        JudgeVerdict no = JudgeVerdict.parse(FULL
                + "需要补充信息：否\n要问用户：无\n");
        must("S3 明确「否」→ 不问", !no.needsInfo(), "");
        eq("S4 「要问用户：无」→ 0 条", no.questions().size(), 0, no.questions().toString());

        must("S5 没有这一行 → 也不问（解析失败不许把会议卡住）",
                !JudgeVerdict.parse(FULL).needsInfo(), "");

        JudgeVerdict bold = JudgeVerdict.parse(FULL
                + "**需要补充信息**：是\n**要问用户**：1. 什么牌子\n");
        must("S6 「**加粗**」也认", bold.needsInfo(), bold.toString());
        eq("S7 加粗后仍能拆出 1 条", bold.questions().size(), 1, bold.questions().toString());
    }

    static void hardened() {
        JudgeVerdict sp = JudgeVerdict.parse(FULL.replace("答案A：通过", "答案 A（元宝）：通过"));
        eq("H1 「答案 A」带空格也认", sp.answerAOk, Boolean.TRUE, sp.toString());

        JudgeVerdict bold = JudgeVerdict.parse(FULL.replace("问题定义：清楚", "**问题定义**：清楚"));
        eq("H2 「**加粗**」也认", bold.questionClear, Boolean.TRUE, bold.toString());

        JudgeVerdict num = JudgeVerdict.parse(FULL.replace("答案B：通过", "2. 答案B：通过"));
        eq("H3 「2. 」编号也认", num.answerBOk, Boolean.TRUE, num.toString());

        JudgeVerdict noB = JudgeVerdict.parse(FULL.replace("答案B：通过\n", ""));
        must("H4 真的缺了 B → 不冻结", !noB.canFreeze(), noB.toString());
    }

    static void actions() {
        String a = "正文。\n\n【动作清单】\n"
                + "1. 地点：设置 > 应用 > 权限 ｜ 动作：点\"存储\" ｜ 做完看到：出现权限开关\n"
                + "2. 地点：设置 ｜ 动作：点\"通知\" ｜ 做完看到：看到通知开关\n"
                + "3. 地点：微信 ｜ 动作：点\"我\" ｜ 做完看到：进入个人页\n";
        eq("A1 有效动作数", ActionList.validCount(a), 3, "");

        eq("A2 缺字段的行不算",
                ActionList.validCount(a.replace(" ｜ 做完看到：看到通知开关", "")), 2, "");

        eq("A3 凑数行全不算",
                ActionList.validCount("【动作清单】\n1. 打开手机\n2. 解锁\n3. 看一眼\n"), 0, "");

        // 豆姐抓的：标题后空行不该致命
        eq("A4 标题后有空行也认",
                ActionList.validCount("【动作清单】\n\n1. 地点：设置 ｜ 动作：点通知 ｜ 做完看到：开关"), 1, "");

        // 豆姐抓的：markdown 表格行
        String table = "【动作清单】\n| 地点 | 动作 | 做完看到 |\n|---|---|---|\n"
                + "| 设置 | 点通知 | 看到开关 |\n";
        // 表头行没有「地点」「动作」正文配合？有 —— 会把表头当一条无效项，数据行作为第二条
        eq("A5 表格行按列位取，表头不算", ActionList.validCount(table), 1, "");

        // 豆姐抓的：竖线滑成 丨
        eq("A6 丨分隔符也认",
                ActionList.validCount("【动作清单】\n1. 地点：设置 丨 动作：点通知 丨 做完看到：开关"), 1, "");

        // 单边灌水不能抬高「空转」触发数
        String flooded = a + "4. 点亮屏幕\n5. 解锁手机\n6. 拿起手机\n";
        eq("A7 min 拉不动", ActionList.minValidCount(flooded, a), 3,
                "A=" + ActionList.validCount(flooded) + " B=" + ActionList.validCount(a));
        // validCount 只数"有效"的 —— 灌水行全无效，所以它反而不变，这正是要的性质
        eq("A7 灌水行的有效数仍为 3", ActionList.validCount(flooded), 3, "");
        eq("A7 但总行数确实变多了", ActionList.parse(flooded).size(), 6, "");
    }

    static void eq(String name, int got, int want, String extra) {
        if (got == want) { pass++; System.out.println("PASS  " + name + " (= " + got + ")"); }
        else { fail++; System.out.println("FAIL  " + name + " got=" + got + " want=" + want + " " + extra); }
    }

    static void eq(String name, Object got, Object want, String extra) {
        boolean ok = (got == null && want == null) || (got != null && got.equals(want));
        if (ok) { pass++; System.out.println("PASS  " + name + " (= " + got + ")"); }
        else { fail++; System.out.println("FAIL  " + name + " got=" + got + " want=" + want + " " + extra); }
    }

    static void must(String name, boolean cond, String detail) {
        if (cond) { pass++; System.out.println("PASS  " + name); }
        else { fail++; System.out.println("FAIL  " + name + "  detail=" + detail); }
    }
}
