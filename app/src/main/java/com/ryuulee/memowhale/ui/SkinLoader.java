package com.ryuulee.memowhale.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.net.Uri;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 皮肤包加载器（第 3 步 · 若离 2026-11-23）。
 *
 * 契约见 workspace\皮肤包规范-v1-2026-11-23.md（v1.1）。
 * 设计原则（四条，都是血泪）：
 *   ① **绝不抛异常给 UI**：任何失败都返回 Result，界面只需要看 ok/message；
 *   ② **坏包不生效**：校验不过就保留旧皮肤，不允许把半个包应用上去；
 *   ③ **解压要防穿越**：zip 条目名带 ../ 的一律拒绝（zip-slip）；
 *   ④ **限量**：解压后总量 ≤ 20 MB、条目 ≤ 256，防止拿皮肤包当 zip 炸弹。
 *
 * 线程：**必须在后台线程调用**（解压 + 解码图片），只有最后 applySkin() 回主线程。
 */
public final class SkinLoader {

    private static final String PREFS = "skin_packs";
    private static final String KEY_CURRENT = "current_id";

    private static final long MAX_UNZIPPED_BYTES = 20L * 1024 * 1024;
    private static final int MAX_ENTRIES = 256;
    private static final Pattern ID_OK = Pattern.compile("^[a-zA-Z0-9._-]{1,64}$");
    /** 契约 §1：包里只允许 JSON / 图片 / 字体；其余（.js/.dex/.html/脚本…）**整包拒绝**。 */
    private static final Pattern EXT_OK = Pattern.compile(".*\\.(json|png|jpe?g|webp|ttf|otf)$");

    private SkinLoader() { }

    /** 导入/加载结果。人话 message 直接可以丢给 Toast。 */
    public static final class Result {
        public final boolean ok;
        public final String message;
        public final SkinPack pack;

        private Result(boolean ok, String message, SkinPack pack) {
            this.ok = ok;
            this.message = message;
            this.pack = pack;
        }

        static Result fail(String msg) { return new Result(false, msg, null); }
        static Result done(SkinPack p, String msg) { return new Result(true, msg, p); }
    }

    // ---------------- 对外 API ----------------

    /** 从系统文件选择器给的 Uri 导入。 */
    public static Result importFromUri(Context ctx, Uri uri, String appVersion) {
        if (ctx == null || uri == null) return Result.fail("没有拿到文件");
        File tmp = new File(ctx.getCacheDir(), "skin-import-" + System.currentTimeMillis() + ".zip");
        try (InputStream in = ctx.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(tmp)) {
            if (in == null) return Result.fail("打不开这个文件");
            copy(in, out, MAX_UNZIPPED_BYTES);
        } catch (Throwable t) {
            safeDelete(tmp);
            return Result.fail("读取失败：" + shortMsg(t));
        }
        Result r = importFromZipFile(ctx, tmp, appVersion);
        safeDelete(tmp);
        return r;
    }

    /** 从本地 zip 文件导入（测试用，也可直接调）。 */
    public static Result importFromZipFile(Context ctx, File zip, String appVersion) {
        if (ctx == null || zip == null || !zip.isFile()) return Result.fail("文件不存在");
        return importFromZipDirs(ctx.getCacheDir(), ctx.getFilesDir(), zip, appVersion);
    }

    /**
     * 目录注入版：与 importFromZipFile 共用同一条校验链，只把"缓存解压目录 / 安装根目录"换成调用方给的。
     * 存在的唯一理由是可测：android.jar 里的 Context 构造就抛 Stub!，纯 JVM 侧造不出 Context，
     * 没有这层就只能在真机上手点四个坏包（tools/SkinLoaderBadPackTest.java 用它跑负控制）。
     */
    static Result importFromZipDirs(File cacheRoot, File filesRoot, File zip, String appVersion) {
        if (cacheRoot == null || filesRoot == null || zip == null || !zip.isFile()) return Result.fail("文件不存在");
        File work = new File(cacheRoot, "skin-unzip-" + System.nanoTime());
        try {
            String err = unzipSafely(zip, work);
            if (err != null) return Result.fail(err);

            File mf = new File(work, "manifest.json");
            File th = new File(work, "theme.json");
            if (!mf.isFile()) return Result.fail("包里没有 manifest.json");
            if (!th.isFile()) return Result.fail("包里没有 theme.json");

            String manifestJson = readText(mf);
            String themeJson = readText(th);

            JSONObject m = new JSONObject(manifestJson);
            String id = m.optString("id", "").trim();
            if (!ID_OK.matcher(id).matches()) return Result.fail("包 id 不合法（只能是字母数字 . _ -）");

            String minV = m.optString("minAppVersion", "").trim();
            String maxV = m.optString("maxAppVersion", "").trim();
            if (!minV.isEmpty() && SkinPack.compareAppVersion(appVersion, minV) < 0) {
                return Result.fail("这套皮肤需要 App " + minV + " 以上（当前 " + appVersion + "）");
            }
            if (!maxV.isEmpty() && SkinPack.compareAppVersion(appVersion, maxV) > 0) {
                return Result.fail("这套皮肤只支持到 App " + maxV + "（当前 " + appVersion + "）");
            }

            // 资源：drawable/*.png|webp → key = 文件名（不带扩展名）
            Map<String, Bitmap> bitmaps = new HashMap<>();
            File dd = new File(work, "drawable");
            if (dd.isDirectory()) {
                File[] fs = dd.listFiles();
                if (fs != null) {
                    for (File f : fs) {
                        String n = f.getName().toLowerCase();
                        if (!(n.endsWith(".png") || n.endsWith(".webp") || n.endsWith(".jpg"))) continue;
                        try {
                            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
                            if (b != null) bitmaps.put(stripExt(f.getName()), b);
                        } catch (Throwable ignored) { }   // 单张坏图不影响整包
                    }
                }
            }

            // 字体（可选）
            Typeface tf = null;
            File ff = new File(work, "fonts/main.ttf");
            if (ff.isFile()) {
                try { tf = Typeface.createFromFile(ff); } catch (Throwable ignored) { }
            }

            SkinPack pack = SkinPack.fromJson(manifestJson, themeJson, tf, bitmaps);
            if (pack == null) return Result.fail("解析失败：主题数据读不出来");

            // 安装到 files/skins/<id>/
            File dst = new File(skinsDir(filesRoot), id);
            if (dst.exists()) deleteTree(dst);
            if (!work.renameTo(dst)) {
                if (!copyTree(work, dst)) return Result.fail("安装失败：写不进去");
            }
            return Result.done(pack, "已导入：" + (pack.name == null ? id : pack.name));
        } catch (Throwable t) {
            return Result.fail("导入失败：" + shortMsg(t));
        } finally {
            deleteTree(work);
        }
    }

    /** 已安装的皮肤 id 列表（按目录名）。 */
    public static List<String> installed(Context ctx) {
        List<String> out = new ArrayList<>();
        File d = skinsDir(ctx);
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) if (f.isDirectory()) out.add(f.getName());
        return out;
    }

    /** 加载某个已安装皮肤（后台线程）。 */
    public static Result loadInstalled(Context ctx, String id, String appVersion) {
        File d = new File(skinsDir(ctx), id);
        if (!d.isDirectory()) return Result.fail("没有这套皮肤：" + id);
        File zipLike = d;
        // 直接读目录（安装时已经解开了）
        try {
            File mf = new File(zipLike, "manifest.json");
            File th = new File(zipLike, "theme.json");
            if (!mf.isFile() || !th.isFile()) return Result.fail("皮肤文件不完整");
            String manifestJson = readText(mf);
            String themeJson = readText(th);
            String minV = new JSONObject(manifestJson).optString("minAppVersion", "").trim();
            if (!minV.isEmpty() && SkinPack.compareAppVersion(appVersion, minV) < 0) {
                return Result.fail("这套皮肤需要 App " + minV + " 以上");
            }
            Map<String, Bitmap> bitmaps = new HashMap<>();
            File dd = new File(zipLike, "drawable");
            File[] fs = dd.listFiles();
            if (fs != null) for (File f : fs) {
                String n = f.getName().toLowerCase();
                if (!(n.endsWith(".png") || n.endsWith(".webp") || n.endsWith(".jpg"))) continue;
                try {
                    Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
                    if (b != null) bitmaps.put(stripExt(f.getName()), b);
                } catch (Throwable ignored) { }
            }
            Typeface tf = null;
            File ff = new File(zipLike, "fonts/main.ttf");
            if (ff.isFile()) { try { tf = Typeface.createFromFile(ff); } catch (Throwable ignored) { } }
            SkinPack pack = SkinPack.fromJson(manifestJson, themeJson, tf, bitmaps);
            if (pack == null) return Result.fail("皮肤解析失败");
            return Result.done(pack, "已加载：" + (pack.name == null ? id : pack.name));
        } catch (Throwable t) {
            return Result.fail("加载失败：" + shortMsg(t));
        }
    }

    public static boolean delete(Context ctx, String id) {
        File d = new File(skinsDir(ctx), id);
        return deleteTree(d);
    }

    public static final String BUILTIN_HYDROPONIC = "hydroponic-bamboo";
    public static final String BUILTIN_WILD_LOTUS = "wild-lotus";

    private static volatile boolean restoredOnce = false;

    /** 官方内置皮肤卡片元信息（一键切换，无需导入外部包）。 */
    public static final class BuiltInSkin {
        public final String id;
        public final String title;
        public final String subtitle;
        public final int swatchBg;
        public final int swatchAccent;
        public final int swatchAlt;
        public final int swatchSeal;

        BuiltInSkin(String id, String title, String subtitle,
                    int swatchBg, int swatchAccent, int swatchAlt, int swatchSeal) {
            this.id = id;
            this.title = title;
            this.subtitle = subtitle;
            this.swatchBg = swatchBg;
            this.swatchAccent = swatchAccent;
            this.swatchAlt = swatchAlt;
            this.swatchSeal = swatchSeal;
        }
    }

    private static final List<BuiltInSkin> BUILT_INS = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList(
                    new BuiltInSkin(SkinPack.DEFAULT_ID, "霓虹暗夜", "默认 · 像素",
                            0xFF0B0A14, 0xFF9B6DFF, 0xFF00E5FF, 0xFFFF4DA6),
                    new BuiltInSkin(BUILTIN_HYDROPONIC, "水栽竹", "亮色 · 旭日清雅",
                            0xFFF2F5EE, 0xFF4D8F24, 0xFF7A462C, 0xFFC9362B),
                    new BuiltInSkin(BUILTIN_WILD_LOTUS, "野荷", "生机 · 翠韵繁花",
                            0xFF122B23, 0xFFE85432, 0xFFD89C56, 0xFFDF3B7A)
            )
    );

    public static List<BuiltInSkin> builtIns() {
        return BUILT_INS;
    }

    public static boolean isBuiltInAssetSkin(String id) {
        return BUILTIN_HYDROPONIC.equals(id) || BUILTIN_WILD_LOTUS.equals(id);
    }

    /** 从 APK 内置 assets/skins/<id>/ 加载官方皮肤包（含公用 UI 素材，不触碰任何小游戏贴图）。 */
    public static Result loadBuiltIn(Context ctx, String id) {
        if (SkinPack.DEFAULT_ID.equals(id)) {
            return Result.done(SkinPack.defaultCyberPixel(), "已加载：霓虹暗夜");
        }
        if (ctx == null || !isBuiltInAssetSkin(id)) {
            return Result.fail("没有这套内置皮肤：" + id);
        }
        String base = "skins/" + id;
        try {
            android.content.res.AssetManager am = ctx.getAssets();
            String manifestJson = readAssetText(am, base + "/manifest.json");
            String themeJson = readAssetText(am, base + "/theme.json");
            Map<String, Bitmap> bitmaps = new HashMap<>();
            String[] drawables = am.list(base + "/drawable");
            if (drawables != null) {
                for (String fn : drawables) {
                    String lower = fn.toLowerCase();
                    if (!(lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".jpg"))) continue;
                    try (InputStream in = am.open(base + "/drawable/" + fn)) {
                        Bitmap b = BitmapFactory.decodeStream(in);
                        if (b != null) bitmaps.put(stripExt(fn), b);
                    } catch (Throwable ignored) { }
                }
            }
            SkinPack pack = SkinPack.fromJson(manifestJson, themeJson, null, bitmaps);
            if (pack == null) return Result.fail("内置皮肤解析失败");
            return Result.done(pack, "已加载：" + (pack.name == null ? id : pack.name));
        } catch (Throwable t) {
            return Result.fail("内置皮肤加载失败：" + shortMsg(t));
        }
    }

    /** 统一加载任意皮肤（默认 / 官方内置 / 已导入外部包）。 */
    public static Result loadAny(Context ctx, String id, String appVersion) {
        if (id == null || id.trim().isEmpty() || SkinPack.DEFAULT_ID.equals(id)) {
            return Result.done(SkinPack.defaultCyberPixel(), "已加载：霓虹暗夜");
        }
        if (isBuiltInAssetSkin(id)) {
            return loadBuiltIn(ctx, id);
        }
        return loadInstalled(ctx, id, appVersion);
    }

    /** 冷启动时自动恢复上次选中的皮肤（仅执行一次，保证关掉 App 再开不会退回默认暗夜）。 */
    public static void restoreSavedIfNeeded(Context ctx) {
        if (restoredOnce || ctx == null) return;
        restoredOnce = true;
        try {
            String saved = currentId(ctx);
            if (saved == null || saved.isEmpty() || SkinPack.DEFAULT_ID.equals(saved)) return;
            if (saved.equals(UiTheme.current().id)) return;
            String ver = "1.0.0";
            try {
                ver = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
            } catch (Throwable ignored) { }
            Result r = loadAny(ctx.getApplicationContext(), saved, ver);
            if (r.ok && r.pack != null) {
                UiTheme.apply(r.pack);
            }
        } catch (Throwable ignored) { }
    }

    private static String readAssetText(android.content.res.AssetManager am, String path) throws Exception {
        try (InputStream in = am.open(path)) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), "UTF-8");
        }
    }

    /** 记住"当前用哪套"（只是记录，真正生效要 UiTheme.apply）。 */
    public static void setCurrentId(Context ctx, String id) {
        prefs(ctx).edit().putString(KEY_CURRENT, id == null ? SkinPack.DEFAULT_ID : id).apply();
    }

    public static String currentId(Context ctx) {
        return prefs(ctx).getString(KEY_CURRENT, SkinPack.DEFAULT_ID);
    }

    /**
     * 把已加载的 pack 真正应用到界面。**必须在主线程调用**。
     * 会议锁定期间 UiTheme.apply 会拒绝（返回 false）——这里原样透传。
     */
    public static Result applySkin(Context ctx, SkinPack pack) {
        if (pack == null) return Result.fail("没有可用的皮肤");
        if (UiTheme.isMeetingLocked()) return Result.fail("会议进行中不能换皮肤，等这场结束");
        boolean ok = UiTheme.apply(pack);
        if (!ok) return Result.fail("切换被拒绝了（会议进行中）");
        setCurrentId(ctx, pack.id);
        return Result.done(pack, "已切换：" + (pack.name == null ? pack.id : pack.name));
    }

    /** 回到内置默认皮肤。 */
    public static Result resetToDefault(Context ctx) {
        if (UiTheme.isMeetingLocked()) return Result.fail("会议进行中不能换皮肤");
        boolean ok = UiTheme.resetToDefault();
        if (!ok) return Result.fail("切换被拒绝了");
        setCurrentId(ctx, SkinPack.DEFAULT_ID);
        return Result.done(SkinPack.defaultCyberPixel(), "已回到默认皮肤");
    }

    // ---------------- 内部实现 ----------------

    private static File skinsDir(Context ctx) { return skinsDir(ctx.getFilesDir()); }

    private static File skinsDir(File filesRoot) {
        File d = new File(filesRoot, "skins");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 压缩包里那些"不是皮肤内容、但也不该因此拒包"的垃圾条目。 */
    private static boolean isJunkEntry(String name) {
        String n = name.replace('\\', '/');
        if (n.startsWith("__MACOSX/")) return true;
        String base = n.substring(n.lastIndexOf('/') + 1);
        return base.startsWith("._") || ".DS_Store".equalsIgnoreCase(base)
                || "Thumbs.db".equalsIgnoreCase(base) || "desktop.ini".equalsIgnoreCase(base);
    }

    /** 安全解压；返回 null=成功，否则返回人话错误。 */
    private static String unzipSafely(File zip, File dst) {
        if (!dst.exists() && !dst.mkdirs()) return "创建临时目录失败";
        long total = 0;
        int entries = 0;
        Set<String> names = new HashSet<>();
        try (ZipInputStream zis = new ZipInputStream(new java.io.BufferedInputStream(
                new java.io.FileInputStream(zip)))) {
            ZipEntry e;
            byte[] buf = new byte[16 * 1024];
            while ((e = zis.getNextEntry()) != null) {
                if (++entries > MAX_ENTRIES) return "包太大了（条目超过 " + MAX_ENTRIES + "）";
                String name = e.getName();
                if (name == null || name.isEmpty()) continue;
                if (isJunkEntry(name)) continue;   // macOS 压缩出来的 __MACOSX/、.DS_Store 之类：跳过，不据此拒包
                // zip-slip：绝对路径、..、盘符一律拒绝
                if (name.startsWith("/") || name.contains("..") || name.contains(":")) {
                    return "包里有非法路径：" + name;
                }
                if (!names.add(name)) return "包里有重复条目：" + name;
                if (!e.isDirectory() && !EXT_OK.matcher(name.toLowerCase()).matches()) {
                    return "包里含有不允许的文件（只允许 json/图片/字体）：" + name;
                }
                File out = new File(dst, name);
                if (e.isDirectory()) { out.mkdirs(); continue; }
                File parent = out.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) return "创建目录失败";
                try (OutputStream os = new FileOutputStream(out)) {
                    int n;
                    while ((n = zis.read(buf)) > 0) {
                        total += n;
                        if (total > MAX_UNZIPPED_BYTES) return "解压后超过 20 MB，拒绝导入";
                        os.write(buf, 0, n);
                    }
                }
            }
        } catch (Throwable t) {
            return "解压失败：" + shortMsg(t);
        }
        return null;
    }

    private static void copy(InputStream in, OutputStream out, long limit) throws Exception {
        byte[] buf = new byte[16 * 1024];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > limit) throw new IllegalStateException("文件太大");
            out.write(buf, 0, n);
        }
    }

    private static String readText(File f) throws Exception {
        try (InputStream in = new java.io.FileInputStream(f)) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), "UTF-8");
        }
    }

    private static String stripExt(String name) {
        int i = name.lastIndexOf('.');
        return i > 0 ? name.substring(0, i) : name;
    }

    private static boolean copyTree(File src, File dst) {
        try {
            if (src.isDirectory()) {
                if (!dst.exists() && !dst.mkdirs()) return false;
                File[] fs = src.listFiles();
                if (fs != null) for (File f : fs) if (!copyTree(f, new File(dst, f.getName()))) return false;
                return true;
            }
            try (InputStream in = new java.io.FileInputStream(src);
                 OutputStream out = new FileOutputStream(dst)) {
                copy(in, out, MAX_UNZIPPED_BYTES);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean deleteTree(File f) {
        if (f == null || !f.exists()) return true;
        if (f.isDirectory()) {
            File[] fs = f.listFiles();
            if (fs != null) for (File c : fs) deleteTree(c);
        }
        return f.delete();
    }

    private static void safeDelete(File f) { try { if (f != null && f.exists()) f.delete(); } catch (Throwable ignored) { } }

    private static String shortMsg(Throwable t) {
        String m = t == null ? "" : String.valueOf(t.getMessage());
        if (m.length() > 60) m = m.substring(0, 60) + "…";
        return m.isEmpty() ? t.getClass().getSimpleName() : m;
    }
}
