package com.ryuulee.memowhale;

import android.app.Activity;
import android.widget.FrameLayout;

/**
 * 腾讯元宝（yuanbao.tencent.com）。
 *
 * 2026-11-13 用浏览器实测到的：
 *   · 输入框是 **Quill**（`.ql-editor`），不是 textarea —— 注入要走 contenteditable 那条路，
 *     基类已经按 compositionstart/update/end/input/change 的顺序补过一遍，正好适配。
 *   · **未登录也能输入**（游客可用），登录后还能切模型：Hy4 / Hy3 / DeepSeek / 专家模式。
 *     一个网页能顶好几家，这是我们接它的主要理由。
 *   · 页面右上角常有「下载电脑版」的推广块，可能挡住点击 —— 基类找不到发送键时会先关弹窗。
 *
 * ⚠️ **readSelector 还是首猜**（答案容器没在浏览器里拿到：那一步被中断了）。
 *    真机验证方法：让它答一句话，用 CDP 看页面上新增的 class，再改这一行。
 *    猜错的表现是"答案读不到 → 超时"，不会静默存错内容（有内容基线兜着）。
 */
public class YuanbaoProvider extends WebAiProvider {

    public YuanbaoProvider(Activity a, FrameLayout host) { super(a, host); }

    @Override public String name() { return Providers.YUANBAO; }

    @Override protected String url() { return Providers.loginUrl(Providers.YUANBAO); }

    @Override protected String inputJs() { return PICK_INPUT; }

    /**
     * 元宝的回答区。**2026-11-13 在真机上量出来的**（CDP 探针，不是猜）：
     *   · 真答案在 `.hyc-content-md`（一条消息一个块）
     *   · 「深度思考」的推理在 `.hyc-component-deepsearch-cot` 里，**和答案同一个气泡**
     *     ⇒ 必须靠 {@link #skipInSelector()} 排除，否则读出来是"推理 + 答案"混在一起
     *   · 兜底带上气泡内容（有些模式没有 hyc-content-md）
     */
    @Override protected String readSelector() {
        return ".hyc-content-md, [class*=\"agent-chat__bubble__content\"]";
    }

    /** 思考过程不算答案。 */
    @Override protected String skipInSelector() {
        return "[class*=\"deepsearch-cot\"]";
    }

    /** 元宝会自己联网搜，慢一点；给 150 秒。 */
    @Override protected long timeoutMs() { return 150000; }
}