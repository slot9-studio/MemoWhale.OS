import com.ryuulee.memowhale.MeetingRunner;

/** 结论归属说明：四家齐 / 缺家 两种情况的文案。 */
public class AttributionTest {
    static int pass = 0, fail = 0;

    static class Clock implements MeetingRunner.Clock {
        long t = 1000L;
        @Override public long now() { return t; }
    }

    static void ok(String what, boolean cond, String got) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what + "  got=" + got); }
    }

    static MeetingRunner.Config cfg() {
        MeetingRunner.Config c = new MeetingRunner.Config();
        c.optimizer = "deepseek";
        c.answererA = "doubao";
        c.answererB = "kimi";
        c.judge = "glm";
        return c;
    }

    static final String PASS_V = "问题定义：清楚\n答案A：通过\n答案B：通过\n【共识】1. 打开设置\n【缺口】无\n【反驳】无\n两答是否在答同一问题：是";
    static final String A = "先打开设置。\n【动作清单】\n1. 地点：设置 ｜ 动作：点应用 ｜ 做完看到：应用列表";

    public static void main(String[] args) {
        System.out.println("=== ① 四家都答：写成四家 ===");
        MeetingRunner r = new MeetingRunner(cfg(), "手机卡", "", new Clock());
        r.next(); r.complete("优化后的题");
        r.next(); r.complete(A);
        r.next(); r.complete(A);
        r.next(); r.complete(PASS_V);
        String text = "① 步骤\n② 原因\n③ 场景\n④ 确认\n⑤ 这是多家 AI 的判断，不是查证过的事实。";
        String out = r.fixAttribution(text);
        ok("改成四家", out.contains("四家 AI"), out);
        ok("不再出现多家", !out.contains("多家 AI"), out);

        System.out.println("=== ② 兼容旧文案「两家」 ===");
        String old = "⑤ 这是两家 AI 的判断，不是查证过的事实。";
        String out2 = r.fixAttribution(old);
        ok("两家也改成四家", out2.contains("四家 AI"), out2);

        System.out.println("=== ③ 没这句话就不硬塞 ===");
        String plain = "① 步骤\n② 原因";
        String out3 = r.fixAttribution(plain);
        ok("原样返回", out3.equals(plain), out3);

        System.out.println();
        System.out.println("结果: PASS=" + pass + " FAIL=" + fail);
        if (fail > 0) System.exit(1);
    }
}
