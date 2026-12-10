package com.ryuulee.memowhale;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 本地设置：现在只存"哪些 AI 开着"。全部在手机上，不上云。 */
public final class Settings {

    private static final String FILE = "settings";
    private static final String KEY_AI = "ai_enabled";

    /** 展示顺序固定：deepseek → glm → kimi → doubao → yuanbao */
    public static final String[] ORDER = {
            Providers.DEEPSEEK, Providers.GLM, Providers.KIMI, Providers.DOUBAO, Providers.YUANBAO, Providers.QWEN
    };

    /** 还没接进来的（连登录窗口都没有） */
    public static final String[] NOT_READY = { };   // 2026-11-09：重新试接 GLM

    /** 接了，但**必须先登录**才能用（登录窗口会弹出来） */
    public static final String[] NEEDS_LOGIN = { Providers.KIMI, Providers.DOUBAO, Providers.YUANBAO };

    private static final String KEY_LOGGED = "ai_logged_in";
    /** 省电模式：关掉切页与坐席的动效（C3，2026-11-29）。 */
    private static final String KEY_REDUCE_MOTION = "reduce_motion";

    private Settings() { }

    /** 教程是否已看过（2026-12-02：新用户第一次打开自动弹一次）。 */
    private static final String KEY_TUTORIAL_SEEN = "tutorial_seen";

    public static boolean tutorialSeen(Context c) {
        return sp(c).getBoolean(KEY_TUTORIAL_SEEN, false);
    }

    public static void setTutorialSeen(Context c) {
        sp(c).edit().putBoolean(KEY_TUTORIAL_SEEN, true).apply();
    }

    /** 各主页「📖 教程 ▸」是否已被用户亲自点击过（未点之前保持高醒目红点+脉冲光圈引导）。 */
    public static boolean isTutorialPageClicked(Context c, String page) {
        if (c == null || page == null || page.isEmpty()) return true;
        return sp(c).getBoolean("tutorial_clicked_" + page, false);
    }

    public static void markTutorialPageClicked(Context c, String page) {
        if (c == null || page == null || page.isEmpty()) return;
        sp(c).edit().putBoolean("tutorial_clicked_" + page, true).apply();
    }

    /** 极简模式（2026-12-02 指挥官定，默认关）：工具栏只留最前面 8 个，藏掉华丽功能。 */
    private static final String KEY_LITE_MODE = "lite_mode";

    public static boolean liteMode(Context c) {
        return sp(c).getBoolean(KEY_LITE_MODE, false);
    }

    public static void setLiteMode(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_LITE_MODE, on).apply();
    }

    /** 省电模式（默认关）：开了就跳过切页转场与动效。 */
    public static boolean reduceMotion(Context c) {
        return sp(c).getBoolean(KEY_REDUCE_MOTION, false);
    }

    public static void setReduceMotion(Context c, boolean on) {
        sp(c).edit().putBoolean(KEY_REDUCE_MOTION, on).apply();
    }

    public static String label(String key) {
        switch (key) {
            case Providers.DEEPSEEK: return "DeepSeek";
            case Providers.GLM: return "GLM";
            case Providers.KIMI: return "Kimi";
            case Providers.DOUBAO: return "豆包";
            case Providers.YUANBAO: return "元宝(千问代班)";
            case Providers.QWEN: return "千问";
            default: return key;
        }
    }

    /** 有没有接进来（不代表能直接用） */
    public static boolean isWired(String key) {
        for (String k : NOT_READY) if (k.equals(key)) return false;
        return true;
    }

    /** 这家是不是必须先登录 */
    public static boolean needsLogin(String key) {
        for (String k : NEEDS_LOGIN) if (k.equals(key)) return true;
        return false;
    }

    public static boolean isLoggedIn(Context c, String key) {
        Set<String> raw = sp(c).getStringSet(KEY_LOGGED, null);
        return raw != null && raw.contains(key);
    }

    /** 用户在登录窗口点「登好了」时记一笔。这是**用户自报**，不是探测出来的登录态。 */
    public static void markLoggedIn(Context c, String key, boolean on) {
        Set<String> cur = new LinkedHashSet<>();
        Set<String> raw = sp(c).getStringSet(KEY_LOGGED, null);
        if (raw != null) cur.addAll(raw);
        if (on) cur.add(key); else cur.remove(key);
        sp(c).edit().putStringSet(KEY_LOGGED, cur).apply();
    }

    /** 现在到底能不能用：接进来了 + （不需要登录 或 已经登录过） */
    public static boolean isReady(Context c, String key) {
        if (!isWired(key)) return false;
        if (needsLogin(key) && !isLoggedIn(c, key)) return false;
        return true;
    }

    // ---------- 每家走哪条路：web（隐藏网页） / direct（直连接口） ----------

    private static final String KEY_MODE = "ai_mode";
    private static final String KEY_DS_TOKEN = "ds_direct_token";
    private static final String KEY_DS_DEVICE = "ds_direct_device";

    /**
     * 默认 web：隐藏网页，慢但安全。
     * direct：直接调网页版接口，快一个数量级，但**可能被限流/封号**（用户自己选）。
     */
    public static String mode(Context c, String key) {
        // ★ 2026-11-13：GLM / Kimi 默认走直连。
        //   GLM 靠游客 token（不需要登录）；Kimi 靠 App 里那个页面 localStorage 的 access_token。
        //   想退回网页版，把 mode 设成 "web"。
        /*
         * 2026-11-26：**全部走直连**（用户拍板）。原来 DS 默认 web，
         * 结果全新安装时「我的」页那块状态台里 DeepSeek 显示 [网页]，与"已经全部采取直连"不符。
         * 现在 DS 也默认 direct；网页驱动只作为手动回退（mode 改成 web 即可）。
         */
        String def = (Providers.DEEPSEEK.equals(key) || Providers.GLM.equals(key)
                || Providers.KIMI.equals(key) || Providers.YUANBAO.equals(key)) ? "direct" : "web";
        return sp(c).getString(KEY_MODE + "_" + key, def);
    }

    public static void setMode(Context c, String key, String mode) {
        sp(c).edit().putString(KEY_MODE + "_" + key, mode == null ? "web" : mode).apply();
    }

    public static boolean isDirect(Context c, String key) {
        // ★ 2026-11-24：元宝在 Providers.create 里是**无条件**直连（不受旧偏好影响），
        //   这里必须跟着一致 —— 否则旧偏好里那个 ai_mode_yuanbao=web 会让
        //   「直连不预取」的闸判成 false，于是 A/B 同家时又并发起来（今晚实测踩过）。
        if (Providers.YUANBAO.equals(key)) return true;
        return "direct".equals(mode(c, key));
    }

    /** 直连凭据（只有 DeepSeek 现在支持）。空 = 没配置好。 */
    public static String directToken(Context c) { return sp(c).getString(KEY_DS_TOKEN, ""); }
    public static void setDirectToken(Context c, String v) {
        sp(c).edit().putString(KEY_DS_TOKEN, v == null ? "" : v.trim()).apply();
    }
    public static String directDevice(Context c) { return sp(c).getString(KEY_DS_DEVICE, ""); }
    public static void setDirectDevice(Context c, String v) {
        sp(c).edit().putString(KEY_DS_DEVICE, v == null ? "" : v.trim()).apply();
    }

    /**
     * 设备号是谁的：auto = App 自己生成的（2026-11-22 起唯一允许的来源）；
     * import = 从电脑/ds-account.json 抄来的（会跟 DSH/浏览器同设备互顶，必须轮换掉）。
     */
    public static String deviceSource(Context c) {
        return sp(c).getString("ds_direct_dev_src", "");
    }

    /** 由 App/网页自己报的设备号写入（标记 auto）。 */
    public static void setDirectDeviceAuto(Context c, String v) {
        sp(c).edit().putString(KEY_DS_DEVICE, v == null ? "" : v.trim())
             .putString("ds_direct_dev_src", "auto").apply();
    }

    /**
     * 拿一个**属于本机 App** 的 deviceId。
     * ★ 2026-11-22（若依定位）：原来 App 从不生成设备号，用的是从电脑端抄来的固定值，
     *   结果隐藏页登出的新 token 顶着旧设备指纹发请求 —— 既可能同设备互顶，也解释不了 40003。
     * ⇒ 今后：有 auto 的就用；否则生成一个新 UUID 并持久化（36 字符，和网页格式一致）。
     */
    public static String ensureDeviceId(Context c) {
        String cur = directDevice(c);
        /*
         * ★ 2026-11-22 修正：只要**有**设备号就直接用，不再按来源轮换。
         *   原因：DeepSeek 的 token 是**绑设备**的（同 token + 不同 x-device-id ⇒ 40003 INVALID_TOKEN，
         *   已实测）。用户从浏览器取来的 token 必须配同一个 x-device-id 才能用；
         *   若这里把它换成本机 UUID，token 立刻作废。
         *   只有"完全没有"时才生成一个（此时也意味着还没配对过任何 token）。
         */
        if (!cur.isEmpty()) return cur;
        String fresh = java.util.UUID.randomUUID().toString();
        setDirectDeviceAuto(c, fresh);
        android.util.Log.i("AI", "device: 生成 App 自有设备号 len=" + fresh.length()
                + "（旧来源=" + (deviceSource(c).isEmpty() ? "空/手填" : deviceSource(c)) + "）");
        return fresh;
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    /** 默认只开 DeepSeek（跟这一版之前的行为一致）。 */
    public static Set<String> enabled(Context c) {
        Set<String> def = new LinkedHashSet<>();
        def.add(Providers.DEEPSEEK);
        Set<String> raw = sp(c).getStringSet(KEY_AI, def);
        // 只保留仍然存在的
        Set<String> out = new LinkedHashSet<>();
        for (String k : ORDER) if (raw.contains(k)) out.add(k);
        if (out.isEmpty()) out.add(Providers.DEEPSEEK);
        return out;
    }

    public static void toggle(Context c, String key, boolean on) {
        Set<String> cur = new LinkedHashSet<>(enabled(c));
        if (on) cur.add(key); else cur.remove(key);
        if (cur.isEmpty()) cur.add(Providers.DEEPSEEK);   // 至少留一个
        sp(c).edit().putStringSet(KEY_AI, cur).apply();
    }

    /** 当前"条目"页用的后端 = 开着的第一家。 */
    public static String primary(Context c) {
        List<String> l = new ArrayList<>(enabled(c));
        return l.isEmpty() ? Providers.DEFAULT : l.get(0);
    }

    /** 已开启且真正能用的列表（圆桌会议以后用）。 */
    public static List<String> usable(Context c) {
        List<String> out = new ArrayList<>();
        for (String k : enabled(c)) if (isReady(c, k)) out.add(k);
        return out;
    }
}
