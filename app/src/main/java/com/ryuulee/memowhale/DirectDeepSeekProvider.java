package com.ryuulee.memowhale;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;


import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DeepSeek **直连**：不建 WebView，直接调网页版接口。
 *
 * 用户自己选的（默认是 web）。风险：可能被限流/封号 —— 设置页有警告。
 *
 * 流程：建会话 → 拿 PoW 挑战 → Chicory 解 → 带 X-Ds-Pow-Response 调 completion → 读 SSE。
 * 协议细节见 备忘鲸-DeepSeek直连-验证记录.md（两个坑：source=default、答案是 f64）。
 */
public class DirectDeepSeekProvider implements AiProvider {

    private static final String BASE = "https://chat.deepseek.com/api/v0";
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private final Activity act;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private volatile HttpURLConnection conn;
    /** 只用来读 token 的隐藏页面（不答题）—— 2026-11-21 用户要求：别让用户自己去拿 token。 */
    private android.webkit.WebView tokenWeb;
    private android.widget.FrameLayout tokenBox;
    /** 刚被服务端拒掉的那个 token（2026-11-22：刷新时必须读到**不同的**才算刷到新的）。 */
    private volatile String staleToken;
    /** 隐藏页是否已经 onPageFinished（2026-11-22：没加载完时 evaluateJavascript 会返回 null）。 */
    private volatile boolean pageReady;
    private Thread worker;
    /** v1.2：本轮要带上去的图片（空 = 纯文字）。 */
    private java.util.List<java.io.File> askImages = java.util.Collections.emptyList();
    /** 上传后拿到的 file_id，填进 completion 的 ref_file_ids。 */
    private final java.util.List<String> refFileIds = new java.util.ArrayList<>();

    public DirectDeepSeekProvider(Activity a) { this.act = a; }

    @Override public String name() { return Providers.DEEPSEEK; }

    /**
     * LIGHT 自检（「我的」页 [TEST] 用）：token → 设备号 → 建会话，三步都过才算通。
     * 只建会话、**不发消息**，所以不烧对话额度。由 DirectProbe 在后台线程调用。
     */
    @Override public String selfCheck() {
        /*
         * 2026-11-25 修（真机实测）：原来直接调 ensureToken()，页面没起来时会一直等，
         * 结果要跑满 DirectProbe 的 12s 超时才报「超时 12s」——用户看不懂。
         * 现在先用 Settings 里已存的 token 快速判：没有就立刻说「未登录」。
         */
        try {
            String token = Settings.directToken(act);
            if (token == null || token.isEmpty()) {
                /*
                 * ★ 2026-11-25 真机两次教训：
                 *   ① 第一次：直接调 ensureToken() 会去加载整页，撞穿探测超时，只显示「超时」；
                 *   ② 第二次：放宽到 25s 仍然超时（整页加载 3 轮 ≈ 28s）。
                 *   ⇒ 自检**不加载页面**：没有缓存就如实说清楚怎么让它有（跑一场会即可，ask 成功会存 token）。
                 *   这样点一下立刻有答案，不会让人对着「测试中…」干等半分钟。
                 */
                return "还没缓存 token（先跑一场会，之后就秒测）";
            }
            String dev = Settings.directDevice(act);
            if (dev == null || dev.isEmpty()) dev = Settings.ensureDeviceId(act);
            if (dev == null || dev.isEmpty()) return "设备号为空";
            try {
                String sid = createSession(token, dev, null);
                if (sid == null || sid.isEmpty()) return "建会话没返回 id";
                return null;
            } catch (java.io.IOException e) {
                String m = String.valueOf(e.getMessage());
                if (m.contains("INVALID_TOKEN") || m.contains("40003")) return "token 已失效（需要重新登录）";
                throw e;
            }
        } catch (Throwable t) {
            return "直连失败：" + shortMsg(t);
        }
    }

    @Override public boolean supportsImages() { return true; }

    /** v1.2：图文一起问（图先上传拿 id，再拼进 ref_file_ids）。 */
    @Override public void ask(String prompt, java.util.List<java.io.File> images, AiProvider.Cb cb) {
        askImages = images == null ? java.util.Collections.<java.io.File>emptyList() : images;
        refFileIds.clear();
        ask(prompt, cb);
    }

    /** 上传本轮的图；失败直接抛，由上层决定是否降级成纯文字。 */
    private void uploadAskImages(String token, String device, AiProvider.Cb cb) throws Exception {
        refFileIds.clear();
        if (askImages == null || askImages.isEmpty()) return;
        int i = 0;
        for (java.io.File f : askImages) {
            i++;
            final int n = i;
            if (cb != null) ui.post(() -> cb.onProgress("正在上传图片 " + n + "/" + askImages.size() + "…"));
            String id = uploadImageFile(f, token, device);
            refFileIds.add(id);
            android.util.Log.i("AI", "deepseek: 图片已就绪 " + n + "/" + askImages.size() + " id=" + id);
        }
    }

    @Override public void ask(String prompt, final AiProvider.Cb cb) {
        cancel();
        running = true;
        // ★ 2026-11-22（若依定位④）：设备号必须归 App 自己，不能是从电脑端抄来的固定值
        final String[] dev = new String[] { Settings.ensureDeviceId(act) };
        worker = new Thread(() -> {
            try {
                String token = ensureToken();
                if (token == null || token.isEmpty() || dev[0].isEmpty()) {
                    ui.post(cb::onNeedLogin);
                    return;
                }
                // ★ 2026-11-25：读到就存。这样「我的」页的 [TEST] 不必再等整页加载（否则要 20s+）。
                Settings.setDirectToken(act, token);
                uploadAskImages(token, dev[0], cb);       // v1.2：有图先上传，拿到 file_id
                ui.post(() -> cb.onProgress("正在直连 DeepSeek…"));
                String sid;
                try {
                    // 建会话**不带** PoW：实测 target_path=/api/v0/chat_session/create 会被拒（INVALID_TARGET_PATH）
                    sid = createSession(token, dev[0], null);
                } catch (java.io.IOException e) {
                    /*
                     * ★ 2026-11-21 用户要求：不能老让用户自己去拿 token。
                     *   DeepSeek 的 token 是短命的（今天下午换的那份晚上就 40003 INVALID_TOKEN），
                     *   所以这里改成：失效就**让隐藏的网页自己换一次**，再从 localStorage 读回来。
                     *   这和 Kimi 那条路的做法一致（401 就重载页面刷新 token）。
                     */
                    if (!String.valueOf(e.getMessage()).contains("INVALID_TOKEN")) throw e;
                    staleToken = token;      // 记住被拒的那个，要求刷新后必须不同
                    android.util.Log.i("AI", "deepseek: token 失效，去页面里刷新一次");
                    String fresh = refreshTokenFromPage();
                    if (fresh == null || fresh.isEmpty()) {
                        /*
                         * ★ 2026-11-22（若依定位②）：这里原来 `throw e` 进 catch → cb.onFail，
                         *   于是自动重试再撞一次 40003，白烧 30 秒还吃掉一次补位名额。
                         *   正确动作：清掉已失效的 token，如实告诉界面「需要登录」。
                         */
                        Settings.setDirectToken(act, "");
                        android.util.Log.i("AI", "deepseek: 刷新没拿到新 token ⇒ 需要登录");
                        if (running) ui.post(cb::onNeedLogin);
                        return;
                    }
                    Settings.setDirectToken(act, fresh);
                    token = fresh;
                    dev[0] = Settings.ensureDeviceId(act);   // 设备号也可能随页面换了
                    // 建会话**不带** PoW：实测 target_path=/api/v0/chat_session/create 会被拒（INVALID_TARGET_PATH）
                    sid = createSession(token, dev[0], null);
                }
                if (!running) return;
                String pow = buildPow(token, dev[0]);
                if (!running) return;
                ui.post(() -> cb.onStage(2));
                String answer = completion(sid, prompt, pow, token, dev[0], cb);
                if (!running) return;
                ui.post(() -> { cb.onStage(3); cb.onAnswer(answer); });
            } catch (Throwable t) {
                android.util.Log.e("AI", "direct fail", t);
                if (running) ui.post(() -> cb.onFail("直连失败：" + shortMsg(t)));
            }
        }, "ds-direct");
        worker.start();
    }

    // ---------- token：优先用配置里的，没有/过期就去隐藏页面里读 ----------

    /** 拿一个能用的 token：配置里有就用配置的；没有就从页面读。 */
    private String ensureToken() {
        String t = Settings.directToken(act);
        if (t != null && !t.isEmpty() && !t.equals(staleToken)) return t;
        return refreshTokenFromPage();
    }

    /** 在隐藏的 DeepSeek 页面里读 localStorage.userToken（形如 {"value":"..."}）。 */
    private String refreshTokenFromPage() {
        ensureTokenWeb();
        if (tokenWeb == null) return null;
        // 先等页面起来（最多 12 秒），再读
        for (int attempt = 0; attempt < 3; attempt++) {
            if (attempt > 0) {
                ui.post(() -> { if (tokenWeb != null) tokenWeb.reload(); });
                sleepQuiet(3000);
            }
            for (int i = 0; i < 8; i++) {
                String raw = readLocal("userToken");
                String v = extractTokenValue(raw);
                /*
                 * ★ 2026-11-22 真机根因：只"重载页面再读一次"会读回**同一个已失效的 token**，
                 *   于是又 40003、又补位、又把名额烧光（A1 那场就是这么乱的）。
                 *   ⇒ 必须读到**跟刚被拒的那个不一样**的 token 才算刷新成功。
                 */
                if (v != null && !v.isEmpty() && !v.equals(staleToken)) {
                    String pageDev = readExpr("(function(){try{return (window.SMSdk"
                            + "&&SMSdk.getDeviceId)?SMSdk.getDeviceId():''}catch(e){return ''}})()");
                    if (pageDev != null && !pageDev.isEmpty()) {
                        Settings.setDirectDeviceAuto(act, pageDev);
                        android.util.Log.i("AI", "deepseek: 页面自报设备号 len=" + pageDev.length());
                    }
                    android.util.Log.i("AI", "deepseek: 从页面拿到新 token len=" + v.length()
                            + " dev=" + Settings.directDevice(act).length());
                    return v;
                }
                if (v != null && v.equals(staleToken)) {
                    android.util.Log.i("AI", "deepseek: 读到的还是旧 token，等页面换新的…");
                }
                sleepQuiet(800);
            }
        }

        // ★ 2026-11-22 诊断：读不到时把"页面上有哪些键"报出来（只报键名与长度，不报值）
        android.util.Log.i("AI", "deepseek: 页面里没读到 userToken（没登录？）");
        return null;
    }

    private static String extractTokenValue(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        String s = raw.trim();
        if ("null".equals(s) || "undefined".equals(s) || "{}".equals(s)) return null;
        if (s.startsWith("{")) {
            try {
                s = new org.json.JSONObject(s).optString("value", "");
            } catch (Exception e) {
                return null;
            }
        }
        s = s.trim();
        // ★ 2026-11-21 真机教训：localStorage 里没有这个键时，evaluateJavascript 会回字符串 "null"，
        //   它只有 4 个字符，却会被当成"拿到了 token"⇒ 拿它去请求必然 INVALID_TOKEN。
        if (s.isEmpty() || "null".equals(s) || "undefined".equals(s)) return null;
        if (s.length() < 20) return null;      // 真 token 是几十上百字符
        return s;
    }

    /** 阻塞读一个 localStorage 键。 */
    private String readLocal(String key) {
        return readExpr("(function(){try{return localStorage.getItem('" + key + "')||''}catch(e){return ''}})()");
    }

    /** 阻塞执行一段 JS 并拿回字符串（evaluateJavascript 是异步的，这里等回调）。 */
    private String readExpr(final String js) {
        for (int i = 0; i < 24 && !pageReady; i++) sleepQuiet(500);   // 等页面加载完
        if (tokenWeb == null) {
            android.util.Log.i("ds-tokenweb", "readExpr: tokenWeb 为空");
            return null;
        }
        final Object lock = new Object();
        final String[] got = new String[1];
        ui.post(() -> {
            if (tokenWeb == null) return;
            // ★ 2026-11-22 修：这里原来又套了一层 localStorage.getItem("<整段js>")，
            //   拼出来是 JS 语法错误 ⇒ WebView 几毫秒就回 "null"，所有探针全废（若依定位）。
            tokenWeb.evaluateJavascript(js, r -> {
                        android.util.Log.i("ds-tokenweb", "readExpr 回调:" + (r == null ? "null" : r.length() + " 字符"));
                        synchronized (lock) { got[0] = unquote(r); lock.notifyAll(); }
                    });
        });
        synchronized (lock) {
            try { lock.wait(5000); } catch (InterruptedException ignored) { }
        }
        if (got[0] == null) android.util.Log.i("ds-tokenweb", "readExpr: 超时没等到回调");
        return got[0];
    }

    /** 建一个 1×1、藏在屏幕外的 WebView，只用来读 token（不答题）。 */
    private void ensureTokenWeb() {
        if (tokenWeb != null) return;
        ui.post(() -> {
            if (tokenWeb != null) return;
            android.webkit.WebView w = new KeyboardlessWebView(act);
            android.webkit.WebSettings s = w.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setUserAgentString(WebAiProvider.DESKTOP_UA);
            // ★ 2026-11-22：漏开 Cookie 会导致页面带不上登录态（读不到 userToken）
            try {
                android.webkit.CookieManager cm = android.webkit.CookieManager.getInstance();
                cm.setAcceptCookie(true);
                cm.setAcceptThirdPartyCookies(w, true);
            } catch (Throwable ignored) { }
            android.view.ViewGroup root = act.findViewById(android.R.id.content);
            if (root instanceof android.view.ViewGroup) {
                android.widget.FrameLayout box = new android.widget.FrameLayout(act);
                box.addView(w, new android.widget.FrameLayout.LayoutParams(360, 480));
                /*
                 * ★ 2026-11-22（若依）：**不要移出屏幕**。setX(-2000) 会让部分安卓 WebView
                 *   判为不可见而挂起渲染/JS（实测 evaluateJavascript 全回 null）。
                 *   DeepSeekProvider / DirectKimiProvider 的可用写法是：正常 addView、
                 *   给足尺寸、用 alpha≈0 隐藏。
                 */
                box.setAlpha(0.01f);
                ((android.view.ViewGroup) root).addView(box);
                tokenBox = box;
            pageReady = false;
            }
            w.setWebViewClient(new android.webkit.WebViewClient() {
                @Override public void onPageFinished(android.webkit.WebView v, String url) {
                    pageReady = true;
                    android.util.Log.i("ds-tokenweb", "onPageFinished " + url
                            + " js=" + v.getSettings().getJavaScriptEnabled()
                            + " dom=" + v.getSettings().getDomStorageEnabled());

                }
                @Override public void onReceivedError(android.webkit.WebView v, int code,
                        String desc, String failingUrl) {
                    android.util.Log.i("ds-tokenweb", "onReceivedError " + code + " " + desc + " " + failingUrl);
                }
            });
            tokenWeb = w;
            w.loadUrl("https://chat.deepseek.com/");
            android.util.Log.i("AI", "deepseek: 起了一个取 token 的隐藏页面");
        });
        sleepQuiet(1200);
    }

    /** evaluateJavascript 回来的值是带引号的 JSON 字符串，这里剥掉。 */
    private static String unquote(String r) {
        if (r == null) return null;
        String s = r.trim();
        if ("null".equals(s)) return null;
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1);
        }
        return s.replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static void sleepQuiet(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }

    @Override public void cancel() {
        running = false;
        HttpURLConnection c = conn;
        if (c != null) { try { c.disconnect(); } catch (Throwable ignored) { } }
    }

    @Override public void destroy() {
        cancel();
        final android.webkit.WebView w = tokenWeb;
        final android.widget.FrameLayout box = tokenBox;
        tokenWeb = null;
        tokenBox = null;
        if (w != null || box != null) {
            ui.post(() -> {
                try {
                    if (box != null && box.getParent() instanceof android.view.ViewGroup) {
                        ((android.view.ViewGroup) box.getParent()).removeView(box);
                    }
                } catch (Throwable ignored) { }
                try { if (w != null) { w.loadUrl("about:blank"); w.destroy(); } } catch (Throwable ignored) { }
            });
        }
    }

    // ---------- 协议 ----------

    /**
     * 上传一张图片，返回 DeepSeek 的 file_id（v1.2 图文提问用）。
     *
     * <p>链路（若依 2026-12-03 摸出来的，纯 HTTP 三步）：
     * <ol>
     *   <li>对 /api/v0/file/upload_file 单独解一次 PoW；</li>
     *   <li>multipart/form-data 上传二进制，拿 file id；</li>
     *   <li>轮询 /api/v0/file/fetch_files 直到 status=SUCCESS（服务端解析完成才让引用）。</li>
     * </ol>
     * 解析刻意写得很宽（找 "id" 字段），因为服务端包了一层 biz_data；第一次实测再看日志微调。
     */
    private String uploadImageFile(java.io.File img, String token, String device) throws Exception {
        String pow = buildPow(token, device, "/api/v0/file/upload_file");
        String boundary = "----mw" + System.currentTimeMillis();
        HttpURLConnection c = open("/file/upload_file", token, device, pow);
        c.setRequestProperty("content-type", "multipart/form-data; boundary=" + boundary);
        c.setRequestProperty("x-file-size", String.valueOf(img.length()));
        c.setDoOutput(true);
        try (java.io.OutputStream os = c.getOutputStream()) {
            String head = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"file\"; filename=\"" + img.getName() + "\"\r\n"
                    + "Content-Type: image/jpeg\r\n\r\n";
            os.write(head.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            java.nio.file.Files.copy(img.toPath(), os);
            os.write(("\r\n--" + boundary + "--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            os.flush();
        }
        int code = c.getResponseCode();
        String body = code == 200 ? new String(readAll(c.getInputStream()), java.nio.charset.StandardCharsets.UTF_8)
                : new String(readAll(c.getErrorStream()), java.nio.charset.StandardCharsets.UTF_8);
        android.util.Log.i("AI", "deepseek upload " + code + " -> " + cut(body, 300));
        if (code != 200) throw new IOException("上传图片 HTTP " + code + "：" + cut(body, 160));
        String id = first(body, "\"id\"\\s*:\\s*\"([^\"]+)\"");
        if (id.isEmpty()) throw new IOException("上传图片没拿到 id：" + cut(body, 200));
        // 等解析完成（最多 20 秒）
        for (int i = 0; i < 20; i++) {
            String st = requestGet("/file/fetch_files?file_ids=" + id, token, device);
            if (st.contains("SUCCESS")) return id;
            if (st.contains("FAILED")) throw new IOException("图片解析失败");
            Thread.sleep(1000);
        }
        return id;
    }

    private String createSession(String token, String device, String pow) throws IOException {
        String body = request("/chat_session/create", "{}", token, device, pow);
        String sid = first(body, "\"chat_session\"\\s*:\\s*\\{[^}]*\"id\"\\s*:\\s*\"([^\"]+)\"");
        if (sid.isEmpty()) throw new IOException("建会话失败：" + cut(body, 120));
        return sid;
    }

    private String buildPow(String token, String device) throws Exception {
        return buildPow(token, device, "/api/v0/chat/completion");
    }

    /**
     * 按指定 target_path 算 PoW。
     * ★ 2026-11-22 实证：建立会话（/api/v0/chat_session/create）**也要求 PoW**，
     *   原来只给 completion 算 ⇒ 第一步就 40003。而且 PoW 是一次性的（网页重放会 40301 INVALID_POW_RESPONSE）。
     */
    private String buildPow(String token, String device, String targetPath) throws Exception {
        String body = request("/chat/create_pow_challenge",
                "{\"target_path\":\"" + targetPath + "\"}", token, device, null);
        String ch = first(body, "\"challenge\"\\s*:\\s*\"([^\"]+)\"");
        String salt = first(body, "\"salt\"\\s*:\\s*\"([^\"]+)\"");
        String expire = first(body, "\"expire_at\"\\s*:\\s*(\\d+)");
        String diff = first(body, "\"difficulty\"\\s*:\\s*(\\d+(?:\\.\\d+)?)");
        String sig = first(body, "\"signature\"\\s*:\\s*\"([^\"]+)\"");
        String algo = first(body, "\"algorithm\"\\s*:\\s*\"([^\"]+)\"");
        if (ch.isEmpty() || salt.isEmpty()) throw new IOException("拿不到挑战：" + cut(body, 120));

        long answer = WasmPowBridge.solveBlocking(act, ch, salt + "_" + expire + "_",
                Double.parseDouble(diff.isEmpty() ? "1" : diff));
        String json = "{\"algorithm\":\"" + algo + "\",\"challenge\":\"" + ch + "\",\"salt\":\"" + salt
                + "\",\"answer\":" + answer + ",\"signature\":\"" + sig
                + "\",\"target_path\":\"" + targetPath + "\"}";
        return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    

    /** ref_file_ids 的 JSON 数组（空就 "[]"）。 */
    private String refIdsJson() {
        if (refFileIds.isEmpty()) return "[]";
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < refFileIds.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(refFileIds.get(i)).append("\"");
        }
        return sb.append("]").toString();
    }

    /** 读 SSE，拼出正文。 */
    private String completion(String sid, String prompt, String pow, String token, String device,
                              AiProvider.Cb cb) throws IOException {
        String body = "{\"chat_session_id\":\"" + sid + "\",\"parent_message_id\":null,"
                + "\"model_type\":\"default\",\"prompt\":" + jsonStr(prompt) + ",\"ref_file_ids\":" + refIdsJson() + ","
                + "\"thinking_enabled\":false,\"search_enabled\":false,\"action\":null,"
                + "\"source\":\"default\",\"preempt\":false}";

        HttpURLConnection c = open("/chat/completion", token, device, pow);
        conn = c;
        try (OutputStream os = c.getOutputStream()) { os.write(body.getBytes(StandardCharsets.UTF_8)); }
        int code = c.getResponseCode();
        if (code != 200) {
            String err = new String(readAll(c.getErrorStream()), StandardCharsets.UTF_8);
            throw new IOException("completion " + code + "：" + cut(err, 160));
        }

        StringBuilder text = new StringBuilder();
        StringBuilder raw = new StringBuilder();
        int unknownShapes = 0;   // 不认识的流形状（只记账，不拼进正文）
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            int lastLen = -1;
            while (running && (line = br.readLine()) != null) {
                if (!line.startsWith("data: ")) continue;
                String json = line.substring(6);
                raw.append(json).append('\n');
                // 流的分片方式（实测）：首块是快照 {"v":{"response":{...fragments:[{content:"杭州"}]}}},
                // 之后是 {"p":"response/fragments/-1/content","o":"APPEND","v":"是"}，
                // 再往后全是**裸增量** {"v":"浙江省"} —— 只认前两种会把正文丢掉，只剩首块两个字。
                if (json.startsWith("{\"v\":{")) {
                    // 白名单强校验（若依 2026-11-21 的建议）：快照里必须真有 fragments 才当正文来源，
                    // 别的 {"v":{...}}（心跳 / 配置回执）一律不收。
                    if (!json.contains("\"fragments\"")) { unknownShapes++; continue; }
                    String content = first(json, "\"content\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
                    String piece = unescape(content);
                    // ★ 2026-11-13 实测：新快照**不一定比已收到的更全**。
                    //   原来无条件 setLength(0) 重来，结果答案开头的字被抹掉
                    //   （两次真实案例：开头丢了「题型=B」「【两家一致】」）。
                    //   只在"新的不比旧的短"时才替换。
                    if (piece != null && piece.length() >= text.length()) {
                        text.setLength(0);
                        text.append(piece);
                    }
                } else if (json.startsWith("{\"v\":\"")) {
                    // 终态保护：同一包里出现 is_end / finish_reason 时，这个 v 是状态不是正文。
                    if (hasTerminalMarker(json)) break;
                    String piece = unescape(first(json, "\"v\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\""));
                    // 防御性：实测（2026-11-12 翻原始流）DeepSeek **没有**发过裸的 {"v":"FINISHED"}，
                    //   状态一直是 {"p":"response/status","o":"SET","v":"FINISHED"} 这种带 p/o 的，
                    //   本分支本来就不会中招。留着这道判断只是为了：万一哪天它真发了裸状态词，
                    //   别把 "FINISHED" 拼进用户备忘录里（那种污染很难被用户看出来）。
                    if (isStreamStatus(piece)) break;
                    text.append(piece);
                } else if (json.contains("\"p\":\"response/fragments") && json.contains("APPEND")) {
                    // APPEND 只认 content 字段：p 以 /content 结尾才追加，
                    // 别的字段（status / token 统计 / 引用）追加进去就是脏数据。
                    if (isContentPath(json)) {
                        text.append(unescape(first(json, "\"v\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")));
                    } else {
                        unknownShapes++;
                    }
                } else {
                    unknownShapes++;   // 不认识的形状：记账，不拼
                }
                if (text.length() != lastLen && text.length() > 5) {
                    lastLen = text.length();
                    final int n = text.length();
                    ui.post(() -> cb.onProgress("直连回答中… " + n + " 字"));
                }
                if (json.contains("\"status\":\"FINISHED\"") || json.contains("\"event\":\"close\"")) break;
            }
        } finally {
            conn = null;
            try { c.disconnect(); } catch (Throwable ignored) { }
        }
        if (unknownShapes > 0) {
            android.util.Log.i("AI", "deepseek: 丢弃了 " + unknownShapes + " 个不认识/非正文的流数据包");
        }
        String out = text.toString().trim();
        if (out.isEmpty()) {
            throw new IOException("没读到回答（原始 " + raw.length() + " 字）");
        }
        return out;
    }

    // ---------- HTTP ----------

    /**
     * 流里的**状态词**，不是正文。
     *
     * ⚠️ 2026-11-12 血的教训：第一版写成"全大写就当状态词"，结果流里出现一个 **`A`**
     *   （单字母大写，太常见了）时被判成结束，整场会议的回答在 49 个字处被截断，
     *   后面所有步骤拿到的都是半句话。**只认明确列出来的这几个词**，别用"看起来像"来猜。
     */
    /** 这个包里带没带"结束/终态"标识（带了就说明 v 可能只是状态词）。 */
    private static boolean hasTerminalMarker(String json) {
        return json.contains("\"is_end\"") || json.contains("\"finish_reason\"")
                || json.contains("\"finish\":true");
    }

    /** APPEND 的 p 是不是真的指向 content 字段（白名单，别的字段一律不收）。 */
    private static boolean isContentPath(String json) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"p\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        if (!m.find()) return false;
        String path = m.group(1);
        return path.endsWith("/content") || path.endsWith("/content\"");
    }

    private static boolean isStreamStatus(String s) {
        if (s == null) return false;
        String t = s.trim();
        return t.equals("FINISHED") || t.equals("CLOSED") || t.equals("STREAM_END");
    }

    /** GET 版（v1.2：/file/fetch_files 只吃 GET，用 POST 会 405）。 */
    private String requestGet(String path, String token, String device) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("authorization", "Bearer " + token);
        c.setRequestProperty("x-device-id", device);
        c.setRequestProperty("x-app-version", "20241129.1");
        c.setRequestProperty("x-client-platform", "web");
        c.setRequestProperty("x-client-version", "2.8.0");
        c.setRequestProperty("x-client-bundle-id", "com.deepseek.chat");
        c.setRequestProperty("x-client-locale", "zh_CN");
        c.setRequestProperty("x-client-timezone-offset", "28800");
        c.setRequestProperty("accept", "*/*");
        c.setRequestProperty("origin", "https://chat.deepseek.com");
        c.setRequestProperty("referer", "https://chat.deepseek.com/");
        c.setRequestProperty("user-agent", UA);
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String out = in == null ? "" : new String(readAll(in), StandardCharsets.UTF_8);
        c.disconnect();
        if (code >= 400) throw new IOException("HTTP " + code + "：" + cut(out, 160));
        return out;
    }

    private String request(String path, String body, String token, String device, String pow) throws IOException {
        HttpURLConnection c = open(path, token, device, pow);
        conn = c;
        try (OutputStream os = c.getOutputStream()) { os.write(body.getBytes(StandardCharsets.UTF_8)); }
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String out = in == null ? "" : new String(readAll(in), StandardCharsets.UTF_8);
        conn = null;
        c.disconnect();
        if (code >= 400) throw new IOException("HTTP " + code + "：" + cut(out, 160));
        return out;
    }

    private HttpURLConnection open(String path, String token, String device, String pow) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(15000);
        c.setReadTimeout(120000);
        c.setDoOutput(true);
        c.setRequestProperty("authorization", "Bearer " + token);
        c.setRequestProperty("x-device-id", device);
        c.setRequestProperty("x-app-version", "20241129.1");
        c.setRequestProperty("x-client-platform", "web");
        c.setRequestProperty("x-client-version", "2.8.0");
        // ★ 2026-11-22：对齐网页新版（实测网页每条请求都带这几个）
        c.setRequestProperty("x-client-bundle-id", "com.deepseek.chat");
        c.setRequestProperty("x-client-locale", "zh_CN");
        c.setRequestProperty("x-client-timezone-offset", "28800");
        c.setRequestProperty("content-type", "application/json");
        c.setRequestProperty("accept", "*/*");
        c.setRequestProperty("origin", "https://chat.deepseek.com");
        c.setRequestProperty("referer", "https://chat.deepseek.com/");
        c.setRequestProperty("user-agent", UA);
        if (pow != null) c.setRequestProperty("x-ds-pow-response", pow);
        return c;
    }

    // ---------- 小工具 ----------

    static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }

    static String first(String s, String re) {
        Matcher m = Pattern.compile(re).matcher(s);
        return m.find() ? m.group(1) : "";
    }

    static String jsonStr(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default: b.append(ch);
            }
        }
        return b.append('"').toString();
    }

    /** 把 JSON 字符串里的转义还原（够用：引号、反斜杠、斜杠、n、t、unicode 四位）。 */
    static String unescape(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) { b.append(c); continue; }
            char n = s.charAt(++i);
            switch (n) {
                case 'n': b.append('\n'); break;
                case 'r': b.append('\r'); break;
                case 't': b.append('\t'); break;
                case '"': b.append('"'); break;
                case '\\': b.append('\\'); break;
                case '/': b.append('/'); break;
                case 'u':
                    if (i + 4 < s.length()) {
                        try {
                            b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        } catch (Exception e) { b.append("\\u"); }
                    } else b.append("\\u");
                    break;
                default: b.append(n);
            }
        }
        return b.toString();
    }

    static String cut(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    static String shortMsg(Throwable t) {
        String m = t.getMessage();
        if (m == null || m.isEmpty()) m = t.getClass().getSimpleName();
        return cut(m, 160);
    }
}