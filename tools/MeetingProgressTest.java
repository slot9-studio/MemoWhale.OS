import com.ryuulee.memowhale.MeetingProgress;
import com.ryuulee.memowhale.MeetingRunner;

public class MeetingProgressTest {
    static int pass = 0, fail = 0;
    static void eq(String n, int got, int want) {
        if (got == want) { pass++; System.out.println("PASS " + n + " (= " + got + ")"); }
        else { fail++; System.out.println("FAIL " + n + " got=" + got + " want=" + want); }
    }
    static void must(String n, boolean c) {
        if (c) { pass++; System.out.println("PASS " + n); } else { fail++; System.out.println("FAIL " + n); }
    }
    public static void main(String[] a) {
        eq("1轮最少5步", MeetingProgress.minSteps(1), 5);
        eq("2轮最少8步", MeetingProgress.minSteps(2), 8);
        eq("没开始=0", MeetingProgress.percent(0, 2, false), 0);
        eq("跑完2步=25", MeetingProgress.percent(2, 2, false), 25);
        eq("结束才是100", MeetingProgress.percent(3, 2, true), 100);
        must("未结束不超过95", MeetingProgress.percent(99, 2, false) <= 95);
        eq("负时不算错", MeetingProgress.percent(-5, 2, false), 0);

        must("进行中字样带步数", MeetingProgress.label(2, MeetingRunner.State.JUDGE).contains("第3步"));
        must("结束字样", MeetingProgress.label(9, MeetingRunner.State.DONE).equals("已结束"));
        must("通过原因", MeetingProgress.stopText(MeetingRunner.StopReason.PASSED).contains("通过"));
        must("僵局原因", MeetingProgress.stopText(MeetingRunner.StopReason.STAGNANT).contains("卡住"));

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}
