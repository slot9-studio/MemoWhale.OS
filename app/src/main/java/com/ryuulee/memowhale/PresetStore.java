package com.ryuulee.memowhale;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 「预设」的存储 —— 用户自己建的日常记录入口。
 *
 * ⚠️ 铁律（写在代码里，因为这是这个功能最容易搞坏的地方）：
 *   **这张表永远不参与圆桌判定。** `Constraints` 不许读它，`Memo.scenario` 也不许由它来填。
 *   用户可能瞎建一百个预设，那只是他记录的口袋，不是系统的判断依据。
 *
 * 为什么叫 Preset 不叫 Scenario：
 *   「情景」这个词在圆桌那边已经有主了（`Constraints` 自动判定的系统情景）。
 *   两套东西共用一个词，是 2026-11-17 差点推错设计的原因。**别再新建 Scenario 类。**
 *
 * 存储：`files/presets.json`，原子写（写 .tmp 再 rename），和 MemoStore 一样。
 */
public class PresetStore {

    private static final int VERSION = 1;
    public static final int SEED_VERSION = 3;
    private static final String FILE = "presets.json";

    /** 初版 4 个内置预设（v1）。 */
    static final String[][] DEFAULT_SEEDS_V1 = {
            {"外出携带物品", "今天带了什么，记一笔，别丢"},
            {"上课要带的", "书、作业、水杯…"},
            {"出差 / 住一晚", "证件、充电、换洗"},
            {"客人来访", "提前准备好什么"},
    };

    /** v2 扩充的 8 个高频日常口袋（老用户升级只补增这一批一次，删掉不复活）。 */
    static final String[][] DEFAULT_SEEDS_V2 = {
            {"买菜 / 补货清单", "快用完的日用品、零食、超市顺手买的"},
            {"快递 / 取件码", "驿站取件码、寄件单号、待拆包裹"},
            {"作业 / 截止日期", "哪科作业、几点交、别忘带交的材料"},
            {"随手灵感 / 脑洞", "突然冒出的点子、想做的项目、金句"},
            {"借出去 / 借来的", "借给谁什么、跟谁借了什么，别忘还"},
            {"身体 / 吃药记录", "几点吃了什么药、哪里不舒服、复查时间"},
            {"停车 / 放东西位置", "车停哪层哪区、证件钥匙塞哪个抽屉了"},
            {"种草 / 想看想买", "刷到的好物、想看的番剧电影、想玩的游戏"},
    };

    /**
     * v3（2026-11-30 用户要求）：最顶上固定一条「灵感」，并且**默认收藏**。
     * 用户以前是自己手建的，现在内置一条，位置钉在最前。
     */
    static final String INSPIRATION_NAME = "灵感";
    static final String INSPIRATION_DESC = "突然想到什么就往这儿一记";

    /** 一个预设：名字 + 一句话说明。用户可建可删，支持收藏与手动排序。 */
    public static class Preset {
        public long id;
        public String name = "";
        public String desc = "";
        public long created;
        public int order;          // 建立先后；用户手动调序后严格按此排
        public boolean starred = false;

        public Preset() { }

        public Preset(long id, String name, String desc, long created, int order) {
            this.id = id;
            this.name = name;
            this.desc = desc;
            this.created = created;
            this.order = order;
        }
    }

    /** 一条记录：**只有一行文本 + 时间**，不做结构化字段（v3 的决定）。 */
    public static class Record {
        public long id;
        public long pid;           // 属于哪个预设
        public String text = "";
        public long at;
        /** 2026-11-30：左滑打的标记 —— 0=无，1=圆圈（对），2=叉（不对）。 */
        public int mark = 0;
        /** 2026-12-03（指挥官要求）：这条记录也能带图。只存 MemoImageStore 里的文件名，JSON 键 "imgs"。 */
        public final List<String> images = new ArrayList<>();

        public Record() { }

        public Record(long id, long pid, String text, long at) {
            this.id = id;
            this.pid = pid;
            this.text = text;
            this.at = at;
        }
    }

    /** 一次读出来的全部数据。 */
    public static class Data {
        public long nextId = 1;
        public int seedVersion = 0;
        public boolean manualOrder = false;
        public final List<Preset> presets = new ArrayList<>();
        public final List<Record> records = new ArrayList<>();
    }

    private final File file;

    public PresetStore(Context ctx) {
        file = new File(ctx.getFilesDir(), FILE);
    }

    // ------------------------------------------------------------------ 读

    /**
     * 读全部。**文件不存在时给一套默认预设**（第一次装 App 就知道该点哪儿）。
     * 解析失败也走默认，不抛错——一个坏文件不该让整个 tab 打不开。
     */
    public Data load() {
        Data d = new Data();
        if (!file.exists()) {
            seed(d);
            save(d);
            return d;
        }
        try {
            JSONObject root = new JSONObject(new String(
                    java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8"));
            d.nextId = root.optLong("nextId", 1);
            // 老版本文件里没有 seedVersion 字段，视为 v1（只补增 v2 新默认项，不复活用户删过的 v1 项）
            d.seedVersion = root.optInt("seedVersion", 1);
            d.manualOrder = root.optBoolean("manualOrder", false);
            JSONArray ps = root.optJSONArray("presets");
            if (ps != null) {
                for (int i = 0; i < ps.length(); i++) {
                    JSONObject o = ps.getJSONObject(i);
                    Preset p = new Preset();
                    p.id = o.optLong("id");
                    p.name = o.optString("name", "");
                    p.desc = o.optString("desc", "");
                    p.created = o.optLong("created");
                    p.order = o.optInt("order", i);
                    p.starred = o.optBoolean("star", false);
                    d.presets.add(p);
                }
            }
            JSONArray rs = root.optJSONArray("records");
            if (rs != null) {
                for (int i = 0; i < rs.length(); i++) {
                    JSONObject o = rs.getJSONObject(i);
                    Record r = new Record();
                    r.id = o.optLong("id");
                    r.pid = o.optLong("pid");
                    r.text = o.optString("text", "");
                    r.at = o.optLong("at");
            r.mark = o.optInt("mark", 0);
                    org.json.JSONArray im = o.optJSONArray("imgs");
                    if (im != null) {
                        for (int k = 0; k < im.length(); k++) {
                            String n = im.optString(k, "");
                            if (n != null && !n.isEmpty()) r.images.add(n);
                        }
                    }
                    d.records.add(r);
                }
            }
            if (d.nextId < 1) d.nextId = 1;
            if (applyMissingDefaults(d, System.currentTimeMillis())) {
                save(d);
            }
            return d;
        } catch (Throwable t) {
            android.util.Log.i("PRESET", "presets.json 读不出来，回默认: " + t);
            seed(d);
            return d;
        }
    }

    /** 第一次安装灌入全套默认预设（v1 + v2 共 12 个）。 */
    private void seed(Data d) {
        d.seedVersion = 0;
        applyMissingDefaults(d, System.currentTimeMillis());
    }

    /**
     * 按 seedVersion 增量补齐内置默认预设（纯函数，可离线单测）：
     * - 全新安装（seedVersion == 0）：灌入 v1 + v2 全部 12 个默认预设；
     * - 老用户升级（seedVersion == 1）：保留原预设与记录不动，仅追加尚未同名的 v2 新增预设一次；
     * - 已是最新（seedVersion >= SEED_VERSION）：什么都不做，绝不复活用户自己删掉的预设。
     */
    public static boolean applyMissingDefaults(Data d, long now) {
        if (d == null || d.seedVersion >= SEED_VERSION) return false;
        int maxOrder = -1;
        for (Preset p : d.presets) {
            if (p.order > maxOrder) maxOrder = p.order;
        }
        int nextOrder = maxOrder + 1;
        if (d.seedVersion < 1) {
            nextOrder = appendSeedsIfAbsent(d, DEFAULT_SEEDS_V1, now, nextOrder);
        }
        if (d.seedVersion < 2) {
            appendSeedsIfAbsent(d, DEFAULT_SEEDS_V2, now, nextOrder);
        }
        if (d.seedVersion < 3) {
            // 「灵感」钉在最前 + 默认收藏；用户已经手建过同名的，就只补收藏和位置，不重复建
            int minOrder = Integer.MAX_VALUE;
            for (Preset q : d.presets) if (q.order < minOrder) minOrder = q.order;
            Preset found = null;
            for (Preset q : d.presets) if (INSPIRATION_NAME.equals(q.name)) { found = q; break; }
            if (found == null) {
                Preset ins = new Preset(d.nextId++, INSPIRATION_NAME, INSPIRATION_DESC, now,
                        minOrder == Integer.MAX_VALUE ? 0 : minOrder - 1);
                ins.starred = true;
                d.presets.add(ins);
            } else {
                found.starred = true;
                found.order = (minOrder == Integer.MAX_VALUE) ? 0 : minOrder - 1;
            }
        }
        d.seedVersion = SEED_VERSION;
        return true;
    }

    private static int appendSeedsIfAbsent(Data d, String[][] seeds, long now, int nextOrder) {
        for (String[] pair : seeds) {
            String name = pair[0];
            boolean exists = false;
            for (Preset p : d.presets) {
                if (name.equals(p.name)) { exists = true; break; }
            }
            if (!exists) {
                d.presets.add(new Preset(d.nextId++, name, pair[1], now, nextOrder++));
            }
        }
        return nextOrder;
    }

    // ------------------------------------------------------------------ 写

    public boolean save(Data d) {
        try {
            JSONObject root = new JSONObject();
            root.put("v", VERSION);
            root.put("seedVersion", d.seedVersion > 0 ? d.seedVersion : SEED_VERSION);
            if (d.manualOrder) root.put("manualOrder", true);
            root.put("nextId", d.nextId);
            JSONArray ps = new JSONArray();
            for (Preset p : d.presets) {
                JSONObject o = new JSONObject();
                o.put("id", p.id);
                o.put("name", p.name);
                o.put("desc", p.desc);
                o.put("created", p.created);
                o.put("order", p.order);
                if (p.starred) o.put("star", true);
                ps.put(o);
            }
            root.put("presets", ps);
            JSONArray rs = new JSONArray();
            for (Record r : d.records) {
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("pid", r.pid);
                o.put("text", r.text);
                o.put("at", r.at);
                if (r.mark != 0) o.put("mark", r.mark);
                if (r.images != null && !r.images.isEmpty()) {
                    org.json.JSONArray im = new org.json.JSONArray();
                    for (String n : r.images) if (n != null && !n.isEmpty()) im.put(n);
                    if (im.length() > 0) o.put("imgs", im);
                }
                rs.put(o);
            }
            root.put("records", rs);

            File tmp = new File(file.getParentFile(), FILE + ".tmp");
            java.nio.file.Files.write(tmp.toPath(), root.toString(2).getBytes("UTF-8"));
            return tmp.renameTo(file);
        } catch (Throwable t) {
            android.util.Log.i("PRESET", "写 presets.json 失败: " + t);
            return false;
        }
    }

    /** 新建一个预设；名字为空就用「新预设」。 */
    public Preset create(String name, String desc) {
        Data d = load();
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) n = "新预设";
        Preset p = new Preset(d.nextId++, n, desc == null ? "" : desc.trim(),
                System.currentTimeMillis(), d.presets.size());
        d.presets.add(p);
        save(d);
        return p;
    }

    /** 删预设：连它下面的记录一起删。 */
    public boolean remove(long pid) {
        Data d = load();
        boolean hit = false;
        for (int i = d.presets.size() - 1; i >= 0; i--) {
            if (d.presets.get(i).id == pid) { d.presets.remove(i); hit = true; }
        }
        if (!hit) return false;
        for (int i = d.records.size() - 1; i >= 0; i--) {
            if (d.records.get(i).pid == pid) d.records.remove(i);
        }
        return save(d);
    }

    /** 记一笔。**空文本不收**，只留一行字，不拆成多条。 */
    /** v1.2：带图记一条（图只存文件名；文字可以为空 —— 只有图也算一条）。 */
    public Record addRecord(long pid, String text, java.util.List<String> images) {
        String t = text == null ? "" : text.trim();
        boolean hasImg = images != null && !images.isEmpty();
        if (t.isEmpty() && !hasImg) return null;
        Data d = load();
        Record r = new Record(d.nextId++, pid, t, System.currentTimeMillis());
        if (hasImg) for (String n : images) if (n != null && !n.isEmpty()) r.images.add(n);
        d.records.add(r);
        save(d);
        return r;
    }

    public Record addRecord(long pid, String text) {
        String t = text == null ? "" : text.trim();
        if (t.isEmpty()) return null;
        Data d = load();
        Record r = new Record(d.nextId++, pid, t, System.currentTimeMillis());
        d.records.add(r);
        save(d);
        return r;
    }

    /**
     * 2026-12-10（指挥官要求）：编辑这条记录时，<b>文字和图片一起改</b>。
     * 图片只存文件名；传空列表表示把这条的图全清掉。文字与图不能同时为空。
     */
    public boolean updateRecord(long rid, String text, java.util.List<String> images) {
        String t = text == null ? "" : text.trim();
        boolean hasImg = images != null && !images.isEmpty();
        if (t.isEmpty() && !hasImg) return false;
        Data d = load();
        for (Record r : d.records) {
            if (r.id != rid) continue;
            r.text = t;
            r.images.clear();
            if (hasImg) {
                for (String n : images) if (n != null && !n.isEmpty()) r.images.add(n);
            }
            return save(d);
        }
        return false;
    }

    /** 改一条记录的文字（详情页那个「+」用）。 */
    public boolean updateRecordText(long rid, String text) {
        Data d = load();
        for (Record r : d.records) {
            if (r.id == rid) { r.text = text == null ? "" : text; return save(d); }
        }
        return false;
    }

    /** 给一条记录打标记：0 清除 / 1 圆圈 / 2 叉。 */
    public boolean markRecord(long rid, int mark) {
        Data d = load();
        for (Record r : d.records) {
            if (r.id == rid) { r.mark = mark; return save(d); }
        }
        return false;
    }

    public boolean removeRecord(long rid) {
        Data d = load();
        boolean hit = false;
        for (int i = d.records.size() - 1; i >= 0; i--) {
            if (d.records.get(i).id == rid) { d.records.remove(i); hit = true; }
        }
        return hit && save(d);
    }

    /** 切换某个预设的收藏状态，持久化到 presets.json。 */
    public boolean toggleStar(long pid) {
        Data d = load();
        boolean hit = false;
        for (Preset p : d.presets) {
            if (p.id == pid) {
                p.starred = !p.starred;
                hit = true;
                break;
            }
        }
        return hit && save(d);
    }

    /** 手动上下调整预设顺序（delta = -1 上移，+1 下移），持久化后记住用户手动顺序。 */
    public boolean move(long pid, int delta) {
        Data d = load();
        if (!movePresetInData(d, pid, delta)) return false;
        return save(d);
    }

    // ------------------------------------------------------- 纯逻辑（可离线测）

    /**
     * 在 Data 内部执行预设上下换位（纯逻辑，可离线单测）：
     * 首次手动调序时先按当前展示顺序落定 order，再交换目标与相邻项并锁定 manualOrder=true。
     */
    public static boolean movePresetInData(Data d, long pid, int delta) {
        if (d == null || (delta != -1 && delta != 1)) return false;
        List<Preset> ordered = new ArrayList<>(d.presets);
        sortForDisplay(d, ordered);
        int idx = -1;
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i).id == pid) { idx = i; break; }
        }
        int target = idx + delta;
        if (idx < 0 || target < 0 || target >= ordered.size()) return false;
        Collections.swap(ordered, idx, target);
        for (int i = 0; i < ordered.size(); i++) {
            ordered.get(i).order = i;
        }
        d.presets.clear();
        d.presets.addAll(ordered);
        d.manualOrder = true;
        return true;
    }

    /** 预设列表的展示排序：用户手动调过顺序则严格按 order；否则默认按使用频次自动浮顶。 */
    public static void sortForDisplay(final Data d, List<Preset> out) {
        if (d != null && d.manualOrder) {
            Collections.sort(out, new Comparator<Preset>() {
                @Override public int compare(Preset a, Preset b) {
                    return Integer.compare(a.order, b.order);
                }
            });
            return;
        }
        sortByUsage(d, out);
    }

    /** 某个预设有几条记录。 */
    public static int countOf(Data d, long pid) {
        int n = 0;
        for (Record r : d.records) if (r.pid == pid) n++;
        return n;
    }

    /** 某个预设的最近一条记录（没有就返回空串）。 */
    public static String latestOf(Data d, long pid) {
        Record best = null;
        for (Record r : d.records) {
            if (r.pid != pid) continue;
            if (best == null || r.at > best.at) best = r;
        }
        return best == null ? "" : best.text;
    }

    /** 某个预设的记录，**新的在上面**。 */
    public static List<Record> recordsOf(Data d, long pid) {
        List<Record> out = new ArrayList<>();
        for (Record r : d.records) if (r.pid == pid) out.add(r);
        Collections.sort(out, new Comparator<Record>() {
            @Override public int compare(Record a, Record b) { return Long.compare(b.at, a.at); }
        });
        return out;
    }

    /**
     * 预设的显示顺序：**记过条数多的在前**，条数相同时按建立的先后。
     * 用户不用管排序，「外出携带物品」这种高频的自然浮上来。
     */
    public static void sortByUsage(final Data d, List<Preset> out) {
        // 2026-11-30（用户改口）：不再按用量浮顶 —— 收藏的置顶，其余**保持原顺序**，
        // 用户自己用上下键调。方法名保留（调用点多，改名收益低）。
        Collections.sort(out, new Comparator<Preset>() {
            @Override public int compare(Preset a, Preset b) {
                if (a.starred != b.starred) return a.starred ? -1 : 1;
                return Integer.compare(a.order, b.order);
            }
        });
    }

    /**
     * 列表里那一小行时间：`今天 13:42` / `昨天 09:10` / `11-14`。
     *
     * 抽成纯函数是因为这里最容易错在**跨天**：
     * 凌晨 00:05 记的，到早上还该说"今天"，不能因为"同一天"按秒算就变成"昨天"。
     * 所以按**日历日**比，不按 24 小时比。
     *
     * @param at  记录时刻
     * @param now 现在（测试注入）
     */
    public static String humanTime(long at, long now) {
        if (at <= 0) return "";
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        java.time.LocalDateTime a = java.time.LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(at), zone);
        java.time.LocalDate nDay = java.time.LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(now), zone).toLocalDate();
        long dayDiff = java.time.temporal.ChronoUnit.DAYS.between(a.toLocalDate(), nDay);

        String hm = two(a.getHour()) + ":" + two(a.getMinute());
        if (dayDiff == 0) return "今天 " + hm;
        if (dayDiff == 1) return "昨天 " + hm;
        if (dayDiff == 2) return "前天 " + hm;
        if (dayDiff > 2 && dayDiff < 7) return dayDiff + " 天前";
        if (a.getYear() == nDay.getYear()) {
            return two(a.getMonthValue()) + "-" + two(a.getDayOfMonth());
        }
        return a.getYear() + "-" + two(a.getMonthValue()) + "-" + two(a.getDayOfMonth());
    }

    private static String two(int v) { return v < 10 ? "0" + v : String.valueOf(v); }
}