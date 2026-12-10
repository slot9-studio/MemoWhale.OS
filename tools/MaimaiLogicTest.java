import com.ryuulee.memowhale.MaimaiData;
import com.ryuulee.memowhale.MaimaiOps;
import com.ryuulee.memowhale.MaimaiStore;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** 舞萌出勤工具的数据层离线单测（纯逻辑，不碰 Context）。 */
public class MaimaiLogicTest {

    static int pass = 0, fail = 0;
    static void ok(String what, boolean cond) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what); }
    }

    static String fixture() {
        return "["
            + "{\"i\":\"a\",\"t\":\"LOVE and JOY\",\"a\":\"木村由姫\",\"v\":\"maimai\",\"vi\":0,\"c\":\"SD\",\"g\":\"POPS\",\"b\":173,\"lv\":[5,7.1,8.1,9.9,0]},"
            + "{\"i\":\"b\",\"t\":\"ALiVE\",\"a\":\"REDALiCE\",\"v\":\"maimai DX Splash PLUS\",\"vi\":12,\"c\":\"DX\",\"g\":\"GAME\",\"b\":190,\"lv\":[3,7.8,11,13.2,0]},"
            + "{\"i\":\"c\",\"t\":\"Grievous Lady\",\"a\":\"Team Grimoire\",\"v\":\"maimai DX UNiVERSE\",\"vi\":9,\"c\":\"DX\",\"g\":\"GAME\",\"b\":210,\"lv\":[6,8.5,12.5,14,0]}"
            + "]";
    }

    public static void main(String[] a) {
        System.out.println("=== 解析 ===");
        List<MaimaiData.Song> songs = MaimaiData.parse(fixture());
        ok("解析出 3 首", songs.size() == 3);
        MaimaiData.Song s0 = songs.get(0);
        ok("歌名", "LOVE and JOY".equals(s0.title));
        ok("定数四舍五入（7.1 → 7）", s0.levels[1] == 7);
        ok("Master 9.9 → 10", s0.levels[3] == 10);
        ok("Re:Master 缺失 = 0", s0.levels[4] == 0 && !s0.has(4));
        ok("最高定数", s0.maxLevel() == 10);
        ok("空串不炸", MaimaiData.parse("").isEmpty() && MaimaiData.parse(null).isEmpty());
        ok("坏 JSON 不炸", MaimaiData.parse("{oops}").isEmpty());

        System.out.println("\n=== 版本 / 分类列表 ===");
        List<String> vers = MaimaiData.versions(songs);
        ok("版本按 vi 升序（旧→新）", vers.get(0).equals("maimai") && vers.get(vers.size() - 1).contains("Splash"));
        List<String> gens = MaimaiData.genres(songs);
        ok("分类按数量降序（GAME 2 条在前）", gens.get(0).equals("GAME"));

        System.out.println("\n=== 筛选 ===");
        MaimaiOps.Filter f = new MaimaiOps.Filter();
        f.difficulty = 3; f.minLevel = 12; f.maxLevel = 15;
        List<MaimaiData.Song> hi = MaimaiOps.filter(songs, f, null);
        ok("Master 12~15 只有 2 首", hi.size() == 2);
        f.cabinet = "DX";
        ok("再限制 DX 仍 2 首", MaimaiOps.filter(songs, f, null).size() == 2);
        f.cabinet = "SD";
        ok("限制 SD 变 0 首", MaimaiOps.filter(songs, f, null).isEmpty());

        MaimaiOps.Filter kw = new MaimaiOps.Filter();
        kw.keyword = "grimoire";
        ok("关键词忽略大小写 + 搜曲师", MaimaiOps.filter(songs, kw, null).size() == 1);

        MaimaiOps.Filter lv = new MaimaiOps.Filter();
        lv.difficulty = 4;   // Re:Master
        ok("只看 Re:Master → 0 首（都没这条）", MaimaiOps.filter(songs, lv, null).isEmpty());

        Set<String> played = new HashSet<>();
        played.add("b");
        MaimaiOps.Filter un = new MaimaiOps.Filter();
        un.onlyUnplayed = true;
        ok("只显示未打过的", MaimaiOps.filter(songs, un, played).size() == 2);

        System.out.println("\n=== 抽歌 / 排序 ===");
        Random rnd = new Random(42);
        MaimaiData.Song pick = MaimaiOps.randomPick(songs, rnd);
        ok("抽歌非空", pick != null);
        ok("空池抽歌返回 null", MaimaiOps.randomPick(new ArrayList<>(), rnd) == null);
        List<MaimaiData.Song> sorted = new ArrayList<>(songs);
        MaimaiOps.sortByLevelDesc(sorted, 3);
        ok("按 Master 定数降序", sorted.get(0).levels[3] >= sorted.get(1).levels[3]);

        System.out.println("\n=== 出勤统计 ===");
        List<MaimaiStore.Play> plays = new ArrayList<>();
        plays.add(new MaimaiStore.Play("a", 1_700_000_000_000L, MaimaiStore.RATING_GOOD));
        plays.add(new MaimaiStore.Play("a", 1_700_050_000_000L, MaimaiStore.RATING_OK));
        plays.add(new MaimaiStore.Play("c", 1_700_100_000_000L, MaimaiStore.RATING_BAD));
        MaimaiOps.Stats st = MaimaiOps.stats(plays, songs);
        ok("总次数 3", st.totalPlays == 3);
        ok("不同曲 2", st.distinctSongs == 2);
        ok("天数 ≥1", st.days >= 1);
        ok("最难定数 = c 的 14", st.hardestLevel == 14);
        ok("空记录不炸", MaimaiOps.stats(null, songs).totalPlays == 0);

        System.out.println("=== PASS " + pass + " / FAIL " + fail + " ===");
        if (fail > 0) System.exit(1);
    }
}
