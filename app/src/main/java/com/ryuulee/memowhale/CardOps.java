package com.ryuulee.memowhale;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * 卡片归类操作 —— 收藏夹（文件夹）功能对 UI 暴露的**唯一入口**（2026-11-27）。
 *
 * <p>UI 只调这里的方法，不直接碰 {@link MemoStore} / {@link MeetingStore} 的存储细节。
 * `kind` 取值：{@link #KIND_MEMO}（"memo"）或 {@link #KIND_CIRCLE}（"circle"）。
 *
 * <p>所有方法都返回**实际受影响的条数**（0 = 没找到那张卡），不抛异常、不吞崩溃。
 */
public final class CardOps {

    public static final String KIND_MEMO = "memo";
    public static final String KIND_CIRCLE = "circle";

    private CardOps() { }

    // ---------------- 归类 ----------------

    /** 把一张卡移进文件夹（folderId = 0 表示移回「未分类」）。 */
    public static boolean moveToFolder(Context ctx, String kind, long cardId, long folderId) {
        if (folderId != 0 && FolderStore.findById(ctx, folderId) == null) return false;
        if (KIND_MEMO.equals(kind)) {
            MemoStore store = new MemoStore(ctx);
            List<MemoStore.Memo> all = store.load();
            for (MemoStore.Memo m : all) {
                if (m.id == cardId) {
                    m.folderId = folderId;
                    return store.save(all);
                }
            }
            return false;
        }
        if (KIND_CIRCLE.equals(kind)) {
            return new MeetingStore(ctx).updateFolder(cardId, folderId);
        }
        return false;
    }

    /** 局外改名：只写 customTitle，不动卡片里任何内容；传空 = 恢复原显示名。 */
    public static boolean renameCard(Context ctx, String kind, long cardId, String newTitle) {
        String v = newTitle == null ? "" : newTitle.trim();
        if (KIND_MEMO.equals(kind)) {
            MemoStore store = new MemoStore(ctx);
            List<MemoStore.Memo> all = store.load();
            for (MemoStore.Memo m : all) {
                if (m.id == cardId) {
                    m.customTitle = v;
                    return store.save(all);
                }
            }
            return false;
        }
        if (KIND_CIRCLE.equals(kind)) {
            return new MeetingStore(ctx).updateCustomTitle(cardId, v);
        }
        return false;
    }

    // ---------------- 查询（页面过滤用） ----------------

    /** 某个文件夹里这一页有多少张卡（UI 显示 `(N)` 用）。folderId=0 = 未分类。 */
    public static int countIn(Context ctx, String kind, long folderId) {
        return idsIn(ctx, kind, folderId).size();
    }

    public static List<Long> idsIn(Context ctx, String kind, long folderId) {
        List<Long> out = new ArrayList<>();
        if (KIND_MEMO.equals(kind)) {
            for (MemoStore.Memo m : new MemoStore(ctx).load()) {
                if (m.folderId == folderId) out.add(m.id);
            }
        } else if (KIND_CIRCLE.equals(kind)) {
            for (MeetingStore.Meeting m : new MeetingStore(ctx).load()) {
                if (m.folderId == folderId) out.add(m.id);
            }
        }
        return out;
    }

    /** 某个文件夹在这一页是否"用得上"（P1 以后 UI 用它决定显不显示空文件夹）。 */
    public static boolean usedIn(Context ctx, String kind, long folderId) {
        return countIn(ctx, kind, folderId) > 0;
    }

    // ---------------- 删除文件夹（连带清归属） ----------------

    /**
     * 删文件夹：**只清卡片的 folderId，绝不删卡片**。
     *
     * @return 被移回「未分类」的卡片数（备忘 + 圆桌合计）；-1 表示文件夹本身没删掉
     */
    public static int deleteFolder(Context ctx, long folderId) {
        if (folderId == 0) return 0;   // 「未分类」不是真文件夹，不许删
        int moved = 0;

        MemoStore ms = new MemoStore(ctx);
        List<MemoStore.Memo> memos = ms.load();
        boolean memoDirty = false;
        for (MemoStore.Memo m : memos) {
            if (m.folderId == folderId) { m.folderId = 0; memoDirty = true; moved++; }
        }
        if (memoDirty) ms.save(memos);

        moved += new MeetingStore(ctx).clearFolder(folderId);

        if (!FolderStore.delete(ctx, folderId)) return -1;
        return moved;
    }

    // ---------------- 显示名（UI 直接用） ----------------

    /** 卡片的显示名：有局外名就用局外名，否则用原名（备忘=第一轮文本，圆桌=title）。 */
    public static String displayName(MemoStore.Memo m) {
        if (m == null) return "";
        if (m.customTitle != null && !m.customTitle.trim().isEmpty()) return m.customTitle;
        String first = m.firstText();
        return first == null ? "" : first;
    }

    public static String displayName(MeetingStore.Meeting m) {
        if (m == null) return "";
        if (m.customTitle != null && !m.customTitle.trim().isEmpty()) return m.customTitle;
        return m.title == null ? "" : m.title;
    }
}
