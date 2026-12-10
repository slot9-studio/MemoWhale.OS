package com.ryuulee.memowhale;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/**
 * 腾讯元宝 · 直连版（2026-11-24 新增，依据若依的抓包结论）。
 *
 * <h3>为什么是这个形状</h3>
 * 元宝的 <b>协议本身很轻</b>：`POST /api/chat/<id>` + `text/event-stream` + 纯 JSON，
 * 无 WebSocket、无 Protobuf。但它的请求头里有**动态风控签名**
 * （`x-uskey` 256~764 字符 + `x-bus-params-md5`，后者不是 body 原文的 MD5），
 * 纯 Java 裸算等于逆向，且对方随时能换算法。
 *
 * <p>所以走这条折中路线（用户 2026-11-24 拍板「不必死磕纯 Java 逆向，能稳用就行」）：
 * <ul>
 *   <li><b>发</b>：在隐藏 WebView 里用页面自己的输入框（Quill）提交 —— 签名由页面自己算；</li>
 *   <li><b>收</b>：钩住页面 `XMLHttpRequest`，直接拿 `/api/chat/` 的 **SSE 原文**逐帧解析。
 *       不读 DOM ⇒ 思考链不会混进正文，前端改版也不怕；</li>
 *   <li><b>登录</b>：`page()` 把 WebView 亮给用户（像网页驱动版一样），登录一次即可长期复用 Cookie。</li>
 * </ul>
 *
 * <h3>要兼容的两套正文结构（若依 2026-11-24 实测，只认一种就会「有流没字」）</h3>
 * <pre>
 * 普通模式      data: {"type":"text","msg":"…"}
 * Agent 模式    data: {"type":"deepSearchAgent","contents":[{"cmpid":"2","type":"text","text":"…"}]}
 * 结束          data: {"type":"meta","stopReason":"stop"} → data: [DONE]
 * 风控/未登录   HTTP 200 + event: error + {"type":"error","msg":"服务繁忙，请稍后再试。"}（**不发 [DONE]**）
 * </pre>
 */
public class DirectYuanbaoProvider implements AiProvider {

    private static final String TAG = "AI";
    private static final String HOME = "https://yuanbao.tencent.com/chat";
    private static final long POLL_MS = 250;
    private static final long SEND_TIMEOUT_MS = 25_000;      // 等页面真正发出请求
    private static final long ANSWER_TIMEOUT_MS = 240_000;   // 等 [DONE]

    private final Activity act;
    private final FrameLayout host;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WebView web;
    private volatile boolean destroyed;
    private volatile boolean running;
    private volatile boolean pageReady;      // onPageFinished 之后才敢探测登录态（否则 about:blank 上取 cookie 会抛 SecurityError）
    private volatile String lastRaw = "";    // 上一次读到的原文，只在变化时打日志

    public DirectYuanbaoProvider(Activity a, FrameLayout host) {
        this.act = a;
        this.host = host;
        build();
    }

    @Override public String name() { return Providers.YUANBAO; }

    /**
     * LIGHT 自检：只验页面是否就绪（元宝的签名要靠页面，页面没起来说什么都假）。
     * 端到端要发一条真消息，那属于 FULL 档，由 UI 二次确认后自己走 ask。
     */
    @Override public String selfCheck() {
        /*
         * 2026-11-25 修（若依真机实测）：页面就绪要 ~2.3s，原来立刻判「还没就绪」= 假失败。
         * 这里最多等 4 秒（本方法跑在 DirectProbe 的后台线程上，sleep 不占 UI）。
         */
        if (web == null) return "页面已销毁";
        long t0 = System.currentTimeMillis();
        while (!pageReady && System.currentTimeMillis() - t0 < 4000) {
            try { Thread.sleep(150); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
        }
        if (!pageReady) return "页面 4 秒内没就绪";
        return null;
    }

    @Override public void cancel() { running = false; }

    @Override public boolean alive() { return !destroyed && web != null; }

    @Override public android.view.View page() { return web; }   // 登录/验证码要让用户看得见

    @Override public void destroy() {
        destroyed = true;
        running = false;
        if (web != null) {
            try { web.destroy(); } catch (Throwable ignored) { }
            web = null;
        }
    }

    // ---------------------------------------------------------------- 主体

    @Override public boolean supportsImages() { return true; }

    /** v1.2：图文一起问 —— 先把图塞进页面的文件上传口，再走原来的 Quill 提交流程。 */
    @Override public void ask(String prompt, java.util.List<java.io.File> images, AiProvider.Cb cb) {
        if (images == null || images.isEmpty()) { ask(prompt, cb); return; }
        if (destroyed || web == null) { cb.onFail("元宝直连已销毁，需要重建"); return; }
        final String q = prompt == null ? "" : prompt.trim();
        if (q.isEmpty()) { cb.onFail("问题是空的"); return; }
        running = true;
        cb.onStage(1);
        cb.onProgress("元宝：正在上传图片…");
        final String payload = imagePayload(images);
        if (payload.isEmpty()) { ask(prompt, cb); return; }
        web.evaluateJavascript(HOOK_JS, null);
        web.evaluateJavascript("(window.__mwYBAddFiles ? window.__mwYBAddFiles(" + payload + ") : 'no-js')", r -> {
            Log.i(TAG, "元宝：塞图结果=" + (r == null ? "null" : r));
            String rr = r == null ? "" : r;
            if (rr.contains("no-input")) {
                running = false;
                cb.onFail("元宝：页面上找不到图片上传入口（可能改版了）");
                return;
            }
            if (rr.contains("no-js")) {
                running = false;
                cb.onFail("元宝：上传脚本没装上（页面还没加载完）");
                return;
            }
            // 给页面 2.6 秒把图传上去、缩略图就绪，再正常发送
            ui.postDelayed(() -> {
                if (!running) return;
                ask(q, cb);
            }, 2600);
        });
    }

    /** 把图片读成 base64 数组的 JSON（[{name,b64}]）。 */
    private String imagePayload(java.util.List<java.io.File> images) {
        try {
            StringBuilder sb = new StringBuilder("[");
            int n = 0;
            for (java.io.File f : images) {
                if (f == null || !f.exists() || f.length() == 0) continue;
                if (n++ > 0) sb.append(",");
                byte[] bytes = java.nio.file.Files.readAllBytes(f.toPath());
                String b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP);
                sb.append("{\"name\":\"").append(f.getName()).append("\",\"b64\":\"").append(b64).append("\"}");
            }
            return sb.append("]").toString();
        } catch (Throwable t) {
            Log.i(TAG, "元宝：图片打包失败 " + t);
            return "";
        }
    }

    @Override public void ask(String prompt, AiProvider.Cb cb) {
        if (destroyed || web == null) { cb.onFail("元宝直连已销毁，需要重建"); return; }
        final String q = prompt == null ? "" : prompt.trim();
        if (q.isEmpty()) { cb.onFail("问题是空的"); return; }
        running = true;
        cb.onStage(1);
        cb.onProgress("元宝：准备中…");

        // 1) 注入钩子（幂等）+ 确认登录态
        web.evaluateJavascript(HOOK_JS, null);
        waitReadyThenProbe(cb, q, System.currentTimeMillis());
    }

    /** 等页面真正加载完再探测；'err' 一律当"还没就绪"重试，不当未登录（2026-11-24 假警报）。 */
    private void waitReadyThenProbe(AiProvider.Cb cb, String q, final long t0) {
        if (!pageReady && System.currentTimeMillis() - t0 < 15_000) {
            ui.postDelayed(() -> waitReadyThenProbe(cb, q, t0), 400);
            return;
        }
        if (!pageReady) {
            running = false;
            Log.i(TAG, "元宝：页面 15 秒没就绪");
            cb.onFail("元宝：页面加载超时（网络或 WebView 被回收）");
            return;
        }
        web.evaluateJavascript(LOGIN_PROBE_JS, v -> {
            if (!running) return;
            String s = v == null ? "" : v.trim().replace("\"", "");
            Log.i(TAG, "元宝：登录探测=" + s);
            if ("err".equals(s) || s.isEmpty() || "null".equals(s)) {
                if (System.currentTimeMillis() - t0 < 20_000) {          // 还没就绪：再等，不算未登录
                    ui.postDelayed(() -> waitReadyThenProbe(cb, q, t0), 500);
                } else {
                    running = false;
                    cb.onFail("元宝：页面一直没准备好");
                }
                return;
            }
            if (!"ok".equals(s)) {
                running = false;
                Log.i(TAG, "元宝：未登录（probe=" + s + "）");
                cb.onNeedLogin();
                return;
            }
            // 2) 先补装钩子（幂等），再让页面自己发（签名由页面算）
            web.evaluateJavascript(HOOK_JS, hr -> Log.i(TAG, "元宝：钩子(发送前)=" + hr));
            cb.onStage(2);
            cb.onProgress("元宝：已提交，等回答…");
            web.evaluateJavascript("window.__dshYBSend(" + jsStr(q) + ")", r -> {
                if (!running) return;
                String rr = r == null ? "" : r;
                Log.i(TAG, "元宝：发送结果=" + rr);
                if (rr.contains("no-composer")) {
                    running = false;
                    cb.onFail("元宝：找不到输入框（页面可能改版或未加载完）");
                    return;
                }
                if (rr.contains("no-send")) {
                    running = false;
                    cb.onFail("元宝：找不到发送按钮（页面可能改版）");
                    return;
                }
                startPolling(cb, System.currentTimeMillis());
            });
        });
    }

    private void startPolling(AiProvider.Cb cb, final long t0) {
        // 一行诊断：6 秒内到底发出了几个 /api/chat（0 = 点击没生效，不用再猜）
        ui.postDelayed(() -> {
            if (running && web != null) {
                web.evaluateJavascript("(function(){var s=window.__dshYB||{};return 'sent='+(s.sent||0)+' good='+(s.good||0)+' bad='+(s.bad||0);})()", v -> Log.i(TAG, "元宝：6 秒内 " + v));
            }
        }, 6000);
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if (!running || destroyed || web == null) return;
                if (System.currentTimeMillis() - t0 > ANSWER_TIMEOUT_MS) {
                    running = false;
                    readOnce((text, state, msg) -> {
                        if (text != null && text.length() > 40) cb.onAnswer(text);   // 超时但有料：照样交
                        else cb.onFail(ResponseGuard.Kind.BUSY, "元宝：等太久没答完");
                    });
                    return;
                }
                readOnce((text, state, msg) -> {
                    if ("err".equals(state)) {
                        running = false;
                        // 风控/未登录都是这条：HTTP 200 + event:error，**不发 [DONE]**
                        if (msg != null && (msg.contains("繁忙") || msg.contains("稍后"))) {
                            cb.onFail(ResponseGuard.Kind.BUSY, "元宝：" + msg);
                        } else if (msg != null && (msg.contains("登录") || msg.contains("token"))) {
                            cb.onNeedLogin();
                        } else {
                            cb.onFail("元宝：" + (msg == null ? "未知错误" : msg));
                        }
                        return;
                    }
                    if ("done".equals(state) && text != null && !text.trim().isEmpty()) {
                        running = false;
                        Log.i(TAG, "元宝：完成 len=" + text.length());
                        cb.onStage(3);
                        cb.onAnswer(text.trim());
                        return;
                    }
                    if (text != null && text.length() > 0) {
                        cb.onProgress("元宝：已收到 " + text.length() + " 字…");
                    }
                    ui.postDelayed(this, POLL_MS);
                });
            }
        }, POLL_MS);
    }

    private interface Snapshot { void apply(String text, String state, String msg); }

    private void readOnce(Snapshot s) { readOnce(s, 0); }

    /**
     * 读一次快照。三个坑都在这里：
     * <ol>
     *   <li>SPA 跳转会清掉 <code>__dshYB</code> ⇒ 探测到就重装重读（最多 3 次），别一直轮询到超时；</li>
     *   <li><code>evaluateJavascript</code> 的回调是 <b>JSON 字符串字面量</b>（外层引号 + 转义），
     *       直接找 <code>"text":</code> 是找不到的 ⇒ 先 {@link #unquote} 还原；</li>
     *   <li>把原始返回打进 logcat（变化时才打，防刷屏），否则再出问题只能靠猜。</li>
     * </ol>
     */
    private void readOnce(Snapshot s, int attempt) {
        if (web == null || destroyed) { s.apply(null, "err", "页面已销毁"); return; }
        if (!pageReady) {                       // 正在重载：等它加载完（最多 ~8 秒），不算钩子丢失
            if (attempt > 20) { s.apply(null, "err", "页面一直没加载完"); return; }
            ui.postDelayed(() -> readOnce(s, attempt + 1), 400);
            return;
        }
        web.evaluateJavascript("(window.__dshYBRead ? window.__dshYBRead() : '__nohook__')", v -> {
            String raw = v == null ? "null" : v;
            if (raw.contains("__nohook__") || raw.contains("not a function")) {
                if (attempt < 5) {
                    Log.i(TAG, "元宝：钩子丢了，重装重读 #" + (attempt + 1));
                    web.evaluateJavascript(HOOK_JS, null);
                    ui.postDelayed(() -> readOnce(s, attempt + 1), 500);
                    return;
                }
                Log.i(TAG, "元宝：钩子丢失，重装 5 次仍无效");
                s.apply(null, "err", "钩子丢失（页面 JS 被替换）");
                return;
            }
            String json = unquote(raw);
            if (!json.equals(lastRaw)) {
                lastRaw = json;
                Log.i(TAG, "元宝：read=" + clip(json, 160));
            }
            s.apply(field(json, "text"), field(json, "state"), field(json, "msg"));
        });
    }

    // ---------------------------------------------------------------- 建 WebView

    private void build() {
        web = new KeyboardlessWebView(act);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
                pageReady = false;      // 真·重载：读回要等它加载完，别急着判"钩子丢了"
            }
            @Override public void onPageFinished(WebView v, String url) {
                pageReady = true;
                Log.i(TAG, "元宝：页面就绪 " + url);
                // 2026-11-24 修复：SPA 跳转会替换整个 JS 环境，钩子必须在这里补装一次
                try { v.evaluateJavascript(HOOK_JS, r -> Log.i(TAG, "元宝：钩子(onPageFinished)=" + r)); } catch (Throwable ignored) { }
            }
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                return WebViewGuard.bury(v, d, () -> Log.i(TAG, "元宝页面被系统回收"));
            }
        });
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        if (host != null) {
            host.addView(web, new FrameLayout.LayoutParams(360, 480));
            web.setAlpha(0.01f);      // 不能挪出屏幕（会被判不可见而挂起渲染），只能几乎透明
        }
        web.loadUrl(HOME);
    }

    // ---------------------------------------------------------------- 工具

    private static String jsStr(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': b.append("\\\\"); break;
                case '"': b.append("\\\""); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
            }
        }
        return b.append('"').toString();
    }

    /** 从 JS 返回的 JSON 里取一个字符串字段（不引入 JSONObject，防止转义把正文搞坏）。 */
    private static String field(String json, String key) {
        if (json == null) return null;
        String pat = "\"" + key + "\":";
        int i = json.indexOf(pat);
        if (i < 0) return null;
        int p = i + pat.length();
        while (p < json.length() && Character.isWhitespace(json.charAt(p))) p++;
        if (p >= json.length()) return null;
        if (json.charAt(p) != '"') return null;                  // null / true / 数字
        StringBuilder b = new StringBuilder();
        for (int k = p + 1; k < json.length(); k++) {
            char c = json.charAt(k);
            if (c == '\\') {
                if (k + 1 >= json.length()) break;
                char n = json.charAt(++k);
                switch (n) {
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'r': b.append('\r'); break;
                    case 'u':
                        if (k + 4 < json.length()) {
                            try { b.append((char) Integer.parseInt(json.substring(k + 1, k + 5), 16)); } catch (Throwable ignored) { }
                            k += 4;
                        }
                        break;
                    default: b.append(n);
                }
            } else if (c == '"') {
                break;
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    /**
     * 把 {@code evaluateJavascript} 的回调还原成原文。
     * <p>回调给的是 <b>JSON 字符串字面量</b>（例如 {@code "{\"text\":\"hi\",\"state\":\"done\"}"}），
     * 带着外层引号和一层转义；不还原就直接 {@link #field} 找 {@code "text":} 永远找不到 ——
     * 表现是"页面明明答完了，我们却一直读到 null，最后报等太久"。
     * 若回调本来就不是字面量（没有外层引号），原样返回。
     */
    private static String unquote(String s) {
        if (s == null) return "";
        if (s.length() < 2 || s.charAt(0) != '"' || s.charAt(s.length() - 1) != '"') return s;
        String body = s.substring(1, s.length() - 1);
        StringBuilder b = new StringBuilder(body.length());
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (c != '\\' || i + 1 >= body.length()) { b.append(c); continue; }
            char n = body.charAt(++i);
            switch (n) {
                case 'n': b.append('\n'); break;
                case 't': b.append('\t'); break;
                case 'r': b.append('\r'); break;
                case 'b': b.append('\b'); break;
                case 'f': b.append('\f'); break;
                case 'u':
                    if (i + 4 < body.length()) {
                        try { b.append((char) Integer.parseInt(body.substring(i + 1, i + 5), 16)); } catch (Throwable ignored) { }
                        i += 4;
                    }
                    break;
                default: b.append(n);      // \" \\ \/ 都归到这里
            }
        }
        return b.toString();
    }

    private static String clip(String s, int n) {
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    // ---------------------------------------------------------------- 注入的 JS

    /** 登录态探针：只要拿到会话 Cookie 就算已登录。 */
    private static final String LOGIN_PROBE_JS =
            "(function(){" +
            "  try{" +
            "    var ck = document.cookie || '';" +
            "    if (/hy_user=/.test(ck)) return 'ok';" +
            "    if (/yb_token/.test(ck)) return 'ok';" +
            "    var ls = localStorage.getItem('yb_token') || localStorage.getItem('yb_user_id');" +
            "    if (ls) return 'ok';" +
            "    if (document.querySelector('.ql-editor')) return 'ok';" +   // 游客可输入，也算能用
            "    return 'nologin';" +
            "  }catch(e){ return 'err'; }" +
            "})()";

    /**
     * 钩住 XHR，把 SSE 原文解析成正文。幂等（window.__dshYB 已存在就直接返回）。
     * 解析、拼接、去内部标记全在 JS 里做，Java 只取结果 —— 少一层转义就少一类坑。
     */
    private static final String HOOK_JS =
            "(function(){" +
            "  if (window.__dshYB) return 'exists';" +
            "  var st = window.__dshYB = {text:'', state:'idle', msg:null, sawDone:false, sent:0, reqs:[]};" +
            "  var XO = XMLHttpRequest.prototype.open, XS = XMLHttpRequest.prototype.send;" +
            "  XMLHttpRequest.prototype.open = function(m,u){ try{ this.__url=u; }catch(e){} return XO.apply(this, arguments); };" +
            "  XMLHttpRequest.prototype.send = function(b){" +
            "    var self=this;" +
            "    try{" +
            "      if (/\\/api\\/chat\\//.test(self.__url||'')){" +
            "        try{ st.sent = (st.sent||0) + 1; st.reqs.push(String(self.__url||''));" +
            "          if (/\\/api\\/chat\\/[A-Za-z0-9_-]{4,}/.test(String(self.__url||''))) { st.good = (st.good||0)+1; } else { st.bad = (st.bad||0)+1; } }catch(e){}" +
            "        self.addEventListener('progress', function(){ drain(self); });" +
            "        self.addEventListener('load', function(){ drain(self); });" +
            "        self.addEventListener('error', function(){ st.state='err'; st.msg='网络错误'; });" +
            "      }" +
            "    }catch(e){}" +
            "    return XS.apply(this, arguments);" +
            "  };" +
            "  function drain(x){" +
            "    var t = x.responseText || ''; if(!t) return;" +
            "    var at = t.indexOf('data: ', x.__pos || 0);" +
            "    while (at >= 0) {" +
            "      var nl = t.indexOf('\\n', at); if (nl < 0) break;" +
            "      var line = t.slice(at + 6, nl).trim();" +
            "      x.__pos = nl;" +
            "      eat(line);" +
            "      at = t.indexOf('data: ', x.__pos);" +
            "    }" +
            "  }" +
            "  function eat(line){" +
            "    if (!line) return;" +
            "    if (line === '[DONE]') { st.state='done'; st.sawDone=true; return; }" +
            "    if (line.charAt(0) === '[') return;" +                 // [TRACEID:...]
            "    var o; try{ o = JSON.parse(line); }catch(e){ return; }" +
            "    if (o.type === 'error') { st.state='err'; st.msg = o.msg || '服务繁忙'; return; }" +
            "    if (o.type === 'meta') {" +
            "      if (o.stopReason && o.stopReason !== 'stop') { st.state='done'; return; }" +
            "      return;" +
            "    }" +
            "    if (o.type === 'text' && typeof o.msg === 'string') { st.text += o.msg; return; }" +
            "    if (o.type === 'deepSearchAgent' && o.contents && o.contents.length) {" +
            "      for (var i=0;i<o.contents.length;i++){" +
            "        var c = o.contents[i];" +
            "        if (c && c.type === 'text' && typeof c.text === 'string') st.text += c.text;" +
            "      }" +
            "      return;" +
            "    }" +
            "  }" +
            "  window.__dshYBRead = function(){" +
            "    var t = st.text || '';" +
            "    t = t.replace(/\\[\\]\\(@mark_underline=\\d+\\)/g, '');" +
            "    return JSON.stringify({ text: t, state: st.state, msg: st.msg || null });" +
            "  };" +
            // 2026-11-24 修：原版两处错 —— ① insertText 把多行截成第一行（元宝只看到第一句，实测）；
            // ② 插完在同一次调用里立刻 click，此时 React 状态还没同步，点了等于白点（实测 /api/chat 一次都没发出）。
            // 现在：按行插 <p> 保住全文 → 隔 400ms 点第一次 → 还看不到 /api/chat 就在 1.6s / 3.2s 补点。
            "  function __dshYBEsc(s){ return s.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;'); }" +
            "  function __dshYBFindSend(){" +
            "    var cands = document.querySelectorAll('button, [role=button], .send-btn, [class*=send], [class*=Send]');" +
            "    for (var i=0;i<cands.length;i++){" +
            "      var b = cands[i];" +
            "      var txt = (b.innerText||'') + ' ' + (b.getAttribute('aria-label')||'') + ' ' + (b.className||'');" +
            "      if (/发送|send|submit/i.test(txt) && b.offsetParent !== null) return b;" +
            "    }" +
            "    return null;" +
            "  }" +
            "  window.__dshYBSend = function(text){" +
            "    if (!__dshYBFindSend()) return 'no-send';" +
            "    var put = function(){" +
            "      var ed = document.querySelector('.ql-editor') || document.querySelector('[contenteditable=\"true\"]');" +
            "      if (!ed) return -1;" +
            "      ed.focus();" +
            "      try{ document.execCommand('selectAll', false, null); document.execCommand('delete', false, null); }catch(e){}" +
            "      var src = String(text).split('\\n'), html = '';" +
            "      for (var j=0;j<src.length;j++){ html += '<p>' + (src[j] ? __dshYBEsc(src[j]) : '<br>') + '</p>'; }" +
            "      var ok = false;" +
            "      try{ ok = document.execCommand('insertHTML', false, html); }catch(e){}" +
            "      if (!ok) { ed.innerHTML = html; }" +
            "      try{ ed.dispatchEvent(new InputEvent('input', {bubbles:true, inputType:'insertText', data:String(text)})); }" +
            "      catch(e){ try{ ed.dispatchEvent(new Event('input', {bubbles:true})); }catch(e2){} }" +
            "      return (ed.innerText || '').length;" +
            "    };" +
            "    var got = put();" +
            "    if (got < 0) return 'no-composer';" +
            "    st.text = ''; st.state = 'idle'; st.msg = null; st.sawDone = false;" +
            "    st.sent = 0; st.good = 0; st.bad = 0;" +
            "    var waits = [1500, 3500, 6500];" +
            "    var fire = function(i){" +
            "      setTimeout(function(){" +
            "        if (st.good) return;" +   // 已经有一发带 id 的请求：绝不再点（防重复提问）
            "        if (i > 0 && st.bad) { put(); }" +  // 上一发是空 id（页面还没建好会话）：把字塞回去重发
            "        try{ var b = __dshYBFindSend(); if (b) b.click(); }catch(e){}" +
            "      }, waits[i]);" +
            "    };" +
            "    fire(0); fire(1); fire(2);" +
            "    return 'queued:' + got + '/' + String(text).length;" +
            "  };" +
            "  return 'ok';" +
            "})()";
}
