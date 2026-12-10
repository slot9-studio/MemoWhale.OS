package com.ryuulee.memowhale;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.ryuulee.memowhale.ui.PixelArt;
import com.ryuulee.memowhale.ui.PixelTransition;
import com.ryuulee.memowhale.ui.SkinPack;
import com.ryuulee.memowhale.ui.UiComponents;
import com.ryuulee.memowhale.ui.UiDrawables;
import com.ryuulee.memowhale.ui.UiTheme;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 面板五工具：舞萌 DX 小助手（三页面：谱面检索 / 随机谱面 / 收藏谱面）。
 *
 * <p>2026-12-01（4106）升级：
 * <ul>
 *   <li>移除打歌次数计数展示，改为「曲目备注」功能；</li>
 *   <li>曲目卡片支持丝滑 1:1 左滑平移（不压缩卡片，直接整体左移）露出右侧「＋」像素键，点击写备注；</li>
 *   <li>单击曲目卡片可在下方看到该曲目的全部备注，长按任意一条备注支持「编辑 / 删除」；</li>
 *   <li>保留真实浮点定数、范围/具体数字双模式筛选、出勤自动入收藏与全像素风弹窗。</li>
 * </ul>
 */
public class MaimaiActivity extends Activity {

    private static final String PREF_FAV = "memowhale_maimai_fav_v1";
    private static final String KEY_FAV_IDS = "fav_ids_json";
    private static final String KEY_SYNCED_PLAYS = "synced_play_ids_json";
    private static final String KEY_NOTES_MAP = "song_notes_json";

    private static final int PAGE_SEARCH = 0;
    private static final int PAGE_RANDOM = 1;
    private static final int PAGE_FAV = 2;

    /** 舞萌官方难度徽章配色：Basic绿 / Adv黄 / Exp红 / Master紫 / Re:Master白紫。 */
    private static final int[] DIFF_BG = {
        0xFF22A04A, 0xFFD99100, 0xFFE13352, 0xFF8B3FE8, 0xFFE9D5FF
    };
    private static final int[] DIFF_FG = {
        0xFFFFFFFF, 0xFF140D02, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF4C1D95
    };
    private static final String[] DIFF_SHORT = { "BAS", "ADV", "EXP", "MAS", "Re" };

    /** 单条曲目备注（手元/难点/配置备忘）。 */
    private static final class SongNote {
        long id;
        String text;
        long at;
        SongNote(long id, String text, long at) {
            this.id = id;
            this.text = text;
            this.at = at;
        }
    }

    /**
     * 定数筛选器（支持双模式：范围 / 具体数字，兼容小数与 14+ 写法）。
     */
    private static final class LevelFilter {
        boolean exactMode = false;
        String rawMin = "1";
        String rawMax = "15";
        String rawExact = "14";
        float minC = 1.0f;
        float maxC = 15.0f;

        void reset() {
            exactMode = false;
            rawMin = "1";
            rawMax = "15";
            rawExact = "14";
            minC = 1.0f;
            maxC = 15.0f;
        }

        boolean isDefaultAll() {
            return !exactMode && minC <= 1.005f && maxC >= 14.995f;
        }

        String chipText() {
            if (isDefaultAll()) return "定数:1~15";
            if (exactMode) return "定数:" + rawExact.trim();
            return "定数:" + rawMin.trim() + "~" + rawMax.trim();
        }

        boolean matches(float c) {
            if (c <= 0f) return false;
            return c >= minC - 0.005f && c <= maxC + 0.005f;
        }

        static float[] parseRange(String minStr, String maxStr) {
            float lo = parseEndpoint(minStr, true, 1.0f);
            float hi = parseEndpoint(maxStr, false, 15.0f);
            if (lo > hi) {
                float t = lo; lo = hi; hi = t;
            }
            return new float[]{ lo, hi };
        }

        static float[] parseExact(String raw) {
            String s = cleanNumToken(raw);
            if (s.isEmpty()) return new float[]{ 1.0f, 15.0f };
            boolean plus = s.endsWith("+");
            if (plus) s = s.substring(0, s.length() - 1).trim();
            boolean hasDot = s.contains(".");
            float v;
            try {
                v = Float.parseFloat(s);
            } catch (Throwable t) {
                return null;
            }
            v = Math.max(1.0f, Math.min(15.0f, v));
            if (hasDot) {
                float r = Math.round(v * 10f) / 10f;
                return new float[]{ r, r };
            }
            int iv = Math.round(v);
            if (iv >= 15) return new float[]{ 15.0f, 15.0f };
            if (plus) {
                if (iv >= 7) return new float[]{ iv + 0.6f, iv + 0.9f };
                return new float[]{ iv + 0.5f, iv + 0.9f };
            }
            if (iv >= 7) {
                return new float[]{ (float) iv, iv + 0.5f };
            }
            return new float[]{ (float) iv, iv + 0.9f };
        }

        private static float parseEndpoint(String raw, boolean isMin, float fallback) {
            String s = cleanNumToken(raw);
            if (s.isEmpty()) return fallback;
            boolean plus = s.endsWith("+");
            if (plus) s = s.substring(0, s.length() - 1).trim();
            boolean hasDot = s.contains(".");
            float v;
            try {
                v = Float.parseFloat(s);
            } catch (Throwable t) {
                return fallback;
            }
            v = Math.max(1.0f, Math.min(15.0f, v));
            if (hasDot) return Math.round(v * 10f) / 10f;
            int iv = Math.round(v);
            if (iv >= 15) return 15.0f;
            if (plus) return isMin ? (iv + 0.6f) : (iv + 0.9f);
            if (isMin) return (float) iv;
            return (iv >= 7) ? (iv + 0.5f) : (iv + 0.9f);
        }

        private static String cleanNumToken(String raw) {
            if (raw == null) return "";
            return raw.trim().replace("＋", "+").replace("。", ".");
        }
    }

    private SkinPack sp;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService imgExec = Executors.newSingleThreadExecutor();
    private final Random rnd = new Random();
    private final DecelerateInterpolator snapInterpolator = new DecelerateInterpolator(2.2f);
    private int touchSlop;

    private LruCache<String, Bitmap> coverCache;
    private List<MaimaiData.Song> allSongs = new ArrayList<>();
    private final Map<String, MaimaiData.Song> songById = new HashMap<>();
    private List<String> allVersions = new ArrayList<>();
    private List<String> allGenres = new ArrayList<>();
    private MaimaiStore playStore;
    private final Set<String> playedIds = new LinkedHashSet<>();

    /** 收藏的曲目 ID（按最新收藏/出勤排在最前，独立持久化）。 */
    private final List<String> favOrder = new ArrayList<>();
    private final Set<String> favSet = new LinkedHashSet<>();
    /** 每首曲目的备注列表（songId -> List<SongNote>）。 */
    private final Map<String, List<SongNote>> notesMap = new HashMap<>();

    /** 当前左滑露出的卡片与「＋」抽屉（同屏只开一张，滑动/点击立即收起）。 */
    private String openSwipeKey = null;
    private View openSwipeCard = null;
    private View openSwipeDrawer = null;
    /** 当前单击展开在卡片下方查看备注的条目键集合。 */
    private final Set<String> expandedKeys = new LinkedHashSet<>();

    private int activePage = PAGE_SEARCH;
    private Button tabSearch, tabRandom, tabFav;
    private FrameLayout pageHost;

    // ---- 页面一：谱面检索状态 ----
    private String searchKw = "";
    private int searchDiff = -1;
    private final LevelFilter searchLevel = new LevelFilter();
    private String searchCabinet = "";
    private String searchGenre = "";
    private String searchVersion = "";
    private boolean searchSortDesc = false;
    private final List<MaimaiData.Song> searchShown = new ArrayList<>();
    private SongAdapter searchAdapter;
    private ListView searchListView;
    private TextView searchCountView;
    private LinearLayout searchChipRow;

    // ---- 页面二：随机谱面器状态 ----
    private int rndDiff = 3;
    private final LevelFilter rndLevel = new LevelFilter();
    private String rndCabinet = "";
    private String rndGenre = "";
    private String rndVersion = "";
    private boolean rndOnlyFav = false;
    private boolean rndOnlyUnplayed = false;
    private boolean rolling = false;
    private final List<MaimaiData.Song> rndPicked = new ArrayList<>();
    private ScrollView rndScrollView;
    private TextView rndPoolView;
    private LinearLayout rndChipRow;
    private LinearLayout rndResultBox;
    private Button rndOneBtn, rndThreeBtn;

    // ---- 页面三：收藏页状态 ----
    private String favKw = "";
    private boolean favSortDesc = false;
    private final List<MaimaiData.Song> favShown = new ArrayList<>();
    private SongAdapter favAdapter;
    private ListView favListView;
    private TextView favCountView;
    private TextView favEmptyView;
    private Button favSortBtn;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = UiTheme.current();
        UiTheme.applySystemBars(this, sp);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        playStore = new MaimaiStore(this);
        coverCache = new LruCache<String, Bitmap>(120);

        allSongs = MaimaiData.all(this);
        for (MaimaiData.Song s : allSongs) songById.put(s.id, s);
        allVersions = MaimaiData.versions(allSongs);
        allGenres = MaimaiData.genres(allSongs);
        reloadPlayedIds();
        loadFavoritesAndMergePlays();
        loadNotes();

        buildUi();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        mainHandler.removeCallbacksAndMessages(null);
        imgExec.shutdownNow();
    }

    private void reloadPlayedIds() {
        playedIds.clear();
        playedIds.addAll(playStore.playedIds());
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackground(PixelArt.hackerCanvasBg(this, sp));
        if (sp.ambientGlow && sp.ambientGlowAlpha > 0) {
            root.addView(new PixelArt.AmbientNeonGlowView(this, sp),
                    new FrameLayout.LayoutParams(-1, -1));
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // ---- 顶栏 ----
        LinearLayout bar = new LinearLayout(this);
        bar.setBackground(UiDrawables.topBar(this, sp));
        bar.setPadding(dp(10), dp(12), dp(14), dp(sp.spaceLg));
        bar.setGravity(Gravity.CENTER_VERTICAL);

        Button back = new Button(this);
        back.setText("‹ 返回");
        back.setAllCaps(false);
        back.setStateListAnimator(null);
        back.setTextSize(sp.bodySize - 1f);
        UiTheme.applyTypeface(back, sp, true);
        back.setTextColor(sp.text);
        back.setBackground(PixelArt.pixelButton(this, sp, sp.inset(), sp.borderStrong(),
                SkinPack.withAlpha(sp.accent, 0x22), sp.neutralPressed(), true));
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, dp(36));
        blp.setMargins(0, 0, dp(10), 0);
        bar.addView(back, blp);

        TextView title = new TextView(this);
        title.setText("舞萌小助手");
        UiComponents.styleTopTitle(title, sp, sp.titleSize + 2);
        bar.addView(title);

        TextView badge = UiComponents.techBadge(this, sp, "MAIMAI // DX",
                0xFF60A5FA, SkinPack.withAlpha(0xFF60A5FA, 0x28), 0xFF60A5FA);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(-2, -2);
        glp.setMargins(dp(10), 0, 0, 0);
        bar.addView(badge, glp);
        col.addView(bar, new LinearLayout.LayoutParams(-1, -2));

        // ---- 三页面切换 Tab：谱面检索 / 随机谱面 / 收藏 ----
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        tabRow.setPadding(dp(10), dp(8), dp(10), dp(6));

        tabSearch = makeTabBtn("🔍 谱面检索", PAGE_SEARCH);
        tabRandom = makeTabBtn("🎲 随机谱面", PAGE_RANDOM);
        tabFav = makeTabBtn("★ 收藏 (" + favSet.size() + ")", PAGE_FAV);

        LinearLayout.LayoutParams t1 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        t1.setMargins(0, 0, dp(5), 0);
        tabRow.addView(tabSearch, t1);
        LinearLayout.LayoutParams t2 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        t2.setMargins(dp(2), 0, dp(2), 0);
        tabRow.addView(tabRandom, t2);
        LinearLayout.LayoutParams t3 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        t3.setMargins(dp(5), 0, 0, 0);
        tabRow.addView(tabFav, t3);
        col.addView(tabRow, new LinearLayout.LayoutParams(-1, -2));

        pageHost = new FrameLayout(this);
        col.addView(pageHost, new LinearLayout.LayoutParams(-1, 0, 1f));

        col.addView(BottomBar.build(this, BottomBar.TOOLBOX), new LinearLayout.LayoutParams(-1, -2));
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        PixelTransition.playIfNeeded(this);

        switchPage(PAGE_SEARCH);
    }

    private Button makeTabBtn(String text, final int page) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setSingleLine(true);
        b.setTextSize(sp.metaSize);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        UiTheme.applyTypeface(b, sp, true);
        b.setOnClickListener(v -> switchPage(page));
        return b;
    }

    private void switchPage(int page) {
        closeOpenSwipe(false);
        activePage = page;
        updateTabStyles();
        pageHost.removeAllViews();
        if (page == PAGE_SEARCH) {
            pageHost.addView(buildSearchPage(), new FrameLayout.LayoutParams(-1, -1));
        } else if (page == PAGE_RANDOM) {
            pageHost.addView(buildRandomPage(), new FrameLayout.LayoutParams(-1, -1));
        } else {
            pageHost.addView(buildFavPage(), new FrameLayout.LayoutParams(-1, -1));
        }
    }

    private void updateTabStyles() {
        styleTab(tabSearch, activePage == PAGE_SEARCH, sp.accentAlt);
        styleTab(tabRandom, activePage == PAGE_RANDOM, sp.accent);
        styleTab(tabFav, activePage == PAGE_FAV, 0xFFFFD166);
        if (tabFav != null) tabFav.setText("★ 收藏 (" + favSet.size() + ")");
    }

    private void styleTab(Button b, boolean active, int accent) {
        if (b == null) return;
        b.setTextColor(active ? 0xFF0B0A14 : sp.textMuted);
        b.setBackground(PixelArt.pixelButton(this, sp,
                active ? accent : sp.inset(),
                active ? accent : sp.borderStrong(),
                SkinPack.withAlpha(accent, 0x44), sp.neutralPressed(), true));
    }

    private void closeOpenSwipe(boolean animate) {
        openSwipeKey = null;
        if (openSwipeCard != null) {
            View cv = openSwipeCard;
            View dv = openSwipeDrawer;
            openSwipeCard = null;
            openSwipeDrawer = null;
            if (animate) {
                cv.animate().translationX(0f).setDuration(170L)
                        .setInterpolator(snapInterpolator).start();
                if (dv != null) {
                    dv.animate().alpha(0f).setDuration(140L)
                            .withEndAction(() -> dv.setVisibility(View.INVISIBLE)).start();
                }
            } else {
                cv.animate().cancel();
                cv.setTranslationX(0f);
                if (dv != null) {
                    dv.animate().cancel();
                    dv.setAlpha(0f);
                    dv.setVisibility(View.INVISIBLE);
                }
            }
        }
    }

    // =========================================================================
    // 页面一：🔍 谱面检索
    // =========================================================================

    private View buildSearchPage() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(10), dp(2), dp(10), dp(6));

        final EditText kwInput = new EditText(this);
        kwInput.setHint("搜歌名 / 曲师（共 " + allSongs.size() + " 首）");
        kwInput.setText(searchKw);
        kwInput.setSingleLine(true);
        kwInput.setTextSize(sp.bodySize - 0.5f);
        UiComponents.styleEditText(kwInput, this, sp, sp.accentAlt);
        kwInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                searchKw = s == null ? "" : s.toString();
                refreshSearchList();
            }
        });
        box.addView(kwInput, new LinearLayout.LayoutParams(0, dp(42), 1f));

        Button clearBtn = makeChip("重置", false, sp.textMuted);
        clearBtn.setOnClickListener(v -> {
            searchKw = "";
            searchDiff = -1;
            searchLevel.reset();
            searchCabinet = "";
            searchGenre = "";
            searchVersion = "";
            searchSortDesc = false;
            kwInput.setText("");
            renderSearchChips();
            refreshSearchList();
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-2, dp(40));
        clp.setMargins(dp(6), 0, 0, 0);
        box.addView(clearBtn, clp);
        wrap.addView(box, new LinearLayout.LayoutParams(-1, -2));

        HorizontalScrollView hScroll = new HorizontalScrollView(this);
        hScroll.setHorizontalScrollBarEnabled(false);
        hScroll.setPadding(dp(10), 0, dp(10), dp(4));
        hScroll.setClipToPadding(false);
        searchChipRow = new LinearLayout(this);
        searchChipRow.setOrientation(LinearLayout.HORIZONTAL);
        searchChipRow.setGravity(Gravity.CENTER_VERTICAL);
        hScroll.addView(searchChipRow);
        renderSearchChips();
        wrap.addView(hScroll, new LinearLayout.LayoutParams(-1, -2));

        searchCountView = new TextView(this);
        searchCountView.setTextSize(Math.max(10f, sp.metaSize - 1f));
        UiTheme.applyTypeface(searchCountView, sp, false);
        searchCountView.setTextColor(sp.textMuted);
        searchCountView.setPadding(dp(12), dp(2), dp(12), dp(4));
        wrap.addView(searchCountView, new LinearLayout.LayoutParams(-1, -2));

        searchListView = new ListView(this);
        searchListView.setDivider(new ColorDrawable(Color.TRANSPARENT));
        searchListView.setDividerHeight(dp(7));
        searchListView.setPadding(dp(10), dp(2), dp(10), dp(18));
        searchListView.setClipToPadding(false);
        searchListView.setSelector(android.R.color.transparent);
        searchListView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int scrollState) {
                if (scrollState == SCROLL_STATE_TOUCH_SCROLL) closeOpenSwipe(true);
            }
            @Override public void onScroll(AbsListView v, int f, int vis, int tot) { }
        });
        searchAdapter = new SongAdapter(searchShown, false, searchListView);
        searchListView.setAdapter(searchAdapter);
        wrap.addView(searchListView, new LinearLayout.LayoutParams(-1, 0, 1f));

        refreshSearchList();
        return wrap;
    }

    private void renderSearchChips() {
        if (searchChipRow == null) return;
        searchChipRow.removeAllViews();

        String diffTxt = (searchDiff < 0) ? "难度:全部" : ("难度:" + DIFF_SHORT[searchDiff]);
        addFilterChip(searchChipRow, diffTxt, searchDiff >= 0,
                searchDiff >= 0 ? DIFF_BG[searchDiff] : sp.accentAlt, v -> pickDifficultyDialog(true));

        addFilterChip(searchChipRow, searchLevel.chipText(), !searchLevel.isDefaultAll(), sp.ok,
                v -> showLevelFilterDialog(true));

        String cabTxt = searchCabinet.isEmpty() ? "机种:全部" : ("机种:" + searchCabinet);
        addFilterChip(searchChipRow, cabTxt, !searchCabinet.isEmpty(), 0xFF60A5FA, v -> {
            if (searchCabinet.isEmpty()) searchCabinet = "DX";
            else if ("DX".equals(searchCabinet)) searchCabinet = "SD";
            else searchCabinet = "";
            renderSearchChips();
            refreshSearchList();
        });

        String gTxt = searchGenre.isEmpty() ? "分类 ▾" : ("分类:" + shortLabel(searchGenre, 5));
        addFilterChip(searchChipRow, gTxt, !searchGenre.isEmpty(), sp.accent,
                v -> showPixelOptionPicker("选择分类", allGenres, searchGenre, true, val -> {
                    searchGenre = val;
                    renderSearchChips();
                    refreshSearchList();
                }));

        String vTxt = searchVersion.isEmpty() ? "版本 ▾" : ("版本:" + shortLabel(searchVersion, 6));
        addFilterChip(searchChipRow, vTxt, !searchVersion.isEmpty(), sp.accentPink,
                v -> showPixelOptionPicker("选择版本", allVersions, searchVersion, true, val -> {
                    searchVersion = val;
                    renderSearchChips();
                    refreshSearchList();
                }));

        addFilterChip(searchChipRow, searchSortDesc ? "排序:定数↓" : "排序:默认",
                searchSortDesc, 0xFFFFD166, v -> {
                    searchSortDesc = !searchSortDesc;
                    renderSearchChips();
                    refreshSearchList();
                });
    }

    private void refreshSearchList() {
        closeOpenSwipe(false);
        searchShown.clear();
        List<MaimaiData.Song> result = querySongs(searchKw, searchDiff, searchLevel,
                searchCabinet, searchGenre, searchVersion, false, false);
        if (searchSortDesc) {
            sortByConstantDesc(result, searchDiff);
        }
        searchShown.addAll(result);
        if (searchAdapter != null) searchAdapter.notifyDataSetChanged();
        if (searchCountView != null) {
            searchCountView.setText("匹配 " + searchShown.size() + " 首 · 左滑「＋」写备注 · 轻点看备注 · 长按收藏");
        }
    }

    // =========================================================================
    // 页面二：🎲 随机谱面器
    // =========================================================================

    private View buildRandomPage() {
        rndScrollView = new ScrollView(this);
        rndScrollView.setClipToPadding(false);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(10), dp(4), dp(10), dp(22));

        LinearLayout filterCard = new LinearLayout(this);
        filterCard.setOrientation(LinearLayout.VERTICAL);
        filterCard.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), sp.accent));
        filterCard.setPadding(dp(12), dp(10), dp(12), dp(12));

        TextView head = new TextView(this);
        head.setText("抽歌条件（定数支持范围 1~15 / 14 / 14+ / 14.7）");
        head.setTextSize(Math.max(10.5f, sp.metaSize - 0.5f));
        UiTheme.applyTypeface(head, sp, true);
        head.setTextColor(sp.textMuted);
        filterCard.addView(head);

        HorizontalScrollView hScroll = new HorizontalScrollView(this);
        hScroll.setHorizontalScrollBarEnabled(false);
        hScroll.setPadding(0, dp(8), 0, dp(6));
        rndChipRow = new LinearLayout(this);
        rndChipRow.setOrientation(LinearLayout.HORIZONTAL);
        hScroll.addView(rndChipRow);
        filterCard.addView(hScroll, new LinearLayout.LayoutParams(-1, -2));

        rndPoolView = new TextView(this);
        rndPoolView.setTextSize(sp.metaSize);
        UiTheme.applyTypeface(rndPoolView, sp, true);
        rndPoolView.setTextColor(sp.ok);
        rndPoolView.setPadding(0, dp(2), 0, dp(10));
        filterCard.addView(rndPoolView);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        rndOneBtn = new Button(this);
        rndOneBtn.setText("🎲 随机一首");
        rndOneBtn.setAllCaps(false);
        rndOneBtn.setStateListAnimator(null);
        rndOneBtn.setTextSize(sp.bodySize);
        UiComponents.stylePrimaryButton(rndOneBtn, this, sp);
        rndOneBtn.setOnClickListener(v -> startRandomPick(1));
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, dp(44), 1.15f);
        lp1.setMargins(0, 0, dp(8), 0);
        btnRow.addView(rndOneBtn, lp1);

        rndThreeBtn = new Button(this);
        rndThreeBtn.setText("✦ 抽 3 首 (1 PC)");
        rndThreeBtn.setAllCaps(false);
        rndThreeBtn.setStateListAnimator(null);
        rndThreeBtn.setTextSize(sp.bodySize - 0.5f);
        UiComponents.styleCyanButton(rndThreeBtn, this, sp);
        rndThreeBtn.setOnClickListener(v -> startRandomPick(3));
        btnRow.addView(rndThreeBtn, new LinearLayout.LayoutParams(0, dp(44), 1f));
        filterCard.addView(btnRow, new LinearLayout.LayoutParams(-1, -2));

        page.addView(filterCard, new LinearLayout.LayoutParams(-1, -2));

        rndResultBox = new LinearLayout(this);
        rndResultBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams resLp = new LinearLayout.LayoutParams(-1, -2);
        resLp.setMargins(0, dp(12), 0, 0);
        page.addView(rndResultBox, resLp);

        renderRandomChips();
        updateRandomPoolCount();
        renderRandomResults();

        rndScrollView.addView(page);
        return rndScrollView;
    }

    private void renderRandomChips() {
        if (rndChipRow == null) return;
        rndChipRow.removeAllViews();

        String diffTxt = (rndDiff < 0) ? "难度:全部" : ("难度:" + DIFF_SHORT[rndDiff]);
        addFilterChip(rndChipRow, diffTxt, rndDiff >= 0,
                rndDiff >= 0 ? DIFF_BG[rndDiff] : sp.accentAlt, v -> pickDifficultyDialog(false));

        addFilterChip(rndChipRow, rndLevel.chipText(), !rndLevel.isDefaultAll(), sp.ok,
                v -> showLevelFilterDialog(false));

        String cabTxt = rndCabinet.isEmpty() ? "机种:全部" : ("机种:" + rndCabinet);
        addFilterChip(rndChipRow, cabTxt, !rndCabinet.isEmpty(), 0xFF60A5FA, v -> {
            if (rndCabinet.isEmpty()) rndCabinet = "DX";
            else if ("DX".equals(rndCabinet)) rndCabinet = "SD";
            else rndCabinet = "";
            renderRandomChips();
            updateRandomPoolCount();
        });

        addFilterChip(rndChipRow, rndOnlyFav ? "★ 仅抽收藏:开" : "★ 仅抽收藏",
                rndOnlyFav, 0xFFFFD166, v -> {
                    rndOnlyFav = !rndOnlyFav;
                    renderRandomChips();
                    updateRandomPoolCount();
                });

        addFilterChip(rndChipRow, rndOnlyUnplayed ? "未打过:开" : "仅未打过",
                rndOnlyUnplayed, sp.accentPink, v -> {
                    rndOnlyUnplayed = !rndOnlyUnplayed;
                    renderRandomChips();
                    updateRandomPoolCount();
                });

        String gTxt = rndGenre.isEmpty() ? "分类 ▾" : ("分类:" + shortLabel(rndGenre, 5));
        addFilterChip(rndChipRow, gTxt, !rndGenre.isEmpty(), sp.accent,
                v -> showPixelOptionPicker("抽歌分类", allGenres, rndGenre, true, val -> {
                    rndGenre = val;
                    renderRandomChips();
                    updateRandomPoolCount();
                }));

        String vTxt = rndVersion.isEmpty() ? "版本 ▾" : ("版本:" + shortLabel(rndVersion, 6));
        addFilterChip(rndChipRow, vTxt, !rndVersion.isEmpty(), sp.accentAlt,
                v -> showPixelOptionPicker("抽歌版本", allVersions, rndVersion, true, val -> {
                    rndVersion = val;
                    renderRandomChips();
                    updateRandomPoolCount();
                }));
    }

    private List<MaimaiData.Song> currentRandomPool() {
        return querySongs("", rndDiff, rndLevel, rndCabinet, rndGenre, rndVersion,
                rndOnlyFav, rndOnlyUnplayed);
    }

    private void updateRandomPoolCount() {
        if (rndPoolView == null) return;
        int n = currentRandomPool().size();
        rndPoolView.setText("当前候选池：" + n + " 首" + (n == 0 ? "（放宽一点筛选条件吧！）" : ""));
        rndPoolView.setTextColor(n == 0 ? 0xFFFF6B7A : sp.ok);
    }

    private void startRandomPick(final int count) {
        if (rolling) return;
        closeOpenSwipe(false);
        final List<MaimaiData.Song> pool = currentRandomPool();
        if (pool.isEmpty()) {
            Toast.makeText(this, "当前筛选条件下没有符合的谱面哦", Toast.LENGTH_SHORT).show();
            return;
        }
        rolling = true;
        if (rndOneBtn != null) rndOneBtn.setText("抽歌中…");

        long[] delays = { 0, 50, 105, 165, 235, 315, 410, 520, 650, 810 };
        for (int i = 0; i < delays.length; i++) {
            final boolean last = (i == delays.length - 1);
            mainHandler.postDelayed(() -> {
                rndPicked.clear();
                if (count == 1 || pool.size() == 1) {
                    MaimaiData.Song p = MaimaiOps.randomPick(pool, rnd);
                    if (p != null) rndPicked.add(p);
                } else {
                    List<MaimaiData.Song> copy = new ArrayList<>(pool);
                    Collections.shuffle(copy, rnd);
                    int take = Math.min(count, copy.size());
                    for (int k = 0; k < take; k++) rndPicked.add(copy.get(k));
                }
                renderRandomResults();
                if (last) {
                    rolling = false;
                    if (rndOneBtn != null) rndOneBtn.setText("🎲 随机一首");
                }
            }, delays[i]);
        }
    }

    private void renderRandomResults() {
        if (rndResultBox == null) return;
        closeOpenSwipe(false);
        rndResultBox.removeAllViews();
        if (rndPicked.isEmpty()) {
            TextView emptyTip = new TextView(this);
            emptyTip.setText("还没抽歌～\n\n点「随机一首」或「抽 3 首 (1 PC)」\n立刻决定下一把打什么！");
            UiComponents.styleEmptyView(emptyTip, this, sp);
            emptyTip.setPadding(dp(16), dp(36), dp(16), dp(36));
            rndResultBox.addView(emptyTip);
            return;
        }

        for (int i = 0; i < rndPicked.size(); i++) {
            final MaimaiData.Song s = rndPicked.get(i);
            View card = buildSwipeableSongItem(s, rndDiff,
                    rndPicked.size() > 1 ? ("TRACK 0" + (i + 1)) : "★ 本轮命中",
                    rndScrollView, "rnd_" + i + "_" + s.id);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, 0, 0, dp(10));
            rndResultBox.addView(card, lp);
        }
    }

    // =========================================================================
    // 页面三：★ 收藏谱面（包含手动收藏 + 记录过出勤的曲目）
    // =========================================================================

    private View buildFavPage() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(10), dp(2), dp(10), dp(6));

        EditText kw = new EditText(this);
        kw.setHint("在收藏里搜索…");
        kw.setText(favKw);
        kw.setSingleLine(true);
        kw.setTextSize(sp.bodySize - 0.5f);
        UiComponents.styleEditText(kw, this, sp, 0xFFFFD166);
        kw.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                favKw = s == null ? "" : s.toString();
                refreshFavList();
            }
        });
        topBar.addView(kw, new LinearLayout.LayoutParams(0, dp(42), 1f));

        favSortBtn = makeChip(favSortDesc ? "定数↓" : "最近", favSortDesc, 0xFFFFD166);
        favSortBtn.setOnClickListener(v -> {
            favSortDesc = !favSortDesc;
            favSortBtn.setText(favSortDesc ? "定数↓" : "最近");
            refreshFavList();
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-2, dp(40));
        slp.setMargins(dp(6), 0, 0, 0);
        topBar.addView(favSortBtn, slp);

        Button pickFavBtn = makeChip("🎲 抽一首", true, sp.accent);
        pickFavBtn.setOnClickListener(v -> {
            if (favSet.isEmpty()) {
                Toast.makeText(this, "收藏夹还是空的，去检索页长按曲目加入吧！", Toast.LENGTH_SHORT).show();
                return;
            }
            rndOnlyFav = true;
            rndDiff = -1;
            rndLevel.reset();
            switchPage(PAGE_RANDOM);
            startRandomPick(1);
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-2, dp(40));
        plp.setMargins(dp(6), 0, 0, 0);
        topBar.addView(pickFavBtn, plp);
        wrap.addView(topBar, new LinearLayout.LayoutParams(-1, -2));

        favCountView = new TextView(this);
        favCountView.setTextSize(Math.max(10f, sp.metaSize - 1f));
        UiTheme.applyTypeface(favCountView, sp, false);
        favCountView.setTextColor(sp.textMuted);
        favCountView.setPadding(dp(12), dp(2), dp(12), dp(4));
        wrap.addView(favCountView, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout listArea = new FrameLayout(this);
        favListView = new ListView(this);
        favListView.setDivider(new ColorDrawable(Color.TRANSPARENT));
        favListView.setDividerHeight(dp(7));
        favListView.setPadding(dp(10), dp(2), dp(10), dp(18));
        favListView.setClipToPadding(false);
        favListView.setSelector(android.R.color.transparent);
        favListView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int scrollState) {
                if (scrollState == SCROLL_STATE_TOUCH_SCROLL) closeOpenSwipe(true);
            }
            @Override public void onScroll(AbsListView v, int f, int vis, int tot) { }
        });
        favAdapter = new SongAdapter(favShown, true, favListView);
        favListView.setAdapter(favAdapter);
        listArea.addView(favListView, new FrameLayout.LayoutParams(-1, -1));

        favEmptyView = new TextView(this);
        favEmptyView.setText("收藏夹还是空的喵～\n\n在「谱面检索」长按谱面\n就可以加入收藏啦！");
        UiComponents.styleEmptyView(favEmptyView, this, sp);
        listArea.addView(favEmptyView, new FrameLayout.LayoutParams(-1, -1));
        wrap.addView(listArea, new LinearLayout.LayoutParams(-1, 0, 1f));

        refreshFavList();
        return wrap;
    }

    private void refreshFavList() {
        closeOpenSwipe(false);
        favShown.clear();
        String kw = favKw == null ? "" : favKw.trim().toLowerCase();
        for (String id : favOrder) {
            MaimaiData.Song s = songById.get(id);
            if (s == null) continue;
            if (!kw.isEmpty()) {
                String hay = (s.title + " " + s.artist + " " + s.version).toLowerCase();
                if (!hay.contains(kw)) continue;
            }
            favShown.add(s);
        }
        if (favSortDesc) {
            sortByConstantDesc(favShown, -1);
        }
        if (favAdapter != null) favAdapter.notifyDataSetChanged();
        if (favCountView != null) {
            favCountView.setText("已收藏 " + favSet.size() + " 首 · 左滑「＋」写备注 · 轻点看备注 · 长按移出");
        }
        if (favEmptyView != null) {
            favEmptyView.setVisibility(favShown.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    // =========================================================================
    // 查询、收藏、备注持久化与封面缓存
    // =========================================================================

    private List<MaimaiData.Song> querySongs(String kw, int diff, LevelFilter lf,
                                             String cab, String genre, String ver,
                                             boolean onlyFav, boolean onlyUnplayed) {
        List<MaimaiData.Song> base = allSongs;
        if (onlyFav) {
            List<MaimaiData.Song> favs = new ArrayList<>();
            for (String id : favOrder) {
                MaimaiData.Song s = songById.get(id);
                if (s != null) favs.add(s);
            }
            base = favs;
        }

        List<MaimaiData.Song> out = new ArrayList<>();
        String q = kw == null ? "" : kw.trim().toLowerCase();
        boolean checkLv = (lf != null && !lf.isDefaultAll());
        for (MaimaiData.Song s : base) {
            if (!q.isEmpty()) {
                String hay = (s.title + " " + s.artist + " " + s.id).toLowerCase();
                if (!hay.contains(q)) continue;
            }
            if (!ver.isEmpty() && !ver.equals(s.version)) continue;
            if (!genre.isEmpty() && !genre.equals(s.genre)) continue;
            if (!cab.isEmpty() && !cab.equals(s.cabinet)) continue;
            if (onlyUnplayed && playedIds.contains(s.id)) continue;

            if (diff >= 0 && diff <= 4) {
                float c = s.constants[diff];
                if (c <= 0f) continue;
                if (checkLv && !lf.matches(c)) continue;
            } else if (checkLv) {
                boolean anyMatch = false;
                for (float c : s.constants) {
                    if (lf.matches(c)) { anyMatch = true; break; }
                }
                if (!anyMatch) continue;
            }
            out.add(s);
        }
        return out;
    }

    private void sortByConstantDesc(List<MaimaiData.Song> list, final int diff) {
        Collections.sort(list, (a, b) -> {
            float ca = (diff >= 0 && diff < 5) ? a.constants[diff] : a.maxConstant();
            float cb = (diff >= 0 && diff < 5) ? b.constants[diff] : b.maxConstant();
            int cmp = Float.compare(cb, ca);
            return cmp != 0 ? cmp : a.title.compareToIgnoreCase(b.title);
        });
    }

    private void loadFavoritesAndMergePlays() {
        favOrder.clear();
        favSet.clear();
        SharedPreferences p = getSharedPreferences(PREF_FAV, MODE_PRIVATE);
        try {
            String raw = p.getString(KEY_FAV_IDS, "");
            if (!raw.isEmpty()) {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String id = arr.optString(i, "");
                    if (!id.isEmpty() && !favSet.contains(id)) {
                        favOrder.add(id);
                        favSet.add(id);
                    }
                }
            }
        } catch (Throwable ignored) { }

        Set<String> syncedPlays = new LinkedHashSet<>();
        try {
            String sr = p.getString(KEY_SYNCED_PLAYS, "");
            if (!sr.isEmpty()) {
                JSONArray arr = new JSONArray(sr);
                for (int i = 0; i < arr.length(); i++) {
                    String id = arr.optString(i, "");
                    if (!id.isEmpty()) syncedPlays.add(id);
                }
            }
        } catch (Throwable ignored) { }

        boolean dirty = false;
        for (String pid : playedIds) {
            if (!syncedPlays.contains(pid)) {
                syncedPlays.add(pid);
                if (!favSet.contains(pid)) {
                    favSet.add(pid);
                    favOrder.add(0, pid);
                }
                dirty = true;
            }
        }
        if (dirty) {
            saveFavorites();
            try {
                JSONArray sArr = new JSONArray();
                for (String id : syncedPlays) sArr.put(id);
                p.edit().putString(KEY_SYNCED_PLAYS, sArr.toString()).apply();
            } catch (Throwable ignored) { }
        }
    }

    private void saveFavorites() {
        try {
            JSONArray arr = new JSONArray();
            for (String id : favOrder) arr.put(id);
            getSharedPreferences(PREF_FAV, MODE_PRIVATE)
                    .edit()
                    .putString(KEY_FAV_IDS, arr.toString())
                    .apply();
        } catch (Throwable ignored) { }
    }

    private void loadNotes() {
        notesMap.clear();
        try {
            String raw = getSharedPreferences(PREF_FAV, MODE_PRIVATE).getString(KEY_NOTES_MAP, "");
            if (raw.isEmpty()) return;
            JSONObject root = new JSONObject(raw);
            JSONArray keys = root.names();
            if (keys == null) return;
            for (int i = 0; i < keys.length(); i++) {
                String songId = keys.optString(i, "");
                JSONArray arr = root.optJSONArray(songId);
                if (songId.isEmpty() || arr == null) continue;
                List<SongNote> list = new ArrayList<>();
                for (int j = 0; j < arr.length(); j++) {
                    JSONObject o = arr.optJSONObject(j);
                    if (o == null) continue;
                    String txt = o.optString("t", "").trim();
                    if (txt.isEmpty()) continue;
                    long nid = o.optLong("id", System.currentTimeMillis() + j);
                    long at = o.optLong("at", System.currentTimeMillis());
                    list.add(new SongNote(nid, txt, at));
                }
                if (!list.isEmpty()) notesMap.put(songId, list);
            }
        } catch (Throwable ignored) { }
    }

    private void saveNotes() {
        try {
            JSONObject root = new JSONObject();
            for (Map.Entry<String, List<SongNote>> e : notesMap.entrySet()) {
                List<SongNote> list = e.getValue();
                if (list == null || list.isEmpty()) continue;
                JSONArray arr = new JSONArray();
                for (SongNote n : list) {
                    JSONObject o = new JSONObject();
                    o.put("id", n.id);
                    o.put("t", n.text);
                    o.put("at", n.at);
                    arr.put(o);
                }
                root.put(e.getKey(), arr);
            }
            getSharedPreferences(PREF_FAV, MODE_PRIVATE)
                    .edit()
                    .putString(KEY_NOTES_MAP, root.toString())
                    .apply();
        } catch (Throwable ignored) { }
    }

    private List<SongNote> notesOf(String songId) {
        List<SongNote> list = notesMap.get(songId);
        return (list == null) ? Collections.emptyList() : list;
    }

    private void addNoteForSong(String songId, String text) {
        List<SongNote> list = notesMap.get(songId);
        if (list == null) {
            list = new ArrayList<>();
            notesMap.put(songId, list);
        }
        long now = System.currentTimeMillis();
        list.add(0, new SongNote(now + rnd.nextInt(1000), text, now));
        saveNotes();
        refreshVisibleAdapters();
    }

    private void updateNoteForSong(String songId, SongNote note, String newText) {
        note.text = newText;
        note.at = System.currentTimeMillis();
        saveNotes();
        refreshVisibleAdapters();
    }

    private void deleteNoteForSong(String songId, SongNote note) {
        List<SongNote> list = notesMap.get(songId);
        if (list != null) {
            list.remove(note);
            if (list.isEmpty()) notesMap.remove(songId);
            saveNotes();
            refreshVisibleAdapters();
        }
    }

    private void refreshVisibleAdapters() {
        if (searchAdapter != null) searchAdapter.notifyDataSetChanged();
        if (favAdapter != null) favAdapter.notifyDataSetChanged();
        if (activePage == PAGE_RANDOM && !rndPicked.isEmpty()) renderRandomResults();
    }

    private void ensureInFavorites(String songId) {
        if (songId == null || songId.isEmpty()) return;
        if (!favSet.contains(songId)) {
            favSet.add(songId);
            favOrder.add(0, songId);
        } else {
            favOrder.remove(songId);
            favOrder.add(0, songId);
        }
        saveFavorites();
        onFavChanged();
    }

    private void toggleFavorite(MaimaiData.Song s, boolean confirmRemove) {
        if (favSet.contains(s.id)) {
            if (confirmRemove) {
                UiComponents.dialog(this)
                        .setTitle("移出收藏？")
                        .setMessage("把《" + s.title + "》从收藏谱面中移除？")
                        .setNegativeButton("留着", null)
                        .setPositiveButton("移出", (d, w) -> {
                            favSet.remove(s.id);
                            favOrder.remove(s.id);
                            saveFavorites();
                            onFavChanged();
                            Toast.makeText(this, "已移出收藏", Toast.LENGTH_SHORT).show();
                        })
                        .show();
            } else {
                favSet.remove(s.id);
                favOrder.remove(s.id);
                saveFavorites();
                onFavChanged();
                Toast.makeText(this, "☆ 已取消收藏：" + s.title, Toast.LENGTH_SHORT).show();
            }
        } else {
            favSet.add(s.id);
            favOrder.add(0, s.id);
            saveFavorites();
            onFavChanged();
            Toast.makeText(this, "★ 已加入收藏：" + s.title, Toast.LENGTH_SHORT).show();
        }
    }

    private void onFavChanged() {
        updateTabStyles();
        if (searchAdapter != null) searchAdapter.notifyDataSetChanged();
        if (activePage == PAGE_FAV) refreshFavList();
        if (activePage == PAGE_RANDOM) {
            updateRandomPoolCount();
            renderRandomResults();
        }
    }

    private void loadCoverAsync(final ImageView iv, final String songId) {
        iv.setTag(songId);
        Bitmap cached = coverCache.get(songId);
        if (cached != null && !cached.isRecycled()) {
            iv.setImageBitmap(cached);
            return;
        }
        iv.setImageDrawable(new ColorDrawable(0xFF1F193B));
        final String assetPath = MaimaiData.coverAsset(songId);
        imgExec.execute(() -> {
            Bitmap bmp = null;
            try (InputStream in = getAssets().open(assetPath)) {
                bmp = BitmapFactory.decodeStream(in);
            } catch (Throwable ignored) { }
            if (bmp != null) {
                coverCache.put(songId, bmp);
                final Bitmap ready = bmp;
                mainHandler.post(() -> {
                    if (songId.equals(iv.getTag())) {
                        iv.setImageBitmap(ready);
                    }
                });
            }
        });
    }

    // =========================================================================
    // 赛博像素风弹窗：写/改备注、长按备注操作、定数双模式、选项列表、曲目详情
    // =========================================================================

    /** 添加或编辑单条曲目备注的像素弹窗。 */
    private void showNoteEditorDialog(final MaimaiData.Song s, final SongNote editing, final Runnable onDone) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.accentAlt, sp.accentAlt));
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView title = new TextView(this);
        title.setText(editing == null ? ("＋ 写备注 · " + shortLabel(s.title, 12)) : "✎ 编辑备注");
        title.setTextSize(sp.titleSize - 1.5f);
        title.setTextColor(sp.accentAlt);
        UiTheme.applyTypeface(title, sp, true);
        panel.addView(title);

        final EditText et = new EditText(this);
        et.setHint("写下难点 / 手元 / 推分心得…");
        et.setText(editing == null ? "" : editing.text);
        if (editing != null && editing.text != null) et.setSelection(editing.text.length());
        et.setMinLines(3);
        et.setMaxLines(6);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setTextSize(sp.bodySize);
        UiComponents.styleEditText(et, this, sp, sp.accentAlt);
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(-1, -2);
        eLp.setMargins(0, dp(10), 0, dp(12));
        panel.addView(et, eLp);

        final AlertDialog dlg = new AlertDialog.Builder(this).setView(panel).create();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        Button cancelBtn = makeChip("取消", false, sp.textMuted);
        cancelBtn.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, dp(38));
        cLp.setMargins(0, 0, dp(8), 0);
        btnRow.addView(cancelBtn, cLp);

        Button saveBtn = makeChip("保存备注", true, sp.accentAlt);
        saveBtn.setOnClickListener(v -> {
            String txt = et.getText() == null ? "" : et.getText().toString().trim();
            if (txt.isEmpty()) {
                Toast.makeText(this, "先写点内容再保存吧～", Toast.LENGTH_SHORT).show();
                return;
            }
            if (editing == null) {
                addNoteForSong(s.id, txt);
                Toast.makeText(this, "✓ 备注已记下", Toast.LENGTH_SHORT).show();
            } else {
                updateNoteForSong(s.id, editing, txt);
                Toast.makeText(this, "✓ 备注已更新", Toast.LENGTH_SHORT).show();
            }
            dlg.dismiss();
            if (onDone != null) onDone.run();
        });
        btnRow.addView(saveBtn, new LinearLayout.LayoutParams(-2, dp(38)));
        panel.addView(btnRow, new LinearLayout.LayoutParams(-1, -2));

        dlg.show();
    }

    /** 长按备注弹出的像素操作框（编辑 / 删除）。 */
    private void showNoteActionDialog(final MaimaiData.Song s, final SongNote note, final Runnable onChanged) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.accent, sp.accent));
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView head = new TextView(this);
        head.setText("▸ 操作这条备注");
        head.setTextSize(sp.titleSize - 1.5f);
        head.setTextColor(sp.accentAlt);
        UiTheme.applyTypeface(head, sp, true);
        panel.addView(head);

        TextView preview = new TextView(this);
        preview.setText(note.text);
        preview.setTextSize(sp.metaSize);
        preview.setTextColor(sp.textSecondary());
        preview.setMaxLines(3);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        UiTheme.applyTypeface(preview, sp, false);
        preview.setPadding(0, dp(8), 0, dp(14));
        panel.addView(preview);

        final AlertDialog dlg = new AlertDialog.Builder(this).setView(panel).create();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        Button editBtn = new Button(this);
        editBtn.setText("✎ 编辑");
        editBtn.setAllCaps(false);
        editBtn.setStateListAnimator(null);
        editBtn.setTextSize(sp.bodySize - 0.5f);
        UiComponents.styleCyanButton(editBtn, this, sp);
        editBtn.setOnClickListener(v -> {
            dlg.dismiss();
            showNoteEditorDialog(s, note, onChanged);
        });
        LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        eLp.setMargins(0, 0, dp(8), 0);
        row.addView(editBtn, eLp);

        Button delBtn = new Button(this);
        delBtn.setText("✕ 删除");
        delBtn.setAllCaps(false);
        delBtn.setStateListAnimator(null);
        delBtn.setTextSize(sp.bodySize - 0.5f);
        UiComponents.styleDangerButton(delBtn, this, sp);
        delBtn.setOnClickListener(v -> {
            deleteNoteForSong(s.id, note);
            Toast.makeText(this, "已删除备注", Toast.LENGTH_SHORT).show();
            dlg.dismiss();
            if (onChanged != null) onChanged.run();
        });
        row.addView(delBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
        panel.addView(row, new LinearLayout.LayoutParams(-1, -2));

        dlg.show();
    }

    private void showLevelFilterDialog(final boolean forSearch) {
        final LevelFilter target = forSearch ? searchLevel : rndLevel;
        final boolean[] exact = { target.exactMode };

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.ok, sp.ok));
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView title = new TextView(this);
        title.setText("定数筛选（支持小数与 +）");
        title.setTextSize(sp.titleSize - 1f);
        title.setTextColor(sp.text);
        UiTheme.applyTypeface(title, sp, true);
        panel.addView(title);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setPadding(0, dp(10), 0, dp(10));

        final Button btnRange = new Button(this);
        btnRange.setText("1. 范围");
        btnRange.setAllCaps(false);
        btnRange.setStateListAnimator(null);
        btnRange.setTextSize(sp.metaSize + 0.5f);
        UiTheme.applyTypeface(btnRange, sp, true);

        final Button btnExact = new Button(this);
        btnExact.setText("2. 具体数字");
        btnExact.setAllCaps(false);
        btnExact.setStateListAnimator(null);
        btnExact.setTextSize(sp.metaSize + 0.5f);
        UiTheme.applyTypeface(btnExact, sp, true);

        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        m1.setMargins(0, 0, dp(6), 0);
        modeRow.addView(btnRange, m1);
        modeRow.addView(btnExact, new LinearLayout.LayoutParams(0, dp(36), 1f));
        panel.addView(modeRow);

        final LinearLayout rangeBox = new LinearLayout(this);
        rangeBox.setOrientation(LinearLayout.HORIZONTAL);
        rangeBox.setGravity(Gravity.CENTER_VERTICAL);

        final EditText minEt = new EditText(this);
        minEt.setHint("最小 (如 1 / 13.6)");
        minEt.setSingleLine(true);
        minEt.setInputType(InputType.TYPE_CLASS_TEXT);
        minEt.setText(target.rawMin);
        minEt.setTextSize(sp.bodySize);
        UiComponents.styleEditText(minEt, this, sp, sp.ok);
        rangeBox.addView(minEt, new LinearLayout.LayoutParams(0, dp(44), 1f));

        TextView tilde = new TextView(this);
        tilde.setText("  ~  ");
        tilde.setTextSize(sp.bodySize);
        tilde.setTextColor(sp.textMuted);
        UiTheme.applyTypeface(tilde, sp, true);
        rangeBox.addView(tilde);

        final EditText maxEt = new EditText(this);
        maxEt.setHint("最大 (如 15 / 14+)");
        maxEt.setSingleLine(true);
        maxEt.setInputType(InputType.TYPE_CLASS_TEXT);
        maxEt.setText(target.rawMax);
        maxEt.setTextSize(sp.bodySize);
        UiComponents.styleEditText(maxEt, this, sp, sp.ok);
        rangeBox.addView(maxEt, new LinearLayout.LayoutParams(0, dp(44), 1f));
        panel.addView(rangeBox);

        final EditText exactEt = new EditText(this);
        exactEt.setHint("如：14（14.0~14.5）、14+（14.6~14.9）、14.7");
        exactEt.setSingleLine(true);
        exactEt.setInputType(InputType.TYPE_CLASS_TEXT);
        exactEt.setText(target.rawExact);
        exactEt.setTextSize(sp.bodySize);
        UiComponents.styleEditText(exactEt, this, sp, sp.accentAlt);
        panel.addView(exactEt, new LinearLayout.LayoutParams(-1, dp(44)));

        final TextView preview = new TextView(this);
        preview.setTextSize(Math.max(10.5f, sp.metaSize - 0.5f));
        UiTheme.applyTypeface(preview, sp, false);
        preview.setTextColor(0xFFFFD166);
        preview.setPadding(0, dp(10), 0, dp(12));
        panel.addView(preview);

        final Runnable updatePreview = () -> {
            styleTab(btnRange, !exact[0], sp.ok);
            styleTab(btnExact, exact[0], sp.accentAlt);
            rangeBox.setVisibility(exact[0] ? View.GONE : View.VISIBLE);
            exactEt.setVisibility(exact[0] ? View.VISIBLE : View.GONE);
            if (!exact[0]) {
                float[] r = LevelFilter.parseRange(minEt.getText().toString(), maxEt.getText().toString());
                preview.setText(String.format(Locale.US, "当前生效区间：%.1f ~ %.1f", r[0], r[1]));
            } else {
                String raw = exactEt.getText().toString().trim();
                float[] r = LevelFilter.parseExact(raw);
                if (r == null) {
                    preview.setText("格式提示：输入 14 / 14+ / 14.7");
                } else if (Math.abs(r[0] - r[1]) < 0.005f) {
                    preview.setText(String.format(Locale.US, "当前生效：精确 %.1f", r[0]));
                } else {
                    preview.setText(String.format(Locale.US, "当前生效：%.1f ~ %.1f（%s 档）", r[0], r[1], raw));
                }
            }
        };

        TextWatcher tw = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { updatePreview.run(); }
        };
        minEt.addTextChangedListener(tw);
        maxEt.addTextChangedListener(tw);
        exactEt.addTextChangedListener(tw);
        btnRange.setOnClickListener(v -> { exact[0] = false; updatePreview.run(); });
        btnExact.setOnClickListener(v -> { exact[0] = true; updatePreview.run(); });
        updatePreview.run();

        final AlertDialog dlg = new AlertDialog.Builder(this).setView(panel).create();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);

        Button resetBtn = makeChip("重置 1~15", false, sp.textMuted);
        resetBtn.setOnClickListener(v -> {
            target.reset();
            dlg.dismiss();
            onLevelFilterApplied(forSearch);
        });
        btnRow.addView(resetBtn, new LinearLayout.LayoutParams(-2, dp(38)));
        btnRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        Button cancelBtn = makeChip("取消", false, sp.textMuted);
        cancelBtn.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, dp(38));
        cLp.setMargins(0, 0, dp(8), 0);
        btnRow.addView(cancelBtn, cLp);

        Button okBtn = makeChip("确定", true, sp.ok);
        okBtn.setOnClickListener(v -> {
            if (!exact[0]) {
                String loStr = minEt.getText() == null ? "1" : minEt.getText().toString().trim();
                String hiStr = maxEt.getText() == null ? "15" : maxEt.getText().toString().trim();
                if (loStr.isEmpty()) loStr = "1";
                if (hiStr.isEmpty()) hiStr = "15";
                float[] r = LevelFilter.parseRange(loStr, hiStr);
                target.exactMode = false;
                target.rawMin = loStr;
                target.rawMax = hiStr;
                target.minC = r[0];
                target.maxC = r[1];
            } else {
                String ex = exactEt.getText() == null ? "" : exactEt.getText().toString().trim();
                float[] r = LevelFilter.parseExact(ex);
                if (r == null || ex.isEmpty()) {
                    Toast.makeText(this, "请输入如 14 / 14+ / 14.7", Toast.LENGTH_SHORT).show();
                    return;
                }
                target.exactMode = true;
                target.rawExact = ex;
                target.minC = r[0];
                target.maxC = r[1];
            }
            dlg.dismiss();
            onLevelFilterApplied(forSearch);
        });
        btnRow.addView(okBtn, new LinearLayout.LayoutParams(dp(74), dp(38)));

        panel.addView(btnRow, new LinearLayout.LayoutParams(-1, -2));
        dlg.show();
    }

    private void onLevelFilterApplied(boolean forSearch) {
        if (forSearch) {
            renderSearchChips();
            refreshSearchList();
        } else {
            renderRandomChips();
            updateRandomPoolCount();
        }
    }

    private interface StrCb { void onPick(String val); }

    private void showPixelOptionPicker(String titleText, List<String> options, String curVal,
                                       boolean includeAll, final StrCb cb) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.accentAlt, sp.accent));
        panel.setPadding(dp(14), dp(14), dp(14), dp(12));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("▸ " + titleText);
        tvTitle.setTextSize(sp.titleSize - 1f);
        tvTitle.setTextColor(sp.accentAlt);
        UiTheme.applyTypeface(tvTitle, sp, true);
        head.addView(tvTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        final AlertDialog dlg = new AlertDialog.Builder(this).setView(panel).create();
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        Button close = makeChip("✕", false, sp.textMuted);
        close.setOnClickListener(v -> dlg.dismiss());
        head.addView(close, new LinearLayout.LayoutParams(dp(34), dp(30)));
        panel.addView(head);

        View div = new View(this);
        div.setBackgroundColor(SkinPack.withAlpha(sp.accentAlt, 0x44));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        dLp.setMargins(0, dp(8), 0, dp(8));
        panel.addView(div, dLp);

        ScrollView sc = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        List<String> items = new ArrayList<>();
        if (includeAll) items.add("全部");
        items.addAll(options);

        for (int i = 0; i < items.size(); i++) {
            final String item = items.get(i);
            final String val = (includeAll && i == 0) ? "" : item;
            boolean active = val.equals(curVal == null ? "" : curVal);

            TextView row = new TextView(this);
            row.setText((active ? "✦ " : "  ") + item);
            row.setTextSize(sp.bodySize - 0.5f);
            UiTheme.applyTypeface(row, sp, active);
            row.setTextColor(active ? 0xFF0B0A14 : sp.text);
            row.setBackground(PixelArt.pixelButton(this, sp,
                    active ? sp.accentAlt : 0x55120F24,
                    active ? sp.accentAlt : SkinPack.withAlpha(sp.borderStrong(), 0x88),
                    SkinPack.withAlpha(sp.accentAlt, 0x33), sp.neutralPressed(), true));
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setOnClickListener(v -> {
                dlg.dismiss();
                cb.onPick(val);
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, 0, 0, dp(6));
            list.addView(row, rlp);
        }
        sc.addView(list);
        int maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.56f);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(-1,
                items.size() > 8 ? maxH : -2);
        panel.addView(sc, scLp);
        dlg.show();
    }

    private void pickDifficultyDialog(final boolean forSearch) {
        final List<String> opts = new ArrayList<>();
        opts.add("Basic (绿)");
        opts.add("Advanced (黄)");
        opts.add("Expert (红)");
        opts.add("Master (紫)");
        opts.add("Re:Master (白紫)");
        int cur = forSearch ? searchDiff : rndDiff;
        String curStr = (cur >= 0 && cur < opts.size()) ? opts.get(cur) : "";
        showPixelOptionPicker("选择难度", opts, curStr, true, val -> {
            int picked = val.isEmpty() ? -1 : opts.indexOf(val);
            if (forSearch) {
                searchDiff = picked;
                renderSearchChips();
                refreshSearchList();
            } else {
                rndDiff = picked;
                renderRandomChips();
                updateRandomPoolCount();
            }
        });
    }

    // =========================================================================
    // 可左滑平移曲目卡片（不压缩宽度，整体左移露「＋」；单击在卡片正下方展开备注）
    // =========================================================================

    private void toggleExpanded(String swipeKey) {
        if (expandedKeys.contains(swipeKey)) {
            expandedKeys.remove(swipeKey);
        } else {
            expandedKeys.add(swipeKey);
        }
        refreshVisibleAdapters();
    }

    /** 卡片正下方展开的曲目备注区（长按单条备注可编辑或删除）。 */
    private LinearLayout buildInlineNotesDrawer(final MaimaiData.Song s, final String swipeKey) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(PixelArt.pixelCard(this, sp, 0xE6110E22,
                SkinPack.withAlpha(sp.accentAlt, 0x88), sp.accentAlt));
        box.setPadding(dp(10), dp(8), dp(10), dp(8));

        List<SongNote> list = notesOf(s.id);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText(list.isEmpty() ? "✎ 曲目备注" : ("✎ 曲目备注 (" + list.size() + ")"));
        title.setTextSize(Math.max(10f, sp.metaSize - 1f));
        UiTheme.applyTypeface(title, sp, true);
        title.setTextColor(sp.accentAlt);
        head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        if (!list.isEmpty()) {
            TextView hint = new TextView(this);
            hint.setText("长按备注可编辑/删除");
            hint.setTextSize(9.5f);
            UiTheme.applyTypeface(hint, sp, false);
            hint.setTextColor(sp.textMuted);
            head.addView(hint);
        }
        box.addView(head, new LinearLayout.LayoutParams(-1, -2));

        if (list.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无备注 · 左滑卡片点「＋」即可添加");
            empty.setTextSize(Math.max(10.5f, sp.metaSize - 0.5f));
            UiTheme.applyTypeface(empty, sp, false);
            empty.setTextColor(sp.textMuted);
            empty.setPadding(dp(2), dp(6), dp(2), dp(2));
            empty.setOnClickListener(v -> showNoteEditorDialog(s, null, () -> {
                expandedKeys.add(swipeKey);
                refreshVisibleAdapters();
            }));
            box.addView(empty);
            return box;
        }

        SimpleDateFormat fmt = new SimpleDateFormat("M/d HH:mm", Locale.CHINA);
        for (int i = 0; i < list.size(); i++) {
            final SongNote n = list.get(i);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackground(PixelArt.pixelCard(this, sp, 0xCC181430,
                    SkinPack.withAlpha(sp.borderStrong(), 0xAA), sp.accentAlt));
            row.setPadding(dp(10), dp(7), dp(10), dp(7));
            row.setClickable(true);
            row.setLongClickable(true);

            TextView nt = new TextView(this);
            nt.setText(n.text);
            nt.setTextSize(sp.bodySize - 0.5f);
            nt.setTextColor(sp.text);
            nt.setLineSpacing(dp(2), 1.15f);
            UiTheme.applyTypeface(nt, sp, false);
            row.addView(nt);

            TextView tm = new TextView(this);
            tm.setText(fmt.format(new Date(n.at)));
            tm.setTextSize(9.5f);
            tm.setTextColor(sp.textMuted);
            tm.setGravity(Gravity.END);
            UiTheme.applyTypeface(tm, sp, false);
            tm.setPadding(0, dp(2), 0, 0);
            row.addView(tm);

            row.setOnLongClickListener(v -> {
                showNoteActionDialog(s, n, null);
                return true;
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
            rlp.setMargins(0, dp(6), 0, 0);
            box.addView(row, rlp);
        }
        return box;
    }

    private View buildSwipeableSongItem(final MaimaiData.Song s, int focusDiff, String headerTag,
                                        final ViewGroup scrollParent, final String swipeKey) {
        final int drawerW = dp(64);
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);

        FrameLayout holder = new FrameLayout(this);
        holder.setClipChildren(true);
        holder.setClipToPadding(true);

        // ---- 1. 底层右侧「＋」像素加号键 ----
        final FrameLayout drawer = new FrameLayout(this);
        Button plusBtn = new Button(this);
        plusBtn.setText("＋");
        plusBtn.setContentDescription("写备注");
        plusBtn.setAllCaps(false);
        plusBtn.setStateListAnimator(null);
        plusBtn.setTextSize(22f);
        plusBtn.setPadding(0, 0, 0, 0);
        plusBtn.setGravity(Gravity.CENTER);
        UiTheme.applyTypeface(plusBtn, sp, true);
        plusBtn.setTextColor(0xFF0B0A14);
        plusBtn.setBackground(PixelArt.pixelButton(this, sp, sp.accentAlt, sp.accentAlt,
                0xFFFFFFFF, sp.ok, true));
        plusBtn.setOnClickListener(v -> {
            closeOpenSwipe(true);
            showNoteEditorDialog(s, null, () -> {
                expandedKeys.add(swipeKey);
                refreshVisibleAdapters();
            });
        });
        FrameLayout.LayoutParams pLp = new FrameLayout.LayoutParams(dp(54), dp(54));
        pLp.gravity = Gravity.CENTER;
        drawer.addView(plusBtn, pLp);

        FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(drawerW, -1);
        dLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        holder.addView(drawer, dLp);

        // ---- 2. 前景曲目卡片（整体左移，不压缩！）----
        final LinearLayout card = buildSongCardView(s, focusDiff, headerTag);
        card.setClickable(true);
        card.setLongClickable(true);
        holder.addView(card, new FrameLayout.LayoutParams(-1, -2));

        boolean isOpen = swipeKey.equals(openSwipeKey);
        card.setTranslationX(isOpen ? -drawerW : 0f);
        drawer.setVisibility(isOpen ? View.VISIBLE : View.INVISIBLE);
        drawer.setAlpha(isOpen ? 1f : 0f);
        if (isOpen) {
            openSwipeCard = card;
            openSwipeDrawer = drawer;
        }

        card.setOnClickListener(v -> {
            if (openSwipeKey != null) {
                closeOpenSwipe(true);
            } else {
                toggleExpanded(swipeKey);
            }
        });
        card.setOnLongClickListener(v -> {
            if (openSwipeKey != null) {
                closeOpenSwipe(true);
                return true;
            }
            toggleFavorite(s, activePage == PAGE_FAV);
            return true;
        });

        final float[] downRaw = { 0f, 0f };
        final float[] startTx = { 0f };
        final boolean[] lockedHoriz = { false };
        final boolean[] lockedVert = { false };
        final VelocityTracker[] vt = { null };

        card.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().cancel();
                    downRaw[0] = ev.getRawX();
                    downRaw[1] = ev.getRawY();
                    startTx[0] = v.getTranslationX();
                    lockedHoriz[0] = false;
                    lockedVert[0] = false;
                    if (vt[0] != null) vt[0].recycle();
                    vt[0] = VelocityTracker.obtain();
                    vt[0].addMovement(ev);
                    return false;

                case MotionEvent.ACTION_MOVE: {
                    if (vt[0] != null) vt[0].addMovement(ev);
                    float dx = ev.getRawX() - downRaw[0];
                    float dy = ev.getRawY() - downRaw[1];

                    if (!lockedHoriz[0] && !lockedVert[0]) {
                        if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                            if (startTx[0] >= -1f && dx > 0) {
                                lockedVert[0] = true;
                                return false;
                            }
                            lockedHoriz[0] = true;
                            v.cancelLongPress();
                            v.setPressed(false);
                            if (v.getParent() != null) {
                                v.getParent().requestDisallowInterceptTouchEvent(true);
                            }
                            if (scrollParent != null) {
                                scrollParent.requestDisallowInterceptTouchEvent(true);
                            }
                            if (openSwipeCard != null && openSwipeCard != v) {
                                closeOpenSwipe(true);
                            }
                        } else if (Math.abs(dy) > touchSlop) {
                            lockedVert[0] = true;
                            return false;
                        }
                    }

                    if (lockedHoriz[0]) {
                        float rawTx = startTx[0] + dx;
                        float clamped;
                        if (rawTx > 0f) {
                            clamped = Math.min(dp(10), rawTx * 0.16f);
                        } else if (rawTx < -drawerW) {
                            clamped = -drawerW + Math.max(-dp(18), (rawTx + drawerW) * 0.22f);
                        } else {
                            clamped = rawTx;
                        }
                        v.setTranslationX(clamped);
                        float prog = Math.max(0f, Math.min(1f, -clamped / (float) drawerW));
                        drawer.setVisibility(prog > 0.02f ? View.VISIBLE : View.INVISIBLE);
                        drawer.setAlpha(prog);
                        return true;
                    }
                    return false;
                }

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    if (v.getParent() != null) {
                        v.getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    if (scrollParent != null) {
                        scrollParent.requestDisallowInterceptTouchEvent(false);
                    }
                    float vx = 0f;
                    if (vt[0] != null) {
                        vt[0].addMovement(ev);
                        vt[0].computeCurrentVelocity(1000);
                        vx = vt[0].getXVelocity();
                        vt[0].recycle();
                        vt[0] = null;
                    }
                    if (!lockedHoriz[0]) return false;

                    float curTx = v.getTranslationX();
                    boolean shouldOpen;
                    if (vx < -380f) shouldOpen = true;
                    else if (vx > 380f) shouldOpen = false;
                    else shouldOpen = (curTx < -drawerW * 0.36f);

                    v.animate().translationX(shouldOpen ? -drawerW : 0f)
                            .setDuration(175L)
                            .setInterpolator(snapInterpolator)
                            .start();
                    if (shouldOpen) {
                        drawer.setVisibility(View.VISIBLE);
                        drawer.animate().alpha(1f).setDuration(145L).start();
                        openSwipeKey = swipeKey;
                        openSwipeCard = v;
                        openSwipeDrawer = drawer;
                    } else {
                        drawer.animate().alpha(0f).setDuration(135L)
                                .withEndAction(() -> drawer.setVisibility(View.INVISIBLE)).start();
                        if (swipeKey.equals(openSwipeKey)) {
                            openSwipeKey = null;
                            openSwipeCard = null;
                            openSwipeDrawer = null;
                        }
                    }
                    lockedHoriz[0] = false;
                    return true;
                }
                default:
                    return lockedHoriz[0];
            }
        });

        outer.addView(holder, new LinearLayout.LayoutParams(-1, -2));

        // ---- 3. 单击展开：卡片正下方的曲目备注抽屉 ----
        if (expandedKeys.contains(swipeKey)) {
            LinearLayout notesBox = buildInlineNotesDrawer(s, swipeKey);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(-1, -2);
            nLp.setMargins(dp(8), dp(3), dp(8), dp(2));
            outer.addView(notesBox, nLp);
        }

        return outer;
    }

    /** 单首曲目像素卡片本体（不显示打歌次数；若有备注右上亮克制青色 ✎ 标识）。 */
    private LinearLayout buildSongCardView(final MaimaiData.Song s, int focusDiff, String headerTag) {
        boolean isFav = favSet.contains(s.id);
        boolean hasNote = !notesOf(s.id).isEmpty();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int borderAccent = isFav ? 0xFFFFD166 : sp.accentAlt;
        card.setBackground(PixelArt.pixelCard(this, sp, sp.surface, sp.borderStrong(), borderAccent));
        card.setPadding(dp(10), dp(9), dp(10), dp(9));

        if (headerTag != null && !headerTag.isEmpty()) {
            TextView tag = new TextView(this);
            tag.setText(headerTag);
            tag.setTextSize(10f);
            UiTheme.applyTypeface(tag, sp, true);
            tag.setTextColor(0xFFFFD166);
            tag.setPadding(0, 0, 0, dp(4));
            card.addView(tag);
        }

        LinearLayout mainRow = new LinearLayout(this);
        mainRow.setOrientation(LinearLayout.HORIZONTAL);
        mainRow.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout covFrame = new FrameLayout(this);
        covFrame.setBackgroundColor(0xFF0B0A14);
        covFrame.setPadding(dp(2), dp(2), dp(2), dp(2));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        loadCoverAsync(iv, s.id);
        covFrame.addView(iv, new FrameLayout.LayoutParams(dp(54), dp(54)));
        LinearLayout.LayoutParams cfLp = new LinearLayout.LayoutParams(-2, -2);
        cfLp.setMargins(0, 0, dp(10), 0);
        mainRow.addView(covFrame, cfLp);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        int cabColor = "DX".equals(s.cabinet) ? 0xFFFF9A3C : ("SD".equals(s.cabinet) ? 0xFF38BDF8 : 0xFFF43F5E);
        TextView cabPill = new TextView(this);
        cabPill.setText(s.cabinet.isEmpty() ? "DX" : s.cabinet);
        cabPill.setTextSize(9.5f);
        UiTheme.applyTypeface(cabPill, sp, true);
        cabPill.setTextColor(0xFF0B0A14);
        cabPill.setBackgroundColor(cabColor);
        cabPill.setPadding(dp(4), dp(1), dp(4), dp(1));
        LinearLayout.LayoutParams cpLp = new LinearLayout.LayoutParams(-2, -2);
        cpLp.setMargins(0, 0, dp(6), 0);
        titleRow.addView(cabPill, cpLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(s.title);
        tvTitle.setTextSize(sp.bodySize - 0.5f);
        tvTitle.setTextColor(sp.text);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        UiTheme.applyTypeface(tvTitle, sp, true);
        titleRow.addView(tvTitle, new LinearLayout.LayoutParams(0, -2, 1f));

        if (hasNote) {
            TextView nMark = new TextView(this);
            nMark.setText("✎");
            nMark.setTextSize(13f);
            nMark.setTextColor(sp.accentAlt);
            nMark.setPadding(dp(5), 0, 0, 0);
            titleRow.addView(nMark);
        }
        if (isFav) {
            TextView star = new TextView(this);
            star.setText("★");
            star.setTextSize(15f);
            star.setTextColor(0xFFFFD166);
            star.setPadding(dp(5), 0, 0, 0);
            titleRow.addView(star);
        }
        mid.addView(titleRow);

        TextView tvSub = new TextView(this);
        tvSub.setText(s.artist + " · " + s.version + (s.bpm > 0 ? (" · BPM " + s.bpm) : ""));
        tvSub.setTextSize(Math.max(9.5f, sp.metaSize - 1.5f));
        tvSub.setTextColor(sp.textMuted);
        tvSub.setSingleLine(true);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);
        UiTheme.applyTypeface(tvSub, sp, false);
        tvSub.setPadding(0, dp(2), 0, dp(4));
        mid.addView(tvSub);

        mid.addView(buildLevelBadgesRow(s, focusDiff));

        mainRow.addView(mid, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(mainRow);
        return card;
    }

    private LinearLayout buildLevelBadgesRow(MaimaiData.Song s, int focusDiff) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < 5; i++) {
            float c = s.constants[i];
            if (c <= 0f) continue;
            TextView pill = new TextView(this);
            pill.setText(DIFF_SHORT[i] + " " + MaimaiData.Song.formatConstant(c));
            pill.setTextSize(9.0f);
            UiTheme.applyTypeface(pill, sp, i == focusDiff || i >= 3);
            pill.setTextColor(DIFF_FG[i]);
            pill.setBackgroundColor(DIFF_BG[i]);
            pill.setPadding(dp(4), dp(1), dp(4), dp(1));
            if (focusDiff >= 0 && focusDiff != i) {
                pill.setAlpha(0.45f);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(0, 0, dp(4), 0);
            row.addView(pill, lp);
        }
        return row;
    }

    private void addFilterChip(LinearLayout parent, String text, boolean active, int accent, View.OnClickListener l) {
        Button b = makeChip(text, active, accent);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(30));
        lp.setMargins(0, 0, dp(6), 0);
        parent.addView(b, lp);
    }

    private Button makeChip(String text, boolean active, int accent) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setSingleLine(true);
        b.setTextSize(Math.max(10.5f, sp.metaSize - 0.5f));
        UiTheme.applyTypeface(b, sp, active);
        b.setTextColor(active ? 0xFF0B0A14 : sp.text);
        b.setBackground(PixelArt.pixelButton(this, sp,
                active ? accent : sp.inset(),
                active ? accent : sp.borderStrong(),
                SkinPack.withAlpha(accent, 0x44), sp.neutralPressed(), true));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(10), 0, dp(10), 0);
        return b;
    }

    private static String shortLabel(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private class SongAdapter extends BaseAdapter {
        private final List<MaimaiData.Song> list;
        private final boolean isFavList;
        private final ViewGroup scrollParent;

        SongAdapter(List<MaimaiData.Song> list, boolean isFavList, ViewGroup scrollParent) {
            this.list = list;
            this.isFavList = isFavList;
            this.scrollParent = scrollParent;
        }

        @Override public int getCount() { return list.size(); }
        @Override public Object getItem(int i) { return list.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int pos, View convert, ViewGroup parent) {
            MaimaiData.Song s = list.get(pos);
            int focus = isFavList ? -1 : searchDiff;
            String key = (isFavList ? "fav_" : "sch_") + s.id;
            View item = buildSwipeableSongItem(s, focus, null, scrollParent, key);
            item.setLayoutParams(new AbsListView.LayoutParams(-1, -2));
            return item;
        }
    }
}
