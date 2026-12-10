package com.ryuulee.memowhale;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 🐳×🐱 鲸若离 × 猫若依 60 条双人同屏对话脚本加载器（40 条日常斗嘴 + 20 条病娇触发→若离瞪眼/不耐烦镇压→猫若依抖一下瞬间怂变）。
 * 全部纯本地资产 {@code assets/dev_cat_sister_topics.json}，零联网零额度。
 */
public final class DevCatSisterScript {

    public static final String RUOLI_NORMAL    = "ruoli_ending_think";
    public static final String RUOLI_GLARE     = "ruoli_glare";
    public static final String RUOLI_IMPATIENT = "ruoli_impatient";
    public static final String RUOLI_SLEEP     = "ruoli_ending_sleep";

    public static final class SisterChoice {
        public String label = "";
        // 日常双人（2 拍）
        public String ruoyiSprite = DevCatScript.SPR_HAPPY;
        public String ruoliSprite = RUOLI_NORMAL;
        public String beat1Speaker = "ruoyi";
        public String beat1Line = "";
        public String beat2Speaker = "ruoli";
        public String beat2Line = "";
        // 病娇镇压（3 拍：若依病娇 → 若离瞪眼/不耐烦 → 若依抖一下瞬间怂变）
        public String yanSprite = DevCatScript.SPR_AFF_LV15_KNIFE;
        public String yanLine = "";
        public String ruoliStopSprite = RUOLI_GLARE;
        public String ruoliStopLine = "";
        public String cowerSprite = DevCatScript.SPR_CRY_SCOLDED;
        public String cowerLine = "";
        // 四维数值变动
        public int dAff = 5;
        public int dEng = 3;
        public int dTsun = 0;
        public int dYan = -2;
    }

    public static final class SisterTopic {
        public String id = "";
        public String title = "";
        public String cat = "姐妹";
        public boolean yandere = false;
        public String ruoyiSprite = DevCatScript.SPR_PROUD;
        public String ruoliSprite = RUOLI_NORMAL;
        public String openSpeaker = "ruoyi";
        public String openLine = "";
        public final List<SisterChoice> choices = new ArrayList<>();
    }

    private DevCatSisterScript() { }

    public static List<SisterTopic> loadAll(Context ctx) {
        List<SisterTopic> out = new ArrayList<>();
        if (ctx == null) return out;
        try (InputStream is = ctx.getAssets().open("dev_cat_sister_topics.json")) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            JSONArray arr = new JSONArray(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                SisterTopic t = new SisterTopic();
                t.id = o.optString("id", "S" + i);
                t.title = o.optString("title", "姐妹茶话会");
                t.cat = o.optString("cat", "姐妹");
                t.yandere = o.optBoolean("yandere", false);
                t.ruoyiSprite = o.optString("ruoyiSprite", DevCatScript.SPR_PROUD);
                t.ruoliSprite = o.optString("ruoliSprite", RUOLI_NORMAL);
                t.openSpeaker = o.optString("openSpeaker", "ruoyi");
                t.openLine = o.optString("openLine", "");
                JSONArray chs = o.optJSONArray("choices");
                if (chs != null) {
                    for (int j = 0; j < chs.length(); j++) {
                        JSONObject co = chs.optJSONObject(j);
                        if (co == null) continue;
                        SisterChoice c = new SisterChoice();
                        c.label = co.optString("label", "继续");
                        c.ruoyiSprite = co.optString("ruoyiSprite", DevCatScript.SPR_HAPPY);
                        c.ruoliSprite = co.optString("ruoliSprite", RUOLI_NORMAL);
                        c.beat1Speaker = co.optString("beat1Speaker", "ruoyi");
                        c.beat1Line = co.optString("beat1Line", "");
                        c.beat2Speaker = co.optString("beat2Speaker", "ruoli");
                        c.beat2Line = co.optString("beat2Line", "");
                        c.yanSprite = co.optString("yanSprite", DevCatScript.SPR_AFF_LV15_KNIFE);
                        c.yanLine = co.optString("yanLine", "");
                        c.ruoliStopSprite = co.optString("ruoliStopSprite", RUOLI_GLARE);
                        c.ruoliStopLine = co.optString("ruoliStopLine", "");
                        c.cowerSprite = co.optString("cowerSprite", DevCatScript.SPR_CRY_SCOLDED);
                        c.cowerLine = co.optString("cowerLine", "");
                        c.dAff = co.optInt("dAff", 5);
                        c.dEng = co.optInt("dEng", 3);
                        c.dTsun = co.optInt("dTsun", 0);
                        c.dYan = co.optInt("dYan", -2);
                        t.choices.add(c);
                    }
                }
                out.add(t);
            }
        } catch (Throwable ignored) { }
        return out;
    }
}
