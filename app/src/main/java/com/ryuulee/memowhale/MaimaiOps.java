package com.ryuulee.memowhale;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * 出勤工具的纯逻辑（筛选 / 抽歌 / 进度）。**不碰磁盘、不碰 Context**，方便离线单测。
 *
 * <p>2026-12-01 若离写，UI 由若依接。
 */
public final class MaimaiOps {

    /** 筛选条件。空串 / 0 表示"不限"。 */
    public static final class Filter {
        public String keyword = "";       // 歌名或曲师包含（忽略大小写）
        public String version = "";       // 版本精确
        public String genre = "";         // 分类精确
        public String cabinet = "";       // DX / SD
        public int minLevel = 0;          // 定数下限（按所选难度）
        public int maxLevel = 15;         // 定数上限
        public int difficulty = 3;        // 0..4 = Basic..Re:Master；只看该难度有谱面的
        public boolean onlyUnplayed = false;

        public boolean isEmpty() {
            return keyword.trim().isEmpty() && version.isEmpty() && genre.isEmpty()
                    && cabinet.isEmpty() && minLevel <= 0 && maxLevel >= 15
                    && !onlyUnplayed && difficulty == 3;
        }
    }

    private MaimaiOps() { }

    /** 按条件过滤。played 可以是 null（当 onlyUnplayed=false 时）。 */
    public static List<MaimaiData.Song> filter(List<MaimaiData.Song> songs, Filter f,
                                               java.util.Set<String> played) {
        List<MaimaiData.Song> out = new ArrayList<>();
        if (songs == null) return out;
        Filter ff = (f == null) ? new Filter() : f;
        String kw = ff.keyword == null ? "" : ff.keyword.trim().toLowerCase();
        for (MaimaiData.Song s : songs) {
            if (!kw.isEmpty()) {
                String hay = (s.title + " " + s.artist).toLowerCase();
                if (!hay.contains(kw)) continue;
            }
            if (!ff.version.isEmpty() && !ff.version.equals(s.version)) continue;
            if (!ff.genre.isEmpty() && !ff.genre.equals(s.genre)) continue;
            if (!ff.cabinet.isEmpty() && !ff.cabinet.equals(s.cabinet)) continue;
            if (!s.has(ff.difficulty)) continue;                     // 这一档没谱面的不显示
            int lv = s.levels[ff.difficulty];
            if (lv < ff.minLevel || lv > ff.maxLevel) continue;
            if (ff.onlyUnplayed && played != null && played.contains(s.id)) continue;
            out.add(s);
        }
        return out;
    }

    /** 从已筛选结果里随机抽一首；空列表返回 null。 */
    public static MaimaiData.Song randomPick(List<MaimaiData.Song> pool, Random rnd) {
        if (pool == null || pool.isEmpty()) return null;
        return pool.get((rnd == null ? new Random() : rnd).nextInt(pool.size()));
    }

    /** 按定数从高到低排（同定数按歌名）。 */
    public static void sortByLevelDesc(List<MaimaiData.Song> list, final int difficulty) {
        Collections.sort(list, (a, b) -> {
            int la = a.levels[difficulty], lb = b.levels[difficulty];
            if (la != lb) return lb - la;
            return a.title.compareToIgnoreCase(b.title);
        });
    }

    /** 出勤统计：天数 / 不同曲数 / 总次数 / 最难的一首（定数）。 */
    public static final class Stats {
        public int days;
        public int distinctSongs;
        public int totalPlays;
        public int hardestLevel;
    }

    public static Stats stats(List<MaimaiStore.Play> plays, List<MaimaiData.Song> allSongs) {
        Stats st = new Stats();
        if (plays == null) return st;
        java.util.Set<String> ids = new java.util.HashSet<>();
        java.util.Set<Long> days = new java.util.HashSet<>();
        java.util.Map<String, Integer> levelOf = new java.util.HashMap<>();
        if (allSongs != null) {
            for (MaimaiData.Song s : allSongs) levelOf.put(s.id, s.maxLevel());
        }
        for (MaimaiStore.Play p : plays) {
            st.totalPlays++;
            ids.add(p.songId);
            days.add(p.at / 86400000L);
            Integer lv = levelOf.get(p.songId);
            if (lv != null && lv > st.hardestLevel) st.hardestLevel = lv;
        }
        st.distinctSongs = ids.size();
        st.days = days.size();
        return st;
    }
}
