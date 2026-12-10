package com.ryuulee.memowhale;

/**
 * 一切 AI 后端的统一形状（"插头"）。
 *
 * 上层（AiQueue、详情页）只认这三个动作，**不知道底下是哪一家**：
 * 问一句、等答案、必要时取消。
 * 每家网站"怎么填、怎么发、怎么抓、怎么判断说完了"的差异，全部关在实现类里。
 */
public interface AiProvider {

    /** 名字，用来记账/显示："deepseek" / "glm" / "kimi" */
    String name();

    /** 问一句。回调都在主线程。 */
    void ask(String prompt, Cb cb);

    /** 放弃这一次（不一定能真打断网页，但至少不再回调）。 */
    void cancel();

    /** 释放 WebView（Activity 销毁时调）。 */
    void destroy();

    /**
     * 这个后端还能不能用。
     * 隐藏 WebView 的渲染进程被系统回收后会变成 false —— 上层必须重建，不能继续 ask。
     */
    default boolean alive() { return true; }

    /**
     * 把这一家的页面交给界面"亮出来"给用户看（过人机验证 / 登录 / 排查）。
     * 返回 null 表示这家没有可见页面（比如直连接口）。
     */
    default android.view.View page() { return null; }

    /**
     * 用户已经把页面上的问题处理好（比如点完验证码），**回到同一次提问继续读答案**。
     *
     * 2026-11-16 用户要求："跳验证码要重试读取这一轮的 AI 输出，因为我很快就点好了"。
     * 关键区别：**不能重新问**（那会发第二遍）—— 只把超时预算重新给满，继续从页面读。
     *
     * @return true = 已恢复继续读；false = 这家不支持（直连的没有页面可读，退回失败流程）
     */
    default boolean resumeReadAfterManualFix() { return false; }

    /**
     * 轻量自检（2026-11-25 新增）：「我的」页的 [TEST] 用它。
     * **不许发业务消息**、不烧额度，只验凭据/页面状态。
     *
     * @return null = 通过；否则给用户看的人话原因
     */
    default String selfCheck() { return "这家没有自检"; }

    /** 这一家能不能看图（v1.2）。默认不能，能看的自己覆盖。 */
    default boolean supportsImages() { return false; }

    /** 带图提问（v1.2）。默认忽略图片退回纯文字 —— 但调用方必须先查 supportsImages()，不许静默吞图。 */
    default void ask(String prompt, java.util.List<java.io.File> images, Cb cb) { ask(prompt, cb); }

    interface Cb {
        void onProgress(String s);
        /** 进度阶段：1=正在发送 2=已发出等回答 3=完成（三段各 1/3） */
        void onStage(int stage);
        void onAnswer(String answer);
        void onNeedLogin();
        void onFail(String why);

        /**
         * 带「失败性质」的上报。
         * 人机验证 / 忙线 / 额度 是外部状态，重试策略和普通技术失败完全不同
         * （用户 2026-11-11：先查是不是验证或忙线，然后才是技术活）。
         * 默认退回 onFail(String)，其它实现类不用改。
         */
        default void onFail(ResponseGuard.Kind kind, String why) { onFail(why); }
    }
}
