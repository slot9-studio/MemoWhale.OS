package com.ryuulee.memowhale;

import android.app.Activity;
import android.widget.FrameLayout;

/**
 * Provider 工厂：上层只说"给我 deepseek"，不自己 new 具体类。
 * 加一家新的，就在这里加一行分支 —— 别让 new 散落到各个 Activity 里。
 */
public final class Providers {


    public static final String DEEPSEEK = "deepseek";
    public static final String GLM = "glm";
    public static final String KIMI = "kimi";
    public static final String DOUBAO = "doubao";
    /** 腾讯元宝（2026-11-13 接入）。Quill 编辑器；游客可用，登录后能切 Hy4/Hy3/DeepSeek。 */
    public static final String YUANBAO = "yuanbao";
    /** 千问（通义千问）—— 2026-11-21 加入。 */
    public static final String QWEN = "qwen";

    /** 默认后端 */
    public static final String DEFAULT = DEEPSEEK;

    private Providers() { }

    /**
     * 各家的登录/入口地址。登录窗口和隐藏 WebView 必须用**同一个 URL**，
     * 否则登的是 A 站、用的是 B 站，Cookie 对不上（这是假定，登录后要实测）。
     */
    public static String loginUrl(String name) {
        switch (name == null ? "" : name) {
            case GLM:    return "https://chatglm.cn/";
            case KIMI:   return "https://www.kimi.com/";
            case DOUBAO: return "https://www.doubao.com/chat/";
            case YUANBAO: return "https://yuanbao.tencent.com/chat";
        case QWEN:    return "https://www.qianwen.com";
            case DEEPSEEK:
            default:     return "https://chat.deepseek.com/";
        }
    }

    public static AiProvider create(String name, Activity a, FrameLayout host) {
        // 只看长度，不打印内容
        android.util.Log.i("AI", "create name=" + name
                + " direct=" + Settings.isDirect(a, name)
                + " tokLen=" + Settings.directToken(a).length()
                + " devLen=" + Settings.directDevice(a).length());
        // 用户选了直连、并且填了凭据 → 走 HTTP，不建 WebView
        // ★ 2026-11-22（若依定位）：原来还要求 token/device 非空，否则**悄悄退回旧网页驱动**——
        //   token 失效时用户以为在用直连，其实开的是会掉登录的网页。现在只要选了直连就走直连，
        //   没 token 由 provider 自己弹「去登录」，绝不偷偷换驱动。
        if (DEEPSEEK.equals(name) && Settings.isDirect(a, DEEPSEEK)) {
            return new DirectDeepSeekProvider(a);
        }
        // GLM 游客直连**不需要任何凭据**（游客 token 自己取），所以默认就走它；
        // 想退回网页版，把 mode 设成 "web"（Settings.mode 里 GLM 的默认值是 direct）。
        if (GLM.equals(name) && Settings.isDirect(a, GLM)) {
            return new DirectGlmProvider(a);
        }
        // Kimi：token 从 App 自己的 Kimi 页面（localStorage）里读，有效期 15 分钟，401 自动重载刷新。
        if (KIMI.equals(name) && Settings.isDirect(a, KIMI)) {
            return new DirectKimiProvider(a, host);
        }
        // 元宝（2026-11-24 新增）：页面自己算 x-uskey 签名，我们只钩 XHR 拿 SSE 原文。
        // 为什么不用 DOM 读：思考链会混进正文、改版就碎（若依 2026-11-24 抓包结论）。
        // 2026-11-24：元宝**无条件**走直连。老网页驱动读 DOM 会混进思考链、改版就碎；
        // 也不再受 ai_mode_yuanbao 这个旧偏好影响（实测它一直是 web，会让新链路永远用不上）。
        if (YUANBAO.equals(name)) {
            return new DirectYuanbaoProvider(a, host);
        }
        switch (name == null ? "" : name) {
            case GLM:  return new GlmProvider(a, host);
            case KIMI: return new KimiProvider(a, host);
            case DOUBAO:
                if (Settings.isDirect(a, DOUBAO)) {
                    return new DirectDoubaoProvider(a);
                }
                return new DoubaoProvider(a, host);
            case YUANBAO: return new YuanbaoProvider(a, host);
            case QWEN:    return new QwenPageProvider(a, host);   // 页内 fetch（不用点界面）
            case DEEPSEEK:
            default:   return new DeepSeekProvider(a, host);
        }
    }

    /**
     * 能看图的 AI（v1.2）：由**代码能力**决定，不是写死文案。
     * 目前真正打通上传的只有 DeepSeek；元宝接入后把 Providers.YUANBAO 加进下面这行即可，UI 会自动跟着变。
     */
    public static java.util.List<String> imageCapableLabels() {
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add(Settings.label(DEEPSEEK));
        // 元宝的页面注入上传写了，但**没验通**（模拟器网络到腾讯 CDN 不通）——
        // 按 2026-12-03 指挥官"有个 DS 差不多了"，暂不列入"能看图"，等真机验通再加回来。
        return out;
    }
}
