package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

/**
 * 在 App 内部问 AI：内嵌 WebView 打开 DeepSeek，登录一次之后由这里自动填问题、抓答案。
 * 用户不需要离开 App。
 */
public class AskActivity extends Activity {

    private WebView web;
    private TextView status;
    private String question;
    private boolean questionSent = false;
    private boolean finished = false;
    private long lastChangeAt = 0;
    private String lastAnswer = "";

    private final Handler ui = new Handler(Looper.getMainLooper());

    private static final String JS_FILL =
        "(function(text){var ta=document.querySelector('textarea');" +
        "if(!ta)return 'no-textarea';" +
        "ta.focus();" +
        "var set=Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype,'value').set;" +
        "set.call(ta,text);" +
        "ta.dispatchEvent(new Event('input',{bubbles:true}));" +
        "return 'ok';})";

    private static final String JS_SEND =
        "(function(){var ta=document.querySelector('textarea');if(!ta)return 'no';" +
        "var k=new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true});" +
        "ta.dispatchEvent(k);" +
        "var btns=document.querySelectorAll('div[role=button],button');" +
        "for(var i=btns.length-1;i>=0;i--){var b=btns[i];var t=(b.innerText||'').trim();" +
        "if(b.getAttribute('aria-label')||t===''){try{b.click();return 'clicked';}catch(e){}}}" +
        "return 'enter-only';})()";

    private static final String JS_READ_ANSWER =
        "(function(q){" +
        "var nodes=document.querySelectorAll('.ds-markdown, .markdown-body');" +
        "if(nodes.length>0){var n=nodes[nodes.length-1];return n.innerText||'';}" +
        "var body=document.body.innerText||'';" +
        "var i=body.lastIndexOf(q);" +
        "if(i>=0)return body.substring(i+q.length).trim();" +
        "return '';})";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        SkinPack sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        question = getIntent().getStringExtra("question");
        if (question == null) question = "";

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(sp.page);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(sp.spaceLg), dp(sp.spaceMd), dp(10), dp(sp.spaceMd));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        status = new TextView(this);
        status.setText("准备中…");
        status.setTextColor(sp.text);
        status.setTextSize(sp.bodySize);
        UiTheme.applyTypeface(status, sp, false);
        bar.addView(status, new LinearLayout.LayoutParams(0, -2, 1));

        Button close = new Button(this);
        close.setText("关闭");
        close.setTextSize(sp.monoSize);
        UiComponents.styleBarButton(close, this, sp, sp.accent, sp.text);
        close.setOnClickListener(v -> finishNoResult());
        bar.addView(close, new LinearLayout.LayoutParams(dp(76), dp(38)));
        root.addView(bar);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", ""));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.addJavascriptInterface(new Bridge(), "ryuu");
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                ui.postDelayed(AskActivity.this::step, 1500);
            }

            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                return WebViewGuard.bury(v, d, () -> {
                    web = null;
                    finishNoResult();
                });
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        web.loadUrl("https://chat.deepseek.com/");
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    /** 主循环：没发就发；发了就轮询答案。 */
    private void step() {
        if (finished) return;
        if (!questionSent) {
            web.evaluateJavascript(JS_FILL + "(" + jsStr(question) + ")", r -> {
                if (r != null && r.contains("no-textarea")) {
                    status.setText("请在下面登录一下，登录后会自动继续");
                    ui.postDelayed(this::step, 2500);
                } else {
                    web.evaluateJavascript(JS_SEND, r2 -> {
                        questionSent = true;
                        status.setText("已发出，等它回答…");
                        ui.postDelayed(this::poll, 1500);
                    });
                }
            });
        } else {
            poll();
        }
    }

    private void poll() {
        if (finished) return;
        web.evaluateJavascript(JS_READ_ANSWER + "(" + jsStr(question.substring(Math.max(0, question.length() - 40))) + ")", r -> {
            String text = unquote(r);
            if (text != null && text.length() > 4 && !text.equals(lastAnswer)) {
                lastAnswer = text;
                lastChangeAt = System.currentTimeMillis();
                status.setText("正在回答…（" + text.length() + " 字）");
            }
            boolean stable = lastAnswer.length() > 4
                    && System.currentTimeMillis() - lastChangeAt > 2500;
            if (stable) {
                finishWith(lastAnswer);
            } else {
                ui.postDelayed(this::poll, 1200);
            }
        });
    }

    private void finishWith(String answer) {
        if (finished) return;
        finished = true;
        Intent data = new Intent();
        data.putExtra("answer", answer);
        setResult(RESULT_OK, data);
        finish();
    }

    private void finishNoResult() {
        finished = true;
        setResult(RESULT_CANCELED);
        finish();
    }

    private static String jsStr(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\');
            if (c == '\n') { sb.append("\\n"); continue; }
            sb.append(c);
        }
        return sb.append("\"").toString();
    }

    /** evaluateJavascript 返回的是 JSON 字符串字面量，简单还原。 */
    private static String unquote(String r) {
        if (r == null) return null;
        String s = r.trim();
        if (s.equals("null")) return null;
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1);
        }
        s = s.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\");
        s = s.replace("\\u003c", "<").replace("\\u003e", ">").replace("\\u0026", "&");
        return s.trim();
    }

    private class Bridge {
        @JavascriptInterface
        public void log(String m) { }
    }
}