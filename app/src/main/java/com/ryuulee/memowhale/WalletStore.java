package com.ryuulee.memowhale;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * 钱包（2026-12-10 指挥官要求）：<b>只记金额，不做分类</b>；默认一天配额 50 元。
 *
 * <p>存储：{@code files/wallet.json}，原子写（tmp → fsync → rename），与其它 Store 一致。
 * <pre>{ "budgetDaily": 50.0, "nextId": 3, "items": [ {"id":1,"at":1765…,"amount":12.5} ] }</pre>
 */
public class WalletStore {

    private static final String FILE = "wallet.json";

    /** 一条记录 = 一个金额 + 时间（没有分类、没有备注）。 */
    public static class Item {
        public long id;
        public long at;
        public double amount;
    }

    /** 一次读出来的全部数据。 */
    public static class Data {
        /** 当前用的配额口径：day / week / month（2026-12-10 指挥官要求可切换）。 */
        public String mode = MODE_DAY;
        public double budgetDaily = 50.0;
        public double budgetWeekly = 350.0;
        public double budgetMonthly = 1500.0;
        public long nextId = 1;
        public final List<Item> items = new ArrayList<>();

        /** 当前口径对应的配额。 */
        public double budget() {
            if (MODE_WEEK.equals(mode)) return budgetWeekly;
            if (MODE_MONTH.equals(mode)) return budgetMonthly;
            return budgetDaily;
        }
    }

    public static final String MODE_DAY = "day";
    public static final String MODE_WEEK = "week";
    public static final String MODE_MONTH = "month";

    private final File file;

    public WalletStore(Context c) {
        file = new File(c.getFilesDir(), FILE);
    }

    public Data load() {
        Data d = new Data();
        try {
            if (!file.exists() || file.length() == 0) return d;
            String s = new String(Files.readAllBytes(file.toPath()), "UTF-8");
            JSONObject root = new JSONObject(s);
            d.mode = root.optString("mode", MODE_DAY);
            if (!MODE_WEEK.equals(d.mode) && !MODE_MONTH.equals(d.mode)) d.mode = MODE_DAY;
            d.budgetDaily = root.optDouble("budgetDaily", 50.0);
            if (d.budgetDaily <= 0) d.budgetDaily = 50.0;
            d.budgetWeekly = root.optDouble("budgetWeekly", d.budgetDaily * 7);
            if (d.budgetWeekly <= 0) d.budgetWeekly = d.budgetDaily * 7;
            d.budgetMonthly = root.optDouble("budgetMonthly", d.budgetDaily * 30);
            if (d.budgetMonthly <= 0) d.budgetMonthly = d.budgetDaily * 30;
            d.nextId = root.optLong("nextId", 1);
            JSONArray arr = root.optJSONArray("items");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    Item it = new Item();
                    it.id = o.optLong("id");
                    it.at = o.optLong("at");
                    it.amount = o.optDouble("amount", 0);
                    if (it.amount > 0) d.items.add(it);
                }
            }
        } catch (Throwable ignored) {
        }
        if (d.nextId < 1) d.nextId = 1;
        return d;
    }

    public boolean save(Data d) {
        try {
            JSONObject root = new JSONObject();
            root.put("mode", d.mode);
            root.put("budgetDaily", d.budgetDaily);
            root.put("budgetWeekly", d.budgetWeekly);
            root.put("budgetMonthly", d.budgetMonthly);
            root.put("nextId", d.nextId);
            JSONArray arr = new JSONArray();
            for (Item it : d.items) {
                JSONObject o = new JSONObject();
                o.put("id", it.id);
                o.put("at", it.at);
                o.put("amount", it.amount);
                arr.put(o);
            }
            root.put("items", arr);
            File tmp = new File(file.getParentFile(), FILE + ".tmp");
            java.io.FileOutputStream fos = new java.io.FileOutputStream(tmp);
            try {
                fos.write(root.toString(2).getBytes("UTF-8"));
                fos.flush();
                fos.getFD().sync();
            } finally {
                fos.close();
            }
            return tmp.renameTo(file);
        } catch (Throwable t) {
            return false;
        }
    }

    /** 记一笔（金额必须是正数）。 */
    public boolean add(double amount) {
        if (!(amount > 0)) return false;
        Data d = load();
        Item it = new Item();
        it.id = d.nextId++;
        it.at = System.currentTimeMillis();
        it.amount = Math.round(amount * 100) / 100.0;
        d.items.add(it);
        return save(d);
    }

    public boolean remove(long id) {
        Data d = load();
        for (int i = d.items.size() - 1; i >= 0; i--) {
            if (d.items.get(i).id == id) d.items.remove(i);
        }
        return save(d);
    }

    public boolean updateAmount(long id, double amount) {
        if (!(amount > 0)) return false;
        Data d = load();
        for (Item it : d.items) {
            if (it.id == id) {
                it.amount = Math.round(amount * 100) / 100.0;
                return save(d);
            }
        }
        return false;
    }

    /** 按当前口径设置配额（日/周/月各自独立）。 */
    public boolean setBudget(double v) {
        Data d = load();
        if (!(v > 0)) return false;
        if (MODE_WEEK.equals(d.mode)) d.budgetWeekly = v;
        else if (MODE_MONTH.equals(d.mode)) d.budgetMonthly = v;
        else d.budgetDaily = v;
        return save(d);
    }

    /** 切换配额口径：day / week / month。 */
    public boolean setMode(String mode) {
        Data d = load();
        if (MODE_WEEK.equals(mode) || MODE_MONTH.equals(mode)) d.mode = mode;
        else d.mode = MODE_DAY;
        return save(d);
    }

    /** 某一天已花（按本地自然日）。 */
    public static double daySum(List<Item> items, long dayMillis) {
        long from = dayStart(dayMillis);
        return sum(items, from, from + 86400000L);
    }

    // ---------------------------------------------------------------- 统计

    /** 某天 0 点的时间戳。 */
    public static long dayStart(long timeMillis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(timeMillis);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** 以"周一为一周开始"的第 0 点。 */
    public static long weekStart(long timeMillis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(dayStart(timeMillis));
        int dow = c.get(Calendar.DAY_OF_WEEK);       // 周日=1 … 周六=7
        int back = (dow == Calendar.SUNDAY) ? 6 : dow - Calendar.MONDAY;
        c.add(Calendar.DAY_OF_MONTH, -back);
        return c.getTimeInMillis();
    }

    /** 本月 1 号 0 点。 */
    public static long monthStart(long timeMillis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(dayStart(timeMillis));
        c.set(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    public static double sum(List<Item> items, long from, long to) {
        double s = 0;
        for (Item it : items) {
            if (it.at >= from && it.at < to) s += it.amount;
        }
        return Math.round(s * 100) / 100.0;
    }
}
