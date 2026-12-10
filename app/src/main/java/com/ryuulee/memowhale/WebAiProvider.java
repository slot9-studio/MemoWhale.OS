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

/**
 * 所有"网页版 AI"的公共骨架。
 *
 * 流程完全一样：加载 → 等输入框 → 填 → 发 → 每 1.2 秒读一次 → 连续 2.5 秒没变就收工。
 * 各家不同的只有三样东西，交给子类回答：
 *   ① 网址         ② 输入框怎么找   ③ 回答怎么读
 */
public abstract class WebAiProvider implements AiProvider {

    /**
     * ★ 伪装成桌面 Chrome。
     * 不这么做的话，GLM 会把 WebView 认成移动端，跳到 chatglm.cn/miniapp/ 那一套页面，
     * 桌面版验出来的选择器全部失效（2026-11-08 用 CDP 连进 App 的 WebView 才看到）。
     * 版本号跟设备 WebView 内核对齐（华为这边是 Chromium 114）。
     */
    public static final String DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
          + "Chrome/114.0.0.0 Safari/537.36";

    protected final Activity act;
    protected final Handler ui = new Handler(Looper.getMainLooper());
    protected WebView web;

    private boolean running = false;

    /*
     * ★ 2026-11-20（外部评审若依定案 B2）：把"散装字段"收进**阶段状态对象**。
     *
     * 为什么不是「一个 Phase 枚举 + reset()」：
     *   reset() 是最反人类的设计——以后每加一个字段，你 100% 会忘记把它写进 reset，
     *   于是上一轮的数据串到下一轮（幽灵状态）。这正是我们今晚 B4 出事的模式。
     * 用 new State()：每次进阶段直接换一个新对象，JVM 物理保证它是干净的，**没有忘记的机会**。
     *
     * 这一轮先收 13 个引用少的；watchState.last / injectState.baseText / injectState.baseCount 引用太多，下一轮再收。
     */
    private static final class LoadState {
        boolean loaded = false;
        int probeTries = 0;
        boolean didPre = false;
        int preTries = 0;
        boolean usedNewChat = false;
        int loadTries = 0;
        boolean loggedReady = false;
    }

    private static final class InjectState {
        int lastInjectLen = -1;
        /** 待注入/已注入的 prompt。 */
        String pending = "";
        /** 发送前"块数"。 */
        int baseCount = 0;
        /** 发送前最后一块文本（判"有没有新内容"的基线）。 */
        String baseText = "";
    }

    private static final class SendState {
        int sendRetries = 0;
        /** 本轮兜底一共点了几次（含 real-tap）。★ 硬上限：超过就停手，不许无限点。 */
        int taps = 0;
        /** 最后一次点到的目标描述（DOM 证据，停手时打进日志）。 */
        String lastTarget = "";
    }

    private static final class WatchState {
        long lastPlaceholderLog = 0;
        String lastPageUrl = "";
        /** 最后读到的文本（判"稳定"和"是不是占位"都靠它）。 */
        String last = "";
        /** 上次内容变化的时间戳。 */
        long lastChange = 0;
        /** 本轮开始时间（判超时）。 */
        long startedAt = 0;
        /** 轮询次数。 */
        int pollCount = 0;
    }

    private static final class CaptchaState {
        long deadline = 0;
        boolean waiting = false;
        long answerSince = 0;
        int resumes = 0;
    }

    private LoadState loadState = new LoadState();
    private InjectState injectState = new InjectState();
    private SendState sendState = new SendState();
    private WatchState watchState = new WatchState();
    private CaptchaState captchaState = new CaptchaState();
    /** 上一次打印"读到占位文本"的时间（防刷屏）。 */
    private AiProvider.Cb cb;

    /** 要加载的网址 */
    protected abstract String url();

    /** 找输入框的 JS（返回元素或 null） */
    protected abstract String inputJs();

    /** 回答区的选择器（怎么读由基类统一处理） */
    protected abstract String readSelector();

    /** 流式输出停多久算说完（GLM 分段停顿久，子类可加长） */
    protected long stableMs() { return 2500; }

    /**
     * ★ 2026-11-19 真机（用户："为什么不等答案稳定了再读"）：
     *   "稳定"这个判据有个洞 —— 元宝思考时会**稳定地显示**「深度思考中」（7 个字），
     *   长度 > 4、2.5 秒不变 ⇒ 被判成"答案稳定了"，把占位文本当答案收下，
     *   打分 0 分，结论里还出现"主推另一家（多 N 分）"的强裁。
     *
     *   所以"稳定"之外还要问一句：**这真的是答案吗？**
     *   · 太短（< minAnswerChars）且命中占位词 → 不算答案，继续等
     *   · 长文本一律算真答案（正文里出现"思考"两个字太正常，不能误伤）
     */
    protected boolean looksLikePlaceholder(String s) {
        if (s == null) return true;
        String x = s.replaceAll("\\s+", "");
        if (x.length() >= 40) return false;
        return x.matches(".*(思考|生成中|正在生成|正在输入|输入中|加载|请稍候|稍等|排队|搜索|检索|阅读|联网|Thinking|Generating|Loading|Searching|Reading).*");
    }

    /** 一份"真答案"至少要有这么多字（低于此只可能是占位或残答）。 */
    protected int minAnswerChars() { return 40; }

    protected WebAiProvider(Activity a, FrameLayout host) {
        act = a;
        WebView.setWebContentsDebuggingEnabled(true);   // 以后可以用 adb forward + CDP 远程看它
        web = new KeyboardlessWebView(a);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUserAgentString(DESKTOP_UA);   // ★ 必须伪装桌面：否则 GLM 会跳到 /miniapp/ 那套页面
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String u) { loadState.loaded = true; }

            /** ★ 不接这个，渲染进程被系统回收时整个 App 会被杀（见 WebViewGuard 注释）。 */
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                return WebViewGuard.bury(v, d, WebAiProvider.this::onWebDied);
            }
        });
        // ★ 不要用 translationY=20000 藏！那会让 visible rect 为空、compositor 整层剔除，
        //   页面被当成 hidden —— 异步 UI（比如发送按钮）就永远不刷新。
        //   正确姿势：留在屏幕内、小尺寸、有焦点、alpha 极小，再用不透明 View 盖住。
        // ★ 2026-11-09：原来是 setFocusable(false)（为防弹键盘）。豆包指出这是错的改法：
        //   不可聚焦会让 requestFocus() 直接返回 false、document.hasFocus() 为假，
        //   而有些前端把"用户在场"当作"允许同步"的软条件，false 时降级成"稍后同步"。
        //   正确做法：保持可聚焦，只用 setShowSoftInputOnFocus(false) 掐掉软键盘。
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        // ★ 2026-11-14：注释里写的 setShowSoftInputOnFocus(false) 是**错的**——
        //   WebView 根本没有这个方法（那是 TextView 的），编译就会报"找不到符号"。
        //   真正管用的是 KeyboardlessWebView 的 onCheckIsTextEditor() = false，
        //   以及界面层的定时压键盘（见 CircleDetailActivity 的 imeGuard）。
        web.setAlpha(0.01f);
        // 隐藏 WebView 不要进无障碍树：否则 uiautomator dump 会被整页网页正文撑爆
        // （实测 500KB+，控件被截断，连自己的按钮都读不到），也避免读屏软件念出网页内容。
        web.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // ★ 2026-11-08 深夜：原来 64×64 **物理**像素，dpr=2 ⇒ 视口只有 32 CSS px。
        //   实测：豆包的输入框 offsetWidth=0（被极窄视口压扁）、height 只有 24。
        //   豆包（她本人）的建议：先把视口改成 360×480，别的都别动，再跑一次原来的合成回车。
        //   理由：**视口宽度直接决定 DOM 树**，64px 宽命中响应式折叠规则，
        //   我们抓到的根本不是桌面版 DOM（发送按钮有的版本干脆不挂载）。
        //   注意：这里单位是物理像素，所以乘 density。
        // ★ 2026-11-09 18:4x 定稿：360×480dp + 放**最底层**。
        //   排查记录：真正的原因是**豆包弹了人机验证**（用户截图后一眼看到），
        //   不是遮挡/焦点/UA/视口。所以：
        //   · 尺寸要够大（64×64 物理像素 = 32 CSS px，会把输入框压成 0 宽）
        //   · 必须放最底层（放上层 = 全屏吃掉用户所有点击，实测过）
        int w = (int) (360 * act.getResources().getDisplayMetrics().density);
        int h = (int) (480 * act.getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        // ★ 2026-11-09 00:0x 对照实验：先放到最上层、右下角
        //   依据：隐藏 WebView（index 0，被 Activity 内容整块盖住）里发消息，
        //   会话只建出 local_xxx（本地草稿），服务端没建；
        //   而全屏未被遮挡的登录窗口里发同样的话，桌面端列表立刻多出一条「问候」。
        //   ⇒ 怀疑"被盖住"影响了它的发送链路。放上层 + 挪到右下角避开常点的按钮。
        lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        host.addView(web, 0, lp);      // index 0 = 最底层，不抢触摸
        web.requestFocus();
        // 可聚焦但不要弹键盘：Window 的 softInputMode 已在 Main/Detail 设成 ALWAYS_HIDDEN，
        // 这里再补一刀，防止个别 ROM 在 requestFocus 后闪一下键盘。
        try {
            android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager)
                    act.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(web.getWindowToken(), 0);
        } catch (Throwable ignored) { }
        web.loadUrl(url());
    }

    @Override
    public void ask(String prompt, AiProvider.Cb c) {
        if (web == null) { c.onFail("这家 AI 的页面已被系统回收，需要重开会话"); return; }
        cb = c;
        running = true;
        /*
         * ★ 2026-11-20（B2）：每次提问**整组换新对象**，而不是逐字段手写复位。
         *   逐字段复位的问题：以后加一个字段，你 100% 会忘记写在这里（幽灵状态）。
         *   换新对象则由 JVM 保证干净 —— 没有"忘记"的机会。
         */
        watchState = new WatchState();
        loadState = new LoadState();
        injectState = new InjectState();
        sendState = new SendState();
        captchaState = new CaptchaState();
        String reset = preAskResetJs();
        if (reset != null) web.evaluateJavascript(reset, null);
        watchState.startedAt = System.currentTimeMillis();
        startHideTicker();
        cb.onProgress("正在连接 " + name() + "…");
        ui.postDelayed(this::kick, 900);
        // ★ 独立看门狗：不依赖 poll 链。2026-11-11 实测某次 Kimi 生成被中断后，
        //   poll 不再产生任何回调，180 秒超时也没触发 ⇒ 会议永久卡死。
        ui.postDelayed(this::watchdog, timeoutMs() + 3000);
        final String q = prompt;
        this.injectState.pending = q;
    }

    /** 发送前页面上已有几块回答 —— 只留作日志，判断"有没有新答案"不再靠它 */
    /**
     * 发送前最后一块回答的原文。新答案必须和它不一样。
     * ★ 2026-11-11：块数会漂，内容不会。长会话里页面会卸掉旧块，
     *   块数一掉，"最后一块"就退回到旧内容上 —— DeepSeek 写结论时取成上一轮改题内容就是这个原因。
     *   那一家当时改掉了，Kimi / 豆包 / GLM 还留着旧判据。
     */

    /** 问之前要先做的一步（比如 GLM 要先把上一段对话关掉，否则它会接着旧的话题答）。 */
    protected String preAskJs() { return null; }

    /** 预处理最多试几次。多步交互（打开菜单→选档位→点新对话）要放宽。 */
    protected int preAskTries() { return 4; }

    /** 每次提问前把预处理用到的页面状态标记清掉，否则第二次提问会被上一轮的标记骗过去。 */
    protected String preAskResetJs() { return null; }
    /** 这一问之前点过「新对话」⇒ 页面上不该有任何旧块，基线必须是 0 */



    private void kick() {
        if (!running || web == null) return;
        if (!loadState.loaded) {
            // ★ 这条原来是静默无声重试 —— 2026-11-08 豆包接入就是卡在这里，
            //   三条日志之后什么都没有，连"是没加载完还是找不到输入框"都分不清。
            if (loadState.loadTries % 5 == 0) {
                android.util.Log.i("AI", name() + " waiting page load #" + loadState.loadTries);
            }
            loadState.loadTries++;
            ui.postDelayed(this::kick, 800);
            return;
        }
        if (!loadState.loggedReady) {
            loadState.loggedReady = true;
            web.evaluateJavascript(
                "(function(){return document.visibilityState+'|'+innerWidth+'x'+innerHeight"
              + "+'|hasFocus='+document.hasFocus();})()",
                r -> android.util.Log.i("AI", name() + " env=" + r));
        }
        String pre = preAskJs();
        if (pre != null && !loadState.didPre) {
            if (loadState.preTries >= preAskTries()) { loadState.didPre = true; return; }   // 找不到也认了，别卡死
            loadState.preTries++;
            web.evaluateJavascript(pre, r -> {
                android.util.Log.i("AI", name() + " pre=" + r + " try=" + loadState.preTries);
                // 只有拿到明确的 'ready' 才算做完；其它返回（none/think-open/newchat…）
                // 都表示"推进一步，还需要再来一次"。多步预处理（如 GLM 先调思考强度再新对话）靠这个。
                if (r != null && r.contains("ready")) {
                    loadState.didPre = true;
                    ui.postDelayed(this::kick, 1500);
                } else {
                    if (r != null && r.contains("newchat")) loadState.usedNewChat = true;  // 只认真的开了新对话
                    ui.postDelayed(this::kick, 1200);
                }
            });
            return;
        }
        web.evaluateJavascript(
            "(function(){var el=" + inputJs() + ";return el?'yes':'no';})()",
            r -> {
                if (!running) return;
                android.util.Log.i("AI", name() + " probe=" + r + " tries=" + loadState.probeTries);
                if (r != null && r.contains("yes")) {
                    loadState.probeTries = 0;
                    fill();
                } else if (loadState.probeTries++ < 14) {
                    cb.onProgress("正在打开 " + name() + "…");
                    ui.postDelayed(this::kick, 900);
                } else {
                    android.util.Log.i("AI", name() + " probe gave up after " + loadState.probeTries + " tries");
                    running = false;
                    cb.onNeedLogin();
                }
            });
    }

    private void fill() {
        cb.onStage(1);
        cb.onProgress("正在发送…");
        // ★ 先聚焦输入框
        web.evaluateJavascript("(function(){var el=" + PICK_INPUT
                + ";if(!el)return 'no';el.focus();try{el.select();}catch(e){}return 'ok';})()", r -> {
            // ★ 先量基线：页面上现在已经有几块回答。之后只认比它新的，
            //   否则会抓到上一段对话的最后一块（实测踩过：存进去的是别人的数学题答案）。
            web.evaluateJavascript("(function(){var ns=document.querySelectorAll("
                    + AiRunnerUtil.jsStr(readSelector()) + ");"
                    + "var ex=" + AiRunnerUtil.jsStr(skipInSelector() == null ? "" : skipInSelector()) + ";"
                    + "var keep=[];for(var i=0;i<ns.length;i++){if(ex&&ns[i].closest&&ns[i].closest(ex))continue;keep.push(ns[i]);}"
                    + "return keep.length+'\\n'+(keep.length?(keep[keep.length-1].innerText||'').trim():'');})()", cnt -> {
                String raw = AiRunnerUtil.unquote(cnt);
                int cut = raw == null ? -1 : raw.indexOf('\n');
                try {
                    injectState.baseCount = cut < 0 ? Integer.parseInt(raw) : Integer.parseInt(raw.substring(0, cut).trim());
                } catch (Exception e) { injectState.baseCount = 0; }
                injectState.baseText = cut < 0 ? "" : raw.substring(cut + 1).trim();
                // ★ 2026-11-09 圆桌首跑抓到的真 bug：
                //   点「新对话」之后，页面可能还没清空，我们量到的 injectState.baseCount 是**旧对话**的块数（实测 =1）。
                //   新对话清空后，新答案变成第 1 块，而轮询只认 "> injectState.baseCount" 的块 ⇒ 永远读不到 ⇒ 必然超时。
                //   既然刚点了新对话，正确基线就是 0，不是旧页面的块数。
                if (loadState.usedNewChat && injectState.baseCount > 0) {
                    android.util.Log.i("AI", name() + " base reset " + injectState.baseCount + " -> 0 (new chat)");
                    injectState.baseCount = 0;
                    injectState.baseText = "";
                }
                android.util.Log.i("AI", name() + " base=" + injectState.baseCount + " baseLen=" + injectState.baseText.length());
                doPaste();
            });
        });
    }

    private void doPaste() {
            // ★ 注入文本：换掉剪贴板粘贴（它不稳定，粘贴成功与否看运气）。
            //   豆姐的建议：中文优先的编辑器常常只在 compositionend 提交，
            //   所以要按 compositionstart → update → end → input → change 的顺序补一遍。
            web.evaluateJavascript(
                "(function(){" +
                "var el=" + PICK_INPUT + ";if(!el)return 'no';" +
                "el.focus();" +
                "try{el.select&&el.select();}catch(e){}" +
                "document.execCommand('insertText',false," + AiRunnerUtil.jsStr(injectState.pending) + ");" +
                "var t=" + AiRunnerUtil.jsStr(injectState.pending) + ";" +
                "try{" +
                "  el.dispatchEvent(new CompositionEvent('compositionstart',{bubbles:true,data:''}));" +
                "  el.dispatchEvent(new CompositionEvent('compositionupdate',{bubbles:true,data:t}));" +
                "  el.dispatchEvent(new CompositionEvent('compositionend',{bubbles:true,data:t}));" +
                "}catch(e){}" +
                "try{el.dispatchEvent(new InputEvent('beforeinput',{inputType:'insertText',data:t,bubbles:true,cancelable:true}));}catch(e){}" +
                "el.dispatchEvent(new Event('input',{bubbles:true}));" +
                "el.dispatchEvent(new Event('change',{bubbles:true}));" +
                "var v=(el.value!==undefined?el.value:(el.innerText||''));" +
                "return 'ok:'+v.length+':'+(v.indexOf('事情经过')>=0?'hasPrompt':'NOT');})()",
                r -> {
                    android.util.Log.i("AI", name() + " inject=" + r);
                    hideKeyboard();
                    ui.postDelayed(() -> {
                        if (!running || web == null) return;
                        sendWhenStable(0);
                        hideKeyboard();
                        cb.onStage(2);
                        cb.onProgress("AI 正在回答…");
                        // ⚠️ 2026-11-11 对照实验：临时关掉"发出去之后再回查重发"。
                        //   怀疑它才是让 Kimi 中止生成的真凶（生成中那个位置变成停止键）。
                        if (!"kimi".equals(name())) {
                            ui.postDelayed(this::retrySendIfStuck, 1500);
                        }
                        ui.postDelayed(this::poll, 2200);
                    }, 600);
                });
    }

    /**
     * ★ 2026-11-19 真机（豆包卡在输入框没发出去）：
     *   日志显示注入刚完就点发送时，输入框文字还在长（stuck:1527 → stuck:1590），
     *   那一刻的点击等于点早了 —— 它会落在一个"还没启用"的按钮上，之后文字继续写，
     *   于是永远停在"有字没发"的状态。
     *
     * 现在：**等输入框内容连续两次不变**再发；最多等 4 秒，等不到也照发（并打日志）。
     */
    private void sendWhenStable(int tries) {
        if (!running || web == null) return;
        web.evaluateJavascript(
            "(function(){var el=" + PICK_INPUT + ";if(!el)return '-1';" +
            "var v=(el.value!==undefined?el.value:(el.innerText||''));return String(v.length);})()",
            r -> {
                if (!running || web == null) return;
                int n = 0;
                try { n = Integer.parseInt(AiRunnerUtil.unquote(r).replaceAll("[^0-9]", "")); } catch (Exception e) { }
                if (n == injectState.lastInjectLen && tries > 0) {
                    android.util.Log.i("AI", name() + " inject-stable len=" + n + " tries=" + tries);
                    sendNow();
                    return;
                }
                injectState.lastInjectLen = n;
                if (tries >= 10) {
                    android.util.Log.i("AI", name() + " inject-unstable len=" + n + " 等了 4 秒仍变，照发");
                    sendNow();
                    return;
                }
                ui.postDelayed(() -> sendWhenStable(tries + 1), 400);
            });
    }

    /** 上一次读到的输入框长度（判"注入是否写完"用）。 */

    /**
     * 发送一步。
     *
     * ★ 2026-11-11 真机对照实验（决定性）：同一段 1956 字的 prompt，
     *   · 走"合成 Enter + 真实点按钮" —— Kimi 收下消息后**中止生成**（页面出现「已停止内容生成」）
     *   · 走**真实点击发送按钮** —— Kimi 正常答完整整一份
     *   所以优先真实点击；找不到按钮（页面还没挂上发送键）才退回合成 Enter。
     */
    /**
     * 这一家是不是"点按钮不灵、派发 Enter 才灵"。
     *
     * ★ 2026-11-16 00:04 真机日志（16 MiB 缓冲第一次派上用场）：
     *   `send=real-tap 316,436` → `send-stuck` → `send-retry=tap` → `send-stuck` →
     *   `send-fallback enter` → 才真正发出去。
     *   也就是**按发送键点两次都无效，Enter 一次就成**。所以对这类站把它放到前面，
     *   省掉那两轮 ~4 秒的无效点击。子类覆盖即可。
     */
    protected boolean enterFirst() { return false; }

    private void sendNow() {
        if (enterFirst()) {
            web.dispatchKeyEvent(new android.view.KeyEvent(0, 0,
                    android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER, 0));
            web.dispatchKeyEvent(new android.view.KeyEvent(0, 0,
                    android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER, 0));
            android.util.Log.i("AI", name() + " send=key(enter-first)");
            ui.postDelayed(this::retrySendIfStuck, 1500);
            return;
        }
        web.evaluateJavascript(
            "(function(){var c=document.querySelector('.send-button-container, [class*=send-button], button[class*=send]');" +
            "if(!c)return '';var t=(c.innerText||c.getAttribute('aria-label')||'').trim();" +
            "if(/停止|stop/i.test(t))return 'STOP';" +
            "var r=c.getBoundingClientRect();" +
            "return (r.x+r.width/2)+','+(r.y+r.height/2);})()",
            r -> {
                if (!running || web == null) return;
                String pt = AiRunnerUtil.unquote(r);
                if (pt != null && pt.contains(",")) {
                    try {
                        String[] xy = pt.split(",");
                        tapCss(Float.parseFloat(xy[0]), Float.parseFloat(xy[1]));
                        android.util.Log.i("AI", name() + " send=real-tap " + pt);
                        return;
                    } catch (Exception ignored) { }
                }
                // 没有可用按钮：退回合成 Enter（有的站点只有回车能发）
                web.dispatchKeyEvent(new android.view.KeyEvent(0, 0,
                        android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER, 0));
                web.dispatchKeyEvent(new android.view.KeyEvent(0, 0,
                        android.view.KeyEvent.ACTION_UP, android.view.KeyEvent.KEYCODE_ENTER, 0));
                android.util.Log.i("AI", name() + " send=key(no-button)");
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

    /** 隐藏的 WebView 一聚焦输入框，输入法就会弹出来烦人 —— 注入前后都掐一下。 */
    private void hideKeyboard() {
        try {
            if (web == null) return;
            android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager)
                    act.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(web.getWindowToken(), 0);
        } catch (Throwable ignored) { }
    }

    /**
     * 用**真实触摸事件**点页面上的一个坐标（CSS px）。
     * 2026-11-10 实测（Kimi）：合成 Enter 和 JS click 都过不了它前端的 isTrusted 检查 ——
     * 点击返回 clicked，页面却毫无反应；而 adb 的真实点击一按下就去执行了。
     */
    private void tapCss(float cssX, float cssY) {
        float d = act.getResources().getDisplayMetrics().density;
        tapViewPx(cssX * d, cssY * d);
    }

    /**
     * 在 WebView 的**视图坐标**上按一下（x/y 已经是 view px，不再乘 density）。
     * 
     * ★ 2026-11-20（外部评审若依定案 A2/A3/A4/A5）：原来只有 DOWN + UP 两个事件，
     * 而且 source 是 SOURCE_UNKNOWN —— Chromium 会把来源不明的事件降级处理（甚至当鼠标），
     * 这就是『挣扎 1~2 次才发出去』的主因。现在补三样：
     * ① setSource(SOURCE_TOUCHSCREEN)：声明这是触摸，内核才按触摸路径处理；
     * ② 中间插一个 ACTION_MOVE（+30ms、偏 0.5px）：真人不可能 DOWN/UP 坐标 100% 咬合且无移动，
     *    很多前端风控就卡这一条；
     * ③ 派发前 requestFocus()：WebView 在 index 0 且被遮挡时不在焦点链上，
     *    内核为省电会降级宏任务，事件可能被延后甚至丢弃。
     * DOWN/MOVE/UP 共用同一个 downTime —— 真实触摸就是这样。
     */
    private void tapViewPx(float x, float y) {
        try {
            web.requestFocus();
            final long downTime = android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent dn = android.view.MotionEvent.obtain(
                    downTime, downTime, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
            dn.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            web.dispatchTouchEvent(dn);
            android.view.MotionEvent mv = android.view.MotionEvent.obtain(
                    downTime, downTime + 30, android.view.MotionEvent.ACTION_MOVE, x + 0.5f, y + 0.5f, 0);
            mv.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            web.dispatchTouchEvent(mv);
            final android.view.MotionEvent fdn = dn, fmv = mv;
            web.postDelayed(() -> {
                android.view.MotionEvent up = android.view.MotionEvent.obtain(
                        downTime, android.os.SystemClock.uptimeMillis(),
                        android.view.MotionEvent.ACTION_UP, x + 0.5f, y + 0.5f, 0);
                up.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
                web.dispatchTouchEvent(up);
                fdn.recycle(); fmv.recycle(); up.recycle();
            }, 60);
            android.util.Log.i("AI", name() + " tap(down+move+up) view=(" + x + "," + y + ") src=TOUCHSCREEN focus=req");
        } catch (Throwable ignored) { }
    }

    /**
     * 独立看门狗：只在"还在跑且真的超时"时才判失败。
     *
     * ★ 2026-11-11 真机：Kimi 的页面出现「已停止内容生成」后，poll 链再没有任何回调，
     *   连 poll 里那条 180 秒超时检查都没跑到 ⇒ 会议永久停在「AI 正在回答」。
     *   所以超时不能只绑在 poll 上，必须有一条独立的延时任务。
     */
    private void watchdog() {
        if (!running) return;
        long elapsed = System.currentTimeMillis() - watchState.startedAt;
        if (elapsed < timeoutMs()) return;
        running = false;
        AiProvider.Cb c = cb;
        android.util.Log.i("AI", name() + " watchdog timeout " + elapsed + "ms");
        if (c != null) c.onFail(RetryPolicy.timeoutMessage(name(), timeoutMs() / 1000));
    }

    /** 重发最多两次：别变成每 1.5 秒点一下，那不叫重试，叫骚扰。 */

    /**
     * 关掉挡住发送按钮的弹窗。
     *
     * ★ 2026-11-11 真机：GLM 会弹「双十一积分加赠」，底部一个「我知道了」。
     *   它盖住发送按钮 ⇒ 注入成功、发送失败、页面零变化，外面看着像卡死。
     *   只点**文字完全等于**这几个词的按钮，避免误点页面上的正经内容。
     */
    private void dismissPopupThenRetry() {
        if (!running || web == null) return;
        web.evaluateJavascript(
            "(function(){var want=['我知道了','知道了','关闭'];" +
            "var els=[].slice.call(document.querySelectorAll('button,a,div[role=button],span'));" +
            "for(var i=0;i<els.length;i++){var t=(els[i].innerText||'').trim();" +
            "if(want.indexOf(t)>=0){try{els[i].click();return 'closed:'+t;}catch(e){}}}" +
            "return '';})()",
            r -> {
                if (!running || web == null) return;
                String s = AiRunnerUtil.unquote(r);
                if (s != null && s.startsWith("closed")) {
                    android.util.Log.i("AI", name() + " popup " + s + " -> retry send");
                    if (sendState.sendRetries++ < 2) ui.postDelayed(this::retrySendIfStuck, 1200);
                } else {
                    android.util.Log.i("AI", name() + " popup none");
                }
            });
    }

    /** 发出去之后回查：输入框里的字还在 ⇒ 合成 Enter 没生效，改点发送按钮。 */
    private void retrySendIfStuck() {
        if (!running || web == null) return;
        // ★ 2026-11-11 真机：豆包在生成过程中，输入框里的字还没被清掉，
        //   于是我们每 1.5 秒又去点一次"发送"——生成中那个位置常常就是停止键。
        //   Kimi 就是这样被点停的（装了 STOP 文字检查仍然复现，说明它的停止键不在那个选择器里）。
        //   所以再加一道**与选择器无关**的保险：内容已经开始流出来了，就不要再去碰按钮。
        // ★ 2026-11-15 真机事故（用户亲眼看到）：豆包那一轮**文字进了输入栏但没发出去**，
        //   用户在故障页手动点发送，她立刻回答 —— 说明只差这一下，我们却没补点。
        //   根因就是下面这个判断：`watchState.last` 存的是**上一轮那条旧答案**，长度早就 > 4，
        //   于是被当成"正在生成"，永远不再点发送，干等到 120 秒超时。
        //   正确判据：只有内容**与发送前的基线不同**（= 真的出现了新内容）才算生成中。
        boolean newerThanBaseline = watchState.last != null && watchState.last.length() > 4
                && (injectState.baseText == null || !watchState.last.equals(injectState.baseText));
        if (newerThanBaseline) {
            android.util.Log.i("AI", name() + " send-retry=生成中(len=" + watchState.last.length() + ") 不再点");
            return;
        }
        web.evaluateJavascript(
            "(function(){var el=" + PICK_INPUT + ";if(!el)return 'gone';" +
            "var v=(el.value!==undefined?el.value:(el.innerText||''));" +
            "return v.length>0?'stuck:'+v.length:'sent';})()",
            r -> {
                if (!running || web == null) return;
                String s = AiRunnerUtil.unquote(r);
                if (s == null || !s.startsWith("stuck")) return;
                // ★ 2026-11-15：第一轮试点按钮；第二轮起改用与选择器无关的 JS 兜底
                //   （按"发送"文字点 / 在编辑区派发 Enter）。豆包那轮就是死在"只认 class"上。
                if (sendState.sendRetries >= 1) {
                    android.util.Log.i("AI", name() + " send-stuck " + s + " -> js-fallback");
                    sendFallbackJs();
                    return;
                }
                android.util.Log.i("AI", name() + " send-stuck " + s + " -> real-tap");
                web.evaluateJavascript(
                    // ★ 2026-11-11 真机事故：生成中那个位置会变成「停止」按钮，
                    //   我们每 1.5 秒点一次 ⇒ 把 Kimi 的回答点了停止（页面出现「已停止内容生成」）。
                    //   所以先读按钮文字，含"停止/stop"就绝不点。
                    "(function(){var c=document.querySelector('.send-button-container, [class*=send-button], button[class*=send]');" +
                    "if(!c)return '';var t=(c.innerText||c.getAttribute('aria-label')||'').trim();" +
                    "if(/停止|stop/i.test(t))return 'STOP';" +
                    "var r=c.getBoundingClientRect();" +
                    "return (r.x+r.width/2)+','+(r.y+r.height/2);})()",
                    r2 -> {
                        String pt = AiRunnerUtil.unquote(r2);
                        if ("STOP".equals(pt)) {
                            android.util.Log.i("AI", name() + " send-retry=stop-btn 跳过（正在生成）");
                            return;
                        }
                        if (pt == null || !pt.contains(",")) {
                            android.util.Log.i("AI", name() + " send-retry=no-btn");
                            // ★ 2026-11-11 真机：GLM 弹"双十一积分加赠"营销弹窗盖住发送按钮，
                            //   注入成功但发不出去，页面毫无变化 —— 看起来像卡死。
                            dismissPopupThenRetry();
                            return;
                        }
                        try {
                            String[] xy = pt.split(",");
                            tapCss(Float.parseFloat(xy[0]), Float.parseFloat(xy[1]));
                            android.util.Log.i("AI", name() + " send-retry=tap " + pt);
                            // 再回查一次：还没清空就说明它压根没收（比如排队满），最多补两次
                            if (sendState.sendRetries++ < 2) ui.postDelayed(this::retrySendIfStuck, 1500);
                        } catch (Exception e) {
                            android.util.Log.i("AI", name() + " send-retry=parse-err");
                        }
                    });
            });
    }

    /**
     * 发送兜底（第二招起）：不依赖任何 class 选择器。
     *
     * 2026-11-15 用户实测：豆包那轮**文字留在输入框里没发出去**，我们的按钮选择器没命中，
     * 于是干等到超时。所以除了点按钮，再加两条与 DOM 结构无关的路：
     *   ① 按**可见文字**找「发送 / Send / 发送消息」并 click()
     *   ② 在编辑区上派发 Enter（keydown→keypress→keyup，bubbles）
     * 两者都不保证成功，但比"只认 class 名"多两条活路。
     */
    /**
     * 与选择器无关的"最后一招"：找到发送键并点它。
     *
     * ★ 2026-11-19 真机事故（用户："豆包的问题卡在输入框里没发出去"）：
     *   豆包的发送键是**纯图标圆钮**（蓝色 ↑，没有文字、没有 aria-label），
     *   而旧版兜底只按 innerText/aria-label 精确等于「发送/Send」去找 —— 永远找不到；
     *   退回"合成 Enter"又被它的编辑器吃掉（`send-fallback enter` 连打 4 次，输入框文字 2787 字纹丝不动）。
     *
     * 现在的顺序：
     *   ① 按钮：class/aria/data 里带 send 的 → 优先；否则取**离输入框最近、且可见可用**的按钮
     *   ② window 级 Enter（有些框架只监听 window，不听编辑器）
     *   ③ 都没有就返回空，让上层打日志（不静默）
     */
    /**
     * 与选择器无关的"最后一招"：**量坐标，派发真实触摸**。
     *
     * ★ 2026-11-19 真机三次迭代才找到真因（豆包文字卡在输入框发不出去）：
     *   ① 旧兜底按 innerText/aria-label 找「发送」→ 豆包的发送键是**纯图标圆钮**，没有文字，找不到；
     *   ② 按 class 带 send 找 → 点到**外层包裹 DIV**，`.click()` 无效；
     *   ③ 向内钻到 BUTTON 并派发 10 个 pointer/mouse 事件 → **仍然无效**（合成事件不被信任）。
     *
     * 结论：**合成 DOM 事件对这类按钮没用，必须给它一个真触摸。**
     * 做法：JS 量出"离输入框右下角最近的小方块按钮"的矩形 → 用 dpr 换算成 WebView 视图坐标
     *      → `MotionEvent` DOWN/UP 直接发给 WebView（与手指点击同一条通道）。
     */
    /**
     * 与选择器无关的"最后一招"：量坐标 + **按真实视口比例换算** + 派发触摸。
     *
     * ★ 2026-11-19 真机定案（豆包文字卡在输入框）：
     *   · 同一天里「真实屏幕点击」能发出去（实验：adb tap (1119,1268) → 消息立刻进对话）
     *   · 而我们从程序里派发的触摸 / 合成 DOM 事件全部无效
     *   ⇒ 不是按钮坏了，是**我们算的坐标不对**。
     *   原因：会议时这个 WebView 是隐藏的，页面按默认视口（约 980 CSS px）布局，
     *        而我们按 "dpr = density" 换算（等价于假设视口 = web宽/dpr = 360），两套尺寸对不上。
     *
     *   正确换算：scale = web.getWidth() / document.documentElement.clientWidth
     *   （不看 dpr、不看缩放，直接问页面"你多宽"），再把 CSS 坐标乘上去。
     */
    private void sendFallbackJs() {
        if (!running || web == null) return;
        /*
         * ★ 2026-11-20（用户现场）：**点到输入框会弹出输入法 —— 按钮整体上移，我们手里的坐标当场作废。**
         *   所以兜底第一件事不是"点"，是**先把键盘收掉、等布局稳定**，再量坐标。
         *   原来我们上来就量、就点，量到的是"键盘弹起后"的布局，或者量完键盘才弹起来。
         */
        hideKeyboard();
        web.postDelayed(() -> sendFallbackJs2(), 260);
    }

    /** 第二步：键盘收好、布局稳定后，再量坐标并派发触摸。 */
    private void sendFallbackJs2() {
        if (!running || web == null) return;
        final String js =
            "(function(){" +
            "var ed=" + PICK_INPUT + ";if(!ed)return 'no-editor';" +
            "var er=ed.getBoundingClientRect();var best=null,bd=1e9;" +
            "var all=[].slice.call(document.querySelectorAll('button,[role=button],div'));" +
            "for(var i=0;i<all.length;i++){var e=all[i];var r=e.getBoundingClientRect();" +
            "  if(r.width<=0||r.height<=0)continue;if(r.width>100||r.height>100)continue;" +
            "  if(r.left<er.left)continue;" +
            "  var dx=r.left-er.right,dy=r.top-er.bottom;var d=Math.sqrt(dx*dx+dy*dy);" +
            "  if(d<bd){bd=d;best={x:Math.round(r.left+r.width/2),y:Math.round(r.top+r.height/2)," +
            "    tag:e.tagName,cls:String(e.className||'').slice(0,30)};}}" +
            "var de=document.documentElement;" +
            "best.cw=de.clientWidth;best.ch=de.clientHeight;" +
            /* ★ 2026-11-19 定案思路：不要"猜哪个元素是发送键"，而是**反查哪个坐标下面真压着按钮**。
             *   真手指之所以能按到，是因为它穿透了视觉浮层；合成事件只看 elementFromPoint 的最顶层。
             *   做法：在输入框右侧、下方各 70px 的方块里每 4px 试一次，找到
             *        elementFromPoint(x,y).closest('button') 非空 的那个点。
             *   找到就用它 —— 这个点等价于"手指按下去会命中按钮"。
             */
            "var found=null;" +
            /* ★ 2026-11-20 真机因果链（用户指出）：**
             *   我们点偏 → 点在输入框上 → **输入法弹起** → 按钮整体上移 → 手里坐标作废 → 再按还是空 → 超时。
             *   而原来的扫描起点 er.right-70 落在**输入框内部**，扫到的第一个"压着 button 的点"
             *   很可能就在输入框边缘 —— 于是我们自己把自己送进了那条因果链。
             *   现在：① 只在输入框**右侧外**扫（x 从 er.right+2 起）；
             *        ② 命中元素若在输入框内部（ed.contains）或就是输入框，直接丢弃；
             *        ③ 优先选"点下去不会聚焦输入框"的位置。
             */
            /*
             * ★ 2026-11-20 真机事故（alpha67）：按「离输入框最近」选按钮，选中的是普通按钮
             *   （dbd-button--type-ms），连点 4 次不但没发出去，**还把页面点跑了** ——
             *   之后 doubao 一直 waiting page load #150 → watchdog 超时。
             *   改判据：发送键几乎总在输入框**同一水平带**、**最靠右**的那个。
             *   候选必须与输入框垂直区间相交，然后取 right 最大者（不再比「距离最近」）。
             */
            "var x0=Math.min(de.clientWidth-1, er.right+2),x1=Math.min(de.clientWidth-1,er.right+140);" +
            "var bandTop=Math.max(0,er.top-6),bandBottom=Math.min(de.clientHeight-1,er.bottom+46);" +
            "for(var yy=bandTop;yy<=bandBottom;yy+=4){" +
            "  for(var xx=x0;xx<=x1;xx+=4){" +
            "    var h=document.elementFromPoint(xx,yy);if(!h)continue;" +
            "    if(h===ed||(ed.contains&&ed.contains(h)))continue;" +
            "    var b=h.closest&&h.closest('button,[role=button]');if(!b)continue;" +
            "    var rb=b.getBoundingClientRect();if(rb.width<=0||rb.height<=0)continue;" +
            "    if(!found||rb.right>found.right){" +
            "      found={x:Math.round(rb.left+rb.width/2),y:Math.round(rb.top+rb.height/2)," +
            "             right:Math.round(rb.right),tag:'PT->'+b.tagName," +
            "             cls:String(b.className||'').slice(0,30)};}}}" +
            "if(found){found.cw=de.clientWidth;found.ch=de.clientHeight;return JSON.stringify(found);}" +
            "best.hit='scan-miss';" +
            "return JSON.stringify(best);})()";
        web.evaluateJavascript(js, r -> {
            if (!running || web == null) return;
            String s = AiRunnerUtil.unquote(r);
            android.util.Log.i("AI", name() + " send-fallback raw=" + s);
            /*
             * ★ 2026-11-20 止损（当晚血的教训）：
             *   alpha67 那场连点 4 次，把豆包页面点跑了（之后一直 waiting page load → 超时）。
             *   点错一次可以怪运气，连点四五次就是我们在破坏现场。
             *   ⇒ **同一轮兜底最多点 2 次**；第 3 次只打证据（目标 DOM + 页面 URL），不再动手。
             */
            if (sendState.taps >= 2) {
                android.util.Log.i("AI", name() + " tap-giveup: 已点 " + sendState.taps
                        + " 次仍发不出去，停手。最后目标=" + sendState.lastTarget
                        + " url=" + watchState.lastPageUrl);
                return;
            }
            try {
                String clean = s == null ? "" : s.trim();
                if (clean.startsWith("{")) {
                    org.json.JSONObject o = new org.json.JSONObject(clean);
                    int cw = o.optInt("cw", 0);
                    int ww = web.getWidth();
                    float scale = (cw > 0 && ww > 0) ? (ww * 1.0f / cw) : web.getResources().getDisplayMetrics().density;
                    int cx = o.has("absx") ? o.getInt("absx") : o.getInt("x");
                    int cy = o.has("absy") ? o.getInt("absy") : o.getInt("y");
                    android.util.Log.i("AI", name() + " hit=" + o.optString("hit")
                            + " use=(" + cx + "," + cy + ")");
                    final float x = cx * scale;
                    final float y = cy * scale;
                    android.util.Log.i("AI", name() + " send-tap css=(" + o.getInt("x") + "," + o.getInt("y")
                            + ") webW=" + ww + " webH=" + web.getHeight() + " vis=" + web.getVisibility()
                            + " client=" + cw + "x" + o.optInt("ch", 0) + " scale=" + scale
                            + " -> view=(" + x + "," + y + ")");
                    sendState.taps++;
                    sendState.lastTarget = "(" + x + "," + y + ") " + o.optString("tag") + " " + o.optString("cls");
                    android.util.Log.i("AI", name() + " tap#" + sendState.taps + " -> " + sendState.lastTarget);
                    tapViewPx(x, y);   // 统一三段式（SOURCE_TOUCHSCREEN + MOVE + UP）
                } else {
                    android.util.Log.i("AI", name() + " send-tap skipped（没量到候选元素）");
                }
            } catch (Exception e) {
                android.util.Log.i("AI", name() + " send-tap parse-fail " + e);
            }
            if (sendState.sendRetries++ < 3) ui.postDelayed(this::retrySendIfStuck, 1500);
        });
    }

    /** 超时：每家快慢差很多（GLM 会自己联网搜，常常一分多钟），子类可以覆盖。 */
    protected long timeoutMs() { return 100000; }

    private void poll() {
        if (!running || web == null) return;
        // 这一轮 poll 已经开始跑了，允许下一次撞验证码时再挂一个（见 resumeReadAfterManualFix）
        captchaState.waiting = false;
        long now = System.currentTimeMillis();
        if (now - watchState.startedAt > timeoutMs()) {
            running = false;
            String extra = watchState.lastPageUrl.contains("/chat/local_")
                    ? "。页面仍停在本地会话，可能需要你去「我的 → 打开对话页」处理验证"
                    : "";
            cb.onFail(RetryPolicy.timeoutMessage(name(), timeoutMs() / 1000, extra));
            return;
        }

        // 每三轮看一次整页：发现人机验证 / 额度提示就立刻给出可执行的提示，
        // 不再干等到超时。local_ 本身不算失败，因为它在正常发送后也会出现。
        if ((watchState.pollCount++ % 3) == 0) {
            web.evaluateJavascript(
                    // ★ 2026-11-10 修：原来写的是 '\n' —— 在 Java 字符串里那是**真换行**，
                    //   拼出来的 JS 变成 location.href+'<换行>'，单引号没闭合 ⇒ 每次调用都抛
                    //   Uncaught SyntaxError（GLM 页面每 3.6 秒报一次，就是它）。
                    //   后果不是崩溃，是**整页检查静默失效**：人机验证 / 额度提示一条都抓不到。
                    "(function(){var c=document.querySelector('iframe[src*=captcha],iframe[src*=verifycenter],[class*=captcha],[id*=captcha]');" +
                "return location.href+'\\n'+(document.body.innerText||'').slice(-6000)+(c?'\\nCAPTCHA_IFRAME':'');})()",
                    gr -> {
                        if (!running) return;
                        String page = AiRunnerUtil.unquote(gr);
                        if (page == null) return;
                        int nl = page.indexOf((char) 10);
                        if (nl >= 0) watchState.lastPageUrl = page.substring(0, nl);
                ResponseGuard.Kind kindRaw = ResponseGuard.page(page);
                /*
                 * ★ 2026-11-19 B3（外部评审若依定案）：**答案区已有长文本，就绝对覆盖验证码判定。**
                 *   理由：验证码那层 DOM 是复用的，通过后常常只是去掉 class / display:none，
                 *   依赖样式反查会随网站改版击穿；而核心目的是"拿到答案"——
                 *   页面已持续吐出 >200 字正文，就说明服务端校验已过，残留标记只是前端幽灵。
                 *   （一次赋值，避免被 lambda 捕获后不可变的问题）
                 */
                int answerChars = watchState.last == null ? 0 : watchState.last.replaceAll("\\s", "").length();
                ResponseGuard.Kind kind = (kindRaw != ResponseGuard.Kind.NONE && answerChars > 200)
                        ? ResponseGuard.Kind.NONE : kindRaw;
                if (kind != kindRaw) {
                    android.util.Log.i("AI", name() + " captcha-overridden: 答案已 " + answerChars
                            + " 字，忽略残留验证码标记（原判=" + kindRaw + "）");
                }
                        if (kind != ResponseGuard.Kind.NONE) {
                            /**
                             * ★ 2026-11-18 用户现场：「我验证完了、豆包也出答案了，App 还在等验证码」。
                             *
                             * 根因：这段检查是**先判验证码、后读答案**；而验证通过后，
                             *   验证层的 iframe / 残留文案常常还留在 DOM 里（豆包的在
                             *   `verifycenter/captcha` 的 iframe，过了也不一定移除）。
                             *   ⇒ 每轮都判 CAPTCHA ⇒ running=false ⇒ **永远走不到读答案**。
                             *   用户看着答案在页面里，界面却说"等你划验证码"。
                             *
                             * 修法：**验证码分支里主动试读一次答案**。
                             *   读到了（够长、且这段文本本身既不是验证页也不是拒绝/额度页）就当场收工；
                             *   读不到才按失败处理。这样"验证过了但层没清"不再卡死。
                             *   ⚠️ 注意不能只靠 `watchState.last`：`watchState.last` 是"上一轮读到的"，此刻多半还是空的。
                             */
                            if (kind == ResponseGuard.Kind.CAPTCHA) {
                                web.evaluateJavascript(
                                        lastTextOfAfterEx(readSelector(), injectState.baseText, skipInSelector()), r2 -> {
                                            if (!running) return;
                                            String t2 = AiRunnerUtil.unquote(r2);
                                            String body = t2 == null ? "" : t2.trim();
                                            if (body.length() > 20
                                                    && ResponseGuard.page(body) == ResponseGuard.Kind.NONE
                                                    && ResponseGuard.answer(body) == ResponseGuard.Kind.NONE) {
                                                /*
                                                 * ★ 2026-11-19 修（外部评审指出，我们真机还没验到）：
                                                 * 上一版"读到 20 字以上就收工"。风险：站点在答案输出到一半时弹验证码，
                                                 * 我们会把**残答**当完整答案交上去 —— 用户拿到一份说到一半的方案，界面上还看不出是断的。
                                                 * 现在：读到不算完成，交给"稳定窗口"收尾。
                                                 *   · 有新增 → 记 watchState.last + watchState.lastChange，继续轮询
                                                 *   · 连续 stableMs() 不再变化 → 走既有的"稳定即完成"分支
                                                 *   · 兜底：持续 60 秒仍未稳定就按现状收下，并打日志说明是兜底
                                                 */
                                                if (captchaState.answerSince == 0) {
                                                    captchaState.answerSince = System.currentTimeMillis();
                                                }
                                                boolean changed = watchState.last == null || !body.equals(watchState.last);
                                                watchState.last = body;
                                                if (changed) watchState.lastChange = System.currentTimeMillis();
                                                long waited = System.currentTimeMillis() - captchaState.answerSince;
                                                android.util.Log.i("AI", name()
                                                        + " captcha-answer: 已读到 " + body.length()
                                                        + " 字，等稳定（已等 " + (waited / 1000) + "s）"
                                                        + (changed ? " · 有新增" : " · 无变化"));
                                                if (waited > 60_000L) {
                                                    running = false;
                                                    android.util.Log.i("AI", name()
                                                            + " captcha-bypassed(兜底): 60 秒未稳定，按现状收下 "
                                                            + body.length() + " 字");
                                                    cb.onStage(3);
                                                    cb.onAnswer(AiRunnerUtil.tidy(body));
                                                }
                                                return;   // 不判失败、不立刻收工，交给稳定窗口
                                            }
                                            running = false;
                                            android.util.Log.i("AI", name() + " guard=" + kind);
                                            cb.onFail(kind, ResponseGuard.message(kind, Settings.label(name())));
                                        });
                                return;
                            }
                            running = false;
                            android.util.Log.i("AI", name() + " guard=" + kind);
                            cb.onFail(kind, ResponseGuard.message(kind, Settings.label(name())));
                        }
                    });
        }
        // 先判"稳定"，这一步不依赖 JS 回调：万一某次 evaluateJavascript 的回调
        // 因为页面跳转被丢掉（GLM 点发送就会跳），至少还能靠时间判完成。
        if (watchState.last.length() > 4 && now - watchState.lastChange > stableMs()) {
            // ★ 稳定 ≠ 是答案："深度思考中"也是稳定的。占位文本继续等，绝不收下。
            if (looksLikePlaceholder(watchState.last)) {
                if (now - watchState.lastPlaceholderLog > 3000) {
                    watchState.lastPlaceholderLog = now;
                    android.util.Log.i("AI", name() + " placeholder-stable: 读到占位文本["
                            + watchState.last.replaceAll("\\s+", " ").trim() + "]，继续等");
                }
                watchState.lastChange = now;      // 别在这一刻被当成"已经稳定"
                return;
            }
            running = false;
            ResponseGuard.Kind kind = ResponseGuard.answer(watchState.last);
            if (kind != ResponseGuard.Kind.NONE) {
                android.util.Log.i("AI", name() + " answer guard=" + kind);
                cb.onFail(kind, ResponseGuard.message(kind, Settings.label(name())));
                return;
            }
            cb.onStage(3);
            cb.onAnswer(AiRunnerUtil.tidy(watchState.last));
            return;
        }
        web.evaluateJavascript(lastTextOfAfterEx(readSelector(), injectState.baseText, skipInSelector()), r -> {
            if (!running) return;
            String t = AiRunnerUtil.unquote(r);
            if (t != null && t.length() > 4 && !t.equals(watchState.last)) {
                watchState.last = t;
                watchState.lastChange = System.currentTimeMillis();
                cb.onProgress("AI 正在回答… " + t.length() + " 字");
            }
        });
        // ★ 无条件重排：不能把"下一次"放在回调里，否则回调一丢，整个轮询链就静默断掉
        ui.postDelayed(this::poll, 1200);
    }

    /**
     * 用户手动处理完页面上的问题（验证码 / 登录）之后，**回到同一次提问继续读答案**。
     *
     * 2026-11-16 用户要求："跳验证码要重试读取这一轮的 AI 输出，因为我很快就点好了"。
     * 要点：
     *   · **绝不重新发送** —— 内容其实已经在页面上生成了，重发反而会多问一遍、还可能再次触发验证；
     *   · 把超时预算**重新给满**（否则刚过完验证就立刻超时）；
     *   · 重新挂 poll 与独立看门狗（CAPTCHA 触发时两者都已停）。
     *
     * 判据靠 `injectState.baseText`：只要页面上的最后一块内容与"发问前那份"不同，就会被当成新答案收下。
     */
    @Override
    public boolean resumeReadAfterManualFix() {
        if (web == null || cb == null) return false;
        /**
         * ★ 2026-11-17 真机事故两连：
         *
         * 第一版：固定 300ms 重查 → 验证码还在 → 再判 CAPTCHA → 再重挂 …… 31 毫秒刷 6 轮，CPU 空转。
         * 第二版：改成"最多 12 次 + 退避"。**仍然错**——用户当时正在手机上划验证码，
         *         结果 4 秒后就被"放弃这一家"了。原因是**一次 poll 里会连报好几次 CAPTCHA**，
         *         12 次在几秒内就烧完了：我把"次数"当成了"等待时长"。
         *
         * 现在：**按真实时间算**。
         *   · 第一次撞上验证码时定一个 deadline = now + 3 分钟（人划验证码要时间，这期间不催）；
         *   · 期间每次重查都用至少 2 秒的间隔（4s、8s 封顶），并且**同时只挂一个 poll**
         *     （captchaState.waiting 挡重复挂载，否则一次失败会叠出好几个 poll）；
         *   · 过了 deadline 才放弃，并且只在那一刻报一次失败。
         */
        long now = System.currentTimeMillis();
        if (captchaState.deadline == 0) captchaState.deadline = now + CAPTCHA_WINDOW_MS;

        if (now > captchaState.deadline) {
            running = false;
            AiProvider.Cb c = cb;
            android.util.Log.i("AI", name() + " 验证码等了 "
                    + ((now - (captchaState.deadline - CAPTCHA_WINDOW_MS)) / 1000) + " 秒仍未过，放弃这一家");
            if (c != null) c.onFail(name() + " 的验证码一直没有通过，这一家先跳过");
            return false;
        }

        // 已经挂着一个在等，就别再挂：否则一次 CAPTCHA 会叠出多个 poll，互相把对方顶掉
        if (captchaState.waiting) {
            android.util.Log.i("AI", name() + " 已经在等验证码，不重复挂 poll");
            return true;
        }
        captchaState.waiting = true;
        running = true;
        watchState.pollCount = 0;
        sendState.sendRetries = 0;
        watchState.startedAt = System.currentTimeMillis();   // 超时预算重新给满
        long delay = Math.min(2000L * (1L << Math.min(captchaState.resumes, 2)), 8000L);
        captchaState.resumes++;
        android.util.Log.i("AI", name() + " 等待验证码 · 第 " + captchaState.resumes + " 次重查，等 " + delay
                + "ms（还剩 " + ((captchaState.deadline - now) / 1000) + " 秒才放弃）");
        ui.postDelayed(this::poll, delay);
        ui.postDelayed(this::watchdog, timeoutMs() + delay);
        return true;
    }

    /** 验证码最多等人多久（3 分钟：够手动划完，又不至于让人以为卡死了）。 */
    private static final long CAPTCHA_WINDOW_MS = 180_000L;
    /** 本轮等待验证码的截止时刻；0 表示这一轮还没撞上验证码。 */
    /** 是否已经挂着一个"等验证码"的 poll（防止重复挂载叠出多个）。 */
    /** 「验证层还在但已读到答案」的起始时刻；0 = 不在该状态。用于"等答案稳定"而不是"读到就收工"。 */
    /** 这一轮重查了几次（只用于日志，**不再用作上限**）。 */
    public void cancel() { running = false; }

    @Override
    public void destroy() {
        running = false;
        if (web != null) { web.destroy(); web = null; }
    }

    @Override
    public boolean alive() { return web != null; }

    @Override
    public android.view.View page() { return web; }

    /** 渲染进程被系统回收：标记这家不可用，让会议降级，而不是让 App 崩掉。 */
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

    // ---------- 通用 JS ----------

    /** ★ 挑"可见且最高"的输入框：textarea 或 contenteditable 都能处理，各家不用各写一份 */
    /**
     * ★ 2026-11-08 深夜实测（豆包）：隐藏 WebView 是 64×64 **物理**像素，dpr=2 ⇒ 视口只有 32 CSS px。
     *   页面里的输入框 offsetWidth=0、offsetHeight=24、getClientRects().length=1。
     *   原来那句 "offsetWidth>0" 直接把它滤掉 ⇒ probe 永远是 no（日志：doubao probe="no"）。
     *   现在改成"高度>0 且（宽度>0 或者在布局里）"—— 宽度 0 不代表不可操作，
     *   它只是被极窄视口压扁了。
     */
    protected static final String PICK_INPUT =
        "([...document.querySelectorAll('textarea,[contenteditable=\\\"true\\\"]')]" +
        ".filter(function(e){return e.offsetHeight>0&&(e.offsetWidth>0||e.getClientRects().length>0);})" +
        ".sort(function(a,b){return b.offsetHeight-a.offsetHeight;})[0]||null)";

    protected static String fillJs(String text) {
        String t = AiRunnerUtil.jsStr(text);
        return "(function(){" +
               "var el=" + PICK_INPUT + ";if(!el)return 'no';" +
               "el.focus();" +
               // ★ 2026-11-19 诊断（H3）：把"注入前有多少字"也带回来 ——
               //   如果 before 很大，说明上一次没发出去的草稿还留着（页面停在编辑态，发送键可能因此不响应）。
               "var before=((el.value!==undefined?el.value:(el.innerText||''))||'').length;" +
               // ★ 用 execCommand('insertText') 模拟真人打字：
               //   直接改 value 只会改 DOM，前端框架的状态不会更新 —— 输入框看着有字，
               //   但它以为还是空的，发送键一直是禁用的（GLM 就是这样，实测 val=1271 却发不出去）。
               "if(el.tagName==='TEXTAREA'||el.tagName==='INPUT'){" +
               "  el.select&&el.select();" +
               "  document.execCommand('insertText',false," + t + ");" +
               "  if(!el.value){var set=Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype,'value').set;" +
               "    set.call(el," + t + ");el.dispatchEvent(new Event('input',{bubbles:true}));}" +
               "}else{" +
               /* ★ 2026-11-19 真机定案（豆包卡死 4 小时的真凶）：
                *   原来只写 el.innerHTML='' —— 对豆包的 contenteditable **不生效**，
                *   于是每轮注入都往上叠：1465 → 8072（元宝也一样，5294）。
                *   输入框塞到八千字后，页面进入"编辑中"状态，发送键点了完全没反应 ——
                *   这才是"早期能发、后来发不出去"的真正原因（不是坐标、不是按钮找不到）。
                *
                *   现在硬清空：focus → selectAll → delete → innerHTML 置空 → 派发 input，
                *   并且**只在此刻长度确实为 0 时才插入**；清不干净就放弃这次并返回 no-clear（上层会记日志）。
                */
               "  el.innerHTML='';el.textContent='';" +
               "  try{var rg=document.createRange();rg.selectNodeContents(el);" +
               "    var sel=window.getSelection();sel.removeAllRanges();sel.addRange(rg);" +
               "    document.execCommand('delete',false,null);}catch(x){}" +
               "  el.innerHTML='';el.textContent='';" +
               "  el.dispatchEvent(new Event('input',{bubbles:true}));" +
               "  var cleared=((el.innerText||'')+'').length;" +
               "  if(cleared>8)return 'no-clear:'+cleared;" +
               "  document.execCommand('insertText',false," + t + ");" +
               "  if(!(el.innerText||'').trim()){el.textContent=" + t + ";el.dispatchEvent(new Event('input',{bubbles:true}));}" +
               "}" +
               "var v=(el.value!==undefined?el.value:(el.innerText||''));" +
               "return 'ok:'+v.length+':before='+before+':want=" + t.length() + ";})()";
    }

    /** 发送：默认发 Enter；哪家不吃合成的键盘事件，就自己重写这一条。 */
    protected String sendJs() {
        return "(function(){var el=" + PICK_INPUT + ";if(!el)return 'no';" +
               "el.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true}));" +
               "return 'enter';})()";
    }

    /**
     * 取"发送前那块之后"的新内容。
     * ★ 2026-11-11：判据从「块数 > 基线」换成「内容基线」——
     *   长会话里页面会卸掉旧块，块数会掉；块数一掉，"最后一块"就退回到旧内容上，
     *   于是永远读不到新答案（DeepSeek 写结论时取成上一轮改题内容，就是这个）。
     *   现在只比一件事：最后一块的原文和发送前那块一不一样。块数会漂，内容不会。
     * @param injectState.baseText 发送前最后一块的原文（新对话时为 ""）
     */
    /**
     * ★ 2026-11-13：有些站把"思考过程"和"答案"放在**同一个气泡**里（腾讯元宝的深度思考就是），
     * 只靠 readSelector 取到的是"推理 + 答案"混在一起的文本。
     * 这里给一个可选钩子：返回一个选择器，**落在这个容器里的元素一律不算答案**。
     * 默认 null = 不过滤，老站点行为不变。
     */
    protected String skipInSelector() { return null; }

    protected static String lastTextOfAfter(String selector, String baseText) {
        return lastTextOfAfterEx(selector, baseText, null);
    }

    /**
     * @param exclude 落在 `el.closest(exclude)` 里的匹配置都不算答案（null = 不过滤）
     */
    protected static String lastTextOfAfterEx(String selector, String baseText, String exclude) {
        return "(function(){var ns=document.querySelectorAll(" + AiRunnerUtil.jsStr(selector) + ");" +
               "var ex=" + AiRunnerUtil.jsStr(exclude == null ? "" : exclude) + ";" +
               "var keep=[];for(var i=0;i<ns.length;i++){var e=ns[i];" +
               "if(ex&&e.closest&&e.closest(ex))continue;keep.push(e);}" +
               "if(keep.length===0)return '';" +
               "var root=keep[keep.length-1];" +
               "var raw=(root.innerText||'').trim();" +
               "if(raw===" + AiRunnerUtil.jsStr(baseText == null ? "" : baseText) + ")return '';" +
               "var out=[];" +
               "var els=root.querySelectorAll('p, li, h1, h2, h3, h4, h5, pre, blockquote, td');" +
               "for(var k=0;k<els.length;k++){var el=els[k];" +
               "if(el.tagName==='P'&&el.parentElement&&el.parentElement.tagName==='LI')continue;" +
               "var tx=(el.innerText||'').replace(/\\s+$/,'').replace(/^\\s+/,'');" +
               "if(!tx)continue;" +
               "if(el.tagName==='LI'){out.push('• '+tx);}else{out.push(tx);}}" +
               "if(out.length===0)return raw;" +
               "return out.join('\\n');})()";
    }

    /** 把"取最后一块文本"包成一个完整脚本 */
    protected static String lastTextOf(String selector) {
        return "(function(){var ns=document.querySelectorAll(" + AiRunnerUtil.jsStr(selector) + ");" +
               "if(ns.length===0)return '';" +
               "var root=ns[ns.length-1];" +
               "var out=[];" +
               "var els=root.querySelectorAll('p, li, h1, h2, h3, h4, h5, pre, blockquote, td');" +
               "for(var k=0;k<els.length;k++){var el=els[k];" +
               "if(el.tagName==='P'&&el.parentElement&&el.parentElement.tagName==='LI')continue;" +
               "var tx=(el.innerText||'').replace(/\\s+$/,'').replace(/^\\s+/,'');" +
               "if(!tx)continue;" +
               "if(el.tagName==='LI'){out.push('• '+tx);}else{out.push(tx);}}" +
               "if(out.length===0)return root.innerText||'';" +
               "return out.join('\\n');})()";
    }
}
