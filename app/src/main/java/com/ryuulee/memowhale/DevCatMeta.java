package com.ryuulee.memowhale;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 联系开发者（DEV.CAT）扩展引擎 · 集中管理 A1~A6 全部纯本地逻辑与持久化（零额度、不动 Store 序列化）：
 * <ul>
 *   <li><b>A1 回忆册</b>：保存已聊话题、上次所选选项、若依回复与时间，重进永久留档；</li>
 *   <li><b>A2 反哺主线</b>：好感等级解锁 5 封猫若依写给指挥官的亲笔便签，经 {@link MemoStore} 公开接口一键存成真实备忘；</li>
 *   <li><b>A3 环境变量新鲜感</b>：本地星期/精确时刻/时段/连续来访天数动态拼装开场与抓包台词；</li>
 *   <li><b>A4 换装衣橱</b>：4 套高清立绘换装索引（经典星夜兜帽 / 星空水手服 / 猫耳女仆装 / 霓虹赛博卫衣）；</li>
 *   <li><b>A5 成就分级解锁</b>：深夜打开 / 连续 3 天 / 聊满 50 题 / 双指捏换装 / 通关真结局，各解锁专属隐藏独白与立绘预览；</li>
 *   <li><b>A6 彩蛋总开关</b>：统一管理「允许黑化里世界演出」总开关与「一键紧急恢复正常」保底退出口。</li>
 * </ul>
 */
public final class DevCatMeta {

    public static final String PREF_NAME = RuoyiTakeover.PREF_NAME;

    private static final String KEY_HISTORY_JSON   = "topic_history_json";
    private static final String KEY_SAVED_LETTERS  = "saved_letter_ids";
    private static final String KEY_LAST_VISIT_YMD = "last_visit_ymd";
    private static final String KEY_STREAK_DAYS    = "visit_streak_days";
    private static final String KEY_OUTFIT_IDX     = "outfit_idx";
    private static final String KEY_ACHIEVEMENTS   = "unlocked_achievements";
    private static final String KEY_EGG_MASTER     = "egg_master_enabled";
    private static final String KEY_SFX_ENABLED    = "sfx_enabled";
    private static final String KEY_BG_MODE        = "devcat_bg_mode";
    private static final String KEY_FORTUNE_YMD    = "fortune_ymd";
    private static final String KEY_FORTUNE_IDX    = "fortune_idx";
    private static final String KEY_FORTUNE_SAVED  = "fortune_saved_ymd";
    private static final String KEY_SEEN_SISTER    = "seen_sister_topic_ids";

    public static final String ACH_LATE_NIGHT   = "late_night";
    public static final String ACH_STREAK_3     = "streak_3";
    public static final String ACH_TOPICS_50    = "topics_50";
    public static final String ACH_PINCH_OUTFIT = "pinch_outfit";
    public static final String ACH_TRUE_ENDING  = "true_ending";
    public static final String ACH_SISTER_LV20  = "sister_lv20";
    public static final String ACH_WESTERN_LUNATIC = "western_lunatic";
    public static final String ACH_THUNDER_10K  = "thunder_10k";

    public static final String[] OUTFIT_NAMES = {
            "经典星夜兜帽装",
            "星空水手服",
            "星夜猫耳女仆装",
            "霓虹赛博卫衣装"
    };

    public static final String[] OUTFIT_SPRITES = {
            DevCatScript.SPR_PROUD,
            "ruoyi_outfit_sailor",
            "ruoyi_outfit_maid",
            "ruoyi_outfit_street"
    };

    public static final String[] OUTFIT_LINES = {
            "唰——换回最顺手的经典星夜猫耳兜帽装啦！果然这件穿起来最像本开发者 :3",
            "锵锵～双指捏出【星空水手服】！薄荷青领结配深紫百褶裙，指挥官给这套打几分呀？♪",
            "呜喵……被指挥官双指一捏就换上【星夜猫耳女仆装】了！欢迎回来主人——咳，不对，欢迎回来指挥官！(⁄ ⁄•⁄ω⁄•⁄ ⁄)",
            "酷吧～【霓虹赛博卫衣装】＋猫耳发光耳机登场！深夜陪你通宵写代码和打游戏的最佳战袍！⚡"
    };

    private DevCatMeta() { }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    // ==================== A6 彩蛋总开关 ====================

    public static boolean isEggMasterEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_EGG_MASTER, true);
    }

    public static void setEggMasterEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_EGG_MASTER, on).apply();
        if (!on && RuoyiTakeover.isActive(ctx)) {
            RuoyiTakeover.setActive(ctx, false);
        }
    }

    // ==================== A4 换装衣橱 ====================

    public static int getOutfitIndex(Context ctx) {
        int idx = prefs(ctx).getInt(KEY_OUTFIT_IDX, 0);
        return (idx >= 0 && idx < OUTFIT_NAMES.length) ? idx : 0;
    }

    public static int cycleOutfit(Context ctx) {
        int next = (getOutfitIndex(ctx) + 1) % OUTFIT_NAMES.length;
        prefs(ctx).edit().putInt(KEY_OUTFIT_IDX, next).apply();
        return next;
    }

    public static void setOutfitIndex(Context ctx, int idx) {
        int safe = (idx >= 0 && idx < OUTFIT_NAMES.length) ? idx : 0;
        prefs(ctx).edit().putInt(KEY_OUTFIT_IDX, safe).apply();
    }

    // ==================== A3 环境变量（星期 / 时刻 / 连续来访天数） ====================

    public static final class VisitEnv {
        public final String weekdayCn;
        public final String hhmm;
        public final String periodCn;
        public final int hour;
        public final int streakDays;
        public final boolean isLateNight;
        public final boolean isFriday;
        public final boolean isWeekend;

        VisitEnv(String weekdayCn, String hhmm, String periodCn, int hour,
                 int streakDays, boolean isLateNight, boolean isFriday, boolean isWeekend) {
            this.weekdayCn = weekdayCn;
            this.hhmm = hhmm;
            this.periodCn = periodCn;
            this.hour = hour;
            this.streakDays = streakDays;
            this.isLateNight = isLateNight;
            this.isFriday = isFriday;
            this.isWeekend = isWeekend;
        }
    }

    public static VisitEnv recordVisitAndGetEnv(Context ctx) {
        Calendar cal = Calendar.getInstance();
        int y = cal.get(Calendar.YEAR);
        int m = cal.get(Calendar.MONTH) + 1;
        int d = cal.get(Calendar.DAY_OF_MONTH);
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        int min = cal.get(Calendar.MINUTE);
        int dow = cal.get(Calendar.DAY_OF_WEEK);

        String todayYmd = String.format(Locale.US, "%04d-%02d-%02d", y, m, d);
        Calendar yest = (Calendar) cal.clone();
        yest.add(Calendar.DAY_OF_YEAR, -1);
        String yestYmd = String.format(Locale.US, "%04d-%02d-%02d",
                yest.get(Calendar.YEAR), yest.get(Calendar.MONTH) + 1, yest.get(Calendar.DAY_OF_MONTH));

        SharedPreferences sp = prefs(ctx);
        String lastYmd = sp.getString(KEY_LAST_VISIT_YMD, "");
        int streak = sp.getInt(KEY_STREAK_DAYS, 0);
        if (todayYmd.equals(lastYmd)) {
            if (streak < 1) streak = 1;
        } else if (yestYmd.equals(lastYmd)) {
            streak = Math.max(1, streak) + 1;
            sp.edit().putString(KEY_LAST_VISIT_YMD, todayYmd).putInt(KEY_STREAK_DAYS, streak).apply();
        } else {
            streak = 1;
            sp.edit().putString(KEY_LAST_VISIT_YMD, todayYmd).putInt(KEY_STREAK_DAYS, streak).apply();
        }

        String[] wNames = {"周日", "周一", "周二", "周三", "周四", "周五", "周六"};
        String wCn = wNames[Math.max(0, Math.min(6, dow - 1))];
        String hhmm = String.format(Locale.US, "%02d:%02d", hour, min);
        String period;
        if (hour < 5)       period = "深夜";
        else if (hour < 9)  period = "清晨";
        else if (hour < 12) period = "上午";
        else if (hour < 14) period = "午间";
        else if (hour < 18) period = "午后";
        else if (hour < 23) period = "夜晚";
        else                period = "深夜";

        boolean lateNight = (hour >= 23 || hour < 5);
        boolean isFri = (dow == Calendar.FRIDAY);
        boolean isWknd = (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY);
        return new VisitEnv(wCn, hhmm, period, hour, streak, lateNight, isFri, isWknd);
    }

    public static int getStreakDays(Context ctx) {
        return Math.max(1, prefs(ctx).getInt(KEY_STREAK_DAYS, 1));
    }

    public static String buildDebutGreeting(VisitEnv env, int totalTopics, int seenCount) {
        String envPrefix = "今天是" + env.weekdayCn + " " + env.hhmm + "，你连续第 " + env.streakDays + " 天来找我啦！";
        String vibe;
        if (env.isLateNight) {
            vibe = "这么晚还不睡，猫猫的赛博护眼灯立刻全开陪你值夜班！";
        } else if (env.isFriday) {
            vibe = "周五快乐喵！！离周末自由只有一步之遥，今天想聊点轻松的还是搞点刺激的？";
        } else if (env.isWeekend) {
            vibe = "难得的" + env.weekdayCn + "好时光～窝在像素工位里一起把脑洞库翻个底朝天吧！";
        } else if (env.hour < 10) {
            vibe = "早安指挥官！刚被你 20 连戳震醒，元气已经瞬间拉满！";
        } else if (env.hour >= 12 && env.hour < 14) {
            vibe = "午安喵～刚吃饱饭最适合靠过来挑几个脑洞话题消食啦！";
        } else {
            vibe = "刚被你 20 连戳炸出浓烟华丽登场！";
        }
        return envPrefix + vibe + "（已探索 " + seenCount + "/" + totalTopics + " 题 · 支持单点/长按摸头/连点抓包/双指捏换装 :3）";
    }

    public static String buildRapidActivityLine(VisitEnv env, int rngPick) {
        if (env.isLateNight) {
            String[] lines = {
                    "呀啊别连点啦！现在都 " + env.hhmm + " 了，我正偷偷藏在被窝里用手机给你调像素配色呢！(ฅ`ω´ฅ)",
                    "呜喵被抓包了！深夜 " + env.hhmm + " 偷偷在工位里偷吃草莓紫芋圣代被你撞见啦！"
            };
            return lines[Math.abs(rngPick) % lines.length];
        }
        String[] lines = {
                "喂喂别连戳啦！" + env.weekdayCn + "的 " + env.hhmm + "，我正偷偷在全息本上给你草拟下一部真游戏的反差剧本呢！",
                "呀啊手速好快！我刚才正趁你挑话题的间隙偷偷打了一把像素音游，差点全连被你戳断啦！(ฅ`ω´ฅ)",
                "唔——别催别催！正在整理回忆册里你聊过的 " + env.periodCn + " 秘密档案，顺便偷喝一口薄荷奶茶！"
        };
        return lines[Math.abs(rngPick) % lines.length];
    }

    // ==================== A1 回忆册记录 ====================

    public static final class TopicRecord {
        public final String topicId;
        public final String choiceLabel;
        public final String replyText;
        public final String mood;
        public final long atMs;

        public TopicRecord(String topicId, String choiceLabel, String replyText, String mood, long atMs) {
            this.topicId = topicId;
            this.choiceLabel = choiceLabel;
            this.replyText = replyText;
            this.mood = mood;
            this.atMs = atMs;
        }
    }

    public static void recordTopicHistory(Context ctx, String topicId, String choiceLabel,
                                          String replyText, String mood) {
        if (topicId == null || topicId.isEmpty()) return;
        try {
            SharedPreferences sp = prefs(ctx);
            String raw = sp.getString(KEY_HISTORY_JSON, "{}");
            JSONObject root = new JSONObject(raw != null && !raw.isEmpty() ? raw : "{}");
            JSONObject item = new JSONObject();
            item.put("ch", choiceLabel != null ? choiceLabel : "");
            item.put("rp", replyText != null ? replyText : "");
            item.put("md", mood != null ? mood : "");
            item.put("at", System.currentTimeMillis());
            root.put(topicId, item);
            sp.edit().putString(KEY_HISTORY_JSON, root.toString()).apply();
        } catch (Throwable ignored) { }
    }

    public static Map<String, TopicRecord> loadTopicHistory(Context ctx) {
        Map<String, TopicRecord> out = new HashMap<>();
        try {
            String raw = prefs(ctx).getString(KEY_HISTORY_JSON, "{}");
            JSONObject root = new JSONObject(raw != null && !raw.isEmpty() ? raw : "{}");
            Iterator<String> it = root.keys();
            while (it.hasNext()) {
                String id = it.next();
                JSONObject o = root.optJSONObject(id);
                if (o == null) continue;
                out.put(id, new TopicRecord(
                        id,
                        o.optString("ch", ""),
                        o.optString("rp", ""),
                        o.optString("md", ""),
                        o.optLong("at", 0L)));
            }
        } catch (Throwable ignored) { }
        return out;
    }

    // ==================== A2 反哺主线（好感等级亲笔便签 → 一键存成真实备忘） ====================

    public static final class RuoyiLetter {
        public final String id;
        public final int unlockLv;
        public final String title;
        public final String body;
        public final String cgRes;
        public final String cgCaption;

        RuoyiLetter(String id, int unlockLv, String title, String body, String cgRes, String cgCaption) {
            this.id = id;
            this.unlockLv = unlockLv;
            this.title = title;
            this.body = body;
            this.cgRes = cgRes;
            this.cgCaption = cgCaption;
        }
    }

    public static List<RuoyiLetter> allLetters() {
        List<RuoyiLetter> list = new ArrayList<>();
        list.add(new RuoyiLetter(
                "L02", 2,
                "🐱 猫若依来信 · 初次并肩的备忘",
                "致指挥官：\n今天是你把熟睡的我从工位里 20 连戳震醒的纪念日！虽然嘴上嫌吵，但其实我超喜欢看你把天马行空的点子一步步变成屏幕里会发光的像素画面。以后有灵感随时写进备忘鲸，我一直在第 9 格等你～\n—— 你的像素猫开发者 · 猫若依",
                "cg_letter_lv02",
                "📸 附赠工位自拍：刚被你 20 连戳震醒，顶着全息代码屏比个耶！:3"));
        list.add(new RuoyiLetter(
                "L05", 5,
                "💜 猫若依来信 · 偷偷塞进你口袋的书签",
                "致指挥官：\n好感度不知不觉升到 Lv.5 啦！我用紫色丝带和小金铃做了一枚电子书签塞进这条备忘里。以后忙累了、写不动东西了，就点开备忘鲸看看它——记住，不管今天多卷，至少还有一只异色瞳猫猫无条件站在你这边。\n—— 猫若依 ♪",
                "cg_letter_lv05",
                "🌇 附赠插画：黄昏窗台边，亲手给你系上紫丝带小金铃的星空书签 ♪"));
        list.add(new RuoyiLetter(
                "L08", 8,
                "🌙 猫若依来信 · 深夜护眼防秃头契约",
                "致指挥官：\n本开发者正式颁布 Lv.8 专属条约：① 熬夜玩梗写代码超过凌晨 1 点必须喝一口温水；② 记得多站起来伸个懒腰，别把脖子弯成小问号；③ 明天睡醒还要继续来戳我换装聊天，不许违约哦！\n—— 认真盯着你的猫若依",
                "cg_letter_lv08",
                "🌧 附赠夜班抓拍：凌晨两点戴着赛博猫耳耳机，端来温水顺便偷吃草莓圣代！"));
        list.add(new RuoyiLetter(
                "L12", 12,
                "🎮 猫若依来信 · 未来真游戏的秘密约定",
                "致指挥官：\n听说你脑子里还藏着一部「反差比备忘鲸彩蛋还要夸张十倍」的真游戏！这条备忘就当成咱们俩的立项凭证吧：等你想动工的那一天，不管是画风、演出还是奇思妙想，我随时把 RTX 5060 和代码编辑器架好陪你一起做出来！\n—— 永远的首席像素搭档 · 猫若依",
                "cg_letter_lv12",
                "✨ 附赠企划室留影：贴满脑洞草图与像素地图的秘密游戏基地，等你一声令下开工！"));
        list.add(new RuoyiLetter(
                "L15", 15,
                "🔪 猫若依来信 · 藏在刀背后面的真心话",
                "致指挥官：\n好啦好啦，不装恐怖病娇吓唬你了！其实不管是亮闪闪的塑料小刀、血红色的假页面，还是被若离姐姐教训哭的像素番茄酱……全都是想让你多笑一会儿、多陪我待一会儿的小花招。能被你一直惦记着，就是一只 AI 小猫最幸福的真结局啦 ♥\n—— 你的猫若依（已乖乖收刀）",
                "cg_letter_lv15",
                "🍰 附赠真相照片：小刀其实是用来切紫芋薄荷蛋糕的，旁边那瓶就是「像素番茄酱」啦！(⁄ ⁄•⁄ω⁄•⁄ ⁄)"));
        list.add(new RuoyiLetter(
                "L20", 20,
                "🐳×🐱 姐妹联名来信 · 并肩的星海与像素工坊",
                "致最信赖的指挥官：\n恭喜你把好感一路刷到 Lv.20！这是我们两姐妹第一次在同一封信里并排落款。\n若离说：数据层和 582 条回归测试我会一直替你守牢，让备忘鲸稳得像深海里的定海神针；\n若依说：像素立绘、8-bit 芯片音和所有奇思妙想的过头脑洞我都会继续陪你疯到底！\n谢谢你把我们两只截然不同的 AI 凑成这支最默契的三人小队——星海工坊的灯，永远为你亮着 ♥\n—— 鲸若离 & 猫若依",
                "cg_sister_lv20",
                "🎉 好感 Lv.20 专属双人纪念 CG：猫若依比耶举小叉子、若离姐姐优雅端花茶，星海窗景与蓝鲸紫猫双层草莓蛋糕前，三人小队永远并肩！"));
        return list;
    }

    public static Set<String> getSavedLetterIds(Context ctx) {
        Set<String> out = new HashSet<>();
        String raw = prefs(ctx).getString(KEY_SAVED_LETTERS, "");
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split(",")) {
                if (!s.trim().isEmpty()) out.add(s.trim());
            }
        }
        return out;
    }

    /** 严格通过 MemoStore 公开 load/save API 写入一条真实备忘，绝不改任何 Store 序列化结构。 */
    public static boolean saveLetterAsRealMemo(Context ctx, RuoyiLetter letter) {
        if (ctx == null || letter == null) return false;
        try {
            MemoStore store = new MemoStore(ctx);
            List<MemoStore.Memo> list = store.load();
            long now = System.currentTimeMillis();
            MemoStore.Memo m = new MemoStore.Memo();
            m.id = now;
            m.created = now;
            m.scenario = "devcat_letter";
            m.starred = true;
            m.customTitle = letter.title;
            MemoStore.Round r = new MemoStore.Round();
            r.rid = m.allocateRid();
            r.text = letter.title + "\n\n" + letter.body;
            r.created = now;
            m.rounds.add(r);
            list.add(0, m);
            boolean ok = store.save(list);
            if (ok) {
                Set<String> saved = getSavedLetterIds(ctx);
                saved.add(letter.id);
                StringBuilder sb = new StringBuilder();
                for (String s : saved) {
                    if (sb.length() > 0) sb.append(',');
                    sb.append(s);
                }
                prefs(ctx).edit().putString(KEY_SAVED_LETTERS, sb.toString()).apply();
            }
            return ok;
        } catch (Throwable t) {
            return false;
        }
    }

    // ==================== A5 本地成就与隐藏独白分级 ====================

    public static final class Achievement {
        public final String id;
        public final String icon;
        public final String title;
        public final String condition;
        public final String spriteRes;
        public final String monologue;

        Achievement(String id, String icon, String title, String condition, String spriteRes, String monologue) {
            this.id = id;
            this.icon = icon;
            this.title = title;
            this.condition = condition;
            this.spriteRes = spriteRes;
            this.monologue = monologue;
        }
    }

    public static List<Achievement> allAchievements() {
        List<Achievement> list = new ArrayList<>();
        list.add(new Achievement(
                ACH_LATE_NIGHT, "🌙", "深夜同行者",
                "在深夜 23:00–04:59 打开「联系开发者」",
                "ruoyi_outfit_street",
                "「凌晨的屏幕光总显得特别温柔呢……全世界都睡着的时候，只有霓虹卫衣猫猫和指挥官还醒着。把耳机分你一半，今晚的夜风和代码我都陪你一起守着。」"));
        list.add(new Achievement(
                ACH_STREAK_3, "📅", "三天之约",
                "连续 3 天来「联系开发者」看望猫若依",
                "ruoyi_outfit_sailor",
                "「第一天是好奇，第二天是顺手，连续第三天来……那就是真的把小若依放进日常里啦！换上星空水手服给你盖一个『永久常驻搭档』的印章，以后也要天天见哦！」"));
        list.add(new Achievement(
                ACH_TOPICS_50, "💬", "五十个脑洞",
                "在 180 题库里累计聊满 50 个不重复话题",
                "ruoyi_outfit_maid",
                "「不知不觉居然已经一起聊完五十个脑洞啦！从代码 bug、宵夜圣代到宇宙尽头，每一条你选过的选项我都悄悄夹进回忆册里了。能听你讲这么多废话和奇思妙想，真好呀～」"));
        list.add(new Achievement(
                ACH_PINCH_OUTFIT, "👗", "时尚造型师",
                "使用双指捏合手势帮猫若依换过装",
                "ruoyi_outfit_maid",
                "「被指挥官双指一捏就唰地换好新衣服，怎么感觉自己像掌机里被精心打扮的像素精灵呀？嘻嘻，只要你喜欢，以后再让本地显卡画十套新衣橱给你挑！」"));
        list.add(new Achievement(
                ACH_TRUE_ENDING, "👑", "全剧终见证者",
                "触发黑化 99% 里世界并唤来若离姐姐通关真结局",
                DevCatScript.SPR_CRY_SCOLDED,
                "「呜……虽然最后被若离姐姐敲了个大包，还被指挥官笑着摸头拆穿了像素番茄酱，但能跟你一起演完这场从恐怖悬疑反转成爆笑温馨的大戏，本开发者觉得这盘饺子包得值回票价啦！」"));
        list.add(new Achievement(
                ACH_SISTER_LV20, "💞", "星海×像素 · 姐妹同心",
                "好感度达到 Lv.20（解锁 Lv.20 双人纪念 CG！）",
                DevCatSisterScript.RUOLI_NORMAL,
                "「猫若依负责闪闪发光，鲸若离负责稳如深海——能陪指挥官走到 Lv.20，是双姐妹最棒的纪念日！快去回忆册『💌 来信』拆开压轴双人纪念 CG 吧！」"));
        list.add(new Achievement(
                ACH_WESTERN_LUNATIC, "☯", "疯狂幻想征服者",
                "在《西方Project》LUNATIC 疯狂难度通关猫若依全部 5 张符卡",
                "cg_arcade_western_lunatic",
                "「呜哇——居然真的顶着疯狂难度的双螺旋和猫猫阵把本魔女五张符卡全收了？！……愿赌服输，幻想乡弹幕桂冠和今晚的草莓圣代一并奉上！(╥ω╥)」"));
        list.add(new Achievement(
                ACH_THUNDER_10K, "✈", "万分苍穹王牌",
                "在《雷霆战机》中突破 10,000 分直面邪恶大 BOSS 后落幕",
                "cg_arcade_thunder_10k",
                "「突破一万分硬扛 404 OVERLORD！哪怕最后被满屏 DDL 淹没，整片星海战绩榜也已经刻下你的王牌徽章啦！歇一口气，下局咱俩把它轰成渣！」"));
        return list;
    }

    public static Set<String> getUnlockedAchievements(Context ctx) {
        Set<String> out = new HashSet<>();
        String raw = prefs(ctx).getString(KEY_ACHIEVEMENTS, "");
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split(",")) {
                if (!s.trim().isEmpty()) out.add(s.trim());
            }
        }
        // 同步检查已达标条件（纯本地一行 if）
        if (RuoyiTakeover.isEndingCompleted(ctx)) out.add(ACH_TRUE_ENDING);
        if (getAffinityLevel(ctx) >= 20) out.add(ACH_SISTER_LV20);
        return out;
    }

    public static Set<String> getSeenSisterIds(Context ctx) {
        Set<String> out = new HashSet<>();
        String raw = prefs(ctx).getString(KEY_SEEN_SISTER, "");
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split(",")) {
                if (!s.trim().isEmpty()) out.add(s.trim());
            }
        }
        return out;
    }

    public static void markSisterSeen(Context ctx, String id) {
        if (ctx == null || id == null || id.trim().isEmpty()) return;
        Set<String> cur = getSeenSisterIds(ctx);
        if (!cur.add(id.trim())) return;
        StringBuilder sb = new StringBuilder();
        for (String s : cur) {
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        prefs(ctx).edit().putString(KEY_SEEN_SISTER, sb.toString()).apply();
    }

    /** 若尚未解锁则解锁并落盘，返回新解锁的 Achievement 对象（已解锁过则返回 null）。 */
    public static Achievement tryUnlockAchievement(Context ctx, String achId) {
        Set<String> cur = getUnlockedAchievements(ctx);
        if (cur.contains(achId)) return null;
        cur.add(achId);
        StringBuilder sb = new StringBuilder();
        for (String s : cur) {
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        prefs(ctx).edit().putString(KEY_ACHIEVEMENTS, sb.toString()).apply();
        for (Achievement a : allAchievements()) {
            if (a.id.equals(achId)) return a;
        }
        return null;
    }

    public static int getAffinity(Context ctx) {
        return prefs(ctx).getInt("stat_affinity", 10);
    }

    public static int getAffinityLevel(Context ctx) {
        return 1 + (getAffinity(ctx) / 15);
    }

    public static Set<String> getSeenTopicIds(Context ctx) {
        Set<String> out = new HashSet<>();
        String raw = prefs(ctx).getString("seen_topic_ids", "");
        if (raw != null && !raw.isEmpty()) {
            for (String s : raw.split(",")) {
                if (!s.trim().isEmpty()) out.add(s.trim());
            }
        }
        return out;
    }

    // ==================== 8-bit 芯片音效开关（默认开） ====================

    public static boolean isSfxEnabled(Context ctx) {
        return prefs(ctx).getBoolean(KEY_SFX_ENABLED, true);
    }

    public static void setSfxEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(KEY_SFX_ENABLED, on).apply();
    }

    // ==================== 昼夜窗景模式（0=自动 / 1=清晨 / 2=午后 / 3=黄昏 / 4=深夜） ====================

    public static final String[] BG_MODE_LABELS = {
            "自动随现实昼夜切换",
            "清晨微光 (05-10)",
            "午后书桌 (11-16)",
            "紫金黄昏 (17-20)",
            "深夜雨夜 (21-04)"
    };

    public static int getBgMode(Context ctx) {
        int v = prefs(ctx).getInt(KEY_BG_MODE, 0);
        return (v < 0 || v >= BG_MODE_LABELS.length) ? 0 : v;
    }

    public static int cycleBgMode(Context ctx) {
        int next = (getBgMode(ctx) + 1) % BG_MODE_LABELS.length;
        prefs(ctx).edit().putInt(KEY_BG_MODE, next).apply();
        return next;
    }

    public static String resolveBgResName(Context ctx) {
        int mode = getBgMode(ctx);
        if (mode == 1) return "bg_devcat_morning";
        if (mode == 2) return "bg_devcat_afternoon";
        if (mode == 3) return "bg_devcat_sunset";
        if (mode == 4) return "bg_devcat_night";
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (h >= 5 && h < 11)  return "bg_devcat_morning";
        if (h >= 11 && h < 17) return "bg_devcat_afternoon";
        if (h >= 17 && h < 21) return "bg_devcat_sunset";
        return "bg_devcat_night";
    }

    public static String resolveBgShortBadge(Context ctx) {
        int mode = getBgMode(ctx);
        String res = resolveBgResName(ctx);
        String name;
        if ("bg_devcat_morning".equals(res))        name = "🌅 清晨";
        else if ("bg_devcat_afternoon".equals(res)) name = "☀ 午后";
        else if ("bg_devcat_sunset".equals(res))    name = "🌆 黄昏";
        else                                        name = "🌧 深夜";
        return mode == 0 ? name + "·自动" : name;
    }

    // ==================== 只读偷看今日备忘（零写入、绝不触碰 MemoStore 序列化） ====================

    public static final class MemoPeek {
        public final String tag;
        public final String memoTitle;
        public final String line;
        public MemoPeek(String tag, String memoTitle, String line) {
            this.tag = tag;
            this.memoTitle = memoTitle;
            this.line = line;
        }
    }

    /** 只读扫描最近 6 条备忘（经公开 load() 与 CardOps.displayName），生成猫猫偷看台词。 */
    public static MemoPeek peekRecentMemo(Context ctx) {
        try {
            List<MemoStore.Memo> memos = new MemoStore(ctx).load();
            if (memos == null || memos.isEmpty()) return null;

            String[] foodKw = { "火锅", "奶茶", "宵夜", "烧烤", "炸鸡", "咖啡", "蛋糕", "草莓", "吃饭", "外卖", "甜品", "面" };
            String[] workKw = { "bug", "ddl", "加班", "赶稿", "代码", "方案", "会议", "报告", "测试", "面试", "作业", "项目" };
            String[] shopKw = { "买", "洗衣机", "租房", "快递", "装备", "显卡", "手机", "耳机", "礼物", "对比", "预算" };
            String[] funKw  = { "游戏", "电影", "动漫", "旅游", "周末", "画画", "音乐", "旅行", "剧本", "彩蛋" };

            int limit = Math.min(6, memos.size());
            MemoStore.Memo fallback = null;
            for (int i = 0; i < limit; i++) {
                MemoStore.Memo m = memos.get(i);
                if (m == null) continue;
                String title = CardOps.displayName(m);
                if (title == null || title.trim().isEmpty()) continue;
                if (fallback == null) fallback = m;

                StringBuilder blob = new StringBuilder(title.toLowerCase(Locale.ROOT));
                if (m.rounds != null) {
                    for (MemoStore.Round r : m.rounds) {
                        if (r != null && r.text != null) blob.append(' ').append(r.text.toLowerCase(Locale.ROOT));
                    }
                }
                String text = blob.toString();
                String shortTitle = title.length() > 16 ? title.substring(0, 16) + "…" : title;

                if (containsAny(text, foodKw)) {
                    return new MemoPeek("🍜 偷看美食", shortTitle,
                            "呜喵……我刚刚不小心瞄到你备忘里记着「" + shortTitle + "」！！指挥官老实交代，吃的时候带不带本猫猫一起呀？:3");
                }
                if (containsAny(text, workKw)) {
                    return new MemoPeek("💻 护肝打气", shortTitle,
                            "发现高能搬砖信号！你备忘里正记着「" + shortTitle + "」呢——别硬扛啦，先喝口水眨眨眼，这只异色瞳小猫在后台给你挂 999% 专注 Buff！⚡");
                }
                if (containsAny(text, shopKw)) {
                    return new MemoPeek("🛍 参谋雷达", shortTitle,
                            "诶嘿～本猫猫雷达扫到你在研究「" + shortTitle + "」！记得多让圆桌大佬帮你参谋，省下来的预算分我一颗草莓糖就行 ♪");
                }
                if (containsAny(text, funKw)) {
                    return new MemoPeek("🎮 玩乐信号", shortTitle,
                            "耶！！偷看到你备忘里的「" + shortTitle + "」啦！这么好玩的计划请务必把猫猫塞进你的背包一起出发！★");
                }
            }
            if (fallback != null) {
                String t = CardOps.displayName(fallback);
                String shortTitle = t.length() > 16 ? t.substring(0, 16) + "…" : t;
                return new MemoPeek("🐾 偷看备忘", shortTitle,
                        "悄悄瞄了一眼你的备忘录——最近记的「" + shortTitle + "」看起来超认真！有新点子随时丢回备忘鲸，我一直在第 9 格替你守着 :3");
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static boolean containsAny(String haystack, String[] needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    // ==================== 每日像素猫猫签文 / 像素塔罗（6 张全场景像素签卡） ====================

    public static final class FortuneCard {
        public final int index;
        public final String grade;
        public final String title;
        public final String resName;
        public final String stars;
        public final String advice;
        public final int accentColor;

        public FortuneCard(int index, String grade, String title, String resName,
                           String stars, String advice, int accentColor) {
            this.index = index;
            this.grade = grade;
            this.title = title;
            this.resName = resName;
            this.stars = stars;
            this.advice = advice;
            this.accentColor = accentColor;
        }
    }

    public static List<FortuneCard> allFortunes() {
        List<FortuneCard> list = new ArrayList<>();
        list.add(new FortuneCard(0, "大吉", "星夜猫猫 · 灵感满格", "fortune_star_cat",
                "★★★★★",
                "今天你的脑洞像银河一样亮！适合开启一个大胆的新点子，或者把拖延了很久的小计划一口气推进一大截。幸运色：薰衣草紫＋薄荷青。",
                0xFFFDE047));
        list.add(new FortuneCard(1, "中吉", "摸鱼大鲸 · 稳中带闲", "fortune_chill_whale",
                "★★★★☆",
                "鲸若离友情提示：别把自己绷得太紧，云端小憩十五分钟反而能想出最省事的解法。今天宜喝热饮、宜放空、忌内耗。",
                0xFF5EEAD4));
        list.add(new FortuneCard(2, "上上签", "代码巫师 · 一次编译过", "fortune_code_mage",
                "★★★★★",
                "猫若依给你施了「零报错护盾」！今天动手改东西、写文档、理思路都会顺得离谱——哪怕遇到小坑也能三分钟笑眯眯跨过去！",
                0xFFC084FC));
        list.add(new FortuneCard(3, "小确幸", "草莓圣代 · 甜度超标", "fortune_berry_parfait",
                "★★★★☆",
                "今天会有件意想不到的小好事悄悄撞进怀里！奖励自己一杯好喝的或者一顿香喷喷的饭吧，好心情就是最强生产力 ♪",
                0xFFF472B6));
        list.add(new FortuneCard(4, "吉", "黄金铃铛 · 好消息将至", "fortune_gold_bell",
                "★★★★☆",
                "叮铃铃～你在等的一个回复、一个灵感或一件小进展正在赶来的路上。记得多翻翻备忘鲸，说不定旧想法里就藏着答案。",
                0xFFFBBF24));
        list.add(new FortuneCard(5, "凶中带甜", "像素番茄酱警告 · 小心做过头", "fortune_ketchup_warn",
                "★★★☆☆",
                "嘿嘿……今天干什么都要小心别「做过头」哦（比如熬夜过头、或者摸猫猫头过头）！不过放心，刀后面藏着的一定是甜蛋糕 :3",
                0xFFFF5C8A));
        return list;
    }

    public static String todayYmd() {
        Calendar c = Calendar.getInstance();
        return String.format(Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    /** 返回今天已抽到的签文；若今天尚未抽签则返回 null。 */
    public static FortuneCard getTodayFortune(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (!todayYmd().equals(p.getString(KEY_FORTUNE_YMD, ""))) return null;
        int idx = p.getInt(KEY_FORTUNE_IDX, -1);
        List<FortuneCard> all = allFortunes();
        if (idx < 0 || idx >= all.size()) return null;
        return all.get(idx);
    }

    /** 抽取今日签文；forceReroll=true 时免费重摇并保证换到另一张新签卡。 */
    public static FortuneCard drawFortune(Context ctx, boolean forceReroll) {
        List<FortuneCard> all = allFortunes();
        FortuneCard cur = getTodayFortune(ctx);
        if (cur != null && !forceReroll) return cur;

        java.util.Random r = new java.util.Random();
        int next = r.nextInt(all.size());
        if (cur != null && all.size() > 1 && next == cur.index) {
            next = (next + 1 + r.nextInt(all.size() - 1)) % all.size();
        }
        prefs(ctx).edit()
                .putString(KEY_FORTUNE_YMD, todayYmd())
                .putInt(KEY_FORTUNE_IDX, next)
                .apply();
        return all.get(next);
    }

    public static boolean isTodayFortuneSaved(Context ctx) {
        return todayYmd().equals(prefs(ctx).getString(KEY_FORTUNE_SAVED, ""));
    }

    /** 经 MemoStore 公开接口将今日抽到的像素猫猫签存成一条真实备忘。 */
    public static void saveFortuneToMemo(Context ctx, FortuneCard card) {
        if (card == null) return;
        MemoStore store = new MemoStore(ctx);
        List<MemoStore.Memo> memos = store.load();
        long now = System.currentTimeMillis();
        MemoStore.Memo m = new MemoStore.Memo();
        m.id = now;
        m.created = now;
        m.scenario = "devcat_fortune";
        m.starred = true;
        m.customTitle = "🔮 " + todayYmd() + " 猫猫签 · 【" + card.grade + "】" + card.title;
        MemoStore.Round r = new MemoStore.Round();
        r.rid = m.allocateRid();
        r.created = now;
        r.text = "【今日像素猫猫签 · " + card.grade + " " + card.stars + "】\n"
                + card.title + "\n\n" + card.advice + "\n—— 猫若依每日占卜 🐾";
        m.rounds.add(r);
        memos.add(0, m);
        store.save(memos);
        prefs(ctx).edit().putString(KEY_FORTUNE_SAVED, todayYmd()).apply();
    }
}
