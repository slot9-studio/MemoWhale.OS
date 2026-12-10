package com.ryuulee.memowhale;

import android.app.Activity;
import android.widget.FrameLayout;

/**
 * 豆包（www.doubao.com/chat）
 *
 * ⚠️ 选择器是**先按经验填的，没实测过**。
 * 登录后必须用 CDP 连进去核一遍（WebView 调试已开）：
 *   adb forward tcp:9333 localabstract:webview_devtools_remote_<pid>
 *   node D:\dsh-store\tools\wv-eval.mjs "<JS>"
 * 找不到就别让它上场 —— 抓到空内容比不通更糟（会存成一条空答案）。
 */
public class DoubaoProvider extends WebAiProvider {
    /**
     * 豆包：**先派 Enter，再点按钮**。
     * 2026-11-16 00:04 真机日志实测：按钮点两次都 `send-stuck`，Enter 一次就发出去。
     */
    @Override protected boolean enterFirst() { return true; }

    public DoubaoProvider(Activity a, FrameLayout host) { super(a, host); }

    @Override public String name() { return Providers.DOUBAO; }

    @Override protected String url() { return Providers.loginUrl(Providers.DOUBAO); }

    /** 豆包是 contenteditable，通用挑法能用（挑"可见且最高"的那个） */
    @Override protected String inputJs() { return PICK_INPUT; }

    /**
     * 实测（2026-11-08 23:4x，CDP 连进 App 的 WebView 抓的）：
     *   .md-box-root 里**用户消息和答案都在**（各占一个），直接取最后一个会把
     *   用户自己的问题当成答案。必须限定在"收到的消息"里。
     *   [class*="receiveMessage"] .md-box-root → 实测 n=1，内容就是答案正文。
     *
     * ⚠️ receiveMessage 后面带哈希后缀（receiveMessage-WfTEmI），所以用前缀匹配。
     * ⚠️ 发送那一步还没验：豆包用的是 tiptap ProseMirror，WebView 的合成 Enter 吃不吃不知道。
     */
    @Override protected String readSelector() {
        return "[class*=\"receiveMessage\"] .md-box-root";
    }

    /** 豆包会自己联网搜，慢；给足时间 */
    @Override protected long timeoutMs() { return 120000; }
}
