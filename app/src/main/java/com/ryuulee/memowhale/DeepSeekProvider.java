package com.ryuulee.memowhale;

import android.app.Activity;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/** 后台隐形 WebView：加载 DeepSeek，填问题、发送、抓答案。用户看不到它。 */
public class DeepSeekProvider implements AiProvider {

    @Override public String name() { return "deepseek"; }

    private final Activity act;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebView web;
    private boolean loaded = false;
    private boolean sent = false;
    private boolean running = false;
    private String question = "";
    private String last = "";
    /** 发送前页面上已有几块答案。只认比它新的 —— 否则同一段对话里会读到上一问的答案。 */
    private int baseCount = 0;
    /** 发送前最后一块答案的原文。新答案必须和它不一样 —— 块数会漂，内容不会。 */
    private String baseText = "";
    private long startedAt = 0;
    private long lastChange = 0;
    private AiProvider.Cb cb;

    public DeepSeekProvider(Activity a, FrameLayout host) {
        act = a;
        web = new KeyboardlessWebView(a);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", ""));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) {
                loaded = true;
            }

            /** ★ 不接这个，渲染进程被系统回收时整个 App 会被杀（见 WebViewGuard 注释）。 */
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                return WebViewGuard.bury(v, d, DeepSeekProvider.this::onWebDied);
            }
        });
        // ★ 2026-11-09 修：这里是历史遗留的四连错，2026-11-09 圆桌首跑时暴露 ——
        //   宿主 providerHost 只有 1×1，MATCH_PARENT 会被量成 1×1，
        //   页面正文只渲染出 22 个字符，等于整个会议卡在第 1 步。
        //   另外 alpha=0 + translationY=20000 正是 GLM 栽过的"页面被判 hidden"组合。
        //   统一改成 WebAiProvider 已验证的那套：显式尺寸、alpha 0.01、不移出屏幕、可聚焦。
        int w = (int) (360 * a.getResources().getDisplayMetrics().density);
        int h = (int) (480 * a.getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        web.setAlpha(0.01f);
        web.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        host.addView(web, 0, lp);
        web.loadUrl("https://chat.deepseek.com/");
    }

    @Override
    public void ask(String prompt, AiProvider.Cb c) {
        if (web == null) { c.onFail("DeepSeek 页面已被系统回收，需要重开会话"); return; }
        question = prompt; cb = c; sent = false; last = ""; running = true;
        startedAt = System.currentTimeMillis();
        startHideTicker();
        cb.onProgress("正在连接…");
        ui.postDelayed(this::kick, 800);
        // 独立看门狗：poll 链一旦断掉，超时检查也跑不到（见 WebAiProvider.watchdog 注释）
        ui.postDelayed(this::watchdog, TIMEOUT_MS + 3000);
    }

    /** 不依赖 poll 链的超时兜底。 */
    private void watchdog() {
        if (!running) return;
        long elapsed = System.currentTimeMillis() - startedAt;
        if (elapsed < TIMEOUT_MS) return;
        running = false;
        AiProvider.Cb c = cb;
        android.util.Log.i("AI", name() + " watchdog timeout " + elapsed + "ms");
        if (c != null) c.onFail(RetryPolicy.timeoutMessage(name(), TIMEOUT_MS / 1000));
    }

    private int probeTries = 0;

    private void kick() {
        if (!running) return;
        if (!loaded) { ui.postDelayed(this::kick, 800); return; }
        web.evaluateJavascript(
            "(function(){return document.querySelector('textarea')?'yes':'no';})()",
            r -> {
                if (r != null && r.contains("yes")) {
                    probeTries = 0;
                    fill();
                } else if (probeTries++ < 15) {
                    cb.onProgress("正在打开…");
                    ui.postDelayed(this::kick, 900);
                } else {
                    running = false;
                    cb.onNeedLogin();
                }
            });
    }

    private void fill() {
        cb.onStage(1);
        cb.onProgress("正在发送问题…");
        // 先量基线：页面上现在已有几块答案、最后一块长什么样。
        // ★ 2026-11-10 修：只靠"块数 > 基线"会读错块 —— 圆桌第 9 步（写结论）就存成了
        //   上一轮的改题内容。改成"内容基线"：新答案的原文必须和发送前那一块不一样。
        web.evaluateJavascript(
            "(function(){var ns=document.querySelectorAll('.ds-assistant-message-main-content');" +
            "var t=ns.length?(ns[ns.length-1].innerText||''):'';" +
            "return ns.length+'\\n'+t;})()",
            r -> {
                String raw = AiRunnerUtil.unquote(r);
                int cut = raw == null ? -1 : raw.indexOf('\n');
                if (cut >= 0) {
                    try { baseCount = Integer.parseInt(raw.substring(0, cut).trim()); }
                    catch (Exception e) { baseCount = 0; }
                    baseText = raw.substring(cut + 1).trim();
                } else {
                    baseCount = 0;
                    baseText = "";
                }
                android.util.Log.i("AI", "base=" + baseCount + " baseLen=" + baseText.length());
                sendNow();
            });
    }

    private void sendNow() {
        web.evaluateJavascript(JS_FILL + "(" + AiRunnerUtil.jsStr(question) + ")", r -> {
            android.util.Log.i("AI", "fill=" + r);
            hideKeyboard();
            web.evaluateJavascript(JS_SEND, r2 -> {
                sent = true;
                android.util.Log.i("AI", "send=" + r2);
                hideKeyboard();
                cb.onStage(2);
                cb.onProgress("AI 正在回答…");
                ui.postDelayed(this::poll, 2000);
            });
        });
    }

    /** 每个 provider 都要有自己的超时，否则页面一变就静默空转（实测：结论那步卡了 6 分钟没动静）。 */
    private static final long TIMEOUT_MS = 150000;

    private int pollCount = 0;

    private void poll() {
        if (!running) return;
        if (System.currentTimeMillis() - startedAt > TIMEOUT_MS) {
            running = false;
            android.util.Log.i("AI", "deepseek timeout");
            cb.onFail(RetryPolicy.timeoutMessage("DeepSeek", TIMEOUT_MS / 1000));
            return;
        }
        // 每三轮看一次整页：服务端拒绝（「消息未能发送」）、验证、额度提示，都别干等超时。
        if ((pollCount++ % 3) == 0) {
            web.evaluateJavascript(
                "(function(){var c=document.querySelector('iframe[src*=captcha],iframe[src*=verifycenter],[class*=captcha],[id*=captcha]');" +
                "return location.href+'\\n'+(document.body.innerText||'').slice(-6000)+(c?'\\nCAPTCHA_IFRAME':'');})()",
                gr -> {
                    if (!running) return;
                    String page = AiRunnerUtil.unquote(gr);
                    if (page == null) return;
                    ResponseGuard.Kind kind = ResponseGuard.page(page);
                    if (kind != ResponseGuard.Kind.NONE) {
                        running = false;
                        android.util.Log.i("AI", "deepseek guard=" + kind);
                        cb.onFail(kind, ResponseGuard.message(kind, Settings.label(name())));
                    }
                });
        }
        String tail = question.length() > 40 ? question.substring(question.length() - 40) : question;
        web.evaluateJavascript(
            JS_READ + "(" + AiRunnerUtil.jsStr(tail) + "," + baseCount + "," + AiRunnerUtil.jsStr(baseText) + ")",
            r -> {
            web.evaluateJavascript(
                "(function(){var ns=document.querySelectorAll('.ds-assistant-message-main-content').length;" +
                "var m=document.querySelectorAll('.ds-markdown').length;" +
                "var b=(document.body.innerText||'').length;" +
                "var ta=document.querySelector('textarea');" +
                "var u=(location.pathname||'').slice(-18);" +
                "return 'ns='+ns+'|md='+m+'|body='+b+'|ta='+(ta?ta.value.length:-1)+'|u='+u+'|base=" + baseCount + "|baseLen=" + baseText.length() + "';})()",
                dr -> android.util.Log.i("AI", "diag=" + dr));            String t = AiRunnerUtil.unquote(r);
            android.util.Log.i("AI", "poll len=" + (t == null ? -1 : t.length()));
            if (t != null && t.length() > 4 && !t.equals(last)) {
                last = t;
                lastChange = System.currentTimeMillis();
                cb.onProgress("AI 正在回答… " + t.length() + " 字");
            }
            boolean stable = last.length() > 4 && System.currentTimeMillis() - lastChange > 2500;
            if (stable) {
                running = false;
                cb.onStage(3);
                cb.onAnswer(AiRunnerUtil.tidy(last));
            } else {
                ui.postDelayed(this::poll, 1200);
            }
        });
    }

    /** 开会期间反复掐键盘：WebView 会自己显式请求输入法，只掐一次不够。 */
    private Runnable hideTick;

    private void startHideTicker() {
        if (hideTick == null) {
            hideTick = new Runnable() {
                @Override public void run() {
                    if (!running) return;
                    hideKeyboard();
                    ui.postDelayed(this, 700);
                }
            };
        }
        ui.removeCallbacks(hideTick);
        ui.postDelayed(hideTick, 700);
    }

    /** 隐藏的 WebView 一聚焦输入框，输入法就会弹出来烦人。 */
    private void hideKeyboard() {
        try {
            if (web == null) return;
            android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager)
                    act.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(web.getWindowToken(), 0);
        } catch (Throwable ignored) { }
    }

    @Override public void cancel() { running = false; }

    @Override public void destroy() {
        running = false;
        if (web != null) { web.destroy(); web = null; }
    }

    @Override public boolean alive() { return web != null; }

    @Override public android.view.View page() { return web; }

    /** 渲染进程被系统回收：标记不可用，让会议降级。 */
    private void onWebDied() {
        boolean was = running;
        running = false;
        web = null;
        AiProvider.Cb c = cb;
        cb = null;
        android.util.Log.e("AI", name() + " web died, wasRunning=" + was);
        // 注意：这里不能说"跳过"——上层会先重试，只有重试用尽才真的跳过。
        if (was && c != null) c.onFail("浏览器进程被系统回收（内存不足）");
    }

    private static final String JS_FILL =
        "(function(text){var ta=document.querySelector('textarea');if(!ta)return 'no';" +
        "ta.focus();var set=Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype,'value').set;" +
        "set.call(ta,text);ta.dispatchEvent(new Event('input',{bubbles:true}));return 'ok';})";

    private static final String JS_SEND =
        "(function(){var ta=document.querySelector('textarea');if(!ta)return 'no';" +
        "ta.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true}));" +
        "var bs=document.querySelectorAll('div[role=button],button');" +
        "for(var i=bs.length-1;i>=0;i--){var b=bs[i];var t=(b.innerText||'').trim();" +
        "if(t===''){try{b.click();return 'clicked';}catch(e){}}}" +
        "return 'enter';})()";

    private static final String JS_READ =
        "(function(q,base,baseText){" +
        // ★ 2026-11-09：开了「深度思考」之后，思考过程也渲染成 .ds-markdown
        //   （父容器 class 含 ds-think-content），如果只取"最后一个 .ds-markdown"，
        //   思考阶段读到的其实是推理独白；推理中途停顿 >2.5 秒就会被当成"说完了"存进备忘。
        //   实测结构：答案块的 class 是 ds-assistant-message-main-content，是确定性判据。
        //   所以优先取它；老会话 / 无思考块时再退回原来的选择器。
        "var ns=document.querySelectorAll('.ds-assistant-message-main-content');" +
        "if(ns.length===0){" +
        // 有思考块、但答案块还没出来 ⇒ 说明还在思考。这时**必须返回空**，
        //   否则读的是推理独白，推理中途停顿 >2.5 秒就会被当成"说完了"存进备忘。
        "  if(document.querySelector('.ds-think-content')){ return ''; }" +
        "  ns=document.querySelectorAll('.ds-markdown, .markdown-body');" +
        "}" +
        // ★ 2026-11-10：「块数 > 基线」不足以判断"新答案出来了"——圆桌第 9 步（写结论）
        //   就是这样把上一轮的改题内容存成了结论。改用内容基线：取最后一块，
        //   只有它的原文和发送前那块不一样，才算新答案。
        "if(ns.length===0){var b=document.body.innerText||'';var i=b.lastIndexOf(q);" +
        "var bt=i>=0?b.substring(i+q.length).trim():'';" +
        "if(bt===baseText){return '';}return bt;}" +
        "var root=ns[ns.length-1];" +
        "var out=[];" +
        "var SEL=/^(P|LI|H1|H2|H3|H4|H5|PRE|BLOCKQUOTE|TD)$/;" +
        // 只取最外层：<li><p>X</p></li> 里 p 不再单独取一遍（否则每段出现两次）
        "function nested(e){var pn=e.parentElement;while(pn&&pn!==root.parentElement){" +
        "if(SEL.test(pn.tagName))return true;pn=pn.parentElement;}return false;}" +
        "var els=root.querySelectorAll('p, li, h1, h2, h3, h4, h5, pre, blockquote, td');" +
        "for(var k=0;k<els.length;k++){var el=els[k];" +
        "if(nested(el))continue;" +
        "var tx=(el.innerText||'').replace(/\\s+$/,'').replace(/^\\s+/,'');" +
        "if(!tx)continue;" +
        "if(/^-?\\s*\\d{1,2}$/.test(tx))continue;" +
        "if(tx==='-'||tx==='*'||tx==='·')continue;" +
        // 用 "•" 而不是 "·"：tidy() 会把行首的 ·/-/* 当残留符号剥掉，"•" 不会
        "if(el.tagName==='LI'){out.push('• '+tx);}else{out.push(tx);}" +
        "}" +
        "var raw=(root.innerText||'').trim();" +
        // 还是发送前的那一块 ⇒ 新答案还没渲染出来，返回空继续等（别把旧的当新的）
        "if(raw===baseText){return '';}" +
        "if(out.length===0){return raw;}" +
        "return out.join('\\n');})";
}
