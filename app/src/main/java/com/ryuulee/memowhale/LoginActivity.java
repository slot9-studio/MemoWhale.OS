package com.ryuulee.memowhale;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

/**
 * 全屏登录窗口。
 *
 * 为什么必须单独有它：真正干活的那个 WebView 只有 64×64 藏在左上角、
 * 而且不抢焦点（为了不弹输入法）—— 用户在里面**没法扫码、没法输验证码**。
 *
 * ★ 它和隐藏 WebView **共用同一个 Application 的 CookieManager**，
 *   所以这里登完，那边直接用。这是假定，登录后必须实测一次能不能问到答案。
 * ★ UA 必须和隐藏 WebView 一致（都是桌面 UA），否则可能登的是另一套站点。
 */
public class LoginActivity extends Activity {

    /** 自动抓 token 的轮询（2026-12-02 P0：普通用户不知道"登完还要发一句话"）。 */
    private final android.os.Handler autoHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private android.widget.TextView stepBar;
    private android.widget.Button autoBtn;
    private boolean tokenGrabbed;
    private Runnable pollTask;

    public static final String EXTRA_KEY = "ai_key";

    private WebView web;
    private String key;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        SkinPack sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        key = getIntent().getStringExtra(EXTRA_KEY);
        if (key == null || key.isEmpty()) { finish(); return; }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(sp.page);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(14), dp(sp.spaceMd), dp(10), dp(sp.spaceMd));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(Settings.label(key) + " 对话页");
        UiComponents.styleTopTitle(title, sp, sp.titleSize - 1);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));

        Button done = new Button(this);
        done.setText("好了");
        done.setTextSize(sp.monoSize);
        UiComponents.styleMintButton(done, this, sp);
        done.setOnClickListener(v -> {
            Settings.markLoggedIn(LoginActivity.this, key, true);
            /*
             * ★ 2026-11-22（若依定位①/③）：登录完必须**当场把凭据抽进 Settings**。
             *   原来只记了个 markLoggedIn —— 页面里明明登上了，直连却仍拿着旧 token，
             *   于是 40003 反复出现。这里抽两样：
             *     · localStorage.userToken（网页自己的登录 token，可能是 {"value":...} 包着的）
             *     · SMSdk.getDeviceId()（网页自己的设备号；拿不到就让 App 生成一个自有的）
             */
            if (Providers.DEEPSEEK.equals(key) && web != null) {
                web.evaluateJavascript(
                        "(function(){try{return localStorage.getItem('userToken')||''}catch(e){return ''}})()",
                        r1 -> {
                            String rawTok = unq(r1);
                            String tok = tokenValue(rawTok);
                            if (!tok.isEmpty()) Settings.setDirectToken(LoginActivity.this, tok);
                            web.evaluateJavascript(
                                    "(function(){try{return (window.SMSdk&&SMSdk.getDeviceId)?SMSdk.getDeviceId():''}catch(e){return ''}})()",
                                    r2 -> {
                                        String dev = unq(r2);
                                        if (dev != null && !dev.isEmpty()) {
                                            Settings.setDirectDeviceAuto(LoginActivity.this, dev);
                                        } else {
                                            Settings.ensureDeviceId(LoginActivity.this);
                                        }
                                        try { CookieManager.getInstance().flush(); } catch (Throwable ignored) { }
                                        android.util.Log.i("AI", "login: DS 凭据抽取 tokLen="
                                                + Settings.directToken(LoginActivity.this).length()
                                                + " devLen=" + Settings.directDevice(LoginActivity.this).length());
                                        Toast.makeText(LoginActivity.this,
                                                "登录好了，直接开会就行", Toast.LENGTH_SHORT).show();
                                        finish();
                                    });
                        });
            } else {
                Toast.makeText(this, Settings.label(key) + " 已记为登录", Toast.LENGTH_SHORT).show();
                finish();
            }
        });
        bar.addView(done, new LinearLayout.LayoutParams(dp(90), dp(40)));

        Button close = new Button(this);
        close.setText("关闭");
        close.setTextSize(sp.monoSize);
        UiComponents.styleBarButton(close, this, sp, sp.accent, sp.text);
        close.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(72), dp(40));
        clp.setMargins(dp(sp.spaceSm), 0, 0, 0);
        bar.addView(close, clp);

        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        TextView tip = new TextView(this);
        tip.setText("登录、人机验证、或者直接跟它聊，都在这个页面里做。\n"
                + "做完点右上角「好了」返回；登录态只留在你自己的设备上。\n"
                + "⚠️ 这些站会时不时弹人机验证 —— 一弹出来，后台自动提问就会失败，"
                + "需要你在这里过一下。");
        tip.setTextSize(sp.metaSize);
        tip.setLineSpacing(dp(2), 1.15f);
        tip.setTextColor(sp.textSecondary());
        UiTheme.applyTypeface(tip, sp, false);
        tip.setBackgroundColor(sp.surface);
        tip.setPadding(dp(14), dp(sp.spaceSm), dp(14), dp(sp.spaceSm));
        root.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        if (Providers.DEEPSEEK.equals(key)) {
            /*
             * ★ 2026-12-02 P0 防呆：普通用户卡在这一步 —— 登完账号以为好了，
             *   但网页不一定已经把 token 写进 localStorage，于是直连还是"未登录"。
             *   三件事：步骤条 / 每 1.5s 自动读一次（抓到就自动返回）/ 一键【自动激活】。
             */
            stepBar = new TextView(this);
            stepBar.setTextSize(sp.metaSize);
            stepBar.setLineSpacing(dp(2), 1.12f);
            stepBar.setTextColor(0xFF9BF5D6);
            stepBar.setBackgroundColor(0xFF10261F);
            stepBar.setPadding(dp(14), dp(8), dp(14), dp(8));
            UiTheme.applyTypeface(stepBar, sp, false);
            stepBar.setText("① 在下面登录 DeepSeek 账号\n② 登好之后不用点任何按钮，我会自动变绿并返回；"
                    + "若过 5 秒还没变绿，点右边【自动激活】");
            root.addView(stepBar, new LinearLayout.LayoutParams(-1, -2));

            LinearLayout actRow = new LinearLayout(this);
            actRow.setOrientation(LinearLayout.HORIZONTAL);
            actRow.setPadding(dp(14), dp(6), dp(14), dp(6));
            autoBtn = new Button(this);
            autoBtn.setText("自动激活");
            autoBtn.setAllCaps(false);
            autoBtn.setStateListAnimator(null);
            autoBtn.setTextSize(sp.metaSize);
            UiTheme.applyTypeface(autoBtn, sp, true);
            UiComponents.styleMintButton(autoBtn, this, sp);
            autoBtn.setOnClickListener(v -> autoActivate());
            actRow.addView(autoBtn, new LinearLayout.LayoutParams(0, dp(38), 1f));
            root.addView(actRow, new LinearLayout.LayoutParams(-1, -2));
        }

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setUserAgentString(WebAiProvider.DESKTOP_UA);   // ★ 必须和隐藏 WebView 一致
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        if (Providers.YUANBAO.equals(key)) {
            /*
             * ★ 2026-12-03 指挥官定的"方案 A：让页面自己教我们一次"。
             *   只记录**请求形状**（URL / 方法 / FormData 的字段名），不记内容、不记凭证。
             *   目的：拿到元宝自己的图片上传接口，之后改成纯 HTTP，不再依赖模拟点按钮。
             */
            final String RECORDER_JS =
                "(function(){if(window.__mwNet)return 'already';window.__mwNet=[];" +
                "function rec(m){try{console.log('MWNET '+JSON.stringify(m));}catch(e){}}" +
                "var of=window.fetch;window.fetch=function(u,o){try{rec({t:'fetch',u:''+u,m:(o&&o.method)||'GET'});}catch(e){}return of.apply(this,arguments);};" +
                "var oo=XMLHttpRequest.prototype.open,os=XMLHttpRequest.prototype.send;" +
                "XMLHttpRequest.prototype.open=function(m,u){this.__mw={m:m,u:''+u};return oo.apply(this,arguments);};" +
                "XMLHttpRequest.prototype.send=function(b){try{var f=null;" +
                "if(b&&b.constructor&&b.constructor.name==='FormData'){f=[];b.forEach(function(v,k){f.push(k);});}" +
                "rec({t:'xhr',u:this.__mw&&this.__mw.u,m:this.__mw&&this.__mw.m,fields:f});}catch(e){}return os.apply(this,arguments);};" +
                "return 'installed';})()";
            web.setWebChromeClient(new android.webkit.WebChromeClient() {
                @Override public boolean onConsoleMessage(android.webkit.ConsoleMessage m) {
                    String msg = m == null ? "" : m.message();
                    if (msg != null && msg.startsWith("MWNET ")) {
                        android.util.Log.i("YBNET", msg.substring(6));
                    }
                    return true;
                }
            });
            web.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView v, String url) {
                    try { v.evaluateJavascript(RECORDER_JS, null); } catch (Throwable ignored) { }
                }
                @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                    return WebViewGuard.bury(v, d, () -> {
                        web = null;
                        android.widget.Toast.makeText(LoginActivity.this,
                            "浏览器进程被系统回收，请重新打开登录页", android.widget.Toast.LENGTH_LONG).show();
                        finish();
                    });
                }
            });
        } else
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                return WebViewGuard.bury(v, d, () -> {
                    web = null;
                    android.widget.Toast.makeText(LoginActivity.this,
                        "浏览器进程被系统回收，请重新打开登录页", android.widget.Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        });
        WebView.setWebContentsDebuggingEnabled(true);
        root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));

        setContentView(root);
        web.loadUrl(Providers.loginUrl(key));
        if (Providers.DEEPSEEK.equals(key)) startTokenPoll();
    }

    /** 进入页面后开始轮询：抓到 token 就自动标记登录并返回（不需要用户点「好了」）。 */
    private void startTokenPoll() {
        if (pollTask != null) autoHandler.removeCallbacks(pollTask);
        pollTask = new Runnable() {
            @Override public void run() {
                if (web == null || tokenGrabbed) return;
                web.evaluateJavascript(
                        "(function(){try{return localStorage.getItem('userToken')||''}catch(e){return ''}})()",
                        r -> {
                            String tok = tokenValue(unq(r));
                            if (!tok.isEmpty()) {
                                tokenGrabbed = true;
                                grabCredentialAndFinish(tok);
                            } else if (web != null && !tokenGrabbed && autoHandler != null) {
                                autoHandler.postDelayed(pollTask, 1500);
                            }
                        });
            }
        };
        autoHandler.postDelayed(pollTask, 1500);
    }

    /**
     * 【自动激活】（2026-12-02 指挥官点醒）：不用绕什么私有接口 ——
     * **就用软件自己的问答流程问一句「你好」**，网页发过请求，token 自然写进 localStorage。
     * 这里复用 DeepSeekProvider（它本来就带一个隐藏 WebView 去打字发言），问完再回读 token。
     */
    private void autoActivate() {
        if (web == null) return;
        if (autoBtn != null) { autoBtn.setEnabled(false); autoBtn.setText("激活中…"); }
        if (stepBar != null) stepBar.setText("正在替你问一句「你好」，几秒就好（不用点别处）…");
        try {
            android.view.ViewGroup parent = (android.view.ViewGroup) web.getParent();
            FrameLayout host = new FrameLayout(this);
            host.setAlpha(0.01f);
            parent.addView(host, new LinearLayout.LayoutParams(1, 1));
            DeepSeekProvider p = new DeepSeekProvider(this, host);
            p.ask("你好", new AiProvider.Cb() {
                @Override public void onProgress(String s2) { }
                @Override public void onStage(int stage) { }
                @Override public void onAnswer(String answer) { afterActivate(host); }
                @Override public void onNeedLogin() { afterActivate(host); }
                @Override public void onFail(String why) { afterActivate(host); }
            });
            // 兜底：12 秒后无论怎样都回读一次（provider 可能卡在打字上）
            autoHandler.postDelayed(() -> afterActivate(null), 12000);
        } catch (Throwable t) {
            if (autoBtn != null) { autoBtn.setEnabled(true); autoBtn.setText("自动激活"); }
            if (stepBar != null) stepBar.setText("激活失败：" + t.getMessage() + "\n请直接点【好了】返回试试。");
        }
    }

    /** 问完（或超时）后回读 localStorage：拿到就收尾，没拿到给下一步提示。 */
    private void afterActivate(FrameLayout host) {
        if (host != null && host.getParent() instanceof android.view.ViewGroup) {
            try { ((android.view.ViewGroup) host.getParent()).removeView(host); } catch (Throwable ignored) { }
        }
        if (tokenGrabbed || web == null) return;
        web.evaluateJavascript(
                "(function(){try{return localStorage.getItem('userToken')||''}catch(e){return ''}})()",
                r -> {
                    String tok = tokenValue(unq(r));
                    if (!tok.isEmpty()) {
                        tokenGrabbed = true;
                        grabCredentialAndFinish(tok);
                    } else {
                        if (autoBtn != null) { autoBtn.setEnabled(true); autoBtn.setText("再试一次"); }
                        if (stepBar != null) {
                            stepBar.setText("还没拿到凭证 —— 确认上面已经登录成功了；"
                                    + "也可以在这个页面里随便发一句话，我会自动收尾。");
                        }
                    }
                });
    }

    /** 拿到 token 后：存 token + 设备号 + 标记登录 + 绿灯 + 自动返回。 */
    private void grabCredentialAndFinish(String tok) {
        Settings.setDirectToken(this, tok);
        Settings.markLoggedIn(this, Providers.DEEPSEEK, true);
        if (web != null) {
            web.evaluateJavascript(
                    "(function(){try{return (window.SMSdk&&SMSdk.getDeviceId)?SMSdk.getDeviceId():''}catch(e){return ''}})()",
                    r2 -> {
                        String dev = unq(r2);
                        if (dev != null && !dev.isEmpty()) Settings.setDirectDeviceAuto(this, dev);
                        else Settings.ensureDeviceId(this);
                        try { CookieManager.getInstance().flush(); } catch (Throwable ignored) { }
                        android.util.Log.i("AI", "login: DS 自动抓取 token len=" + tok.length());
                        Toast.makeText(this, "✅ 已自动接入 DeepSeek，直接开会就行", Toast.LENGTH_SHORT).show();
                        finish();
                    });
        } else {
            finish();
        }
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) { web.goBack(); return; }
        super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (pollTask != null) autoHandler.removeCallbacks(pollTask);
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }

    /** evaluateJavascript 回的是带引号的 JSON 字符串，剥掉引号。 */
    private static String unq(String r) {
        if (r == null) return "";
        String s = r.trim();
        if ("null".equals(s)) return "";
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) s = s.substring(1, s.length() - 1);
        return s;
    }

    /** userToken 可能是 {"value":"..."} 这种包着的，取里面的值。 */
    private static String tokenValue(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if ("null".equals(s) || "undefined".equals(s) || "{}".equals(s)) return "";
        if (s.startsWith("{")) {
            try {
                s = new org.json.JSONObject(s).optString("value", "");
            } catch (Throwable e) {
                return "";
            }
        }
        s = s.trim();
        if (s.length() < 20 || "null".equals(s)) return "";
        return s;
    }
}
