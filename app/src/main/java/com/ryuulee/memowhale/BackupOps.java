package com.ryuulee.memowhale;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 备份与恢复（2026-11-29 用户拍板「先做 1+2」里的第 1 件）。
 *
 * <p><b>为什么必须先做</b>：现在用户所有东西（备忘/圆桌/文件夹/预设/画）只活在这台手机的
 * `files/` 目录里，丢机、清数据、刷机就是全没。
 *
 * <p><b>备份</b>：把 `files/` 下的用户数据打成 zip 存进系统 Download
 * （`MemoWhale-backup-20261129-1830.zip`），内含 `manifest.json`（版本号/时间/条数）。
 *
 * <p><b>恢复</b>：读 zip → 先校验 manifest → **先把当前状态另存一份**（`files/auto_before_restore.zip`）
 * → 再按白名单覆盖。绝不因为恢复把现有数据弄没。
 */
public final class BackupOps {

    /** 只备份这些单文件（白名单，别把缓存也打进包）。 */
    private static final String[] FILES = {
            "memos.json", "meetings.json", "folders.json", "presets.json", "trash.json", "wallet.json",
            "devcat_topics.json", "theme.json",
            // 2026-11-30：后加的两个 Store 之前漏了 —— 备份会把提醒和最高分弄丢
            "reminders.json", "shooter.json"
    };
    /** 画篓子整目录（含每张画的图层 PNG 与缩略图）。 */
    private static final String PAINT_DIR = "paint_basket";
    /** v1.2：备忘图片目录（跟 MemoImageStore.DIR 保持一致）。 */
    private static final String MEMO_IMAGE_DIR = "memo_images";
    private static final String BEFORE_RESTORE = "auto_before_restore.zip";
    private static final String MANIFEST = "manifest.json";

    private BackupOps() { }

    // ---------------- 备份 ----------------

    /** 备份到系统 Download。返回给人看的结果文案。 */
    public static String backup(Context ctx) {
        File dir = ctx.getFilesDir();
        byte[] zip;
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            try (ZipOutputStream zos = new ZipOutputStream(bos)) {
                // manifest
                JSONObject man = new JSONObject();
                man.put("app", "MemoWhale/NEXUS");
                man.put("versionCode", versionCode(ctx));
                man.put("versionName", versionName(ctx));
                man.put("createdAt", System.currentTimeMillis());
                JSONObject counts = new JSONObject();
                counts.put("memos", countIn(new File(dir, "memos.json"), "\"id\""));
                counts.put("meetings", countIn(new File(dir, "meetings.json"), "\"title\""));
                counts.put("folders", countIn(new File(dir, "folders.json"), "\"id\""));
                counts.put("reminders", countIn(new File(dir, "reminders.json"), "\"id\""));
                counts.put("shooterBest", countIn(new File(dir, "shooter.json"), "\"best\""));
                man.put("counts", counts);
                putEntry(zos, MANIFEST, man.toString(2).getBytes(StandardCharsets.UTF_8));

                // 单文件
                for (String name : FILES) {
                    File f = new File(dir, name);
                    if (!f.exists() || f.length() == 0) continue;
                    putEntry(zos, name, readAll(f));
                }
                // 画篓子
                File paint = new File(dir, PAINT_DIR);
                if (paint.isDirectory()) {
                    zipTree(zos, paint, PAINT_DIR);
                }
                // v1.2：备忘图片（不打包就会"恢复后图全没了"）
                File memoImgs = new File(dir, MEMO_IMAGE_DIR);
                if (memoImgs.isDirectory()) {
                    zipTree(zos, memoImgs, MEMO_IMAGE_DIR);
                }
            }
            zip = bos.toByteArray();
        } catch (Throwable t) {
            return "备份失败：" + t.getClass().getSimpleName();
        }

        String name = "MemoWhale-backup-"
                + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA).format(new Date()) + ".zip";
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
                cv.put(MediaStore.Downloads.MIME_TYPE, "application/zip");
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MemoWhale");
                cv.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) return "备份失败：系统没给下载目录写权限";
                try (java.io.OutputStream os = ctx.getContentResolver().openOutputStream(uri)) {
                    if (os == null) return "备份失败：打不开写入流";
                    os.write(zip);
                    os.flush();
                }
                cv.clear();
                cv.put(MediaStore.Downloads.IS_PENDING, 0);
                ctx.getContentResolver().update(uri, cv, null, null);
                return "已备份 " + humanSize(zip.length) + " → 下载/MemoWhale/" + name;
            } else {
                File out = new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS), "MemoWhale");
                if (!out.exists() && !out.mkdirs()) return "备份失败：建不了下载目录";
                File f = new File(out, name);
                try (FileOutputStream fos = new FileOutputStream(f)) {
                    fos.write(zip);
                    fos.flush();
                    fos.getFD().sync();
                }
                return "已备份 " + humanSize(zip.length) + " → " + f.getAbsolutePath();
            }
        } catch (Throwable t) {
            return "备份失败：" + t.getClass().getSimpleName();
        }
    }

    // ---------------- 恢复 ----------------

    /** 从用户选的 zip 恢复。返回给人看的结果文案。 */
    public static String restore(Context ctx, Uri uri) {
        File dir = ctx.getFilesDir();
        // ① 先把当前状态另存一份（万一恢复的是坏包，还能回去）
        String safety;
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            try (ZipOutputStream zos = new ZipOutputStream(bos)) {
                for (String name : FILES) {
                    File f = new File(dir, name);
                    if (f.exists() && f.length() > 0) putEntry(zos, name, readAll(f));
                }
                File paint = new File(dir, PAINT_DIR);
                if (paint.isDirectory()) zipTree(zos, paint, PAINT_DIR);
            }
            File f = new File(dir, BEFORE_RESTORE);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                fos.write(bos.toByteArray());
                fos.flush();
                fos.getFD().sync();
            }
            safety = "（恢复前的旧数据已存为 files/" + BEFORE_RESTORE + "）";
        } catch (Throwable t) {
            return "恢复中止：连当前数据都存不下来，不敢动手";
        }

        int files = 0;
        long bytes = 0;
        String backupVersion = "?";
        try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
            if (in == null) return "恢复失败：读不到这个文件";
            try (ZipInputStream zis = new ZipInputStream(in)) {
                ZipEntry e;
                byte[] buf = new byte[8192];
                while ((e = zis.getNextEntry()) != null) {
                    String name = e.getName();
                    if (e.isDirectory()) {
                        File d = new File(dir, name);
                        if (!d.exists()) d.mkdirs();
                        continue;
                    }
                    // 白名单：只认 manifest / 那几个 json / paint_basket 下的东西
                    boolean allowed = MANIFEST.equals(name)
                            || name.startsWith(PAINT_DIR + "/")
                || name.startsWith(MEMO_IMAGE_DIR + "/")
                            || isWhitelistedFile(name);
                    if (!allowed) continue;

                    java.io.ByteArrayOutputStream bb = new java.io.ByteArrayOutputStream();
                    int n;
                    while ((n = zis.read(buf)) > 0) bb.write(buf, 0, n);
                    byte[] data = bb.toByteArray();

                    if (MANIFEST.equals(name)) {
                        try {
                            JSONObject man = new JSONObject(new String(data, StandardCharsets.UTF_8));
                            backupVersion = man.optString("versionName", "?");
                        } catch (Throwable ignored) { }
                        continue;
                    }
                    File out = new File(dir, name);
                    File parent = out.getParentFile();
                    if (parent != null && !parent.exists()) parent.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        fos.write(data);
                        fos.flush();
                        fos.getFD().sync();
                    }
                    files++;
                    bytes += data.length;
                }
            }
        } catch (Throwable t) {
            return "恢复失败：" + t.getClass().getSimpleName() + safety;
        }
        if (files == 0) return "恢复失败：这个包里没有可识别的数据" + safety;
        return "已恢复 " + files + " 个文件（" + humanSize(bytes) + "，备份版本 " + backupVersion + "）"
                + safety + "；建议重启 App 让页面重新加载";
    }

    private static boolean isWhitelistedFile(String name) {
        for (String f : FILES) if (f.equals(name)) return true;
        return false;
    }

    // ---------------- 工具 ----------------

    private static void putEntry(ZipOutputStream zos, String name, byte[] data) throws Exception {
        ZipEntry e = new ZipEntry(name);
        zos.putNextEntry(e);
        zos.write(data);
        zos.closeEntry();
    }

    private static void zipTree(ZipOutputStream zos, File root, String prefix) throws Exception {
        File[] kids = root.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            String entry = prefix + "/" + k.getName();
            if (k.isDirectory()) zipTree(zos, k, entry);
            else if (k.length() > 0) putEntry(zos, entry, readAll(k));
        }
    }

    private static byte[] readAll(File f) throws Exception {
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] buf = new byte[(int) Math.min(f.length(), Integer.MAX_VALUE)];
            int off = 0, n;
            while (off < buf.length && (n = fis.read(buf, off, buf.length - off)) > 0) off += n;
            if (off == buf.length) return buf;
            byte[] out = new byte[off];
            System.arraycopy(buf, 0, out, 0, off);
            return out;
        }
    }

    private static int countIn(File f, String token) {
        if (f == null || !f.exists()) return 0;
        try {
            String s = new String(readAll(f), StandardCharsets.UTF_8);
            int c = 0, i = 0;
            while ((i = s.indexOf(token, i)) >= 0) { c++; i += token.length(); }
            return c;
        } catch (Throwable t) { return 0; }
    }

    /** 当前数据总大小（给页面显示用）。 */
    public static long currentDataSize(Context ctx) {
        long total = 0;
        File dir = ctx.getFilesDir();
        for (String name : FILES) {
            File f = new File(dir, name);
            if (f.exists()) total += f.length();
        }
        File paint = new File(dir, PAINT_DIR);
        total += dirSize(paint);
        return total;
    }

    private static long dirSize(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long total = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) total += dirSize(k);
        return total;
    }

    public static String humanSize(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.CHINA, "%.1f KB", b / 1024.0);
        return String.format(Locale.CHINA, "%.1f MB", b / (1024.0 * 1024.0));
    }

    private static int versionCode(Context ctx) {
        try {
            return (int) ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).getLongVersionCode();
        } catch (Throwable t) { return 0; }
    }

    private static String versionName(Context ctx) {
        try {
            return ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Throwable t) { return "?"; }
    }
}
