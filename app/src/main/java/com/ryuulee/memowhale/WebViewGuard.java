package com.ryuulee.memowhale;

import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebView;

/**
 * 渲染进程死亡的统一兜底。
 *
 * ★ 2026-11-11：Android 在低内存时会回收隐藏 WebView 的渲染进程。
 *   如果不重写 WebViewClient.onRenderProcessGone，系统按默认 false 处理，结果是
 *   **整个 App 进程被杀** —— 表现就是"会议跑到一半，App 突然没了"，而 logcat 里
 *   一条 Java 异常都没有。圆桌同时挂 4 个隐藏 WebView，正是内存压力的重灾区。
 *
 * 用法：在每个 WebViewClient 里写
 *   public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
 *       return WebViewGuard.bury(v, d, () -> 通知业务失败);
 *   }
 */
final class WebViewGuard {

    private WebViewGuard() { }

    /**
     * @param onGone WebView 销毁之后在主线程执行，用来通知上层"这家挂了"；可以传 null
     * @return 恒为 true —— 告诉系统"我自己擦干净了"，别杀 App
     */
    static boolean bury(WebView web, RenderProcessGoneDetail detail, Runnable onGone) {
        android.util.Log.e("AI", "renderProcessGone crashed=" + (detail != null && detail.didCrash()));

        // 死掉的 WebView 必须先脱离视图树，否则下一次布局还会碰它
        try {
            if (web != null && web.getParent() instanceof ViewGroup) {
                ((ViewGroup) web.getParent()).removeView(web);
            }
        } catch (Throwable ignored) { }

        // destroy 不能在本回调里同步调（WebView 内部还在走回收流程），挪到下一轮消息
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                if (web != null) web.destroy();
            } catch (Throwable ignored) { }
            if (onGone != null) {
                try { onGone.run(); } catch (Throwable ignored) { }
            }
        });
        return true;
    }
}
