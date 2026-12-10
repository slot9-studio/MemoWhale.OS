package com.ryuulee.memowhale;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 只用来算 PoW 的一个极小 WebView。
 *
 * 为什么不纯 Java：Chicory 的解释器在平板上解一次 PoW 要几分钟（实测线程 92% CPU 跑了两分半没完），
 * 而它的 AOT 编译器在 Android 上撞平台自带的旧 ASM（Remapper 构造器对不上）。
 * 所以退一步：**只让 WebView 跑那 26KB 的 wasm**（V8 的 Wasm JIT，1~2 秒），
 * 问答本身仍然是纯 HTTP —— 不加载任何网页、不登录、不碰 chat.deepseek.com。
 */
final class WasmPowBridge {

    interface Cb {
        void ok(long answer);
        void fail(String why);
    }

    private WasmPowBridge() { }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    static void solve(Activity act, String challenge, String prefix, double difficulty, Cb cb) {
        act.runOnUiThread(() -> {
            try {
                String wasmB64;
                try (InputStream in = act.getAssets().open("ds-pow.wasm")) {
                    wasmB64 = Base64.encodeToString(readAll(in), Base64.NO_WRAP);
                }
                WebView wv = new WebView(act);
                wv.getSettings().setJavaScriptEnabled(true);
                wv.setWebViewClient(new WebViewClient() {
                    @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                        return WebViewGuard.bury(v, d, () -> cb.fail("PoW 计算进程被系统回收了"));
                    }
                });
                wv.addJavascriptInterface(new Object() {
                    @JavascriptInterface public void done(String ans) {
                        try { cb.ok(Long.parseLong(ans)); } catch (Exception e) { cb.fail("bad answer " + ans); }
                        act.runOnUiThread(wv::destroy);
                    }
                    @JavascriptInterface public void fail(String why) {
                        cb.fail(why);
                        act.runOnUiThread(wv::destroy);
                    }
                }, "MW");

                String html = "<!doctype html><meta charset=utf-8><body><script>\n"
                        + "const b64='" + wasmB64 + "';\n"
                        + "function b2a(s){const bin=atob(s);const n=bin.length;const u=new Uint8Array(n);"
                        + "for(let i=0;i<n;i++)u[i]=bin.charCodeAt(i);return u;}\n"
                        + "const enc=new TextEncoder();\n"
                        + "function w(inst,str){const e=inst.exports;const b=enc.encode(str);"
                        + "const p=e.__wbindgen_export_0(b.length,1);new Uint8Array(e.memory.buffer).set(b,p);return [p,b.length];}\n"
                        + "WebAssembly.instantiate(b2a(b64),{}).then(({instance})=>{const e=instance.exports;"
                        + "const ret=e.__wbindgen_add_to_stack_pointer(-16);"
                        + "const c=w(instance," + jsonStr(challenge) + ");"
                        + "const p=w(instance," + jsonStr(prefix) + ");"
                        + "e.wasm_solve(ret,c[0],c[1],p[0],p[1]," + difficulty + ");"
                        + "const dv=new DataView(e.memory.buffer);"
                        + "const st=dv.getInt32(ret,true);const v=dv.getFloat64(ret+8,true);"
                        + "if(st===0)MW.fail('no-solution');else MW.done(String(Math.trunc(v)));"
                        + "}).catch(err=>MW.fail(String(err)));\n"
                        + "</script></body>";
                wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
            } catch (Throwable t) {
                cb.fail("wasm bridge: " + t);
            }
        });
    }

    /** 同步版：给后台线程用。 */
    static long solveBlocking(Activity act, String challenge, String prefix, double difficulty) throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final long[] out = {0};
        final String[] err = {null};
        solve(act, challenge, prefix, difficulty, new Cb() {
            @Override public void ok(long answer) { out[0] = answer; latch.countDown(); }
            @Override public void fail(String why) { err[0] = why; latch.countDown(); }
        });
        if (!latch.await(30, TimeUnit.SECONDS)) throw new Exception("PoW 超时（30 秒）");
        if (err[0] != null) throw new Exception(err[0]);
        return out[0];
    }

    private static String jsonStr(String s) {
        StringBuilder b = new StringBuilder("'");
        for (char c : s.toCharArray()) {
            if (c == '\\') b.append("\\\\");
            else if (c == '\'') b.append("\\'");
            else if (c == '\n') b.append("\\n");
            else b.append(c);
        }
        return b.append('\'').toString();
    }

    private static byte[] readAll(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toByteArray();
    }
}
