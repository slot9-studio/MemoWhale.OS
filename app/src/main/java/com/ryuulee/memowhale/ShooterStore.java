package com.ryuulee.memowhale;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** 雷霆战机最高分（B-arcade）。独立 shooter.json，不动任何现有 Store。 */
public final class ShooterStore {

    private static final String FILE = "shooter.json";
    /** 东方模式的最高分/最佳生存（2026-12-01 新增，与街机模式分开记）。 */
    private static final String FILE_DODGE = "shooter_dodge.json";

    private ShooterStore() { }

    public static int best(Context ctx) {
        File f = new File(ctx.getFilesDir(), FILE);
        if (!f.exists() || f.length() == 0) return 0;
        try {
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            return new JSONObject(new String(b, StandardCharsets.UTF_8)).optInt("best", 0);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 东方模式最佳成绩：返回 {分数}，没有记录返回 0。 */
    public static int bestDodge(Context ctx) {
        java.io.File f = new java.io.File(ctx.getFilesDir(), FILE_DODGE);
        if (!f.exists() || f.length() == 0) return 0;
        try {
            byte[] b = java.nio.file.Files.readAllBytes(f.toPath());
            return new org.json.JSONObject(new String(b, java.nio.charset.StandardCharsets.UTF_8)).optInt("best", 0);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 东方模式提交分数，破纪录才写盘，返回是否刷新。 */
    public static boolean submitDodge(Context ctx, int score) {
        if (score <= bestDodge(ctx)) return false;
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("best", score);
            java.io.File dst = new java.io.File(ctx.getFilesDir(), FILE_DODGE);
            java.io.File tmp = new java.io.File(dst.getParentFile(), FILE_DODGE + ".tmp");
            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp)) {
                fos.write(o.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                fos.flush();
                fos.getFD().sync();
            }
            if (tmp.renameTo(dst)) return true;
            if (dst.exists() && !dst.delete()) return false;
            return tmp.renameTo(dst);
        } catch (Throwable t) {
            return false;
        }
    }

    /** 只在破纪录时写盘，返回是否刷新了纪录。 */
    public static boolean submit(Context ctx, int score) {
        int best = best(ctx);
        if (score <= best) return false;
        try {
            JSONObject o = new JSONObject();
            o.put("best", score);
            File dst = new File(ctx.getFilesDir(), FILE);
            File tmp = new File(dst.getParentFile(), FILE + ".tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(o.toString(2).getBytes(StandardCharsets.UTF_8));
                fos.flush();
                fos.getFD().sync();
            }
            if (!tmp.renameTo(dst)) {
                if (dst.exists() && !dst.delete()) return false;
                tmp.renameTo(dst);
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
