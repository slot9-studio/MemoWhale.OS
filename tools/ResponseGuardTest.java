import com.ryuulee.memowhale.ResponseGuard;

public class ResponseGuardTest {
    static int pass = 0, fail = 0;

    static void eq(String name, ResponseGuard.Kind got, ResponseGuard.Kind want) {
        if (got == want) { pass++; System.out.println("PASS " + name); }
        else { fail++; System.out.println("FAIL " + name + " got=" + got + " want=" + want); }
    }

    public static void main(String[] args) {
        // 正控制：明确的验证弹窗
        eq("真实验证码弹窗", ResponseGuard.page(
                "在城市中能看到的场所，请选择所有符合上文描述的图片，并拖拽到下方"), ResponseGuard.Kind.CAPTCHA);
        eq("安全验证", ResponseGuard.page("请完成安全验证后继续"), ResponseGuard.Kind.CAPTCHA);

        // ★ 2026-11-11 真机实测（豆包）：验证码藏在 iframe 里，innerText 看不到，
        //   靠网页检查 JS 额外吐的 CAPTCHA_IFRAME 标记来认。
        eq("iframe 验证码标记", ResponseGuard.page(
                "https://www.doubao.com/chat/local_1\n豆包\n【第一块】...\nCAPTCHA_IFRAME"),
                ResponseGuard.Kind.CAPTCHA);
        eq("验证组件 URL", ResponseGuard.page(
                "https://rmc.bytedance.com/verifycenter/captcha/v2?from=iframe&subtype=semantic_reasoning"),
                ResponseGuard.Kind.CAPTCHA);
        // 负控制：没有验证码的普通页面不能误判
        eq("普通页面没有验证码", ResponseGuard.page("https://www.doubao.com/chat/local_2\n豆包\n今天天气不错"),
                ResponseGuard.Kind.NONE);

        // 负控制：不能把正常内容里的"验证"当弹窗
        eq("普通提到验证码", ResponseGuard.page("登录时需要短信验证码，输入 123456"), ResponseGuard.Kind.NONE);
        eq("回答里讨论验证概念", ResponseGuard.page("验证一个想法最好的办法是先做小规模实验"), ResponseGuard.Kind.NONE);

        eq("通义式拒答", ResponseGuard.answer("你好，我无法回答这个问题，我们换一个话题聊聊吧。"), ResponseGuard.Kind.REFUSAL);
        eq("正常答案不误会", ResponseGuard.answer("如果你不确定型号，请先告诉我，不要猜。"), ResponseGuard.Kind.NONE);

        eq("额度提示", ResponseGuard.answer("今日免费次数已用完，请明天再来"), ResponseGuard.Kind.QUOTA);
        eq("普通免费说明", ResponseGuard.answer("这个功能目前免费，但未来可能调整"), ResponseGuard.Kind.NONE);

        // 2026-11-10 实测（Kimi）：免费队列满时它不建会话，只弹这句
        eq("Kimi 排队满", ResponseGuard.page("和Kimi聊天的人太多了，订阅会员可进入优先队列"), ResponseGuard.Kind.BUSY);
        eq("另一种排队提示", ResponseGuard.page("当前使用人数过多，请稍候"), ResponseGuard.Kind.BUSY);
        eq("DeepSeek 发送被拒", ResponseGuard.page("消息未能发送，请稍后重试"), ResponseGuard.Kind.BUSY);
        // 负控制：「稍后再试」这种泛词不能判死，答案正文里常见
        eq("答案里的稍后再试", ResponseGuard.page("如果网页打不开，先别刷新，稍后再试一次"), ResponseGuard.Kind.NONE);

        // local_ 不是判据：页面没有明确验证文字时必须 NONE
        eq("local_ 草稿不等于失败", ResponseGuard.page("https://www.doubao.com/chat/local_123 你好"), ResponseGuard.Kind.NONE);

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}
