package com.ryuulee.memowhale;

import android.app.Activity;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import java.util.UUID;

/**
 * 千问（通义千问）—— **页内 fetch** 后端。
 *
 * 与其它家的区别（2026-11-21 凌晨定下来的思路）：
 *   我们不再"点界面"。打开千问网页，然后在我们自己的 WebView 里注入一段 JS，
 *   让**页面自己**去 POST `chat2.qianwen.com/api/v2/chat`（反爬 token 由页面生成）。
 *   这样绕开了找按钮 / 算坐标 / 防合成事件的全部麻烦。
 *
 * 现状（诚实记录）：
 *   · 页面能加载，`__QIANWEN_CHAT_SDK__` / `etSign` / `__baxia__` 都在；
 *   · 但 `baxia.postFYModule`（生成 bx-ua / bx-umidtoken 的那个模块）在这版页面里没有，
 *     请求被服务端拒为 `403 {"code":"EX015","msg":"签名错误"}`。
 *   · ⇒ 还差"服务端认可的那套签名头"。办法：抓一次真实发送（CDP），把真头照抄。
 *
 * 所以这个类现在**能跑但会失败**，失败原因会如实报出来，不是假成功。
 */
public class QwenPageProvider implements AiProvider {

    private final Activity act;
    private final FrameLayout host;
    private WebView web;
    private volatile boolean running;
    private AiProvider.Cb cb;
    private boolean pageLoaded;
    private String readyPrompt;
    /** 拒答重试次数：拒答先换会话重问一次，还拒才判失败（2026-11-21）。 */
    private int refusalRetries = 0;

    public QwenPageProvider(Activity a, FrameLayout host) {
        this.act = a;
        this.host = host;
        ensureWeb();
        prewarm();
    }

    /**
     * 页面保温（2026-11-21）。
     *
     * 病根：原来只在第一次 ask() 里 loadUrl，而千问的页面冷启动 + 等三个全局对象就绪要十几秒，
     *   75 秒的超时预算被吃掉大半 —— 23:24 那场就是这么判死的（"千问 75 秒没有完成"）。
     * 现在：provider 一建出来（圆桌开跑那一刻）就把页面在后台加载起来，
     *   等真轮到它时页面早热了，ask() 直接注入即可。
     */
    private void prewarm() {
        if (web == null) return;
        final String url = Providers.loginUrl(Providers.QWEN);
        act.runOnUiThread(() -> {
            if (web == null) return;
            android.util.Log.i("AI", "qwen: 预热页面 " + url);
            web.loadUrl(url);
        });
    }

    private void ensureWeb() {
        if (web != null) return;
        web = new KeyboardlessWebView(act);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        /*
         * ★ 2026-11-21 用户发现：「我的」里打开的千问窗口，和我这边用的窗口长得不一样。
         *   查出来了：LoginActivity / WebAiProvider 都设了 DESKTOP_UA（伪装桌面），
         *   而我这里漏了 —— 用的是 Android 手机 UA，于是拿到的是**手机版 h5 页面**（就是你看到的不一样）。
         *   手机版游客态对结构化长题更容易软拒（实测 24 字「我无法回答…换个话题」）。
         *   ⇒ 与另一扇门保持一致，一律桌面 UA。
         */
        s.setUserAgentString(WebAiProvider.DESKTOP_UA);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String u) {
                pageLoaded = true;
                android.util.Log.i("AI", "qwen: 页面加载完成 " + u);
            }
        });
        if (host != null) {
            host.addView(web, 0, new FrameLayout.LayoutParams(720, 960));
        }
    }

    @Override public String name() { return Providers.QWEN; }

    @Override public boolean alive() { return web != null; }

    @Override public android.view.View page() { return web; }

    @Override public void destroy() {
        running = false;
        try { if (web != null && host != null) host.removeView(web); } catch (Exception ignored) { }
        web = null;
    }

    @Override public void cancel() { running = false; }

    @Override
    public void ask(String prompt, AiProvider.Cb c) {
        cb = c;
        running = true;
        readyPrompt = prompt == null ? "" : prompt;
        refusalRetries = 0;
        c.onStage(1);
        c.onProgress("千问：正在准备页面…");

        act.runOnUiThread(() -> {
            ensureWeb();
            if (web == null) { fail("千问页面创建失败"); return; }
            if (!pageLoaded) {
                web.loadUrl(Providers.loginUrl(Providers.QWEN));
                android.util.Log.i("AI", "qwen: 打开 " + Providers.loginUrl(Providers.QWEN));
                waitReady(0);
            } else {
                waitReady(0);
            }
        });
    }

    /** 等页面的三个全局对象就绪。 */
    private void waitReady(int tries) {
        if (!running) return;
        if (tries > 60) { fail("千问页面 30 秒内没就绪"); return; }
        act.runOnUiThread(() -> {
            if (web == null) return;
            web.evaluateJavascript(
                    "!!(window.__QIANWEN_CHAT_SDK__ && window.etSign && window.__baxia__)", r -> {
                        boolean ok = "true".equals(String.valueOf(r).replace("\"", "").trim());
                        if (ok) fire();
                        else if (web != null) web.postDelayed(() -> waitReady(tries + 1), 500);
                    });
        });
    }

    private void fire() {
        if (!running || web == null) return;
        final String deviceId = UUID.randomUUID().toString().replace("-", "");
        final String reqId = UUID.randomUUID().toString().replace("-", "");
        final String sessId = UUID.randomUUID().toString().replace("-", "");
        final String prompt = readyPrompt;

        act.runOnUiThread(() -> {
            cb.onStage(2);
            cb.onProgress("千问：正在生成…");
            web.evaluateJavascript(fetchJs(prompt, deviceId, reqId, sessId), r ->
                    android.util.Log.i("AI", "qwen: JS 注入 " + r));
            poll(0);
        });
    }

    private void poll(int n) {
        if (!running || web == null) return;
        /*
         * ★ 2026-11-20 23:24 实测：千问有时要 75 秒以上（页面刚冷启动、或服务端排队）。
         *   原来上限 150×500ms=75s 直接判死 ⇒ 提高到 150 秒（300 次）。
         */
        if (n > 300) { fail("千问 150 秒没有完成"); return; }
        act.runOnUiThread(() -> {
            if (web == null) return;
            web.evaluateJavascript(
                    "(window.__qwDone||0)+'|'+(window.__qwErr||'')+'|'+(window.__qwText||'')",
                    r -> {
                        String s = AiRunnerUtil.unquote(r);
                        if (s == null) s = "";
                        String[] p = s.split("\\|", 3);
                        String done = p.length > 0 ? p[0].trim() : "0";
                        String err = p.length > 1 ? p[1] : "";
                        String text = p.length > 2 ? p[2] : "";
                        if ("1".equals(done)) {
                            if (!text.trim().isEmpty()) {
                                /*
                                 * ★ 2026-11-21 千问拒答：
                                 *   实测它会对完全无害的题回「你好，我无法回答这个问题，我们换一个话题聊聊吧」（24 字）。
                                 *   原来这 24 字会被当"短答案"走 bodyless 重读三轮（白等），最后还不进分数。
                                 *   现在：先判是不是拒答 —— 是就**换一份新会话（新 utdid/session_id）重问一次**，
                                 *   还拒才判失败，交给闸门走【说明】流程。
                                 */
                                ResponseGuard.Kind kind = ResponseGuard.answer(text.trim());
                                if (kind == ResponseGuard.Kind.REFUSAL) {
                                    if (refusalRetries == 0) {
                                        refusalRetries++;
                                        android.util.Log.i("AI", "qwen: 拒答（" + text.trim().length()
                                                + " 字），换会话重问一次");
                                        fire();
                                        return;
                                    }
                                    fail("千问连续拒答：" + text.trim());
                                    return;
                                }
                                cb.onStage(3);
                                cb.onAnswer(text.trim());
                            } else {
                                fail("千问没拿到文本" + (err.isEmpty() ? "" : "：" + err));
                            }
                        } else if (web != null) {
                            web.postDelayed(() -> poll(n + 1), 500);
                        }
                    });
        });
    }

    private void fail(final String why) {
        if (!running) return;
        running = false;
        android.util.Log.i("AI", "qwen fail: " + why);
        act.runOnUiThread(() -> cb.onFail(why));
    }

    private static String jsStr(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "") + "\"";
    }

    /** 页内 fetch：结构与 2026-11-21 探针一致（签名问题待解，见类注释）。 */
    private static String fetchJs(String prompt, String deviceId, String reqId, String sessId) {
        return "(async () => {" +
               " window.__qwText=''; window.__qwDone=0; window.__qwErr='';" +
               " try {" +
               "  const qwenSign = window.__QIANWEN_CHAT_SDK__.qwenSign;" +
               "  const baxia = window.__baxia__ || {};" +
               "  const fy = (baxia.postFYModule) || window.postFYModule || null;" +
               "  let bxUa='', bxUmid='';" +
               "  try { if (fy && fy.getFYToken) bxUa = fy.getFYToken() || ''; } catch(e){}" +
               "  try { if (fy && fy.getUidToken) bxUmid = fy.getUidToken() || ''; } catch(e){}" +
               /*
                * ★ 2026-11-21 找到的真正根因：千问的 ut 是页面里 localStorage['uc-stat-dn'] 这个**固定设备号**
                *   （实测值 a0ad092a-f6b5-…）。我原来每次随机生成一个新 uuid 当 ut，
                *   在风控眼里等于"每次都换一台新设备的新游客" ⇒ 稳定软拒（24 字「我无法回答…换个话题」）。
                *   页面自己发请求时带的正是这个固定值。所以：优先读它，读不到才退回随机。
                */
               "  const ut = (localStorage.getItem('uc-stat-dn') || '') || '" + deviceId + "';" +
               "  const timestamp = Date.now();" +
               "  const nonce = Math.random().toString(36).substring(2,13);" +
               "  const baseUrl = 'https://chat2.qianwen.com/api/v2/chat?biz_id=ai_qwen&fe_version=1.0.0'" +
               "    + '&chat_client=h5&device=pc&fr=pc&pr=qwen&ut=' + ut + '&la=zh-CN'" +
               "    + '&tz=Asia%2FShanghai&wv=4.15.4&tq=SD&ve=4.15.4&nonce=' + nonce + '&timestamp=' + timestamp;" +
               "  const sig = await qwenSign(baseUrl);" +
               "  const bxEt = window.etSign(sig.signedUrl);" +
               "  const body = {req_id:'" + reqId + "', parent_req_id:''," +
               "    messages:[{mime_type:'text/plain', content:" + jsStr(prompt) + ", status:'complete'," +
               "               meta_data:{ori_query:" + jsStr(prompt.substring(0, Math.min(200, prompt.length()))) + "}}]," +
               "    scene:'chat', sub_scene:'', scene_param:'new_chat'," +
               "    session_id:'" + sessId + "', biz_id:'ai_qwen', topic_id:''," +
               "    model:'Qwen', from:'default', protocol_version:'v2', messages_merge:false," +
               "    chat_client:'h5', deep_search:'0', temporary:true};" +
               "  const headers = {'Content-Type':'application/json'," +
               "    'accept':'application/json, text/event-stream, text/plain, */*'," +
               "    'x-platform':'pc_tongyi', 'x-device-id':ut, 'x-chat-id':'" + reqId + "'," +
               "    'bx_et':bxEt, ...(sig.signedHeader||{})};" +
               "  if (bxUa) headers['bx-ua'] = bxUa;" +
               "  if (bxUmid) headers['bx-umidtoken'] = bxUmid;" +
               "  const resp = await fetch(sig.signedUrl, {method:'POST', headers, body:JSON.stringify(body), credentials:'include'});" +
               "  if (!resp.ok) { window.__qwErr='HTTP '+resp.status+' '+(await resp.text()).slice(0,300); window.__qwDone=1; return; }" +
               "  const rd = resp.body.getReader(); const dec = new TextDecoder(); let buf='';" +
               /*
                * ★ 2026-11-20 23:0x 修复「千问 5.4 万字」：
                *   千问的 SSE 每个事件带的都是**累计快照**（整段重发），不是增量。
                *   我原来按增量在拼（+=），于是同一段内容被重复累加了几十次（54226 字）。
                *   现在只保留**看到过的最长的一份快照** —— 这才是当前完整正文。
                */
               "  const pick = (o) => { try {" +
               "    const ms = o && o.data && o.data.messages;" +
               "    if (ms && ms.length) return ms.map(m=>m.content||'').join('');" +
               "    if (o && o.data && typeof o.data.content==='string') return o.data.content;" +
               "    if (o && o.messages) return o.messages.map(m=>m.content||'').join('');" +
               "  } catch(e){} return ''; };" +
               "  const take = (s) => { if (s && s.length > (window.__qwText||'').length) window.__qwText = s; };" +
               "  while (true) {" +
               "    const {done, value} = await rd.read(); if (done) break;" +
               "    buf += dec.decode(value, {stream:true});" +
               "    const lines = buf.split('\\n'); buf = lines.pop() || '';" +
               "    for (const line of lines) {" +
               "      if (!line.startsWith('data:')) continue;" +
               "      const t = line.substring(5).trim(); if (!t || t==='{}') continue;" +
               "      try { take(pick(JSON.parse(t))); } catch(e){}" +
               "    }" +
               "  }" +
               "  window.__qwDone=1;" +
               " } catch(e) { window.__qwErr = String(e); window.__qwDone=1; }" +
               "})();";
    }
}
