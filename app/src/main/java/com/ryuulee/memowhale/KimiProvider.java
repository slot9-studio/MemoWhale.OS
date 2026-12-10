package com.ryuulee.memowhale;

import android.app.Activity;
import android.widget.FrameLayout;

/**
 * Kimi（kimi.com）
 * 探针实测（2026-11-08 11:2x）：**必须登录**，无滑块；约 15 秒出答案，纯生成不搜。
 * ⚠️ 它的"思考过程"也在 DOM 里（在 .toolcall-content-text 里），
 * 所以选择器必须带 :not(.toolcall-content-text)，否则会把思考当成回答存进去。
 */
public class KimiProvider extends WebAiProvider {

    public KimiProvider(Activity a, FrameLayout host) { super(a, host); }

    @Override public String name() { return Providers.KIMI; }
    @Override protected String url() { return "https://www.kimi.com/"; }
    @Override protected String inputJs() { return PICK_INPUT; }
    @Override protected String readSelector() {
        return ".markdown-container:not(.toolcall-content-text)";
    }

    /**
     * ★ 2026-11-10 实测：返修那一步（第 7 步）输入 ~4300 字，Kimi 答了 95 秒还没完，
     *   而基类默认 100 秒 ⇒ **整场会议被它掐断**（第 7 步超时 → 已中止，前 6 步白跑）。
     *   首答那步只要 ~50 秒，所以不是"Kimi 坏了"，是"返修 prompt 更长"。
     */
    @Override protected long timeoutMs() { return 180000; }
}
