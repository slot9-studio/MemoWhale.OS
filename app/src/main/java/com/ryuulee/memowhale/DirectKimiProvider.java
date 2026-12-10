package com.ryuulee.memowhale;

import android.app.Activity;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kimi（kimi.com）**直连**：不点页面，直接发 Connect RPC。
 *
 * 为什么还需要一个 WebView：token 只在**页面里**（`localStorage.access_token`，实测 571 字符），
 * 而且**有效期只有 15 分钟**（2026-11-13 实测：14:47 签发、15:02 过期）。
 * 所以这里用一个**极小的隐藏 WebView 只负责取 token**，答题走纯 HTTP。
 * 401 时重载这个页面 —— 页面自己会用 refresh_token 换新的，我们再读一次。
 *
 * 协议（来源 xiaoY233/Kimi-Free-API，只取事实、代码自写）：
 *   POST https://www.kimi.com/apiv2/kimi.gateway.chat.v1.ChatService/Chat
 *   Authorization: Bearer <access_token>
 *   帧格式：[flags 1B][len 4B 大端][JSON]
 *   正文：{"op":"set"|"append","block":{"id":"1","text":{"content":"…"}}}
 */
public class DirectKimiProvider implements AiProvider {

    private static final String TAG = "AI";
    private static final String BASE = "https://www.kimi.com";
    private static final String CHAT_PATH = "/apiv2/kimi.gateway.chat.v1.ChatService/Chat";
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 180000;
    /** token 只剩不到这个时间就先去刷一次（秒） */
    private static final long TOKEN_MIN_LEFT_S = 120;

    private final Activity act;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private volatile boolean destroyed;
    private volatile HttpURLConnection conn;

    private WebView web;          // 只用来取 token
    private boolean webReady;
    private String token;
    private long tokenExpMs;

    public DirectKimiProvider(Activity a, FrameLayout host) {
        act = a;
        web = new KeyboardlessWebView(a);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", ""));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) { webReady = true; }
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                web = null;
                return WebViewGuard.bury(v, d, () -> Log.i(TAG, "kimi token page died"));
            }
        });
        int w = (int) (160 * a.getResources().getDisplayMetrics().density);
        int h = (int) (160 * a.getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
        web.setAlpha(0.01f);
        web.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        host.addView(web, 0, lp);
        web.loadUrl("https://www.kimi.com/");
    }

    @Override public String name() { return Providers.KIMI; }

    /** LIGHT 自检：从页面 localStorage 读一次 access_token（读不到=要登录）。不发消息。 */
    @Override public String selfCheck() {
        try {
            String t = ensureToken(false);
            if (t == null || t.isEmpty()) return "没读到 token（需要登录）";
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "被中断";
        } catch (Throwable t) {
            return "读 token 失败：" + t.getClass().getSimpleName();
        }
    }

    @Override public void ask(String prompt, final AiProvider.Cb cb) {
        if (destroyed) { ui.post(() -> cb.onFail("kimi 直连已经销毁了")); return; }
        running = true;
        final String q = prompt == null ? "" : prompt;
        ui.post(() -> { if (running) { cb.onStage(1); cb.onProgress("正在直连 Kimi…"); } });
        new Thread(() -> run(q, cb), "kimi-direct").start();
    }

    @Override public void cancel() {
        running = false;
        HttpURLConnection c = conn;
        if (c != null) { try { c.disconnect(); } catch (Throwable ignored) { } }
    }

    @Override public void destroy() {
        destroyed = true;
        cancel();
        if (web != null) { try { web.destroy(); } catch (Throwable ignored) { } web = null; }
    }

    @Override public boolean alive() { return !destroyed && (web != null || token != null); }

    @Override public android.view.View page() { return null; }   // token 页不给看（没有可操作的东西）

    // ---------- 一次提问 ----------

    private void run(String prompt, AiProvider.Cb cb) {
        try {
            String tok = ensureToken(false);
            if (!running || tok == null) { fail(cb, "kimi 直连拿不到 token（页面没登录？去「我的 → 打开 Kimi 对话页」登录一次）"); return; }
            String answer = stream(tok, prompt, cb);
            if (!running) return;
            ResponseGuard.Kind kind = ResponseGuard.answer(answer);
            if (kind != ResponseGuard.Kind.NONE) {
                ui.post(() -> { if (running) cb.onFail(kind, ResponseGuard.message(kind, Settings.label(name()))); });
                return;
            }
            ui.post(() -> { if (running) { cb.onStage(3); cb.onAnswer(answer); } });
        } catch (Stop s) {
            if (!running) return;
            if (s.http == 401 || s.http == 403) {
                ui.post(() -> { if (running) cb.onNeedLogin(); });
            } else {
                fail(cb, s.getMessage());
            }
        } catch (Throwable t) {
            Log.e(TAG, "kimi direct fail", t);
            if (!running) return;
            fail(cb, "kimi 直连失败：" + shortMsg(t));
        }
    }

    private void fail(AiProvider.Cb cb, String why) {
        ui.post(() -> { if (running) cb.onFail(why); });
    }

    // ---------- token ----------

    /** 读（必要时刷）token。返回 null = 拿不到。 */
    private String ensureToken(boolean force) throws InterruptedException {
        long now = System.currentTimeMillis();
        if (!force && token != null && now < tokenExpMs - TOKEN_MIN_LEFT_S * 1000) return token;

        final Object lock = new Object();
        final String[] got = new String[1];
        for (int attempt = 0; attempt < 3; attempt++) {
            if (web == null) return token;      // 页面没了，只能用旧 token 碰运气
            if (attempt > 0) {                  // 重载页面，让它自己用 refresh_token 换新的
                ui.post(() -> { if (web != null) web.reload(); });
                Thread.sleep(3000);
            }
            for (int i = 0; i < 20; i++) {
                ui.post(() -> {
                    if (web == null) return;
                    web.evaluateJavascript(
                        "(function(){try{return localStorage.getItem('access_token')||''}catch(e){return ''}})()",
                        r -> { synchronized (lock) { got[0] = unquote(r); lock.notifyAll(); } });
                });
                synchronized (lock) { lock.wait(1500); }
                String t = got[0];
                if (t != null && !t.isEmpty()) {
                    token = t;
                    tokenExpMs = expOf(t);
                    Log.i(TAG, "kimi token 到手 len=" + t.length()
                            + (tokenExpMs > 0 ? " 有效期至 " + new java.util.Date(tokenExpMs) : ""));
                    return token;
                }
            }
        }
        return null;
    }

    /** 从 JWT 里读 exp（毫秒）；读不到就按 12 分钟算。 */
    private static long expOf(String jwt) {
        try {
            String[] p = jwt.split("\\.");
            if (p.length < 2) return System.currentTimeMillis() + 12 * 60_000L;
            String body = p[1].replace('-', '+').replace('_', '/');
            while (body.length() % 4 != 0) body += "=";
            byte[] raw = android.util.Base64.decode(body, android.util.Base64.DEFAULT);
            JSONObject o = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            long exp = o.optLong("exp", 0);
            return exp > 0 ? exp * 1000L : System.currentTimeMillis() + 12 * 60_000L;
        } catch (Throwable t) {
            return System.currentTimeMillis() + 12 * 60_000L;
        }
    }

    // ---------- Connect RPC ----------

    /** 401 时刷一次 token 再试一遍。 */
    private String stream(String tok, String prompt, AiProvider.Cb cb) throws Exception {
        try {
            return streamOnce(tok, prompt, cb);
        } catch (Stop s) {
            if ((s.http != 401 && s.http != 403) || !running) throw s;
            Log.i(TAG, "kimi 401，重载页面刷新 token 再试");
            String fresh = ensureToken(true);
            if (fresh == null || !running) throw s;
            return streamOnce(fresh, prompt, cb);
        }
    }

    private String streamOnce(String tok, String prompt, AiProvider.Cb cb) throws Exception {
        byte[] body = frame(new JSONObject()
                .put("scenario", "SCENARIO_K2")
                .put("message", new JSONObject()
                        .put("role", "user")
                        .put("blocks", new org.json.JSONArray().put(new JSONObject()
                                .put("message_id", "")
                                .put("text", new JSONObject().put("content", prompt)))))
                .put("options", new JSONObject().put("thinking", false)));

        HttpURLConnection c = (HttpURLConnection) new URL(BASE + CHAT_PATH).openConnection();
        conn = c;
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(READ_TIMEOUT_MS);
            c.setDoOutput(true);
            c.setUseCaches(false);
            c.setRequestProperty("Content-Type", "application/connect+json");
            c.setRequestProperty("Connect-Protocol-Version", "1");
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("Authorization", "Bearer " + tok);
            c.setRequestProperty("X-Msh-Device-Id", uuid());
            c.setRequestProperty("X-Msh-Session-Id", uuid());
            c.setRequestProperty("X-Traffic-Id", "0");
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Origin", BASE);
            c.setRequestProperty("Referer", BASE + "/");
            try (OutputStream os = c.getOutputStream()) { os.write(body); }

            int code = c.getResponseCode();
            if (code < 200 || code >= 300) {
                String err = readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
                Log.i(TAG, "kimi http " + code + " body=" + cut(err, 160));
                throw new Stop("kimi 直连 HTTP " + code, code);
            }
            ui.post(() -> { if (running) cb.onStage(2); });

            // 逐帧读：一个流里可能几十帧，每帧 [flags][len][json]
            InputStream in = c.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            Map<String, StringBuilder> blocks = new LinkedHashMap<>();
            List<String> order = new ArrayList<>();
            int lastPosted = 0, n;
            while (running && (n = in.read(chunk)) > 0) {
                buf.write(chunk, 0, n);
                byte[] all = buf.toByteArray();
                int off = 0;
                while (all.length - off >= 5) {
                    int len = ((all[off + 1] & 0xFF) << 24) | ((all[off + 2] & 0xFF) << 16)
                            | ((all[off + 3] & 0xFF) << 8) | (all[off + 4] & 0xFF);
                    if (len <= 0 || all.length - off - 5 < len) break;      // 还没收全
                    String json = new String(all, off + 5, len, StandardCharsets.UTF_8);
                    off += 5 + len;
                    mergeBlock(json, blocks, order);
                }
                if (off > 0) {                                              // 丢掉已消费的字节
                    ByteArrayOutputStream left = new ByteArrayOutputStream();
                    left.write(all, off, all.length - off);
                    buf.reset();
                    buf.write(left.toByteArray(), 0, left.size());
                }
                int total = 0;
                for (String id : order) total += blocks.get(id).length();
                if (total - lastPosted >= 20) {
                    lastPosted = total;
                    final int k = total;
                    ui.post(() -> { if (running) cb.onProgress("直连回答中… " + k + " 字"); });
                }
            }
            if (!running) return "";
            StringBuilder sb = new StringBuilder();
            for (String id : order) sb.append(blocks.get(id));
            String answer = sb.toString().trim();
            if (answer.isEmpty()) throw new Stop("kimi 直连没读到回答", 0);
            return answer;
        } finally {
            if (conn == c) conn = null;
            try { c.disconnect(); } catch (Throwable ignored) { }
        }
    }

    /** 把一帧里的 block.text.content 归并进去（set=覆盖，append=拼接）。 */
    private static void mergeBlock(String json, Map<String, StringBuilder> blocks, List<String> order) {
        try {
            JSONObject o = new JSONObject(json);
            JSONObject block = o.optJSONObject("block");
            if (block == null) return;
            JSONObject text = block.optJSONObject("text");
            if (text == null) return;
            String content = text.optString("content", "");
            if (content.isEmpty()) return;
            String id = block.optString("id", "0");
            if (!blocks.containsKey(id)) { blocks.put(id, new StringBuilder()); order.add(id); }
            if ("append".equals(o.optString("op"))) blocks.get(id).append(content);
            else blocks.get(id).setLength(0);
            if (!"append".equals(o.optString("op"))) blocks.get(id).append(content);
        } catch (Throwable ignored) { }
    }

    // ---------- 工具 ----------

    private static byte[] frame(JSONObject obj) throws Exception {
        byte[] json = obj.toString().getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[5 + json.length];
        out[0] = 0;
        out[1] = (byte) (json.length >>> 24);
        out[2] = (byte) (json.length >>> 16);
        out[3] = (byte) (json.length >>> 8);
        out[4] = (byte) json.length;
        System.arraycopy(json, 0, out, 5, json.length);
        return out;
    }

    private static String uuid() {
        return java.util.UUID.randomUUID().toString().replace("-", "");
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        try (InputStream is = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] c = new byte[4096];
            int n;
            while ((n = is.read(c)) > 0) b.write(c, 0, n);
            return new String(b.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String unquote(String r) {
        if (r == null) return "";
        String s = r.trim();
        if (s.startsWith("\"") && s.endsWith("\"") && s.length() >= 2) s = s.substring(1, s.length() - 1);
        return s.replace("\\n", "\n").replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static String cut(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    private static String shortMsg(Throwable t) {
        String m = t.getMessage();
        if (m == null || m.isEmpty()) m = t.getClass().getSimpleName();
        return cut(m, 140);
    }

    /** 带 HTTP 状态码的失败（401 要单独分支）。 */
    private static final class Stop extends IOException {
        final int http;
        Stop(String msg, int http) { super(msg); this.http = http; }
    }
}