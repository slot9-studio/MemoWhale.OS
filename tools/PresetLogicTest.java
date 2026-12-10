package com.ryuulee.memowhale;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * PresetStore 的纯逻辑测试（2026-11-17）。
 *
 * 只测不需要 Context / 文件的部分：排序、计数、最近一条、时间格式。
 * 这些恰好是最容易错的地方 —— 尤其 `humanTime`：
 *   · 按"24 小时"算会把今天凌晨的记录说成"昨天"；
 *   · 手算纪元日会在跨年时错（12-31 → 01-01 会被算成好几天）。
 *
 * 所以时间一律**注入 now**，不依赖跑测试那一刻的真实时间。
 */
public class PresetLogicTest {

    static int pass = 0, fail = 0;

    static void ok(String what, boolean cond) {
        if (cond) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what); }
    }

    static void eq(String what, String got, String want) {
        boolean same = got == null ? want == null : got.equals(want);
        if (same) { pass++; System.out.println("  PASS  " + what + "  → " + got); }
        else { fail++; System.out.println("  FAIL  " + what + "  期望「" + want + "」实际「" + got + "」"); }
    }

    static long at(int y, int mo, int d, int h, int mi) {
        return LocalDateTime.of(y, mo, d, h, mi).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    static PresetStore.Data data() {
        PresetStore.Data d = new PresetStore.Data();
        d.presets.add(new PresetStore.Preset(1, "外出携带物品", "记一笔", 0, 0));
        d.presets.add(new PresetStore.Preset(2, "上课要带的", "", 0, 1));
        d.presets.add(new PresetStore.Preset(3, "客人来访", "", 0, 2));   // 一条都没有
        d.records.add(new PresetStore.Record(10, 1, "耳机", at(2026, 11, 17, 13, 42)));
        d.records.add(new PresetStore.Record(11, 1, "充电宝、耳机", at(2026, 11, 16, 9, 10)));
        d.records.add(new PresetStore.Record(12, 2, "书、作业", at(2026, 11, 17, 7, 30)));
        return d;
    }

    public static void main(String[] a) {

        System.out.println("=== 计数与最近一条 ===");
        PresetStore.Data d = data();
        ok("预设1 有 2 条", PresetStore.countOf(d, 1) == 2);
        ok("预设3 有 0 条", PresetStore.countOf(d, 3) == 0);
        eq("预设1 最近一条", PresetStore.latestOf(d, 1), "耳机");
        eq("预设3 最近一条（空）", PresetStore.latestOf(d, 3), "");
        eq("不存在的 id 不炸", PresetStore.latestOf(d, 999), "");

        System.out.println("\n=== 记录按时间倒序（新的在上）===");
        List<PresetStore.Record> rs = PresetStore.recordsOf(d, 1);
        ok("取到 2 条", rs.size() == 2);
        eq("第一条是最新的", rs.get(0).text, "耳机");
        ok("时间确实递减", rs.get(0).at > rs.get(1).at);

        System.out.println("\n=== 排序：收藏置顶，其余按 order（不再按用量浮顶，2026-11-30 用户改口）===");
        List<PresetStore.Preset> list = new ArrayList<>(d.presets);
        PresetStore.sortByUsage(d, list);
        eq("没有收藏时按 order 第一条", list.get(0).name, "外出携带物品");
        eq("第二条", list.get(1).name, "上课要带的");
        eq("第三条", list.get(2).name, "客人来访");
        // 把最后一条设成收藏 → 它必须跳到第一
        list.get(2).starred = true;
        PresetStore.sortByUsage(d, list);
        eq("收藏的跳到第一", list.get(0).name, "客人来访");

        System.out.println("\n=== 排序：都没收藏时按 order（稳定，不乱跳）===");
        PresetStore.Data tie = new PresetStore.Data();
        tie.presets.add(new PresetStore.Preset(7, "后建的", "", 0, 5));
        tie.presets.add(new PresetStore.Preset(8, "先建的", "", 0, 1));
        List<PresetStore.Preset> tl = new ArrayList<>(tie.presets);
        PresetStore.sortByUsage(tie, tl);
        eq("都是 0 条 → order 小的在前", tl.get(0).name, "先建的");

        // ────────────────────────────────────────────────────────────
        // humanTime：这里每一根钉子都是踩过的坑
        // ────────────────────────────────────────────────────────────
        long now = at(2026, 11, 17, 20, 0);      // 今晚 20:00

        System.out.println("\n=== 今天 / 昨天 / 前天 / N 天前 ===");
        eq("今天下午", PresetStore.humanTime(at(2026, 11, 17, 13, 42), now), "今天 13:42");
        eq("今天凌晨（不能算昨天）", PresetStore.humanTime(at(2026, 11, 17, 0, 5), now), "今天 00:05");
        eq("昨天", PresetStore.humanTime(at(2026, 11, 16, 9, 10), now), "昨天 09:10");
        eq("昨天 23:59", PresetStore.humanTime(at(2026, 11, 16, 23, 59), now), "昨天 23:59");
        eq("前天", PresetStore.humanTime(at(2026, 11, 15, 8, 0), now), "前天 08:00");
        eq("3 天前", PresetStore.humanTime(at(2026, 11, 14, 8, 0), now), "3 天前");

        System.out.println("\n=== 更早：本年给月-日，跨年给年月日 ===");
        eq("11-01（>7 天，本年）", PresetStore.humanTime(at(2026, 11, 1, 9, 0), now), "11-01");
        eq("去年 → 带年", PresetStore.humanTime(at(2025, 12, 31, 9, 0), now), "2025-12-31");

        System.out.println("\n=== 跨年边界（负控制：手算纪元日会在这里错）===");
        long newYear = at(2027, 1, 1, 10, 0);
        eq("12-31 对 01-01 是「昨天」", PresetStore.humanTime(at(2026, 12, 31, 23, 0), newYear), "昨天 23:00");
        eq("12-30 对 01-01 是「前天」", PresetStore.humanTime(at(2026, 12, 30, 10, 0), newYear), "前天 10:00");

        System.out.println("\n=== 跨月边界 ===");
        long mar1 = at(2026, 3, 1, 10, 0);
        eq("2-28 对 3-1 是「昨天」", PresetStore.humanTime(at(2026, 2, 28, 22, 0), mar1), "昨天 22:00");

        System.out.println("\n=== 负控制：坏输入不许炸 ===");
        eq("at=0 → 空串", PresetStore.humanTime(0, now), "");
        eq("at 为负 → 空串", PresetStore.humanTime(-1, now), "");
        boolean crashed = false;
        try {
            // 记录时间在未来（手机时钟往回跳过）——不能崩，落到"本年月-日"就行
            String s = PresetStore.humanTime(at(2026, 12, 25, 10, 0), now);
            ok("未来时间不崩，输出： " + s, s != null && !s.isEmpty());
        } catch (Throwable t) { crashed = true; }
        ok("未来时间没有抛异常", !crashed);

        System.out.println("\n=== 默认预设种子与 v1→v2 增量迁移 ===");
        PresetStore.Data fresh = new PresetStore.Data();
        ok("全新安装触发灌入", PresetStore.applyMissingDefaults(fresh, now));
        ok("全新安装共 13 个默认预设（v3 加了「灵感」）", fresh.presets.size() == 13);
        ok("seedVersion 升至 2", fresh.seedVersion == PresetStore.SEED_VERSION);
        ok("再次调用不重复添加", !PresetStore.applyMissingDefaults(fresh, now) && fresh.presets.size() == 13);

        // 2026-11-30（用户要求）：全新安装时「灵感」在最前、默认收藏
        PresetStore.Preset first = null;
        for (PresetStore.Preset q : fresh.presets) if (first == null || q.order < first.order) first = q;
        ok("灵感在最前", first != null && "灵感".equals(first.name));
        ok("灵感默认收藏", first != null && first.starred);

        PresetStore.Data v1User = new PresetStore.Data();
        v1User.seedVersion = 1;
        v1User.nextId = 10;
        v1User.presets.add(new PresetStore.Preset(1, "外出携带物品", "旧", 0, 0));
        // 假设老用户删掉了「客人来访」，并自己提前建了一个「快递 / 取件码」
        v1User.presets.add(new PresetStore.Preset(9, "快递 / 取件码", "自建", 0, 1));
        ok("v1 老用户升级触发补齐", PresetStore.applyMissingDefaults(v1User, now));
        ok("不复活已删的 v1 预设、不重复建同名 v2、补 v3「灵感」（2 + 7 + 1 = 10 个）", v1User.presets.size() == 10);
        // 模拟用户删掉一个新预设后再次加载：绝不复活
        v1User.presets.remove(v1User.presets.size() - 1);
        ok("用户删后再次加载不复活", !PresetStore.applyMissingDefaults(v1User, now) && v1User.presets.size() == 9);

        System.out.println("\n=== 手动上下调序与收藏字段 ===");
        PresetStore.Data mv = data();
        // 原本按使用次数：1(2条) -> 2(1条) -> 3(0条)；把 3 上移一次，应排到第 2 位并锁定 manualOrder
        ok("把 0 条的预设3 上移 1 位成功", PresetStore.movePresetInData(mv, 3, -1));
        ok("手动调序后 manualOrder=true", mv.manualOrder);
        List<PresetStore.Preset> mvOut = new ArrayList<>(mv.presets);
        PresetStore.sortForDisplay(mv, mvOut);
        eq("调序后第1仍是预设1", mvOut.get(0).name, "外出携带物品");
        eq("调序后第2变成预设3", mvOut.get(1).name, "客人来访");
        eq("调序后第3变成预设2", mvOut.get(2).name, "上课要带的");
        ok("顶项再上移返回 false", !PresetStore.movePresetInData(mv, 1, -1));
        ok("底项再下移返回 false", !PresetStore.movePresetInData(mv, 2, 1));

        System.out.println("\n结果: PASS=" + pass + "  FAIL=" + fail);
        if (fail > 0) System.exit(1);
    }
}