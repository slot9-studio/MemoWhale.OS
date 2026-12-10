package com.ryuulee.memowhale;

import java.util.ArrayList;
import java.util.List;

/** 全局提问队列：用户可以在很短时间内对多个条目提问，这里排队一个个跑。 */
public class AiQueue {

    private static final String TAG = "AI";

    public static class Task {
        public long memoId;
        public long rid;           // 基于哪一轮（Round.rid，稳定编号）
        public String prompt;
        public boolean summary;    // 是不是"总结多个回答"
        public java.util.List<String> srcLabels;   // 总结用：来源的显示名（回答4）
        public java.util.List<Long> srcIds;        // 总结用：来源的身份（created）
        public java.util.List<String> refLabels;   // 溯源用：这次问了哪几轮（"第 2 轮"）
        public java.util.List<Long> refRids;       // 溯源用：这几轮的编号
        public boolean theme;                      // 这次提问有没有携带主题
        public boolean ctx;                        // 有没有携带上下文
        /** v1.2：这一问要带上哪些图（MemoImageStore 的文件名）。空 = 纯文字。 */
        public java.util.List<String> imageNames = new java.util.ArrayList<>();
    }

    public interface Listener {
        void onTaskDone(long memoId, long rid);
        void onTaskFailed(long memoId, String why);
        void onState(String text);
    }

    private static final List<Task> queue = new ArrayList<>();
    private static boolean busy = false;
    private static Listener listener;
    private static Runnable host;
    private static String owner;

    /**
     * 每次"换谁在跑"就 +1。一次提问的回调如果发现自己手里的 epoch 过期了，
     * 说明那一跑已经被作废（页面换了），不许再写答案。
     */
    private static int epoch = 0;

    public static void setListener(Listener l) { listener = l; }

    public static int size() { synchronized (queue) { return queue.size(); } }

    public static void enqueue(Task t) {
        synchronized (queue) { queue.add(t); }
        android.util.Log.i(TAG, "enqueued size=" + size() + " host=" + (host != null));
        notifyState();
        if (host != null) host.run();
    }

    /**
     * 登记"现在由谁来跑"。
     * 换人时把 busy 复位、epoch+1 —— 因为上一个页面已经被挡住，它的 WebView 会被
     * 系统挂起，任务永远等不到回调，busy 会永久卡死。
     */
    public static void setHost(String ownerId, Runnable r) {
        if (owner != null && !owner.equals(ownerId)) {
            android.util.Log.i(TAG, "host switch " + owner + " -> " + ownerId + " reset busy");
            busy = false;
            epoch++;
        }
        owner = ownerId;
        host = r;
        android.util.Log.i(TAG, "host=" + ownerId);
    }

    public static void clearHost(String ownerId) {
        if (ownerId.equals(owner)) { host = null; owner = null; }
    }

    public static int epoch() { return epoch; }

    /** 直接复位 busy（不动 epoch）。 */
    public static void forceIdle() { busy = false; }

    public static boolean isBusy() { return busy; }

    /**
     * 只看不取：任务在真正跑完之前一直留在队头。
     * 这样宿主换了（列表→详情）还能接着跑，而不是凭空消失。
     */
    public static Task peek() {
        synchronized (queue) { return queue.isEmpty() ? null : queue.get(0); }
    }

    public static Task next() {
        synchronized (queue) { return queue.isEmpty() ? null : queue.remove(0); }
    }

    public static void setBusy(boolean b) { busy = b; }

    /** 跑完：出队 + 复位 + 通知。 */
    public static void done(long memoId, long rid) {
        busy = false;
        synchronized (queue) { if (!queue.isEmpty()) queue.remove(0); }
        if (listener != null) listener.onTaskDone(memoId, rid);
        notifyState();
    }

    public static void fail(long memoId, String why) {
        android.util.Log.i(TAG, "fail: " + why);
        busy = false;
        synchronized (queue) { if (!queue.isEmpty()) queue.remove(0); }
        if (listener != null) listener.onTaskFailed(memoId, why);
        notifyState();
    }

    public static void progress(String s) {
        if (listener != null) listener.onState(s);
    }

    private static void notifyState() {
        if (listener != null) {
            int n = size();
            listener.onState(n > 0 ? ("还有 " + n + " 个问题排队") : "");
        }
    }
}
