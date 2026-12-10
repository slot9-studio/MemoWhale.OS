package com.ryuulee.memowhale;

/**
 * RetryPolicy 的测试（2026-11-16）。
 *
 * 这条判据决定"用户要等 60 秒还是 240 秒"，必须能被离线验证。
 * 重点是**负控制**：真实的超时文案绝不能被判成"值得重试"，
 * 否则 120s + 120s 的老问题会静默回来。
 */
public class RetryPolicyTest {
    static int pass = 0, fail = 0;

    static void ok(String what, boolean cond) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what); }
    }

    public static void main(String[] a) {
        System.out.println("=== 硬超时：绝不重试（负控制的核心）===");
        String[] hard = {
                "doubao 超过 120 秒没有回答",
                "yuanbao 超过 100 秒没有回答。页面仍停在本地会话，可能需要你去「我的 → 打开对话页」处理验证",
                "glm 超过 90 秒没有回答",
                "请求超时",
                "连接超时，请重试",
        };
        for (String w : hard) {
            ok("不重试 ← " + w.substring(0, Math.min(28, w.length())) + "…", !RetryPolicy.worthRetrying(w));
            ok("  判定为硬超时", RetryPolicy.isHardTimeout(w));
        }

        System.out.println("\n=== 突发异常：值得救一次 ===");
        String[] transientReasons = {
                "浏览器进程被系统回收（内存不足）",
                "doubao 掉线",
                "网络不可用",
                "页面已被系统回收，需要重开会话",
                "发送失败",
                "只回了 18 字，没有正文",
        };
        for (String w : transientReasons) {
            ok("重试 ← " + w, RetryPolicy.worthRetrying(w));
            ok("  不算硬超时", !RetryPolicy.isHardTimeout(w));
        }

        System.out.println("\n=== 不该碰的两类 ===");
        ok("验证码不重试", !RetryPolicy.worthRetrying("需要人机验证"));
        ok("额度不重试", !RetryPolicy.worthRetrying("今日免费额度已用完"));
        ok("null 不重试", !RetryPolicy.worthRetrying(null));
        ok("null 不算硬超时", !RetryPolicy.isHardTimeout(null));

        System.out.println("\n=== 边界：只含「超过」但没有「秒没有回答」 ===");
        // "超过"单独出现（比如"超过限额"）不应被当成超时
        ok("「超过限额」不判硬超时", !RetryPolicy.isHardTimeout("超过免费限额"));

        // ────────────────────────────────────────────────────────────────
        // 2026-11-17：格式收进工厂之后加的钉子
        // 起因：那句超时文案原来在四个 provider 里各拼了一遍，
        //       谁改一处措辞，RetryPolicy 就静默失效、240 秒的坑原样回来。
        // ────────────────────────────────────────────────────────────────
        System.out.println("\n=== 工厂产出必须被自己认出来（改格式就会红）===");
        String[][] labels = {
                { "doubao", "120" }, { "yuanbao", "100" }, { "glm 直连", "90" },
                { "DeepSeek", "150" }, { "kimi", "1" }, { "", "60" },
        };
        for (String[] pair : labels) {
            String made = RetryPolicy.timeoutMessage(pair[0], Long.parseLong(pair[1]));
            ok("认得出 ← " + made, RetryPolicy.isHardTimeout(made));
            ok("  且绝不重试", !RetryPolicy.worthRetrying(made));
        }
        String withSuffix = RetryPolicy.timeoutMessage(
                "yuanbao", 100, "。页面仍停在本地会话，可能需要你去「我的 → 打开对话页」处理验证");
        ok("带后缀的工厂产出也认得出", RetryPolicy.isHardTimeout(withSuffix));
        ok("带后缀的绝不重试", !RetryPolicy.worthRetrying(withSuffix));
        ok("秒数 < 1 时抬到 1（不产出「超过 0 秒」）",
                RetryPolicy.timeoutMessage("x", 0).contains("超过 1 秒"));

        System.out.println("\n=== 措辞漂移也要认（放宽到 没/未 + 回答/响应）===");
        String[] drift = {
                "doubao 超过 120 秒没回答",
                "doubao 超过 120 秒未回答",
                "doubao 超过 120 秒没有响应",
                "doubao 超过120秒没有回答",        // 空格没了
                "doubao timeout after 120s",       // 英文直连
                "DeepSeek Timed out",              // 大小写混
        };
        for (String w : drift) ok("不重试 ← " + w, !RetryPolicy.worthRetrying(w));

        System.out.println("\n=== 负控制：这些不是超时，别误伤 ===");
        String[] notTimeout = {
                "浏览器进程被系统回收（内存不足）",
                "发送失败",
                "只回了 18 字，没有正文",
                "超过免费限额",                    // 有「超过」但不是超时
                "秒表已经启动",                    // 有「秒」但没有「秒没回答」
                "等待 120 秒后重试",               // 提到秒数，但那是策略不是失败
        };
        for (String w : notTimeout) {
            ok("不算硬超时 ← " + w, !RetryPolicy.isHardTimeout(w));
            ok("  该重试", RetryPolicy.worthRetrying(w));
        }

        System.out.println("\n结果: PASS=" + pass + "  FAIL=" + fail);
        if (fail > 0) System.exit(1);
    }
}