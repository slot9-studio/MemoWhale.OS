package com.ryuulee.memowhale.ui;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 皮肤包「四坏包负控制」（第 4 步 · 2026-11-23 若离）。
 *
 * 契约来源：workspace\皮肤包规范-v1-2026-11-23.md 的 §1/§2/§3/§4/§5/§6/§9。
 * **期望值照契约写，不照实现抄** —— 实现要是偏了，这里就该红。
 *
 * 为什么能在电脑上跑：SkinLoader.importFromZipDirs(cacheDir, filesDir, zip, ver) 把目录显式传进来，
 * 不经过 android.content.Context（真 android.jar 的 Context 构造就抛 Stub!，JVM 侧造不出来）。
 * **不能验的部分（诚实记下）**：BitmapFactory / Typeface 在 android.jar 里是桩，解码一律抛异常，
 * 所以"好图能解出位图""坏图被跳过"只能在真机上验。
 */
public class SkinLoaderBadPackTest {

    private static final String APP_VERSION = "3.0.0-gamma5";
    private static final int DEFAULT_PAGE = 0xFF0B0A14;     // 内置 neon-cat-8bit
    private static final int DEFAULT_ACCENT = 0xFFA678FF;
    private static final String Q = "\"";
    /** 1×1 透明 PNG（67 字节）：设备上用来验"好图真能解码并挂进 SkinPack"。 */
    private static final String PNG_1X1 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";
    /** OpenJDK 上跑（JVM 负控制）还是走 ART（设备/模拟器）：图片解码类断言只在后者有意义。 */
    private static final boolean ON_DEVICE =
            System.getProperty("java.vm.name", "").toLowerCase().contains("dalvik");

    private static int pass = 0;
    private static int fail = 0;

    private static void check(String name, boolean ok) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL: " + name); }
    }

    public static void main(String[] args) throws Exception {
        File root = new File(System.getProperty("java.io.tmpdir"), "skin-badpack-" + System.nanoTime());
        File cache = mkdirs(new File(root, "cache"));
        File files = mkdirs(new File(root, "files"));
        // 坏包落盘位置：默认临时目录；给 -Dskin.packs.out=<目录> 就留在那里（真机验收要拿给若依）
        File packs = mkdirs(new File(System.getProperty("skin.packs.out",
                new File(root, "packs").getAbsolutePath())));

        // ---------- 正控制：好包必须能进来（否则"全都拒绝"也能骗过所有负控制） ----------
        File good = zipMixed(packs, "0-good.mwhskin", new Object[][]{
                {"manifest.json", manifest("good-skin", "好包", null, null)},
                {"theme.json", "{" + Q + "page" + Q + ":" + Q + "#FFFFFF" + Q + ","
                        + Q + "accent" + Q + ":" + Q + "#D94B6A" + Q + "}"},
                {"drawable/icon_memo.png", java.util.Base64.getDecoder().decode(PNG_1X1)},
                {"drawable/icon_memo_active.png", "not-a-real-png"}
        });
        SkinLoader.Result rGood = call(cache, files, good);
        check("正控制：好包必须导入成功", rGood != null && rGood.ok);
        check("正控制：id / name 读对", rGood != null && rGood.pack != null
                && "good-skin".equals(rGood.pack.id) && "好包".equals(rGood.pack.name));
        check("正控制：颜色生效（#FFFFFF）", rGood != null && rGood.pack != null && rGood.pack.page == 0xFFFFFFFF);
        if (ON_DEVICE) {
            check("正控制（设备）：好图真能解码并挂进 SkinPack", rGood != null && rGood.pack != null
                    && rGood.pack.hasBitmap(SkinPack.RES_ICON_MEMO));
            check("正控制（设备）：坏图被单张跳过（icon_memo_active 没位图）", rGood != null && rGood.pack != null
                    && !rGood.pack.hasBitmap(SkinPack.RES_ICON_MEMO_ACTIVE));
        }

        // ---------- 坏包 ①：缺 theme.json（契约 §2 必需文件） ----------
        File noTheme = zip(packs, "1-no-theme.mwhskin", new String[][]{
                {"manifest.json", manifest("bad-notheme", "缺主题", null, null)}
        });
        SkinLoader.Result r1 = call(cache, files, noTheme);
        check("① 缺 theme.json：必须被拒", r1 != null && !r1.ok);
        check("① 缺 theme.json：原因得说人话（提到 theme.json）", msg(r1).contains("theme.json"));

        // ---------- 坏包 ②：错颜色（契约 §4 值非法 → 局部回退默认，不许失败） ----------
        File badColor = zip(packs, "2-bad-color.mwhskin", new String[][]{
                {"manifest.json", manifest("bad-color", "错颜色", null, null)},
                {"theme.json", "{" + Q + "page" + Q + ":" + Q + "not-a-color" + Q + ","
                        + Q + "accent" + Q + ":" + Q + "#GGGGGG" + Q + "}"}
        });
        SkinLoader.Result r2 = call(cache, files, badColor);
        check("② 错颜色：不许拒包（局部降级）", r2 != null && r2.ok);
        check("② 错颜色：page 回退到默认", r2 != null && r2.pack != null && r2.pack.page == DEFAULT_PAGE);
        check("② 错颜色：accent 回退到默认", r2 != null && r2.pack != null && r2.pack.accent == DEFAULT_ACCENT);

        // ---------- 坏包 ③：缺图（契约 §5 缺哪张用默认，不许整包失败） ----------
        File noImg = zip(packs, "3-no-drawable.mwhskin", new String[][]{
                {"manifest.json", manifest("bad-noimg", "缺图", null, null)},
                {"theme.json", "{" + Q + "page" + Q + ":" + Q + "#101022" + Q + "}"}
        });
        SkinLoader.Result r3 = call(cache, files, noImg);
        check("③ 缺图：不许拒包", r3 != null && r3.ok);
        check("③ 缺图：底栏图标确实没有位图（UI 该走默认图）", r3 != null && r3.pack != null
                && !r3.pack.hasBitmap(SkinPack.RES_ICON_MEMO));

        // ---------- 坏包 ④：版本不符（契约 §3 拒绝 + 说清需要哪个版本） ----------
        File tooNew = zip(packs, "4a-min-version.mwhskin", new String[][]{
                {"manifest.json", manifest("bad-minver", "太新", "9.9.9", null)},
                {"theme.json", "{}"}
        });
        SkinLoader.Result r4 = call(cache, files, tooNew);
        check("④a minAppVersion 不符：必须被拒", r4 != null && !r4.ok);
        check("④a minAppVersion 不符：原因里带上版本号", msg(r4).contains("9.9.9"));

        File tooOld = zip(packs, "4b-max-version.mwhskin", new String[][]{
                {"manifest.json", manifest("bad-maxver", "太旧", null, "1.0.0")},
                {"theme.json", "{}"}
        });
        SkinLoader.Result r4b = call(cache, files, tooOld);
        check("④b maxAppVersion 不符：必须被拒", r4b != null && !r4b.ok);
        check("④b maxAppVersion 不符：原因里带上版本号", msg(r4b).contains("1.0.0"));

        // ---------- 附加坏包（都是"一句话就能造、但真能炸"的） ----------
        File noManifest = zip(packs, "5-no-manifest.mwhskin", new String[][]{
                {"theme.json", "{}"}
        });
        SkinLoader.Result r5 = call(cache, files, noManifest);
        check("⑤ 缺 manifest.json：必须被拒", r5 != null && !r5.ok);
        check("⑤ 缺 manifest.json：原因提到 manifest", msg(r5).contains("manifest"));

        File badId = zip(packs, "6-bad-id.mwhskin", new String[][]{
                {"manifest.json", manifest("../evil", "坏 id", null, null)},
                {"theme.json", "{}"}
        });
        SkinLoader.Result r6 = call(cache, files, badId);
        check("⑥ id 非法：必须被拒", r6 != null && !r6.ok);

        File zipSlip = zip(packs, "7-zip-slip.mwhskin", new String[][]{
                {"manifest.json", manifest("slip", "穿越", null, null)},
                {"theme.json", "{}"},
                {"../evil.txt", "x"}
        });
        SkinLoader.Result r7 = call(cache, files, zipSlip);
        check("⑦ zip-slip：必须被拒", r7 != null && !r7.ok);
        check("⑦ zip-slip：原因提到非法路径", msg(r7).contains("非法路径"));

        String[][] many = new String[300][2];
        for (int i = 0; i < many.length; i++) { many[i][0] = "junk/" + i + ".json"; many[i][1] = "{}"; }
        File tooMany = zip(packs, "8-too-many-entries.mwhskin", many);
        SkinLoader.Result r8 = call(cache, files, tooMany);
        check("⑧ 条目超过 256：必须被拒", r8 != null && !r8.ok);
        check("⑧ 条目超过 256：原因提到条目", msg(r8).contains("条目"));

        File script = zip(packs, "9-script-inside.mwhskin", new String[][]{
                {"manifest.json", manifest("script", "带脚本", null, null)},
                {"theme.json", "{}"},
                {"run.js", "alert(1)"}
        });
        SkinLoader.Result r9 = call(cache, files, script);
        check("⑨ 包里有 .js（契约 §1 只允许 json/图片/字体）：必须整包拒绝", r9 != null && !r9.ok);
        check("⑨ 带脚本：原因提到不允许", msg(r9).contains("不允许"));

        File macJunk = zip(packs, "10-mac-junk.mwhskin", new String[][]{
                {"manifest.json", manifest("mac-junk", "Mac 压缩", null, null)},
                {"theme.json", "{}"},
                {"__MACOSX/._manifest.json", "x"},
                {".DS_Store", "x"}
        });
        SkinLoader.Result r10 = call(cache, files, macJunk);
        check("⑩ 容忍 Mac 垃圾条目（不许因此拒包）", r10 != null && r10.ok);

        // ---------- 检查器自检（负控制）：把好包当坏包去判，判据必须报错 ----------
        int before = fail;
        check("（自检故意失败 · 这一行红才是对的）：把好包当成坏包", rGood == null || !rGood.ok);
        boolean caught = (fail == before + 1);
        fail = before;   // 回滚，不让自检污染汇总
        check("检查器自检：判据真的会报错（不是只会 PASS）", caught);

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        System.out.println("packs 输出目录（真机验收要给若依）：" + packs.getAbsolutePath());
        if (fail > 0) System.exit(1);
    }

    // ---------------- helpers ----------------

    private static SkinLoader.Result call(File cache, File files, File zip) {
        try {
            return SkinLoader.importFromZipDirs(cache, files, zip, APP_VERSION);
        } catch (Throwable t) {
            System.out.println("THROW: " + t);
            return null;   // 任何异常逃出来都是契约违例（§6 "任何异常都 catch"）
        }
    }

    private static String msg(SkinLoader.Result r) {
        if (r == null || r.message == null) return "";
        return r.message;
    }

    private static File mkdirs(File d) { d.mkdirs(); return d; }

    private static String manifest(String id, String name, String minV, String maxV) {
        StringBuilder b = new StringBuilder("{");
        b.append(Q).append("id").append(Q).append(":").append(Q).append(id).append(Q);
        b.append(",").append(Q).append("name").append(Q).append(":").append(Q).append(name).append(Q);
        b.append(",").append(Q).append("version").append(Q).append(":").append(Q).append("1.0.0").append(Q);
        if (minV != null) b.append(",").append(Q).append("minAppVersion").append(Q).append(":").append(Q).append(minV).append(Q);
        if (maxV != null) b.append(",").append(Q).append("maxAppVersion").append(Q).append(":").append(Q).append(maxV).append(Q);
        b.append("}");
        return b.toString();
    }

    /** 混合版：值可以是 String（按 UTF-8 写）或 byte[]（原样写，用来塞真 PNG）。 */
    private static File zipMixed(File dir, String name, Object[][] entries) throws IOException {
        File f = new File(dir, name);
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(f))) {
            for (Object[] e : entries) {
                zos.putNextEntry(new ZipEntry((String) e[0]));
                Object v = e.length > 1 ? e[1] : null;
                if (v instanceof byte[]) zos.write((byte[]) v);
                else if (v != null) zos.write(v.toString().getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return f;
    }

    private static File zip(File dir, String name, String[][] entries) throws IOException {
        File f = new File(dir, name);
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(f))) {
            for (String[] e : entries) {
                zos.putNextEntry(new ZipEntry(e[0]));
                if (e.length > 1 && e[1] != null) zos.write(e[1].getBytes(StandardCharsets.UTF_8));
                zos.closeEntry();
            }
        }
        return f;
    }
}
