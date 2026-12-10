package com.ryuulee.memowhale;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.LinkedHashMap;

/**
 * GLM（chatglm.cn）**直连**：不开 WebView，直接调网页版的游客接口。
 *
 * 和 {@link DirectDeepSeekProvider} 是同一套做法：后台线程跑 HTTP、SSE 逐行读、
 * 回调全部 {@code ui.post} 回主线程、{@code destroy()} 能真的把连接掐断。
 *
 * 流程（协议已实测跑通，照抄，不自行发挥）：
 * <ol>
 *   <li>{@code POST /user-api/guest/access}（body 是空字符串）→ 拿游客 access_token；</li>
 *   <li>{@code POST /backend-api/assistant/stream} → text/event-stream，逐行 {@code data: {...}}；</li>
 *   <li>正文在 {@code parts[].content[]} 里 {@code type=="text"} 的元素，按 part 的 id 归并。</li>
 * </ol>
 *
 * 两个实测出来的坑：
 * <ul>
 *   <li>游客接口**缺一个请求头就回 40001**（HTTP 仍是 200，错在 body 里）——不能只看状态码；</li>
 *   <li>X-Timestamp 不是裸时间戳：倒数第二位要换成"数字校验位"，X-Sign 用的是**换算后**那个串。</li>
 * </ul>
 */
public class DirectGlmProvider implements AiProvider {

    private static final String TAG = "AI";

    private static final String BASE = "https://chatglm.cn/chatglm";
    private static final String GUEST_PATH = "/user-api/guest/access";
    private static final String CHAT_PATH = "/backend-api/assistant/stream";

    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    /** 签名用的固定盐（网页前端里写死的）。 */
    private static final String SIGN_KEY = "8a1317a7468aa3ad86e997d08f3f31cb";

    private static final String ASSISTANT_ID = "65940acff94777010aa6b796";

    /**
     * 思考档：{@code "zero"} = 思考档（慢但准），{@code ""} = 普通档。
     *
     * ★ 2026-11-12 定：**用思考档**。GLM 在我们这儿是审判者，判错比判慢贵得多；
     *   PC 端实测同一道题：普通档命中 3/12，思考档 5～7/12。代价是 20～130 秒。
     *   读超时因此放到 240 秒（下面 READ_TIMEOUT_MS），两处必须一起改。
     */
    private static final String CHAT_MODE = "zero";

    private static final int CONNECT_TIMEOUT_MS = 15000;

    /** 读超时：语义是"两次读到数据之间"最多等这么久，不是整段总时长。思考档实测 20～130 秒。 */
    private static final int READ_TIMEOUT_MS = 240000;

    /** 游客 token 实测约 3600 秒；提前 60 秒重取。 */
    private static final long TOKEN_TTL_MS = 3600_000L - 60_000L;

    /** 进度上报节流：每多 20 个字才报一次，别把主线程刷爆。 */
    private static final int PROGRESS_STEP = 20;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Object tokenLock = new Object();

    private volatile boolean running;
    private volatile boolean destroyed;
    private volatile HttpURLConnection conn;
    private volatile long started;

    private String cachedToken;
    private long tokenDeadline;

    public DirectGlmProvider() { }

    public DirectGlmProvider(Activity a) { }

    @Override public String name() { return Providers.GLM; }

    /** LIGHT 自检：真去取一次游客 token（GLM 不需要登录，取到就算通）。不发消息。 */
    @Override public String selfCheck() {
        try {
            String t = guestToken(true);
            if (t == null || t.isEmpty()) return "游客 token 为空";
            return null;
        } catch (Throwable e) {
            String m = String.valueOf(e.getMessage());
            if (m.length() > 60) m = m.substring(0, 60);
            return "游客 token 获取失败：" + m;
        }
    }

    @Override public void ask(String prompt, final AiProvider.Cb cb) {
        if (destroyed) {
            ui.post(() -> cb.onFail("glm 直连已经销毁了，需要重新创建"));
            return;
        }
        cancel();
        running = true;
        started = System.currentTimeMillis();
        final String q = prompt == null ? "" : prompt;

        // 一律 post：ask() 的调用方不保证在主线程，在后台线程碰 View 会崩（项目里崩过）。
        ui.post(() -> {
            if (!running) return;
            cb.onStage(1);
            cb.onProgress("正在直连 GLM…");
        });

        // 只断开连接、不 interrupt()：阻塞在 socket 读上的线程收不到中断，能弄醒它的只有 disconnect()。
        new Thread(() -> run(q, cb), "glm-direct").start();
    }

    @Override public void cancel() {
        running = false;
        HttpURLConnection c = conn;
        if (c != null) {
            try { c.disconnect(); } catch (Throwable ignored) { }
        }
    }

    @Override public void destroy() {
        destroyed = true;
        cancel();
    }

    @Override public boolean alive() {
        // running 只表示"这一跑还在进行"；实例还能不能再 ask，只看 destroyed。
        return !destroyed;
    }

    @Override public android.view.View page() {
        return null;      // 直连没有可见页面
    }

    // ---------- 一次提问 ----------

    private void run(String prompt, AiProvider.Cb cb) {
        try {
            String token = guestToken(false);
            if (!running) return;
            String answer = stream(token, prompt, cb);
            if (!running) return;

            ResponseGuard.Kind kind = ResponseGuard.answer(answer);
            if (kind != ResponseGuard.Kind.NONE) {
                Log.i(TAG, "answer guard=" + kind);
                ui.post(() -> { if (running) cb.onFail(kind, ResponseGuard.message(kind, Settings.label(name()))); });
                return;
            }

            ui.post(() -> {
                if (!running) return;
                cb.onStage(3);
                cb.onAnswer(answer);
            });
        } catch (Stop s) {
            if (!running) return;
            if (s.http == 401 || s.http == 403) {
                ui.post(() -> { if (running) cb.onNeedLogin(); });
            } else {
                ui.post(() -> { if (running) cb.onFail(s.getMessage()); });
            }
        } catch (SocketTimeoutException ignored) {
            if (!running) return;
            final String why = timeoutMsg();
            ui.post(() -> { if (running) cb.onFail(why); });
        } catch (Throwable t) {
            Log.e(TAG, "glm direct fail", t);
            if (!running) return;
            final String why = "glm 直连失败：" + shortMsg(t);
            ui.post(() -> { if (running) cb.onFail(why); });
        }
    }

    // ---------- ① 游客 token ----------

    private String guestToken(boolean force) throws IOException {
        synchronized (tokenLock) {
            long now = System.currentTimeMillis();
            if (!force && cachedToken != null && now < tokenDeadline) return cachedToken;
            cachedToken = null;

            HttpURLConnection c = open(GUEST_PATH, null, "application/json, text/plain, */*");
            conn = c;
            try {
                // body 是**空字符串**，不是 "{}"（实测空串才认）。
                try (OutputStream os = c.getOutputStream()) {
                    os.write("".getBytes(StandardCharsets.UTF_8));
                }
                int code = codeOf(c);
                String resp = text(c, code);
                if (code < 200 || code >= 300) throw httpStop(code, resp);

                String tok = "";
                try {
                    JSONObject result = new JSONObject(resp).optJSONObject("result");
                    if (result != null) tok = result.optString("access_token", "");
                } catch (JSONException e) {
                    Log.i(TAG, "guest/access 不是预期 JSON：" + cut(resp, 120));
                }
                if (tok.isEmpty()) {
                    Log.i(TAG, "guest/access 没有 access_token：" + cut(resp, 200));
                    throw new Stop("glm 直连拿不到游客 token：" + cut(resp, 120), 0);
                }
                cachedToken = tok;
                tokenDeadline = System.currentTimeMillis() + TOKEN_TTL_MS;
                Log.i(TAG, "游客 token 到手，长度 " + tok.length());   // 只打长度
                return tok;
            } finally {
                if (conn == c) conn = null;
                try { c.disconnect(); } catch (Throwable ignored) { }
            }
        }
    }

    // ---------- ② 对话（SSE） ----------

    /** 401/403 时先重取游客 token 再试一次 —— 游客不需要登录，401 多半只是 token 过期。 */
    private String stream(String token, String prompt, AiProvider.Cb cb) throws IOException {
        try {
            return streamOnce(token, prompt, cb);
        } catch (Stop s) {
            if ((s.http != 401 && s.http != 403) || !running) throw s;
            Log.i(TAG, "stream 回了 " + s.http + "，重取游客 token 再试一次");
            String fresh = guestToken(true);
            if (!running) throw s;
            return streamOnce(fresh, prompt, cb);
        }
    }

    private String streamOnce(String token, String prompt, AiProvider.Cb cb) throws IOException {
        HttpURLConnection c = open(CHAT_PATH, token, "text/event-stream");
        conn = c;
        try {
            try (OutputStream os = c.getOutputStream()) {
                os.write(body(prompt).getBytes(StandardCharsets.UTF_8));
            }
            int code = codeOf(c);
            if (code < 200 || code >= 300) throw httpStop(code, text(c, code));

            ui.post(() -> { if (running) cb.onStage(2); });

            LinkedHashMap<String, String> parts = new LinkedHashMap<>();
            int lines = 0;
            int lastPosted = 0;

            InputStream in;
            try {
                in = c.getInputStream();
            } catch (SocketTimeoutException te) {
                throw new Stop(timeoutMsg(), 0);
            }

            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while (running && (line = br.readLine()) != null) {
                    lines++;
                    if (!line.startsWith("data:")) continue;
                    String json = line.substring(5).trim();
                    if (json.isEmpty()) continue;
                    if ("[DONE]".equals(json)) break;
                    if (!merge(json, parts)) continue;

                    int total = totalLen(parts);
                    if (total - lastPosted < PROGRESS_STEP) continue;
                    lastPosted = total;
                    final int n = total;
                    ui.post(() -> { if (running) cb.onProgress("直连回答中… " + n + " 字"); });
                }
            }
            if (!running) return "";

            StringBuilder sb = new StringBuilder();
            for (String v : parts.values()) sb.append(v);
            String answer = sb.toString().trim();
            if (answer.isEmpty()) {
                throw new Stop("glm 直连没读到回答（" + lines + " 行流里没有 type=text）", 0);
            }
            return answer;
        } finally {
            if (conn == c) conn = null;
            try { c.disconnect(); } catch (Throwable ignored) { }
        }
    }

    /**
     * 把一个 {@code data: {...}} 合进 parts。
     * 归并规则：**同 id = 快照（覆盖），不同 id = 新片段（拼接）**。
     * LinkedHashMap 的 put 不改已有键的位置，正好等于"原地覆盖、新片段排最后"。
     */
    private static boolean merge(String json, LinkedHashMap<String, String> parts) {
        JSONObject o;
        try {
            o = new JSONObject(json);
        } catch (JSONException e) {
            return false;
        }
        JSONArray arr = o.optJSONArray("parts");
        if (arr == null) return false;

        boolean changed = false;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject part = arr.optJSONObject(i);
            if (part == null) continue;
            JSONArray content = part.optJSONArray("content");
            if (content == null) continue;

            StringBuilder text = new StringBuilder();
            for (int j = 0; j < content.length(); j++) {
                JSONObject el = content.optJSONObject(j);
                if (el == null) continue;
                if (!"text".equals(el.optString("type"))) continue;   // 思考/工具调用不是正文
                String t = el.optString("text", "");
                if (t != null) text.append(t);
            }
            if (text.length() == 0) continue;

            String id = part.optString("id", "");
            if (id.isEmpty()) id = "#" + i;

            String after = text.toString();
            String before = parts.get(id);
            if (before == null || !before.equals(after)) {
                parts.put(id, after);
                changed = true;
            }
        }
        return changed;
    }

    private static int totalLen(LinkedHashMap<String, String> parts) {
        int n = 0;
        for (String v : parts.values()) n += v.length();
        return n;
    }

    /** 请求体：逐字段照抄实测通过的模板；conversation_id 留空 = 每次开新会话。 */
    private static String body(String prompt) {
        return "{\"assistant_id\":\"" + ASSISTANT_ID + "\","
                + "\"conversation_id\":\"\",\"project_id\":\"\",\"chat_type\":\"user_chat\","
                + "\"messages\":[{\"role\":\"user\",\"content\":[{\"type\":\"text\",\"text\":"
                + JSONObject.quote(prompt) + "}]}],"
                + "\"meta_data\":{\"channel\":\"\",\"chat_mode\":\"" + CHAT_MODE + "\",\"draft_id\":\"\","
                + "\"if_plus_model\":true,\"input_question_type\":\"xxxx\","
                // 关掉联网搜索：开了会先搜一轮再答，20 秒起步
                + "\"is_networking\":false,\"is_test\":false,\"platform\":\"pc\",\"quote_log_id\":\"\","
                + "\"cogview\":{\"rm_label_watermark\":false}}}";
    }

    // ---------- HTTP ----------

    private HttpURLConnection open(String path, String token, String accept) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(BASE + path).openConnection();
        c.setRequestMethod("POST");
        c.setConnectTimeout(CONNECT_TIMEOUT_MS);
        c.setReadTimeout(READ_TIMEOUT_MS);
        c.setDoOutput(true);
        c.setUseCaches(false);
        // SSE 逐行读：显式 identity，避免 gzip 缓冲把进度卡在 0。
        c.setRequestProperty("Accept-Encoding", "identity");

        Head h = newHead();
        c.setRequestProperty("Accept", accept);
        c.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8");
        c.setRequestProperty("App-Name", "chatglm");
        c.setRequestProperty("Cache-Control", "no-cache");
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Origin", "https://chatglm.cn");
        c.setRequestProperty("Pragma", "no-cache");
        c.setRequestProperty("Referer", "https://chatglm.cn/");
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("X-App-Fr", "default");
        c.setRequestProperty("X-App-Platform", "pc");
        c.setRequestProperty("X-App-Version", "0.0.1");
        c.setRequestProperty("X-Device-Id", h.deviceId);
        c.setRequestProperty("X-Lang", "zh");
        c.setRequestProperty("X-Nonce", h.nonce);
        c.setRequestProperty("X-Request-Id", h.requestId);
        c.setRequestProperty("X-Sign", h.sign);
        c.setRequestProperty("X-Timestamp", h.timestamp);
        if (token != null && !token.isEmpty()) {
            c.setRequestProperty("Authorization", "Bearer " + token);
        }
        return c;
    }

    private int codeOf(HttpURLConnection c) throws IOException {
        try {
            return c.getResponseCode();
        } catch (SocketTimeoutException te) {
            // 连接超时和读超时抛的是同一个异常，所以句子里的秒数用真实经过时间算。
            throw new Stop(timeoutMsg(), 0);
        }
    }

    private String text(HttpURLConnection c, int code) throws IOException {
        InputStream in;
        try {
            in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        } catch (SocketTimeoutException te) {
            throw new Stop(timeoutMsg(), 0);
        }
        if (in == null) return "";
        try (InputStream is = in) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static Stop httpStop(int code, String resp) {
        Log.i(TAG, "http " + code + " body=" + cut(resp, 200));
        return new Stop("glm 直连 HTTP " + code, code);
    }

    // ---------- 签名 ----------

    private static final class Head {
        final String timestamp, nonce, sign, deviceId, requestId;

        Head(String timestamp, String nonce, String sign, String deviceId, String requestId) {
            this.timestamp = timestamp;
            this.nonce = nonce;
            this.sign = sign;
            this.deviceId = deviceId;
            this.requestId = requestId;
        }
    }

    /**
     * now = 13 位毫秒；checksum = (各位和 - 倒数第二位) % 10；
     * timestamp = now 去最后两位 + checksum + 最后一位（仍 13 位）；sign = md5(timestamp-nonce-SIGN_KEY)。
     * ⚠️ sign 用的是**换算后**的 timestamp，用 now 会 40001。
     */
    private static Head newHead() {
        String now = String.valueOf(System.currentTimeMillis());
        int sum = 0, secondLast = 0;
        for (int i = 0; i < now.length(); i++) {
            int d = now.charAt(i) - '0';
            sum += d;
            if (i == now.length() - 2) secondLast = d;
        }
        int checksum = (sum - secondLast) % 10;
        String timestamp = now.substring(0, now.length() - 2) + checksum + now.substring(now.length() - 1);
        String nonce = hex(16);
        String sign = md5(timestamp + "-" + nonce + "-" + SIGN_KEY);
        return new Head(timestamp, nonce, sign, hex(16), hex(16));
    }

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private static String hex(int bytes) {
        byte[] b = new byte[bytes];
        RANDOM.nextBytes(b);
        char[] out = new char[bytes * 2];
        for (int i = 0; i < bytes; i++) {
            out[i * 2] = HEX[(b[i] >> 4) & 0xF];
            out[i * 2 + 1] = HEX[b[i] & 0xF];
        }
        return new String(out);
    }

    private static String md5(String s) {
        try {
            byte[] d = MessageDigest.getInstance("MD5").digest(s.getBytes(StandardCharsets.UTF_8));
            char[] out = new char[d.length * 2];
            for (int i = 0; i < d.length; i++) {
                out[i * 2] = HEX[(d[i] >> 4) & 0xF];
                out[i * 2 + 1] = HEX[d[i] & 0xF];
            }
            return new String(out);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("没有 MD5", e);
        }
    }

    // ---------- 小工具 ----------

    private String timeoutMsg() {
        long sec = Math.max(1, (System.currentTimeMillis() - started) / 1000);
        return RetryPolicy.timeoutMessage("glm 直连", sec);
    }

    private static String cut(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    private static String shortMsg(Throwable t) {
        String m = t.getMessage();
        if (m == null || m.isEmpty()) m = t.getClass().getSimpleName();
        return cut(m, 160);
    }

    /** 带"给用户看的句子"的失败；继承 IOException 让签名不用改。http=0 表示不是状态码问题。 */
    private static final class Stop extends IOException {
        final int http;

        Stop(String msg, int http) {
            super(msg);
            this.http = http;
        }
    }
}