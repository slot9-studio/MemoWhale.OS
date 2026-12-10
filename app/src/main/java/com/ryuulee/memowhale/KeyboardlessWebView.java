package com.ryuulee.memowhale;

import android.content.Context;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.webkit.WebView;

/**
 * 不连输入法的 WebView。
 *
 * 2026-11-10 用户反馈：会议跑着跑着输入法会弹出来。
 * 原因：隐藏 WebView 里的页面一聚焦输入框（我们在 JS 里 el.focus()），
 * 系统就认为它是个文本编辑器，把软键盘顶起来；IMM.hide 只能压一次，页面再聚焦又弹。
 *
 * ★ 2026-11-15 第二次（用户："刚刚弹了，在 A 回答的时候"）：
 *   覆盖 onCheckIsTextEditor() 不够 —— contenteditable 拿到焦点时仍会走 onCreateInputConnection。
 *   ⇒ 直接断掉输入连接（返回 null）。
 *
 * ★ 2026-11-16 第三次（用户只回了两个字："输入法！"）：
 *   断了输入连接、加了 FLAG_ALT_FOCUSABLE_IM，**华为上仍然弹**。
 *   所以再加一层：**这个 View 自己不可聚焦**（setFocusable(false) / setFocusableInTouchMode(false)）。
 *   依据：Android 只有在"有焦点的 View"上才会向 IMM 请求显示；View 不可聚焦时，
 *   DOM 焦点（JS 的 el.focus()）照样成立、注入照样走 composition 事件，但系统没有理由弹键盘。
 *
 *   ⚠️ 风险与验证要求：改成不可聚焦之后，**必须真机复验四家的注入仍然成功**
 *   （判据：回答者 A/B 都有新内容、结论里出现新信息）。一旦某家"注入了但发不出去"，
 *   第一嫌疑就是这条。
 */
public class KeyboardlessWebView extends WebView {
    public KeyboardlessWebView(Context c) {
        super(c);
        // 不参与焦点竞争：系统没有理由为它拉起输入法
        setFocusable(false);
        setFocusableInTouchMode(false);
    }

    @Override public boolean onCheckIsTextEditor() { return false; }

    @Override public InputConnection onCreateInputConnection(EditorInfo outAttrs) {
        return null;
    }
}