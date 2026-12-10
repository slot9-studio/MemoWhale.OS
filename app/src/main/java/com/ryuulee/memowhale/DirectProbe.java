package com.ryuulee.memowhale;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.widget.FrameLayout;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 直连自检调度器（逻辑层 · 2026-11-25）。
 *
 * <p>「我的」页的 [TEST] 按钮只调这里，不自己判。
 *
 * <p>两档：
 * <ul>
 *   <li><b>LIGHT</b>（默认）：让 provider 自检凭据/页面状态，<b>不发业务消息</b>，不烧额度；</li>
 *   <li><b>FULL</b>（UI 上要二次确认）：由 UI 直接走 {@code ask("你好")}，本类不管。</li>
 * </ul>
 *
 * <p>会议进行中禁止调用（会抢同一家的 provider 实例）—— 由 UI 判断 {@code UiTheme.isMeetingLocked()}。
 */
public final class DirectProbe {

    /**
     * LIGHT 自检的整体超时。
     * 2026-11-25：12s → 25s。DeepSeek 在没有缓存 token 时要进页面里读，本身最长约 12~15s，
     * 原来的 12s 会被撞穿 ⇒ 用户只看到「超时」而不是真实原因。
     */
    public static final long TIMEOUT_MS = 25_000;

    public interface Cb {
        /**
         * @param key        哪一家
         * @param failReason null = 通过；否则是给人看的原因
         * @param ms         耗时
         */
        void done(String key, String failReason, long ms);
    }

    private DirectProbe() { }

    /**
     * 纯函数：这家能不能测。返回 null = 能测；否则返回**要弹给用户的那句话**。
     * 放在这里是为了可离线测（UI 里不要再写一遍中文）。
     */
    public static String blockReason(String key) {
        if (key == null || key.isEmpty()) return "这家不认识";
        if (Providers.QWEN.equals(key)) return DirectStatus.notImplementedLine();
        if (Providers.DOUBAO.equals(key)) return "豆包还没开通直连（当前走网页）";
        if (!DirectStatus.hasDirect(key)) return DirectStatus.notImplementedLine();
        return null;
    }

    /** 后台跑一次 LIGHT 自检；回调在主线程；无论成败都会销毁临时 provider。 */
    public static void run(final Activity act, final FrameLayout host, final String key, final Cb cb) {
        final String blocked = blockReason(key);
        final long t0 = System.currentTimeMillis();
        if (blocked != null) {
            new Handler(Looper.getMainLooper()).post(() -> cb.done(key, blocked, 0));
            return;
        }
        final AtomicBoolean finished = new AtomicBoolean(false);
        final Handler ui = new Handler(Looper.getMainLooper());
        final AiProvider p;
        try {
            p = Providers.create(key, act, host);
        } catch (Throwable t) {
            ui.post(() -> cb.done(key, "创建失败：" + t.getClass().getSimpleName(), 0));
            return;
        }
        ui.postDelayed(() -> {
            if (!finished.compareAndSet(false, true)) return;
            try { p.destroy(); } catch (Throwable ignored) { }
            cb.done(key, "超时 " + (TIMEOUT_MS / 1000) + "s", System.currentTimeMillis() - t0);
        }, TIMEOUT_MS);
        new Thread(() -> {
            String fail;
            try {
                fail = p.selfCheck();
            } catch (Throwable t) {
                fail = "异常：" + t.getClass().getSimpleName();
            }
            final String f = fail;
            if (!finished.compareAndSet(false, true)) return;
            try { p.destroy(); } catch (Throwable ignored) { }
            ui.post(() -> cb.done(key, f, System.currentTimeMillis() - t0));
        }, "direct-probe").start();
    }
}