package com.ryuulee.memowhale;

/**
 * 识别"这不是一份答案，而是需要人处理的状态"。
 *
 * 只认明确句式，不靠 local_ URL 猜：
 * local_ 在刚发送、等待回答时也会出现，单凭它判失败会误杀正常提问。
 *
 * 纯 Java，不引 Android，可离线做正/负控制。
 */
public final class ResponseGuard {

    public enum Kind { NONE, CAPTCHA, REFUSAL, QUOTA, BUSY }

    private ResponseGuard() { }

    /** 检查整页文字：只用于发现需要用户去可见页面处理的状态。 */
    public static Kind page(String text) {
        if (text == null) return Kind.NONE;
        String s = text.replace(" ", "");

        // ★ 2026-11-11 真机实测（豆包）：验证码在 **iframe 里**
        //   （rmc.bytedance.com/verifycenter/captcha/v2, subtype=semantic_reasoning），
        //   document.body.innerText 完全看不到它 ⇒ 旧检查永远抓不到，会议静默卡住。
        //   所以网页检查 JS 会额外吐一行 CAPTCHA_IFRAME 标记，这里认标记。
        if (s.contains("CAPTCHA_IFRAME") || s.contains("verifycenter/captcha")) {
            return Kind.CAPTCHA;
        }

        // 人机验证：必须有明确验证语义，不能只看到"验证码"三个字就报警。
        if (s.contains("人机验证") || s.contains("请完成安全验证")
                || s.contains("请选择所有符合") || s.contains("拖拽到下方")
                || s.contains("拖动滑块完成验证") || s.contains("点击进行验证")
                || s.contains("verifyyouarehuman")) {
            return Kind.CAPTCHA;
        }

        // 2026-11-10 实测（Kimi）：免费队列满了不做任何事，只弹一句
        //   「和Kimi聊天的人太多了，订阅会员可进入优先队列」——消息根本不建会话。
        //   这不是我们的发送链路坏了，识别出来就该换一家，别干等超时。
        //   ⚠️ 只认这种专有句式：「稍后再试」「服务繁忙」太泛，答案正文里也会出现，
        //   拿它判失败会误杀正常回答（负控制见 ResponseGuardTest）。
        if (s.contains("聊天的人太多") || s.contains("优先队列")
                || s.contains("使用人数过多")
                // 2026-11-10 实测（DeepSeek）：服务端直接拒绝时页面弹「消息未能发送，请稍后重试」，
                //   没有这一条就只能干等 150 秒超时。
                || s.contains("消息未能发送") || s.contains("发送失败，请稍后重试")) {
            return Kind.BUSY;
        }

        if (s.contains("今日次数已用完") || s.contains("今日额度已用完")
                || s.contains("免费次数已用完") || s.contains("额度已用完")
                || s.contains("达到今日上限") || s.contains("使用次数已达上限")) {
            return Kind.QUOTA;
        }
        return Kind.NONE;
    }

    /** 检查准备保存的答案：拒答和额度提示不许当成正常答案存进备忘。 */
    public static Kind answer(String answer) {
        if (answer == null) return Kind.NONE;
        String s = answer.replace(" ", "");
        if (s.contains("我无法回答这个问题") || s.contains("我不能回答这个问题")
                || s.contains("我们换一个话题聊聊") || s.contains("不能讨论这个话题")) {
            return Kind.REFUSAL;
        }
        return page(answer) == Kind.QUOTA ? Kind.QUOTA : Kind.NONE;
    }

    /** 给用户看的下一动作，不给技术术语。 */
    public static String message(Kind kind, String providerLabel) {
        String who = providerLabel == null || providerLabel.isEmpty() ? "这家 AI" : providerLabel;
        switch (kind) {
            case CAPTCHA:
                return who + " 需要人机验证。请到「我的 → 打开 " + who + " 对话页」完成验证，再回来重试。";
            case REFUSAL:
                return who + " 这次拒答了，没有把它当成答案保存。可以换一家，或换个问法。";
            case QUOTA:
                return who + " 的免费额度可能用完了。请去对话页确认，或先换一家。";
            case BUSY:
                return who + " 现在用不了（排队的人太多，或它直接拒绝了这次发送）。过一会儿再试，或先换一家。";
            default:
                return "";
        }
    }
}
