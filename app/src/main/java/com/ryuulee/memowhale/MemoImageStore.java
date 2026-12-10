package com.ryuulee.memowhale;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Random;

/**
 * 备忘图片仓库（2026-12-03 v1.2，指挥官定：**只在备忘里**，文字和图片可同时加、同时问）。
 *
 * <p>规矩：
 * <ul>
 *   <li>文件统一落 `filesDir/memo_images/img_<ts>_<rand>.jpg`，Store 里**只存文件名**；</li>
 *   <li>入库统一：EXIF 纠偏 + 长边 ≤ 1280 + JPEG 82（单张约 120~250 KB，上传也快）；</li>
 *   <li>删备忘时调 {@link #delete} 清文件；备份由 BackupOps 整目录打包。</li>
 * </ul>
 */
public final class MemoImageStore {

    private static final String DIR = "memo_images";
    private static final int MAX_EDGE = 1280;
    private static final int QUALITY = 82;

    private MemoImageStore() { }

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File file(Context c, String name) {
        return new File(dir(c), name);
    }

    /**
     * 从相册/相机回来的 Uri 落盘，返回文件名（失败返回 null）。
     * 全过程在调用线程做（调用方放在后台线程里跑）。
     */
    public static String save(Context c, Uri uri) {
        if (uri == null) return null;
        try {
            Bitmap bmp = decodeScaled(c, uri);
            if (bmp == null) return null;
            bmp = fixRotation(c, uri, bmp);
            String name = "img_" + System.currentTimeMillis() + "_" + new Random().nextInt(9000) + ".jpg";
            File out = new File(dir(c), name);
            try (FileOutputStream fos = new FileOutputStream(out)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, QUALITY, fos);
                fos.flush();
            }
            bmp.recycle();
            return out.length() > 0 ? name : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 读回来给界面显示用（按长边压缩，别把原图塞进 ImageView）。 */
    public static Bitmap load(Context c, String name, int maxEdgePx) {
        try {
            File f = file(c, name);
            if (!f.exists() || f.length() == 0) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int sample = 1;
            int longest = Math.max(o.outWidth, o.outHeight);
            while (longest / sample > maxEdgePx * 2) sample *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean delete(Context c, String name) {
        try {
            File f = file(c, name);
            return !f.exists() || f.delete();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 删掉"没有任何人引用"的图片（2026-12-03）。
     *
     * @param keep 仍然要保留的文件名（活备忘 + 回收站里 24 小时内的）
     * @return 删了几个
     */
    public static int sweep(Context c, java.util.Set<String> keep) {
        int n = 0;
        try {
            File[] all = dir(c).listFiles();
            if (all == null) return 0;
            for (File f : all) {
                if (f == null || !f.isFile()) continue;
                if (keep != null && keep.contains(f.getName())) continue;
                if (f.delete()) n++;
            }
        } catch (Throwable ignored) { }
        return n;
    }

    private static Bitmap decodeScaled(Context c, Uri uri) throws Throwable {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        int sample = 1;
        int longest = Math.max(bounds.outWidth, bounds.outHeight);
        while (longest / sample > MAX_EDGE * 2) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap bmp;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            bmp = BitmapFactory.decodeStream(in, null, o);
        }
        if (bmp == null) return null;
        int w = bmp.getWidth(), h = bmp.getHeight();
        int lg = Math.max(w, h);
        if (lg > MAX_EDGE) {
            float k = MAX_EDGE / (float) lg;
            Bitmap scaled = Bitmap.createScaledBitmap(bmp, Math.round(w * k), Math.round(h * k), true);
            if (scaled != bmp) bmp.recycle();
            bmp = scaled;
        }
        return bmp;
    }

    private static Bitmap fixRotation(Context c, Uri uri, Bitmap bmp) {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) return bmp;
            ExifInterface exif = new ExifInterface(in);
            int deg = 0;
            switch (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                case ExifInterface.ORIENTATION_ROTATE_90: deg = 90; break;
                case ExifInterface.ORIENTATION_ROTATE_180: deg = 180; break;
                case ExifInterface.ORIENTATION_ROTATE_270: deg = 270; break;
                default: return bmp;
            }
            Matrix mx = new Matrix();
            mx.postRotate(deg);
            Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), mx, true);
            if (rotated != bmp) bmp.recycle();
            return rotated;
        } catch (Throwable t) {
            return bmp;
        }
    }
}
