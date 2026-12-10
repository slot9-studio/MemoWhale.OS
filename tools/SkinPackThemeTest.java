package com.ryuulee.memowhale;

import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiTheme;

/**
 * 皮肤包契约 v1.1 与动态 UiTheme 引擎离线单测（纯 JVM 可跑，纳入 tools/run-tests.ps1）。
 * 覆盖：
 *   1. 内置默认皮肤 neon-cat-8bit 全字段对齐；
 *   2. 合法自定义浅色 flat 皮肤解析与状态栏自动深色图标推导；
 *   3. 负控制容错：空 JSON / 损坏 JSON / 非法颜色 / 数值越界钳制 / 未知动效与风格枚举；
 *   4. semver 预发布后缀忽略比较（3.0.0-gamma4 == 3.0.0）；
 *   5. UiTheme.apply / resetToDefault / snapshot 不可变隔离 / meetingLocked 拒绝切肤。
 */
public class SkinPackThemeTest {

    private static int pass = 0;
    private static int fail = 0;

    private static void check(String name, boolean ok) {
        if (ok) {
            pass++;
        } else {
            fail++;
            System.out.println("FAIL: " + name);
        }
    }

    public static void main(String[] args) {
        // 1. 默认内置皮肤
        SkinPack def = SkinPack.defaultCyberPixel();
        check("default id", SkinPack.DEFAULT_ID.equals(def.id));
        check("default page dark", def.page == 0xFF0B0A14 && def.isDark());
        check("default statusBar dark icons false", !def.isStatusBarLight());
        check("default pixel mode", def.isPixelMode() && def.rainbowSelected);
        check("default dissolve 235ms",
                SkinPack.TRANS_DISSOLVE.equals(def.effectiveTransition()) && def.transitionDurationMs == 235);
        check("default seats count 4", def.roleColors().length == 4
                && def.seatOptimizer == 0xFFA678FF && def.seatJudge == 0xFFFFCE47);

        // 2. 自定义浅色 flat 皮肤（模拟用户/AI 制作的樱花纸感皮肤）
        String lightManifest = "{\"id\":\"sakura-paper\",\"name\":\"樱花纸感\",\"author\":\"AI\",\"version\":\"1.0.0\"}";
        String lightTheme = "{"
                + "\"page\":\"#FFF8F5\",\"surface\":\"#FFFFFF\",\"surfaceAlt\":\"#F7ECEA\","
                + "\"border\":\"#E4CFCB\",\"text\":\"#2B1E21\",\"textMuted\":\"#7D6469\","
                + "\"accent\":\"#D94B6A\",\"accentAlt\":\"#2A9D8F\",\"onAccent\":\"#FFFFFF\","
                + "\"ok\":\"#2B9348\",\"warn\":\"#E09F3E\",\"err\":\"#D62828\",\"info\":\"#3A86FF\","
                + "\"seat\":{\"optimizer\":\"#D94B6A\",\"answererA\":\"#2A9D8F\",\"answererB\":\"#6A4C93\",\"judge\":\"#E09F3E\"},"
                + "\"shape\":{\"radiusCard\":14,\"radiusButton\":10,\"stroke\":2},"
                + "\"typography\":{\"titleSize\":18,\"bodySize\":16,\"metaSize\":13,\"monoSize\":13,\"lineSpacing\":5},"
                + "\"style\":{\"mode\":\"flat\",\"rainbowSelected\":false,\"scanlineAlpha\":0},"
                + "\"motion\":{\"pageTransition\":\"fade\",\"durationMs\":180,\"enable\":true}"
                + "}";
        SkinPack light = SkinPack.fromJson(lightManifest, lightTheme);
        check("light id & name", "sakura-paper".equals(light.id) && "樱花纸感".equals(light.name));
        check("light page is light", !light.isDark() && light.isStatusBarLight());
        check("light flat mode", !light.isPixelMode() && !light.rainbowSelected && light.scanlineAlpha == 0);
        check("light colors parsed", light.page == 0xFFFFF8F5 && light.accent == 0xFFD94B6A && light.onAccent == 0xFFFFFFFF);
        check("light shape parsed", light.radiusCard == 14 && light.radiusButton == 10 && light.stroke == 2);
        check("light text parsed", light.titleSize == 18 && light.bodySize == 16 && light.lineSpacing == 5);
        check("light motion fade", SkinPack.TRANS_FADE.equals(light.effectiveTransition()) && light.transitionDurationMs == 180);

        // 3. 负控制容错：损坏 JSON / 缺键 / 错颜色 / 越界数值 / 未知枚举
        SkinPack broken = SkinPack.fromJson("{not-json", "{broken!!!");
        check("broken json falls back to default id", SkinPack.DEFAULT_ID.equals(broken.id));
        check("broken json falls back to default page", broken.page == def.page && broken.accent == def.accent);

        String badValues = "{"
                + "\"page\":\"not-a-color\",\"surface\":\"#12345\",\"accent\":\"#GGGGGG\",\"ok\":\"#80112233\","
                + "\"shape\":{\"radiusCard\":999,\"radiusButton\":-20,\"stroke\":99},"
                + "\"space\":{\"xs\":-5,\"xl\":500},"
                + "\"typography\":{\"titleSize\":2,\"bodySize\":999,\"lineSpacing\":-3},"
                + "\"style\":{\"mode\":\"3d-magic\",\"scanlineAlpha\":9999,\"statusBarLight\":true},"
                + "\"motion\":{\"pageTransition\":\"explode\",\"durationMs\":99999,\"enable\":false}"
                + "}";
        SkinPack clamped = SkinPack.fromJson("{}", badValues);
        check("bad hex falls back to default", clamped.page == def.page && clamped.surface == def.surface && clamped.accent == def.accent);
        check("8-digit AARRGGBB hex accepted", clamped.ok == 0x80112233);
        check("shape clamped [0..40] & stroke [0..8]",
                clamped.radiusCard == 40 && clamped.radiusButton == 0 && clamped.stroke == 8);
        check("space clamped [0..48]", clamped.spaceXs == 0 && clamped.spaceXl == 48);
        check("text size clamped [10..32] & lineSpacing [0..16]",
                clamped.titleSize == 10 && clamped.bodySize == 32 && clamped.lineSpacing == 0);
        check("unknown style mode falls back to pixel", clamped.isPixelMode());
        check("scanlineAlpha clamped 255", clamped.scanlineAlpha == 255);
        check("explicit statusBarLight override respected", clamped.isStatusBarLight());
        check("unknown transition falls back to dissolve", SkinPack.TRANS_DISSOLVE.equals(clamped.pageTransition));
        check("motion enable=false forces effectiveTransition=none", SkinPack.TRANS_NONE.equals(clamped.effectiveTransition()));
        check("durationMs clamped 1000", clamped.transitionDurationMs == 1000);

        // 4. semver 预发布后缀比较（§3）
        check("semver ignores -gamma4 suffix", SkinPack.compareAppVersion("3.0.0-gamma4", "3.0.0") == 0);
        check("semver 3.0.0-gamma4 < 3.2.0", SkinPack.compareAppVersion("3.0.0-gamma4", "3.2.0") < 0);
        check("semver 3.1.2-beta1 > 3.0.9", SkinPack.compareAppVersion("3.1.2-beta1", "3.0.9") > 0);

        // 5. UiTheme 切肤、空降级、快照隔离与会议锁
        UiTheme.setMeetingLocked(false);
        check("apply light succeeds when unlocked", UiTheme.apply(light));
        check("current is light", "sakura-paper".equals(UiTheme.current().id));
        SkinPack meetingSnap = UiTheme.snapshot();

        // 会议锁定后拒绝切肤
        UiTheme.setMeetingLocked(true);
        check("apply refused during meeting lock", !UiTheme.apply(def));
        check("current unchanged while locked", "sakura-paper".equals(UiTheme.current().id));

        // 解锁后切回默认，原会议快照仍保持不可变
        UiTheme.setMeetingLocked(false);
        check("apply(null) falls back to default", UiTheme.apply(null) && SkinPack.DEFAULT_ID.equals(UiTheme.current().id));
        check("meeting snapshot remained immutable", "sakura-paper".equals(meetingSnap.id) && meetingSnap.page == 0xFFFFF8F5);

        // 6. 历史 hex 安全映射
        check("resolveSafeColor maps #B23A3A to skin.err", UiTheme.resolveSafeColor("#B23A3A", light) == light.err);
        check("resolveSafeColor maps #222233 to skin.textBody", UiTheme.resolveSafeColor("#222233", light) == light.textBody());
        check("resolveSafeColor fallback on bad hex", UiTheme.resolveSafeColor("oops", light) == light.textBody());

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}
