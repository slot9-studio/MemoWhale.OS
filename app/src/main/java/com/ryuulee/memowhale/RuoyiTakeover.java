package com.ryuulee.memowhale;

import android.content.Context;
import android.content.SharedPreferences;

import com.ryuulee.memowhale.ui.UiDrawables;

/**
 * 猫若依黑化 99% 里世界接管 & 真结局一次性状态管理器（100% 可逆、大退零 BUG）。
 *
 * <p>持久化原子规则：
 * <ul>
 *   <li>{@code world_takeover_active}：黑化 99% 点击蓝点强退后置 {@code true}，仅在真结局安慰完哭鼻子若依时原子置 {@code false}；</li>
 *   <li>{@code abyss_visited}：进入纯黑沾血背影行走空间后置 {@code true}，解锁回联系开发者连点 5 次「...」的调查线索；</li>
 *   <li>{@code ending_completed}：真结局通关后置 {@code true}（本轮永久只触发一次，并解锁顶栏【重置】按钮）；</li>
 *   <li>若玩家在结局演出中途大退软件，{@code world_takeover_active} 与 {@code abyss_visited} 保持不变、
 *       {@code ending_completed} 仍为 {@code false}，重进即可干净重过整段结局，零卡死零坏档。</li>
 * </ul>
 */
public final class RuoyiTakeover {

    public static final String PREF_NAME            = "mw_dev_cat_v2";
    public static final String KEY_WORLD_TAKEOVER   = "world_takeover_active";
    public static final String KEY_ABYSS_VISITED    = "abyss_visited";
    public static final String KEY_ENDING_COMPLETED = "ending_completed";

    /** 工具箱神秘入口的乱码显示名（在 Android 字体中清晰渲染且极具未知感）。 */
    public static final String MYSTERY_NAME = "▓▒░§¿0x99░▒▓";
    public static final String MYSTERY_TAG  = "¿¡¤§.err";
    public static final String MYSTERY_ICON = "corrupt_mystery";

    private static volatile Boolean cachedActive = null;

    private RuoyiTakeover() { }

    public static boolean isActive(Context ctx) {
        if (cachedActive != null) return cachedActive;
        if (ctx == null) return false;
        SharedPreferences sp = ctx.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        boolean v = sp.getBoolean(KEY_WORLD_TAKEOVER, false);
        cachedActive = v;
        return v;
    }

    /** 开启或一键恢复里世界人物接管（100% 可逆）。 */
    public static void setActive(Context ctx, boolean active) {
        cachedActive = active;
        if (ctx != null) {
            ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_WORLD_TAKEOVER, active)
                    .apply();
        }
        UiDrawables.clearCharacterCaches();
    }

    public static boolean isAbyssVisited(Context ctx) {
        if (ctx == null) return false;
        return ctx.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ABYSS_VISITED, false);
    }

    public static void markAbyssVisited(Context ctx) {
        if (ctx == null) return;
        ctx.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ABYSS_VISITED, true)
                .apply();
    }

    public static boolean isEndingCompleted(Context ctx) {
        if (ctx == null) return false;
        return ctx.getApplicationContext()
                .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENDING_COMPLETED, false);
    }

    /** 真结局安慰完若依后原子收尾：一键恢复全站所有人物贴图 + 隐藏神秘入口 + 标记本轮真结局已完成。 */
    public static void completeEndingAndRestore(Context ctx) {
        cachedActive = false;
        if (ctx != null) {
            ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_WORLD_TAKEOVER, false)
                    .putBoolean(KEY_ABYSS_VISITED, false)
                    .putBoolean(KEY_ENDING_COMPLETED, true)
                    .apply();
        }
        UiDrawables.clearCharacterCaches();
    }

    /** 重置按钮：清空联系开发者全部进度、好感、黑化、病娇开关与结局记录，回到最初从头再玩。 */
    public static void resetAll(Context ctx) {
        cachedActive = false;
        if (ctx != null) {
            ctx.getApplicationContext()
                    .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .apply();
        }
        UiDrawables.clearCharacterCaches();
    }

    /** 接管期间圆桌 8 态角色立绘全部映射为猫若依官方高清像素立绘。 */
    public static String mapSeatSpriteRes(String stateKey) {
        if (UiDrawables.SEAT_IDLE_OPT.equals(stateKey))   return "ruoyi_dev_shadow_99";
        if (UiDrawables.SEAT_IDLE_A.equals(stateKey))     return "ruoyi_dev_aff_lv15_behind";
        if (UiDrawables.SEAT_IDLE_B.equals(stateKey))     return "ruoyi_dev_aff_lv15_knife";
        if (UiDrawables.SEAT_IDLE_JUDGE.equals(stateKey)) return "ruoyi_dev_shadow_99";
        if (UiDrawables.SEAT_LISTEN.equals(stateKey))     return "ruoyi_dev_aff_lv10";
        if (UiDrawables.SEAT_THINK.equals(stateKey))      return "ruoyi_dev_aff_lv5";
        if (UiDrawables.SEAT_AWAIT.equals(stateKey))      return "ruoyi_dev_aff_lv15_behind";
        if (UiDrawables.SEAT_DONE.equals(stateKey))       return "ruoyi_dev_aff_lv15_knife";
        return "ruoyi_dev_shadow_99";
    }
}
