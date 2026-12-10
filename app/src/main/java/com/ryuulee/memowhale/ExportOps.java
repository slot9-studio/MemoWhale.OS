package com.ryuulee.memowhale;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 导出成文本（B2，2026-11-29）。
 *
 * <p>把一条备忘 / 一场圆桌导出成 `.md`，落到「下载/MemoWhale」。纯本地、不走网络。
 * 输出是**给人看和给人改**的 Markdown：标题、每一轮原文、每条回答、圆桌结论都带出来。
 */
public final class ExportOps {

    private ExportOps() { }

    // ---------------- 组装 Markdown ----------------

    public static String memoToMarkdown(MemoStore.Memo m) {
        StringBuilder sb = new StringBuilder();
        String title = CardOps.displayName(m);
        sb.append("# ").append(title.isEmpty() ? "（无标题备忘）" : title).append("\n\n");
        sb.append("- 导出时间：").append(now()).append("\n");
        sb.append("- 来源：备忘（").append(m.rounds.size()).append(" 轮 / ")
                .append(m.answers.size()).append(" 条回答）\n");
        if (m.starred) sb.append("- 已收藏\n");
        if (m.folderId > 0) sb.append("- 文件夹 id：").append(m.folderId).append("\n");
        sb.append("\n---\n\n");
        for (int i = 0; i < m.rounds.size(); i++) {
            MemoStore.Round r = m.rounds.get(i);
            sb.append("## 第 ").append(i + 1).append(" 轮\n\n").append(nz(r.text)).append("\n\n");
            for (MemoStore.Answer a : m.answers) {
                if (a.rid != r.rid) continue;
                sb.append("### ").append(a.summary ? "总结" : ("回答 · " + (a.ai.isEmpty() ? "?" : a.ai))).append("\n\n");
                sb.append(nz(a.text)).append("\n\n");
            }
        }
        return sb.toString();
    }

    public static String circleToMarkdown(MeetingStore.Meeting m) {
        StringBuilder sb = new StringBuilder();
        String title = CardOps.displayName(m);
        sb.append("# ").append(title.isEmpty() ? "（无标题圆桌）" : title).append("\n\n");
        sb.append("- 导出时间：").append(now()).append("\n");
        sb.append("- 来源：圆桌（");
        int seats = 0;
        for (String s : m.seats) if (s != null && !s.isEmpty()) seats++;
        sb.append(seats).append(" 席）\n");
        if (m.bill != null && !m.bill.isEmpty()) {
            sb.append("- 本场账单：").append(m.bill.replace(";", " ").replace("=", " ×")).append("\n");
        }
        if (m.topic != null && !m.topic.isEmpty()) {
            sb.append("\n## 主题\n\n").append(nz(m.topic)).append("\n");
        }
        if (m.supplement != null && !m.supplement.trim().isEmpty()) {
            sb.append("\n## 追问与补充\n\n").append(nz(m.supplement)).append("\n");
        }
        sb.append("\n## 结论\n\n");
        sb.append(m.result == null || m.result.trim().isEmpty() ? "（这场没有出结论）" : m.result.trim());
        sb.append("\n");
        return sb.toString();
    }

    // ---------------- 落盘 ----------------

    /** 导出到「下载/MemoWhale/*.md」。返回给人看的结果文案。 */
    public static String export(Context ctx, String baseName, String markdown) {
        String safe = (baseName == null || baseName.trim().isEmpty() ? "备忘鲸导出" : baseName.trim())
                .replaceAll("[\\\\/:*?\"<>|\\n\\r]", "_");
        if (safe.length() > 40) safe = safe.substring(0, 40);
        String name = safe + "-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA).format(new Date()) + ".md";
        byte[] data = markdown.getBytes(StandardCharsets.UTF_8);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
                cv.put(MediaStore.Downloads.MIME_TYPE, "text/markdown");
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MemoWhale");
                cv.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) return "导出失败：系统没给下载目录写权限";
                try (java.io.OutputStream os = ctx.getContentResolver().openOutputStream(uri)) {
                    if (os == null) return "导出失败：打不开写入流";
                    os.write(data);
                    os.flush();
                }
                cv.clear();
                cv.put(MediaStore.Downloads.IS_PENDING, 0);
                ctx.getContentResolver().update(uri, cv, null, null);
                return "已导出 " + BackupOps.humanSize(data.length) + " → 下载/MemoWhale/" + name;
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "MemoWhale");
                if (!dir.exists() && !dir.mkdirs()) return "导出失败：建不了下载目录";
                File f = new File(dir, name);
                try (FileOutputStream fos = new FileOutputStream(f)) {
                    fos.write(data);
                    fos.flush();
                    fos.getFD().sync();
                }
                return "已导出 " + BackupOps.humanSize(data.length) + " → " + f.getAbsolutePath();
            }
        } catch (Throwable t) {
            return "导出失败：" + t.getClass().getSimpleName();
        }
    }

    /** 把账单字符串翻成人话："yuanbao=2;glm=1;sub=1" → "元宝 ×2 · GLM ×1 · 补位 1 次"。 */
    public static String billHuman(String bill) {
        if (bill == null || bill.trim().isEmpty()) return "（这场没有记录账单）";
        StringBuilder sb = new StringBuilder();
        for (String part : bill.split(";")) {
            if (part.isEmpty()) continue;
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String key = part.substring(0, eq);
            String val = part.substring(eq + 1);
            String label = "sub".equals(key) ? "补位" : Settings.label(key);
            if (sb.length() > 0) sb.append(" · ");
            sb.append(label).append(" ×").append(val);
        }
        return sb.length() == 0 ? "（这场没有记录账单）" : sb.toString();
    }

    private static String nz(String s) { return s == null ? "" : s; }
    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date());
    }
}
