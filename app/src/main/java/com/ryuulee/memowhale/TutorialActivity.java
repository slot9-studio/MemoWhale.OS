package com.ryuulee.memowhale;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

/**
 * 极简教程（2026-12-02 指挥官口述定稿）。
 *
 * <p>写法规矩（他教的，别再犯）：
 * <ul>
 *   <li>一句话一件事，用「点击 X，可以 Y」这种说明书写法；</li>
 *   <li>不写营销话、不写比喻、不写"它不只是…"；</li>
 *   <li>不确定的地方要写清边界（例如 AI 的建议不代表正确）。</li>
 * </ul>
 */
public class TutorialActivity extends Activity {

    public static final String EXTRA_PAGE = "page";
    public static final String PAGE_MEMO = "memo";
    public static final String PAGE_CIRCLE = "circle";
    public static final String PAGE_PRESET = "preset";
    public static final String PAGE_TOOLBOX = "toolbox";
    public static final String PAGE_MINE = "mine";

    private SkinPack sp;
    private LinearLayout list;

    public static void open(Activity from, String page) {
        Intent i = new Intent(from, TutorialActivity.class);
        i.putExtra(EXTRA_PAGE, page);
        from.startActivity(i);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        String page = getIntent() == null ? PAGE_MEMO : getIntent().getStringExtra(EXTRA_PAGE);
        build(page == null ? PAGE_MEMO : page);
        Settings.setTutorialSeen(this);
    }

    private void build(String page) {
        UiTheme.applySystemBars(this, sp);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(PixelArt.hackerCanvasBg(this, sp));

        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(sp.spaceLg), dp(6), dp(14), dp(6));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(titleOf(page));
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);

        TextView badge = UiComponents.techBadge(this, sp, "GUIDE // 1 MIN",
                sp.accent, sp.softTint(sp.accent), sp.accent);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, blp);

        Button close = new Button(this);
        close.setText("知道了");
        close.setAllCaps(false);
        close.setStateListAnimator(null);
        close.setTextSize(sp.monoSize);
        UiComponents.styleMintButton(close, this, sp);
        close.setOnClickListener(v -> finish());
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(close, new LinearLayout.LayoutParams(-2, dp(36)));
        // ★ 2026-12-02：皮肤把顶栏换成图片后，wrap_content 会被图片固有高度撑爆 ⇒ 正文被挤出屏幕。
        //   这里给顶栏一个固定高度，皮肤图片只能裁切，不能改变布局。
        col.addView(bar, new LinearLayout.LayoutParams(-1, dp(58)));

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(14), dp(14), dp(14), dp(26));

        if (PAGE_MEMO.equals(page)) {
            section("正常的用法");
            step("1", "点击右上角加号，可以新建一条备忘");
            step("2", "点开一条，可以在底部点击「追加信息」继续写");
            step("3", "点击每一条备忘旁边的「操作」，再点「问 AI」—— AI 会根据你写的这一条内容给你建议。"
                    + "例如你记下「我要做牛肉面」，点询问，她会告诉你一些家常牛肉面的做法。"
                    + "但这只是快速询问，不代表正确性。");
            step("4", "点击「咨询部分」，可以选择要问 AI 的具体内容，问什么自己选即可。");
            section("其他功能");
            step("5", "长按主界面的备忘卡片，可以上下拖动来更换卡片位置。");
            step("6", "长按且不拖动，你可以使用下方的按键栏：收藏的卡片会置于顶部，"
                    + "也可以把卡片放进收藏夹系统进行分类。");
        } else if (PAGE_CIRCLE.equals(page)) {
            section("圆桌怎么用");
            step("1", "点击底部导航栏的「圆桌」。");
            step("2", "点击右上角的「＋」，新建一场圆桌。");
            step("3", "在「议题」框里写下你要问的问题，例如：手机用了两年最近很卡，该怎么排查。");
            step("4", "下面有四个座位，每个座位都要点一下，选一个 AI 坐在那里；四个都选满才能开始。");
            step("5", "如果有些情况只有你知道（型号、用了几年、具体现象），写进下面的补充信息框，回答会更准。");
            step("6", "点击「开始会议」，四个 AI 会依次回答这个问题。");
            step("7", "想看简短结论，可以切到「总结」看它们合起来的答案。");
            step("8", "第一次用要先在「我的」页面登录 AI，否则座位选不满、开不了会。");
        } else if (PAGE_PRESET.equals(page)) {
            section("预设怎么用");
            step("1", "点击右上角加号，新建预设条目，但您也可以使用我们已经列举出来的条目。");
            step("2", "点击预设条目，您可以进入详情页面，输入内容，点击「记下」，您就可以留下自己的备忘信息。");
            step("3", "左滑您留下的备忘信息，您可以根据具体完成情况和需求来选择「○」或者「✕」。");
        } else if (PAGE_TOOLBOX.equals(page)) {
            section("工具怎么用");
            step("1", "点击顶栏的「全部」，可以切换成「极简 ✦」；极简模式下只显示最前面的 8 个工具。");
            step("2", "点击任意一个图标，就可以打开对应的工具。");
            step("3", "切回「全部」，之前所有的工具都会回来，不会少任何东西。");
        } else {
            section("接上你的 AI");
            step("1", "点击 AI 卡片可以打开或关闭这个 AI（至少留一个）；长按卡片可以重新登录。");
            step("2", "登录 DeepSeek 后不用再点任何按钮，页面会自己接到账号并返回。");
            step("3", "「直连状态」里的 TEST 是登录自检，只验登录态，不会发消息、不消耗额度。");
            section("皮肤和显示");
            step("4", "要用外部皮肤，点「导入皮肤包」，导入之后再点「应用」；想还原就点「恢复默认皮肤」。");
            step("5", "「省电模式」打开后会关掉切页动画，手机卡的时候可以开。");
        }

        TextView foot = new TextView(this);
        foot.setText("每个页面顶栏右边的徽章都能点开对应教程。");
        foot.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(foot, sp, false);
        foot.setTextColor(sp.textMuted);
        foot.setPadding(0, dp(10), 0, 0);
        list.addView(foot);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(list, new LinearLayout.LayoutParams(-1, -2));
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(col);
    }

    private String titleOf(String page) {
        if (PAGE_CIRCLE.equals(page)) return "圆桌怎么用";
        if (PAGE_PRESET.equals(page)) return "预设怎么用";
        if (PAGE_TOOLBOX.equals(page)) return "工具怎么用";
        if (PAGE_MINE.equals(page)) return "我的怎么用";
        return "备忘怎么用";
    }

    private void section(String text) {
        TextView t = new TextView(this);
        t.setText("▸ " + text);
        UiTheme.applyTypeface(t, sp, true);
        t.setTextSize(sp.titleSize - 1);
        t.setTextColor(sp.accent);
        t.setPadding(0, dp(6), 0, dp(8));
        list.addView(t);
    }

    private void step(String num, String text) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackground(UiDrawables.card(this, sp));
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(8));
        card.setLayoutParams(lp);

        TextView n = new TextView(this);
        n.setText(num);
        UiTheme.applyTypeface(n, sp, true);
        n.setTextSize(sp.titleSize);
        n.setTextColor(sp.accent);
        n.setPadding(0, 0, dp(10), 0);
        card.addView(n);

        TextView t = new TextView(this);
        t.setText(text);
        UiTheme.applyTypeface(t, sp, false);
        t.setTextSize(sp.bodySize);
        t.setTextColor(sp.text);
        t.setLineSpacing(dp(2), 1.15f);
        card.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        list.addView(card);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
