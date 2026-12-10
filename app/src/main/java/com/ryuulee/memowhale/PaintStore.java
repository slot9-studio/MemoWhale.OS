package com.ryuulee.memowhale;

import android.content.Context;
import android.graphics.Bitmap;

import com.ryuulee.memowhale.ui.PaintCanvasView;
import android.graphics.Canvas;
import android.graphics.BitmapFactory;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 画篓子本地持久化仓库（{@code filesDir/paint_basket/}）。
 *
 * <p>草稿（{@link #BUCKET_DRAFT}）与成品（{@link #BUCKET_FINAL}）采用完全相同的数据结构，
 * 仅以 {@code bucket} 标识存放分组；每个画作保存高清缩略图 {@code thumb.png} 与每一张独立透明图层 PNG，
 * 从画篓子点「编辑」重新打开时 100% 无损恢复全部图层、画布尺寸、画纸与模式。
 */
public final class PaintStore {

    public static final String BUCKET_DRAFT = "draft";
    public static final String BUCKET_FINAL = "final";

    public static final class LayerMeta {
        public int id;
        public String name;
        public boolean visible;
        public String fileName;

        public LayerMeta(int id, String name, boolean visible, String fileName) {
            this.id = id;
            this.name = name;
            this.visible = visible;
            this.fileName = fileName;
        }
    }

    public static final class ArtEntry {
        public String id;
        public String title;
        public String bucket; // "draft" | "final"
        public boolean pixelMode;
        public int width;
        public int height;
        public String paperMode; // PaintCanvasView.PaperMode name
        public int activeLayerIndex;
        public long createdAt;
        public long updatedAt;
        /** 画号（「画1」「画2」…）；0 = 老数据还没分配。 */
        public int serial = 0;
        /**
         * true = AUTO 定时快照（2026-11-27 用户定义）。
         * AUTO 与正式画**分开存**：正式保存不会覆盖它，它也不会顶替正式画；
         * 名字规则是「画N-AUTO」，与同一张画的正式名「画N」对应。
         */
        public boolean auto = false;
        public final List<LayerMeta> layers = new ArrayList<>();
    }

    public static final class LayerSaveData {
        public final int id;
        public final String name;
        public final boolean visible;
        public final Bitmap bitmap;

        public LayerSaveData(int id, String name, boolean visible, Bitmap bitmap) {
            this.id = id;
            this.name = name;
            this.visible = visible;
            this.bitmap = bitmap;
        }
    }

    private PaintStore() { }

    private static File rootDir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "paint_basket");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static File indexFile(Context ctx) {
        return new File(rootDir(ctx), "index.json");
    }

    public static File artDir(Context ctx, String artId) {
        File d = new File(rootDir(ctx), artId);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File thumbFile(Context ctx, String artId) {
        return new File(new File(rootDir(ctx), artId), "thumb.png");
    }

    public static List<ArtEntry> listAll(Context ctx) {
        List<ArtEntry> out = new ArrayList<>();
        File f = indexFile(ctx);
        if (!f.exists() || f.length() == 0) return out;
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] buf = new byte[(int) f.length()];
            int off = 0, n;
            while (off < buf.length && (n = fis.read(buf, off, buf.length - off)) > 0) off += n;
            JSONObject root = new JSONObject(new String(buf, 0, off, StandardCharsets.UTF_8));
            JSONArray arr = root.optJSONArray("items");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                ArtEntry e = new ArtEntry();
                e.id = o.optString("id", "");
                if (e.id.isEmpty()) continue;
                e.title = o.optString("title", "未命名画作");
                e.bucket = BUCKET_FINAL.equals(o.optString("bucket")) ? BUCKET_FINAL : BUCKET_DRAFT;
                e.pixelMode = o.optBoolean("pixelMode", false);
                e.width = Math.max(16, o.optInt("width", e.pixelMode ? 128 : 720));
                e.height = Math.max(16, o.optInt("height", e.pixelMode ? 128 : 1280));
                e.paperMode = o.optString("paperMode", "DARK");
                e.activeLayerIndex = Math.max(0, o.optInt("activeLayerIndex", 0));
                e.createdAt = o.optLong("createdAt", System.currentTimeMillis());
                e.updatedAt = o.optLong("updatedAt", e.createdAt);
                e.serial = o.optInt("serial", 0);
                e.auto = o.optBoolean("auto", false);
                JSONArray larr = o.optJSONArray("layers");
                if (larr != null) {
                    for (int j = 0; j < larr.length(); j++) {
                        JSONObject lo = larr.optJSONObject(j);
                        if (lo == null) continue;
                        e.layers.add(new LayerMeta(
                                lo.optInt("id", j + 1),
                                lo.optString("name", "图层 " + (j + 1)),
                                lo.optBoolean("visible", true),
                                lo.optString("file", "layer_" + j + ".png")));
                    }
                }
                out.add(e);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    public static List<ArtEntry> listByBucket(Context ctx, String bucket) {
        List<ArtEntry> all = listAll(ctx);
        List<ArtEntry> res = new ArrayList<>();
        for (ArtEntry e : all) {
            if (bucket.equals(e.bucket)) res.add(e);
        }
        return res;
    }

    public static ArtEntry findById(Context ctx, String id) {
        if (id == null || id.isEmpty()) return null;
        for (ArtEntry e : listAll(ctx)) {
            if (id.equals(e.id)) return e;
        }
        return null;
    }

    /** 最小的下一个画号（「画N」的 N）。 */
    public static int nextSerial(Context ctx) {
        int max = 0;
        for (ArtEntry e : listAll(ctx)) {
            if (e.serial > max) max = e.serial;
        }
        return max + 1;
    }

    /** 正式保存（草稿/成品）。名字规则：新的画叫「画N」，已有的画保留它现在的名字。 */
    public static ArtEntry saveArtwork(Context ctx, String existingId, boolean pixelMode,
                                       int width, int height, String paperMode,
                                       Bitmap compositeThumb, List<LayerSaveData> layers,
                                       int activeLayerIndex) {
        return saveEntry(ctx, existingId, false, 0, null, pixelMode, width, height, paperMode,
                compositeThumb, layers, activeLayerIndex);
    }

    /**
     * 正式保存（带画号）。2026-11-27 修：AUTO 用「画N-AUTO」命名后，
     * 正式保存必须用**同一个 N**，否则会变成「画1-AUTO」配「画2」，用户看不出是一对。
     */
    public static ArtEntry saveArtworkWithSerial(Context ctx, String existingId, int serial,
                                                 boolean pixelMode, int width, int height, String paperMode,
                                                 Bitmap compositeThumb, List<LayerSaveData> layers,
                                                 int activeLayerIndex) {
        return saveEntry(ctx, existingId, false, serial, null, pixelMode, width, height, paperMode,
                compositeThumb, layers, activeLayerIndex);
    }

    /**
     * AUTO 定时快照（2026-11-27 用户定义）。
     *
     * <p>与正式画**完全分开**：它有自己的 artId、自己的目录、自己的名字「画N-AUTO」。
     * 正式保存不会删它，它也不会顶掉正式画；只有用户自己删除才会消失。
     *
     * @param autoId   上一次 AUTO 的 id（续画时传进来原地更新；null/空 = 新建）
     * @param serial   所属画的画号（决定名字里的 N）
     */
    public static ArtEntry saveAutoSnapshot(Context ctx, String autoId, int serial, boolean pixelMode,
                                            int width, int height, String paperMode,
                                            Bitmap compositeThumb, List<LayerSaveData> layers,
                                            int activeLayerIndex) {
        String existing = autoId;
        if (existing == null || existing.isEmpty()) {
            // 没有记住 id 时，按画号找已有的 AUTO，避免越存越多
            for (ArtEntry e : listAll(ctx)) {
                if (e.auto && e.serial == serial) { existing = e.id; break; }
            }
        }
        return saveEntry(ctx, existing, true, serial, null, pixelMode, width, height, paperMode,
                compositeThumb, layers, activeLayerIndex);
    }

    /** 转正结果：0=失败 1=成功 2=正式画更新（需要用户确认覆盖）。 */
    public static final int PROMOTE_FAIL = 0, PROMOTE_OK = 1, PROMOTE_NEWER = 2;

    /**
     * 把 AUTO 临时存档**转正**成正式画（2026-11-27 用户定义）。
     *
     * <p>规矩：
     * <ul>
     *   <li>AUTO 与正式画共用画号：AUTO-画N ↔ 画N；</li>
     *   <li>转正 = 用 AUTO 的内容覆盖画N（没有画N 就新建一个），**然后删掉 AUTO**，不留子孙；</li>
     *   <li>若画N 的 updatedAt **比 AUTO 更晚**，返回 {@link #PROMOTE_NEWER} 让界面先警告；
     *       用户确认后带 `force=true` 再来一次。</li>
     * </ul>
     */
    public static int promoteAuto(Context ctx, String autoId, boolean force) {
        List<ArtEntry> all = listAll(ctx);
        ArtEntry auto = null;
        for (ArtEntry e : all) if (autoId != null && autoId.equals(e.id)) { auto = e; break; }
        if (auto == null || !auto.auto) return PROMOTE_FAIL;

        ArtEntry formal = null;
        for (ArtEntry e : all) {
            if (!e.auto && e.serial == auto.serial) { formal = e; break; }
        }
        if (formal != null && formal.updatedAt > auto.updatedAt && !force) return PROMOTE_NEWER;

        String newId = formal != null ? formal.id
                : ("art_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 6));
        File srcDir = artDir(ctx, auto.id);
        File dstDir = artDir(ctx, newId);
        try {
            // 拷图层（源文件按顺序重命名为 layer_i.png）+ 缩略图
            for (File f : dstDir.listFiles() == null ? new File[0] : dstDir.listFiles()) {
                if (f.getName().startsWith("layer_") || f.getName().equals("thumb.png")) f.delete();
            }
            java.util.List<LayerMeta> newLayers = new ArrayList<>();
            for (int i = 0; i < auto.layers.size(); i++) {
                LayerMeta lm = auto.layers.get(i);
                File from = new File(srcDir, lm.fileName);
                String toName = "layer_" + i + ".png";
                File to = new File(dstDir, toName);
                if (from.exists()) java.nio.file.Files.copy(from.toPath(), to.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                newLayers.add(new LayerMeta(lm.id, lm.name, lm.visible, toName));
            }
            File thumbFrom = new File(srcDir, "thumb.png");
            if (thumbFrom.exists()) {
                java.nio.file.Files.copy(thumbFrom.toPath(), new File(dstDir, "thumb.png").toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            ArtEntry target = formal;
            if (target == null) {
                target = new ArtEntry();
                target.id = newId;
                target.bucket = BUCKET_DRAFT;
                target.title = "画" + auto.serial;
                target.serial = auto.serial;
                target.createdAt = auto.createdAt;
            } else {
                all.remove(target);
            }
            target.auto = false;
            target.pixelMode = auto.pixelMode;
            target.width = auto.width;
            target.height = auto.height;
            target.paperMode = auto.paperMode;
            target.activeLayerIndex = auto.activeLayerIndex;
            target.updatedAt = System.currentTimeMillis();
            target.layers.clear();
            target.layers.addAll(newLayers);

            // 删 AUTO（先删索引条目，再删目录）
            List<ArtEntry> keep = new ArrayList<>();
            for (ArtEntry e : all) if (!auto.id.equals(e.id)) keep.add(e);
            keep.add(0, target);
            saveIndex(ctx, keep);
            deleteRecursive(srcDir);
            return PROMOTE_OK;
        } catch (Throwable t) {
            return PROMOTE_FAIL;
        }
    }

    /** 改名（画篓子长按里入口；正式画与 AUTO 都走这里）。 */
    public static boolean rename(Context ctx, String artId, String newTitle) {
        if (artId == null || newTitle == null) return false;
        String title = newTitle.trim();
        if (title.isEmpty()) return false;
        List<ArtEntry> all = listAll(ctx);
        for (ArtEntry e : all) {
            if (artId.equals(e.id)) {
                e.title = title;
                e.updatedAt = System.currentTimeMillis();
                saveIndex(ctx, all);
                return true;
            }
        }
        return false;
    }

    private static ArtEntry saveEntry(Context ctx, String existingId, boolean auto, int serial,
                                      String forcedTitle, boolean pixelMode,
                                      int width, int height, String paperMode,
                                      Bitmap compositeThumb, List<LayerSaveData> layers,
                                      int activeLayerIndex) {
        List<ArtEntry> all = listAll(ctx);
        long now = System.currentTimeMillis();

        ArtEntry entry = null;
        int foundIdx = -1;
        if (existingId != null && !existingId.isEmpty()) {
            for (int i = 0; i < all.size(); i++) {
                if (existingId.equals(all.get(i).id)) {
                    entry = all.get(i);
                    foundIdx = i;
                    break;
                }
            }
        }

        if (entry == null) {
            entry = new ArtEntry();
            entry.id = "art_" + now + "_" + UUID.randomUUID().toString().substring(0, 6);
            entry.bucket = BUCKET_DRAFT; // 按保存默认进草稿！
            entry.serial = serial > 0 ? serial : nextSerial(ctx);
            entry.auto = auto;
            // 2026-11-27 用户定义：正式画叫「画N」，AUTO 快照叫「画N-AUTO」，两者名字天然对应
            entry.title = forcedTitle != null ? forcedTitle
                    : (auto ? ("AUTO-画" + entry.serial) : ("画" + entry.serial));
            entry.createdAt = now;
        } else {
            if (entry.serial <= 0) entry.serial = serial > 0 ? serial : nextSerial(ctx);
            entry.auto = auto;
            all.remove(foundIdx);
        }

        entry.pixelMode = pixelMode;
        entry.width = width;
        entry.height = height;
        entry.paperMode = paperMode != null ? paperMode : "DARK";
        entry.activeLayerIndex = Math.max(0, Math.min(Math.max(0, layers.size() - 1), activeLayerIndex));
        entry.updatedAt = now;
        entry.layers.clear();

        File dir = artDir(ctx, entry.id);
        // 清理旧图层文件再写新图层
        File[] oldFiles = dir.listFiles();
        if (oldFiles != null) {
            for (File of : oldFiles) {
                if (of.getName().startsWith("layer_")) of.delete();
            }
        }

        if (compositeThumb != null) {
            writePngAtomic(new File(dir, "thumb.png"), compositeThumb);
        }

        for (int i = 0; i < layers.size(); i++) {
            LayerSaveData ld = layers.get(i);
            String fname = "layer_" + i + ".png";
            if (ld.bitmap != null) {
                writePngAtomic(new File(dir, fname), ld.bitmap);
            }
            entry.layers.add(new LayerMeta(ld.id, ld.name, ld.visible, fname));
        }

        // 最新保存置顶
        all.add(0, entry);
        saveIndex(ctx, all);
        return entry;
    }

    /** 草稿 ⇄ 成品互转（数据零变更，只改 bucket 标识并置顶目标分组）。 */
    public static boolean moveBucket(Context ctx, String artId, String targetBucket) {
        if (artId == null || (!BUCKET_DRAFT.equals(targetBucket) && !BUCKET_FINAL.equals(targetBucket))) {
            return false;
        }
        List<ArtEntry> all = listAll(ctx);
        for (int i = 0; i < all.size(); i++) {
            ArtEntry e = all.get(i);
            if (artId.equals(e.id)) {
                if (targetBucket.equals(e.bucket)) return false;
                e.bucket = targetBucket;
                e.updatedAt = System.currentTimeMillis();
                all.remove(i);
                all.add(0, e);
                saveIndex(ctx, all);
                return true;
            }
        }
        return false;
    }

    public static void deleteByIds(Context ctx, List<String> ids) {
        if (ids == null || ids.isEmpty()) return;
        List<ArtEntry> all = listAll(ctx);
        List<ArtEntry> kept = new ArrayList<>();
        for (ArtEntry e : all) {
            if (ids.contains(e.id)) {
                deleteRecursive(new File(rootDir(ctx), e.id));
            } else {
                kept.add(e);
            }
        }
        saveIndex(ctx, kept);
    }

    public static Bitmap loadLayerBitmap(Context ctx, String artId, String fileName) {
        File f = new File(new File(rootDir(ctx), artId), fileName);
        if (!f.exists()) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        opts.inMutable = true;
        Bitmap raw = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        if (raw == null) return null;
        if (!raw.isMutable() || raw.getConfig() != Bitmap.Config.ARGB_8888) {
            Bitmap copy = raw.copy(Bitmap.Config.ARGB_8888, true);
            raw.recycle();
            return copy;
        }
        return raw;
    }

    public static Bitmap loadThumbBitmap(Context ctx, String artId) {
        File f = thumbFile(ctx, artId);
        if (!f.exists()) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
    }

    private static void writePngAtomic(File dst, Bitmap bmp) {
        File tmp = new File(dst.getParentFile(), dst.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            fos.flush();
            fos.getFD().sync();
        } catch (Throwable ignored) {
            return;
        }
        tmp.renameTo(dst);
    }

    private static void saveIndex(Context ctx, List<ArtEntry> items) {
        try {
            JSONArray arr = new JSONArray();
            for (ArtEntry e : items) {
                JSONObject o = new JSONObject();
                o.put("id", e.id);
                o.put("title", e.title);
                o.put("bucket", e.bucket);
                o.put("pixelMode", e.pixelMode);
                o.put("width", e.width);
                o.put("height", e.height);
                o.put("paperMode", e.paperMode);
                o.put("activeLayerIndex", e.activeLayerIndex);
                o.put("createdAt", e.createdAt);
                o.put("updatedAt", e.updatedAt);
                o.put("serial", e.serial);
                o.put("auto", e.auto);
                JSONArray larr = new JSONArray();
                for (LayerMeta lm : e.layers) {
                    JSONObject lo = new JSONObject();
                    lo.put("id", lm.id);
                    lo.put("name", lm.name);
                    lo.put("visible", lm.visible);
                    lo.put("file", lm.fileName);
                    larr.put(lo);
                }
                o.put("layers", larr);
                arr.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("items", arr);

            File dst = indexFile(ctx);
            File tmp = new File(dst.getParentFile(), "index.json.tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
                fos.flush();
                fos.getFD().sync();
            }
            tmp.renameTo(dst);
        } catch (Throwable ignored) { }
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) deleteRecursive(k);
            }
        }
        f.delete();
    }

    // ---------------- 导出到相册（2026-11-27 用户要求：画篓子里「保存到本地」） ----------------

    /** 按画纸底色 + 所有可见图层，合出一张完整的图（导出用）。 */
    public static Bitmap renderComposite(Context ctx, ArtEntry e) {
        if (e == null) return null;
        int w = Math.max(1, e.width);
        int h = Math.max(1, e.height);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(out);
        cv.drawColor(paperColor(e.paperMode));
        for (LayerMeta lm : e.layers) {
            if (!lm.visible) continue;
            Bitmap b = loadLayerBitmap(ctx, e.id, lm.fileName);
            if (b == null) continue;
            cv.drawBitmap(b, 0, 0, null);
            if (!b.isRecycled()) b.recycle();
        }
        return out;
    }

    private static int paperColor(String name) {
        if (PaintCanvasView.PaperMode.WHITE.name().equals(name)) return 0xFFFAF8F5;
        if (PaintCanvasView.PaperMode.CREAM.name().equals(name)) return 0xFFF3EBD6;
        if (PaintCanvasView.PaperMode.GRID.name().equals(name)) return 0xFF151329;
        return 0xFF141224;   // 默认夜纸
    }

    /**
     * 存到系统相册（Pictures/备忘鲸）。返回给用户看的结果文案。
     *
     * <p>Android 10+ 走 MediaStore（不需要权限）；10 以下要 WRITE_EXTERNAL_STORAGE，
     * 调用方负责先要权限。
     */
    public static String saveToGallery(Context ctx, Bitmap bmp, String displayName) {
        if (bmp == null) return "导出失败：这张画没内容";
        String name = (displayName == null || displayName.trim().isEmpty()) ? "备忘鲸画作" : displayName.trim();
        name = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (!name.toLowerCase().endsWith(".png")) name = name + ".png";
        try {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                android.content.ContentValues cv = new android.content.ContentValues();
                cv.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name);
                cv.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png");
                cv.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                        android.os.Environment.DIRECTORY_PICTURES + "/备忘鲸");
                cv.put(android.provider.MediaStore.Images.Media.IS_PENDING, 1);
                android.net.Uri uri = ctx.getContentResolver().insert(
                        android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) return "导出失败：系统没给相册写入位置";
                java.io.OutputStream os = ctx.getContentResolver().openOutputStream(uri);
                if (os == null) return "导出失败：打不开写入流";
                try (java.io.OutputStream o = os) {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, o);
                    o.flush();
                }
                cv.clear();
                cv.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0);
                ctx.getContentResolver().update(uri, cv, null, null);
                return "已保存到相册：Pictures/备忘鲸/" + name;
            } else {
                File dir = new File(android.os.Environment.getExternalStoragePublicDirectory(
                        android.os.Environment.DIRECTORY_PICTURES), "备忘鲸");
                if (!dir.exists() && !dir.mkdirs()) return "导出失败：建不了相册目录";
                File f = new File(dir, name);
                try (java.io.FileOutputStream fos = new java.io.FileOutputStream(f)) {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
                    fos.flush();
                    fos.getFD().sync();
                }
                android.media.MediaScannerConnection.scanFile(ctx,
                        new String[]{ f.getAbsolutePath() }, new String[]{ "image/png" }, null);
                return "已保存到相册：" + f.getAbsolutePath();
            }
        } catch (Throwable t) {
            return "导出失败：" + t.getClass().getSimpleName();
        }
    }
}
