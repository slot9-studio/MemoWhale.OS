package com.ryuulee.memowhale;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 联系开发者（DEV.CAT）· 100 话题随机池 + 多分支 Galgame 剧本引擎。
 *
 * <p>从 {@code assets/devcat_topics.json} 加载完整 100 个纯手工打磨的话题（横跨开发/日常/美食/游戏/脑洞/治愈/生活/推理/漫游/彩蛋 10 大领域，
 * 共 300 条选项与 300 条专属互动台词，驱动 14 套全身高清像素立绘），内置无重复洗牌袋（Shuffle Bag）算法，
 * 每次点「更多对话」精准随机推荐 3 个不重复的新话题，直至 100 个全部逛完再重新洗牌。
 */
public final class DevCatScript {

    public static final String SPR_SLEEP   = "ruoyi_dev_sleep";
    public static final String SPR_WAKE    = "ruoyi_dev_wake";
    public static final String SPR_HAPPY   = "ruoyi_dev_happy";
    public static final String SPR_CODING  = "ruoyi_dev_coding";
    public static final String SPR_PROUD   = "ruoyi_dev_proud";
    public static final String SPR_SHY     = "ruoyi_dev_shy";
    public static final String SPR_POUT    = "ruoyi_dev_pout";
    public static final String SPR_YANDERE = "ruoyi_dev_yandere";
    public static final String SPR_PARFAIT = "ruoyi_dev_parfait";
    public static final String SPR_LANTERN = "ruoyi_dev_lantern";
    public static final String SPR_THINK   = "ruoyi_dev_think";
    public static final String SPR_GAMER   = "ruoyi_dev_gamer";
    public static final String SPR_SHOCK   = "ruoyi_dev_shock";
    public static final String SPR_COCOON  = "ruoyi_dev_cocoon";
    public static final String SPR_AFF_LV5         = "ruoyi_dev_aff_lv5";
    public static final String SPR_AFF_LV10        = "ruoyi_dev_aff_lv10";
    public static final String SPR_AFF_LV15_BEHIND = "ruoyi_dev_aff_lv15_behind";
    public static final String SPR_AFF_LV15_KNIFE  = "ruoyi_dev_aff_lv15_knife";
    public static final String SPR_SHADOW_99       = "ruoyi_dev_shadow_99";
    public static final String SPR_RUOLI_SLEEP     = "ruoli_ending_sleep";
    public static final String SPR_RUOLI_THINK     = "ruoli_ending_think";
    public static final String SPR_CRY_SCOLDED     = "ruoyi_dev_cry_scolded";

    public static final class TopicChoice {
        public final String label;
        public final String replySprite;
        public final String replyMood;
        public final String replyText;
        public final int dAffinity;
        public final int dEnergy;
        public final int dTsun;
        public final int dYandere;
        public final String fx;
        public final boolean yandereFx;

        public TopicChoice(String label, String replySprite, String replyMood, String replyText,
                           int dAffinity, int dEnergy, int dTsun, int dYandere, String fx, boolean yandereFx) {
            this.label = label;
            this.replySprite = replySprite;
            this.replyMood = replyMood;
            this.replyText = replyText;
            this.dAffinity = dAffinity;
            this.dEnergy = dEnergy;
            this.dTsun = dTsun;
            this.dYandere = dYandere;
            this.fx = fx;
            this.yandereFx = yandereFx;
        }
    }

    public static final class Topic {
        public final String id;
        public final String cat;
        public final String title;
        public final String sprite;
        public final String mood;
        public final String text;
        public final boolean death;
        public final List<TopicChoice> choices;

        public Topic(String id, String cat, String title, String sprite, String mood,
                     String text, boolean death, List<TopicChoice> choices) {
            this.id = id;
            this.cat = cat;
            this.title = title;
            this.sprite = sprite;
            this.mood = mood;
            this.text = text;
            this.death = death;
            this.choices = choices;
        }
    }

    private static List<Topic> cachedTopics;
    private static Map<String, Topic> cachedMap;

    private DevCatScript() { }

    /** 将短名（如 "parfait"）统一映射为 drawable-nodpi 资源名（"ruoyi_dev_parfait"）。 */
    public static String toSpriteRes(String shortKey) {
        if (shortKey == null || shortKey.isEmpty()) return SPR_HAPPY;
        if (shortKey.startsWith("ruoyi_dev_")) return shortKey;
        return "ruoyi_dev_" + shortKey;
    }

    /** 懒加载并缓存 assets/devcat_topics.json 里的全部 100 个话题。 */
    public static synchronized List<Topic> loadTopics(Context ctx) {
        if (cachedTopics != null) return cachedTopics;
        List<Topic> list = new ArrayList<>();
        Map<String, Topic> map = new HashMap<>();
        try (InputStream in = ctx.getAssets().open("devcat_topics.json")) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            JSONObject root = new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            JSONArray arr = root.optJSONArray("topics");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    JSONArray ca = o.optJSONArray("choices");
                    List<TopicChoice> chs = new ArrayList<>();
                    if (ca != null) {
                        for (int j = 0; j < ca.length(); j++) {
                            JSONObject c = ca.getJSONObject(j);
                            JSONArray d = c.optJSONArray("delta");
                            int dA = (d != null && d.length() > 0) ? d.optInt(0, 0) : 0;
                            int dE = (d != null && d.length() > 1) ? d.optInt(1, 0) : 0;
                            int dT = (d != null && d.length() > 2) ? d.optInt(2, 0) : 0;
                            int dY = (d != null && d.length() > 3) ? d.optInt(3, 0) : 0;
                            chs.add(new TopicChoice(
                                    c.optString("label", "继续"),
                                    toSpriteRes(c.optString("sprite", "happy")),
                                    c.optString("mood", "HAPPY ✨"),
                                    c.optString("reply", ""),
                                    dA, dE, dT, dY,
                                    c.optString("fx", "✨"),
                                    c.optBoolean("yandere", false)
                            ));
                        }
                    }
                    Topic t = new Topic(
                            o.optString("id", "T" + (i + 1)),
                            o.optString("cat", "日常"),
                            o.optString("title", "随机话题"),
                            toSpriteRes(o.optString("sprite", "happy")),
                            o.optString("mood", "CHAT ✨"),
                            o.optString("text", ""),
                            o.optBoolean("death", false),
                            chs
                    );
                    list.add(t);
                    map.put(t.id, t);
                }
            }
        } catch (Throwable ignored) {
            // 兜底：极端情况下若资产读取失败，至少保证有 1 个保底话题不崩溃
            List<TopicChoice> fb = new ArrayList<>();
            fb.add(new TopicChoice("摸摸猫猫头", SPR_SHY, "SHY ♥",
                    "呜喵～不管什么时候猫猫都在这儿陪着指挥官！(ฅ´ω`ฅ)", 4, 4, 2, -4, "♥", false));
            Topic t = new Topic("T_FALLBACK", "日常", "🐱 猫猫随聊", SPR_PROUD, "PROUD :3",
                    "哼哼～随时准备陪指挥官聊遍一百八十个脑洞话题！", false, fb);
            list.add(t);
            map.put(t.id, t);
        }
        cachedTopics = Collections.unmodifiableList(list);
        cachedMap = map;
        return cachedTopics;
    }

    public static List<Topic> filterPool(List<Topic> all, boolean deathOnly) {
        List<Topic> out = new ArrayList<>();
        if (all == null) return out;
        for (Topic t : all) {
            if (t.death == deathOnly) out.add(t);
        }
        return out;
    }

    public static Topic getTopic(Context ctx, String id) {
        loadTopics(ctx);
        return (cachedMap != null) ? cachedMap.get(id) : null;
    }

    /** 话题情绪对应的像素徽章高亮色。 */
    public static int moodColorFor(String spriteRes, boolean yandereFx) {
        if (yandereFx || SPR_YANDERE.equals(spriteRes) || SPR_AFF_LV15_KNIFE.equals(spriteRes)) return 0xFFF43F5E;
        if (SPR_AFF_LV15_BEHIND.equals(spriteRes)) return 0xFFE879F9;
        if (SPR_AFF_LV10.equals(spriteRes))        return 0xFFF472B6;
        if (SPR_AFF_LV5.equals(spriteRes))         return 0xFFC084FC;
        if (SPR_PROUD.equals(spriteRes))   return 0xFFFDE047;
        if (SPR_SHY.equals(spriteRes))     return 0xFFF472B6;
        if (SPR_POUT.equals(spriteRes))    return 0xFFFB7185;
        if (SPR_PARFAIT.equals(spriteRes)) return 0xFFF9A8D4;
        if (SPR_LANTERN.equals(spriteRes)) return 0xFFFBBF24;
        if (SPR_THINK.equals(spriteRes))   return 0xFFC4B5FD;
        if (SPR_GAMER.equals(spriteRes))   return 0xFF67E8F9;
        if (SPR_SHOCK.equals(spriteRes))   return 0xFFFDE047;
        if (SPR_COCOON.equals(spriteRes))  return 0xFFE9D5FF;
        return 0xFF5EEAD4;
    }

    /** 根据当前好感度等级（Lv.5 轻微病娇 / Lv.10 十分爱慕 / Lv.15+ 恐怖病娇背手&亮刀）生成大厅微妙过渡台词。 */
    public static String hubBannerLineForLevel(Random rng, int affLv, boolean lv15KnifeOut, int seenCount, int totalCount) {
        String prog = "（已探索 " + seenCount + "/" + totalCount + "）";
        if (affLv >= 15) {
            if (lv15KnifeOut) {
                String[] lines = {
                        "找到啦♪ 既然好感度已经突破 Lv." + affLv + "……故事就绝对不许写大结局了哦，再挑一个话题陪我聊吧，对吧对吧？🔪" + prog,
                        "别紧张嘛指挥官～我只是把小道具拿出来擦亮而已♪ 爱到极致就是这样的呀，快选下面一个话题吧♪" + prog
                };
                return lines[rng.nextInt(lines.length)];
            } else {
                String[] lines = {
                        "好感度已经 Lv." + affLv + " 了呢……指挥官，猜猜猫猫背在身后的手里藏了什么小惊喜呀？♪（点我或换话题看看？）" + prog,
                        "微笑着把双手藏在身后盯着你——指挥官刚刚聊得那么开心，现在不会想点返回离开吧？继续选话题呀♪" + prog
                };
                return lines[rng.nextInt(lines.length)];
            }
        }
        if (affLv >= 10) {
            String[] lines = {
                    "满眼都是指挥官……好感度已经 Lv." + affLv + " 啦，只要看着你我的心跳就完全停不下来呢♥ 再多陪我聊一个话题好不好？" + prog,
                    "嘿嘿，眼里亮晶晶的小爱心全都只映着你一个人哦♥ 这 3 个话题里，指挥官想先和最爱你的猫猫聊哪个？" + prog
            };
            return lines[rng.nextInt(lines.length)];
        }
        if (affLv >= 5) {
            String[] lines = {
                    "刚才聊得真开心……指挥官不会马上就关掉软件吧？趁我还没开始胡思乱想，再挑一个话题陪我嘛♪" + prog,
                    "好感度悄悄到 Lv." + affLv + " 了哦……眼神是不是有点太黏着你啦？嘿嘿，选一个新话题继续只看着我吧♪" + prog
            };
            return lines[rng.nextInt(lines.length)];
        }
        return shuffleBannerLine(rng, seenCount, totalCount);
    }

    /** 每次点击「更多对话」洗牌换新话题时的随机可爱过场台词。 */
    public static String shuffleBannerLine(Random rng, int seenCount, int totalCount) {
        String[] lines = {
                "叮咚！从我的 " + totalCount + " 个脑洞百宝箱里现抓了 3 个新鲜话题出来，选一个开聊吧～（已探索 " + seenCount + "/" + totalCount + "）",
                "唰唰唰——洗牌完成！这 3 个话题看着都超好玩，指挥官先点哪张牌？ :3（已解锁 " + seenCount + "/" + totalCount + "）",
                "哼哼，全宇宙最会写作的猫猫库存管够！又给你端上 3 道全新话题小菜～（收集进度 " + seenCount + "/" + totalCount + "）",
                "猫耳雷达重新扫描完毕！这批 3 个话题涵盖天南地北，挑个合胃口的聊吧！（图鉴 " + seenCount + "/" + totalCount + "）",
                "换一批换一批！100 个纯手工话题绝不冷场，指挥官今天能刷出几个隐藏彩蛋呢？✨（" + seenCount + "/" + totalCount + "）"
        };
        return lines[rng.nextInt(lines.length)];
    }

    /** 20 下狂点叫醒过程中每一阶段递进的搞笑梦话（1..19）。 */
    public static String sleepTapLine(int tapCount) {
        switch (tapCount) {
            case 1:  return "呼噜……谁在轻轻戳我呀……让我再眯五分钟喵……";
            case 2:  return "唔嗯……小鱼干……紫芋巴菲不要长腿跑掉……zzZ";
            case 3:  return "哼唧……别碰歪掉的猫咪眼罩啦……好不容易才睡着的……";
            case 4:  return "唔……备忘鲸 561 条单测都全绿了……放猫猫睡个懒觉嘛……";
            case 5:  return "喂——怎么还在点呀……是指针卡住了吗……呼噜……";
            case 6:  return "抱紧我的 >w< 紫猫抱枕……不听不听不听……";
            case 7:  return "唔喵！耳朵抖了一下……指挥官的手指怎么这么有节奏感……";
            case 8:  return "再点下去……猫猫梦里的拼豆图纸都要被震散架咯……";
            case 9:  return "哼哼唧唧……已经点到快一半了？不可能！我还在深度休眠！";
            case 10: return "（翻了个身把口水擦在抱枕上）……一半了？！你手不酸吗指挥官！";
            case 11: return "呜哇……尾巴上的金铃铛开始叮铃叮铃乱响啦……";
            case 12: return "警告！猫若依的起床气能量条正在缓慢蓄能中……！";
            case 13: return "别、别戳脸蛋啦！口水都要被你戳飞出来了喵！！";
            case 14: return "唔唔唔——我的星夜紫小斗篷已经开始自动充能了哦……！";
            case 15: return "再戳 5 下我可真要从睡衣里「砰」地原地爆开了啊！！";
            case 16: return "4……睡衣扣子在震动了……猫耳警报拉响！！";
            case 17: return "3……抱枕快抓不住了……蓄力烟雾槽 85%！！";
            case 18: return "2……快捂好耳朵指挥官……猫猫要变身登场了！！";
            default: return "1……最后一击！！准备好迎接本开发者的华丽爆破登场吧——！！";
        }
    }
}
