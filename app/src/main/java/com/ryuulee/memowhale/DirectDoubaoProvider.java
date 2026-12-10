package com.ryuulee.memowhale;

import android.app.Activity;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.UUID;

/**
 * 豆包的**直连**后端（不走网页界面，直接打它的补全接口）。
 *
 * 为什么要有它（2026-11-20 的结论）：
 *   网页那条路我们磕了一整天 —— 发送键是纯图标圆钮，合成事件不被信任，
 *   坐标又要跟"输入法弹起 / 透明遮罩 / SPA 路由"抢时序。
 *   最后三次尝试里，一次把页面点进了 /drive-iframe（SPA 不触发 onPageFinished），
 *   一次点到了通用按钮，一次连点把页面搞成永远加载。
 *   用户的原话："死磕一个稳定性极差的点界面没有意义。"
 *
 * 于是改成直连。这条路是用 2026-11-20 21:50 的一次探针验证的（HTTP 200 + SSE + 真答案）：
 *   端点  POST https://www.doubao.com/samantha/chat/completion?<一串参数>
 *   鉴权  只用**登录态 cookie**（从 App 自己的 WebView 里拿，不用重新登录）
 *   请求体 明文 JSON（不是 base64），固定 bot_id
 *   响应  text/event-stream，答案在 event_data.message.content 里的 {"text": ...}
 *
 * ⚠️ 逆向接口的风险（写在这里，别忘了）：
 *   · 官方一改就废；参考社区项目（doubao2api 等）自己标注"建议用官方 API"
 *   · 可能触发风控，最坏封号 —— 用的是用户本人账号，所以**默认关闭**，要用户明确开
 */
public class DirectDoubaoProvider implements AiProvider {

    /** 官方网页客户端用的 bot_id（社区实现里是常量）。 */
    private static final String BOT_ID = "7234781073513644036";
    private static final String ENDPOINT = "https://www.doubao.com/samantha/chat/completion";

    private final Activity act;
    private volatile boolean running;

    /*
     * 世代计数器（若依 2026-11-21 的方案，简化版）：
     *   同一个 provider 实例可能被先后调用（重试、手动"重读"）。
     *   每次 ask 自增；回调触达时先比对，**过期的那一枪直接丢掉**，不许它去写新请求的状态。
     *   比"幂等 requestId + 结果归档"轻得多：不用存任何东西，只要一个 int。
     */
    private final java.util.concurrent.atomic.AtomicInteger attemptSeq =
            new java.util.concurrent.atomic.AtomicInteger();
    private volatile int attemptId;
    private volatile HttpURLConnection conn;

    public DirectDoubaoProvider(Activity a) {
        this.act = a;
    }

    @Override
    public String name() {
        return Providers.DOUBAO;
    }

    @Override
    public boolean alive() {
        return true;
    }

    @Override
    public android.view.View page() {
        return null;   // 直连没有可见页面
    }

    @Override
    public void ask(String prompt, final AiProvider.Cb cb) {
        running = true;
        final int myAttempt = attemptSeq.incrementAndGet();
        attemptId = myAttempt;
        final String text = prompt == null ? "" : prompt;
        ui(() -> {
            cb.onStage(1);
            cb.onProgress("豆包（直连）正在发送…");
        });

        new Thread(() -> {
            try {
                String cookie = android.webkit.CookieManager.getInstance()
                        .getCookie("https://www.doubao.com");
                if (cookie == null || cookie.trim().isEmpty()) {
                    fail(cb, "豆包直连需要登录态：先去「我的 → 打开 豆包 对话页」登录一次");
                    return;
                }

                String url = ENDPOINT + "?" + query();
                JSONObject body = buildBody(text);

                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                conn = c;
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setConnectTimeout(15000);
                c.setReadTimeout(120000);
                c.setRequestProperty("Accept", "text/event-stream");
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty("Agw-Js-Conv", "str");
                c.setRequestProperty("Cookie", cookie);
                c.setRequestProperty("Origin", "https://www.doubao.com");
                c.setRequestProperty("Referer", "https://www.doubao.com/chat/");
                c.setRequestProperty("User-Agent",
                        "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 "
                                + "(KHTML, like Gecko) Chrome/114.0 Mobile Safari/537.36");

                OutputStream os = c.getOutputStream();
                os.write(body.toString().getBytes("UTF-8"));
                os.close();

                int code = c.getResponseCode();
                if (code != 200) {
                    String err = readAll(c);
                    android.util.Log.i("AI", "doubao-direct http=" + code + " " + head(err, 300));
                    fail(cb, "豆包直连 HTTP " + code + "：" + head(err, 120));
                    return;
                }

                ui(() -> {
                    cb.onStage(2);
                    cb.onProgress("豆包（直连）正在回答…");
                });

                StringBuilder answer = new StringBuilder();
                boolean artifactSeen = false;   // 是否出现过 10030 文档产物
                BufferedReader br = new BufferedReader(
                        new InputStreamReader(c.getInputStream(), "UTF-8"));
                String line;
                int events = 0;
                while (running && (line = br.readLine()) != null) {
                    if (!line.startsWith("data:")) continue;
                    String payload = line.substring(5).trim();
                    if (payload.isEmpty() || "[DONE]".equals(payload)) continue;
                    events++;
                    String piece = textOf(payload);
                    // ★ 2026-11-20 23:52 实测：豆包有时把答案做成「文档产物」(content_type=10030)，
                    //   事件里只有 resource_id / title / brief，**没有正文**（正文要另调接口取）。
                    //   不能当成 0 字静默通过，要留下证据并如实报错。
                    if (payload.contains("\"content_type\":10030")) artifactSeen = true;
                    if (piece != null) answer.append(piece);
                }
                br.close();

                String out = answer.toString().trim();
                android.util.Log.i("AI", "doubao-direct events=" + events + " len=" + out.length());
                if (!running) return;
                if (out.isEmpty()) {
                    if (artifactSeen) {
                        fail(cb, "豆包把答案做成了「文档产物」（content_type=10030，只回元数据没有正文）"
                                + "，请重试或改用别家 —— events=" + events);
                    } else {
                        fail(cb, "豆包直连没拿到文本（events=" + events + "）");
                    }
                    return;
                }
                if (myAttempt != attemptId) {
                    android.util.Log.i("AI", "doubao-direct: 丢弃过期结果（世代 " + myAttempt
                            + " != " + attemptId + "）");
                    return;
                }
                ui(() -> {
                    cb.onStage(3);
                    cb.onAnswer(out);
                });
            } catch (Exception e) {
                if (running) fail(cb, "豆包直连失败：" + e);
            } finally {
                conn = null;
            }
        }, "doubao-direct").start();
    }

    /** 从一条 SSE 的 data 里抠出文本片段：event_data → message.content → {"text": ...} */
    private String textOf(String payload) {
        try {
            JSONObject ev = new JSONObject(payload);
            String ed = ev.optString("event_data", "");
            if (ed.isEmpty()) return null;
            JSONObject d = new JSONObject(ed);
            JSONObject msg = d.optJSONObject("message");
            if (msg == null) return null;
            String content = msg.optString("content", "");
            if (content.isEmpty() || "{}".equals(content)) return null;
            JSONObject c = new JSONObject(content);
            return c.optString("text", null);
        } catch (Exception e) {
            return null;
        }
    }

    private JSONObject buildBody(String text) throws Exception {
        JSONObject msg = new JSONObject();
        msg.put("content", new JSONObject().put("text", text).toString());
        /*
         * ★ 2026-11-20 23:2x 实测（PC 直连对比）：
         *   content_type=2001 → 回复 0 字 / 一句「编辑文档时遇到了一点问题」——**被当成文档编辑任务**；
         *   content_type=1    → 正常作答（1659 字）。
         *   所以聊天必须用 1。之前短问题碰巧也能出结果，长结构化 prompt 就露馅了。
         */
        msg.put("content_type", 1);
        msg.put("attachments", new org.json.JSONArray());
        msg.put("references", new org.json.JSONArray());

        JSONObject opt = new JSONObject();
        opt.put("is_regen", false);
        opt.put("with_suggest", false);
        opt.put("need_create_conversation", true);
        opt.put("launch_stage", 1);
        opt.put("is_replace", false);
        opt.put("is_delete", false);
        opt.put("is_ai_playground", false);
        opt.put("memory_type", 2);
        opt.put("message_from", 0);
        opt.put("use_deep_think", false);
        opt.put("use_auto_cot", false);
        opt.put("resend_for_regen", false);
        opt.put("enable_commerce_credit", false);

        JSONObject body = new JSONObject();
        body.put("messages", new org.json.JSONArray().put(msg));
        body.put("completion_option", opt);
        body.put("evaluate_option", new JSONObject().put("web_ab_params", ""));
        body.put("local_conversation_id", UUID.randomUUID().toString());
        body.put("local_message_id", UUID.randomUUID().toString());
        body.put("bot_id", BOT_ID);
        return body;
    }

    private String query() throws Exception {
        String dev = UUID.randomUUID().toString();
        StringBuilder sb = new StringBuilder();
        put(sb, "aid", "582478");
        put(sb, "real_aid", "582478");
        put(sb, "device_id", dev);
        put(sb, "tea_uuid", dev);
        put(sb, "web_id", UUID.randomUUID().toString());
        put(sb, "device_platform", "web");
        put(sb, "language", "zh");
        put(sb, "region", "CN");
        put(sb, "sys_region", "CN");
        put(sb, "pkg_type", "release_version");
        put(sb, "version_code", "20800");
        put(sb, "pc_version", "2.1.7");
        put(sb, "client_platform", "pc_client");
        put(sb, "runtime", "web");
        put(sb, "runtime_version", "3.5.4");
        put(sb, "samantha_web", "1");
        put(sb, "use-olympus-account", "1");
        put(sb, "web_tab_id", UUID.randomUUID().toString());
        return sb.toString();
    }

    private void put(StringBuilder sb, String k, String v) throws Exception {
        if (sb.length() > 0) sb.append('&');
        sb.append(URLEncoder.encode(k, "UTF-8")).append('=')
          .append(URLEncoder.encode(v, "UTF-8"));
    }

    /** 回调统一回 UI 线程 —— 否则会抛 CalledFromWrongThreadException。 */
    private void ui(Runnable r) {
        act.runOnUiThread(r);
    }

    private void fail(final AiProvider.Cb cb, final String why) {
        if (!running) return;
        running = false;
        android.util.Log.i("AI", "doubao-direct fail: " + why);
        act.runOnUiThread(() -> cb.onFail(why));
    }

    private static String head(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n);
    }

    private static String readAll(HttpURLConnection c) {
        try {
            java.io.InputStream in = c.getErrorStream() != null ? c.getErrorStream() : c.getInputStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String l;
            while ((l = br.readLine()) != null) sb.append(l);
            br.close();
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void cancel() {
        running = false;
        try { if (conn != null) conn.disconnect(); } catch (Exception ignored) { }
    }

    @Override
    public void destroy() {
        cancel();
    }
}
