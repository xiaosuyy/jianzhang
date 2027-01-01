package com.ro.wupinzhanghao;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.animation.ValueAnimator;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.json.JSONObject;

/**
 * 简账：原生单 Activity 程序化 UI。
 * 层级：一级=列表页；二级=详情/添加编辑弹层；三级=日期/删除确认/排序筛选菜单/格式提醒，
 * 全部走同一套 Layer 栈，逐层关闭、三级永远在二级之上、关闭三级不丢二级表单。
 */
public class MainActivity extends Activity {

    // ---------- 基础 ----------
    private Store store;
    private boolean dark;
    private static final int TAB_HOME = 0, TAB_NOTES = 1, TAB_ITEMS = 2, TAB_ACCOUNT = 3, TAB_SEARCH = 4;
    private int tab;                 // 0 首页 1 记事 2 物品 3 账号 4 搜索
    private int sortMode;            // 0 日均 1 总价 2 购买新 3 持有久
    private int filterMode;          // 0 全部 1..4 对应四种方式
    private int statusMode;          // 物品状态筛选 0 全部 1 在用 2 已退役
    private String categoryFilter = ""; // 物品分类筛选，空=全部
    private String searchText = "";
    private final String[] searchByTab = {"", "", "", "", ""};
    private String globalQuery = "";  // 搜索页独立关键词
    private int searchScope;         // 搜索页范围 0 全部 1 物品 2 账号
    private boolean suppressSearchWatcher;
    private final Runnable searchRefresh = () -> refreshList(false);
    private boolean saving;
    private boolean iconWaiterPending; // 图标库加载回调只挂一个，防搜索打字堆回调

    private FrameLayout root;
    private LinearLayout content;
    private LinearLayout headerView;
    private FrameLayout searchRowView;
    private LinearLayout filterRowView;
    private LinearLayout searchHeadView;
    private ScrollView homeScroll;
    private LinearLayout homeBox;
    private ScrollView notesScroll;
    private LinearLayout notesBox;
    private int notesMode;           // 记事页 0 今日 1 历史
    private long notesShownDay = -1; // 记事页渲染时的日期，跨天自动刷新
    private float notesProgressShown = -1f; // 进度环动画起点
    private int calYear, calMonth;         // 历史月历当前月（0=未初始化，跟随今天）
    private long calSelectedDay = -1;      // 历史月历选中日
    private int calAnimDir;                // 切月动画方向 -1/0/1，渲染时消费
    private boolean homeShownOnce;
    private LinearLayout searchPage;
    private EditText globalSearchView;
    private TextView globalClearBtn;
    private final TextView[] scopeChips = new TextView[3];
    private LinearLayout searchResultsBox;
    private final Runnable globalSearchRefresh = () -> refreshSearchResults();
    private TextView titleView;
    private LinearLayout overviewBox;
    private EditText searchView;
    private TextView sortFilterBtn;
    private TextView statusBtn;
    private TextView countView;
    private HorizontalScrollView categoryScroll;
    private LinearLayout categoryRow;
    private ScrollView listScroll;
    private LinearLayout listBox;
    private LinearLayout tabBar;
    private TextView clearSearchBtn;
    private View bannerView;
    private int bannerSeq;
    private int layerSeq;
    private int closingLayers;
    private String highlightId;
    private final java.util.Map<String, Long> openGuard = new HashMap<>();
    private final java.util.List<ValueAnimator> overviewAnimators = new ArrayList<>();
    private boolean overviewInit;
    private int prevOvTab = -1;
    private double prevOvTotal, prevOvDaily;
    private int prevOvCount;
    private final LinearLayout[] navSlots = new LinearLayout[4]; // 首页/记事/物品/账号
    private final NavIconView[] navIcons = new NavIconView[4];
    private final TextView[] navLabels = new TextView[4];
    private View navDot;

    private int insetTop, insetBottomNav, insetLeft, insetRight, bottomObstruction;
    // 照片缓存：LRU + 字节上限（旧版满 32 张整表清空会引发重解码卡顿）
    private final java.util.LinkedHashMap<String, Bitmap> photoCache =
            new java.util.LinkedHashMap<>(16, 0.75f, true);
    private static final long PHOTO_CACHE_MAX_BYTES = 24L * 1024 * 1024;
    private final java.util.concurrent.ExecutorService photoExecutor =
            java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "photo-decode");
                t.setDaemon(true);
                return t;
            });
    private final java.util.Set<String> photoInFlight =
            java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    private static final int REQ_PICK_PHOTO = 42;
    private static final int REQ_PICK_CHECKIN = 45;
    private static final int REQ_EXPORT = 43;
    private static final int REQ_IMPORT = 44;
    private static final String[] STATUS_NAMES = {"全部", "在用", "已退役"};
    private String pendingExportText;   // 待写入文件的备份内容（导出选文件期间暂存）
    private String pendingExportName;
    private static final String[] SORT_NAMES = {"日均高 → 低", "总价高 → 低", "购买新 → 旧", "持有最久"};
    private static final String[] FILTER_NAMES = {"全部", "QQ", "手机号", "微信", "邮箱"};
    // 动画曲线：进入标准减速，退出加速（无回弹）
    private static final PathInterpolator ENTER = new PathInterpolator(0.2f, 0f, 0f, 1f);
    private static final PathInterpolator EXIT = new PathInterpolator(0.4f, 0f, 1f, 1f);

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    // ---- 设计 token（v1.21：底#F2F2F3 卡#FFF 主字#111 次字黑55% 弱字黑38%
    // 线黑8% 蓝#2F7CF6点缀 绿pill浅绿；深色底#0A0A0A卡#1A1A1A输入#1F1F1F
    // 主白次白60%线白12%；无阴影无渐变。卡圆角20 tile14 chips999 输入14）----
    private int bgColor() { return dark ? 0xFF0A0A0A : 0xFFF2F2F3; }
    private int cardColor() { return dark ? 0xFF1A1A1A : 0xFFFFFFFF; }
    private int sheetColor() { return dark ? 0xFF1A1A1A : 0xFFFFFFFF; }
    private int fillColor() { return dark ? 0xFF1F1F1F : 0xFFF0F0F2; }
    private int fillStrongColor() { return dark ? 0xFF262626 : 0xFFE7E7E9; }
    private int hairlineColor() { return dark ? 0x1FFFFFFF : 0x14000000; }
    private int textColor() { return dark ? 0xFFFFFFFF : 0xFF111111; }
    private int dimColor() { return dark ? 0x99FFFFFF : 0x8C000000; }
    private int weakColor() { return dark ? 0x66FFFFFF : 0x61000000; }
    /** 蓝只给链接/状态点/命中标记，不做主按钮。 */
    private int accent() { return 0xFF2F7CF6; }
    private int accentText() { return dark ? 0xFF6FA8FF : 0xFF2F7CF6; }
    private int danger() { return dark ? 0xFFFF6961 : 0xFFD70015; }
    private int selBg() { return dark ? 0xFFFFFFFF : 0xFF000000; }
    private int selText() { return dark ? 0xFF000000 : Color.WHITE; }
    private GradientDrawable cardBg(float r) {
        GradientDrawable g = solid(cardColor(), r);
        if (dark) g.setStroke(Math.max(1, dp(1f)), 0x1FFFFFFF);
        return g;
    }
    private GradientDrawable dashedBg(float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.TRANSPARENT);
        g.setCornerRadius(dp(r));
        g.setStroke(Math.max(1, dp(1.2f)), dark ? 0x40FFFFFF : 0x33000000,
                dp(6), dp(5));
        return g;
    }
    private TextView statusPill(String text) {
        TextView t = tv("● " + text, 12, dark ? 0xFF5BD68A : 0xFF1E9E4A, true);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(dp(12), 0, dp(12), 0);
        t.setBackground(solid(dark ? 0xFF17301F : 0xFFE3F4E7, 999));
        return t;
    }
    private LinearLayout miniCards(String[][] pairs) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < pairs.length; i++) {
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.setBackground(solid(fillColor(), 14));
            c.setPadding(dp(14), dp(12), dp(14), dp(12));
            c.setMinimumHeight(dp(72));
            c.addView(tv(pairs[i][0], 11, dimColor(), false),
                    lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView v = tv(pairs[i][1], 17, textColor(), true);
            v.setSingleLine(true);
            int vLen = pairs[i][1].length();
            if (vLen > 10) v.setTextSize(12);
            else if (vLen > 8) v.setTextSize(14);
            else if (vLen > 7) v.setTextSize(15);
            v.setAutoSizeTextTypeUniformWithConfiguration(10, 17, 1,
                    TypedValue.COMPLEX_UNIT_SP);
            c.addView(v, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
            LinearLayout.LayoutParams cp = lp(0, dp(72));
            cp.weight = 1;
            if (i > 0) cp.leftMargin = dp(10);
            row.addView(c, cp);
        }
        return row;
    }

    /** 实色圆角填充，无边无影（输入/chip/次按钮/分段轨道）。 */
    private GradientDrawable solid(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable fillBg(float radiusDp) { return solid(fillColor(), radiusDp); }

    /** chip：选中黑胶囊，未选浅灰胶囊。 */
    private GradientDrawable chipBg(boolean sel) {
        return solid(sel ? selBg() : fillColor(), 999);
    }

    /** 浮层表面：底色 + 发丝描边（只给底栏/弹层/对话框）。 */
    private GradientDrawable surface(float radiusDp, int color) {
        GradientDrawable g = solid(color, radiusDp);
        g.setStroke(Math.max(1, dp(0.7f)), hairlineColor());
        return g;
    }

    /** 底部弹层背景：白卡，仅顶部两角 28 圆角，贴底全宽。 */
    private GradientDrawable sheetBg() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(sheetColor());
        float r = dp(28);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        g.setStroke(Math.max(1, dp(0.7f)), hairlineColor());
        return g;
    }

    /** 输入框背景：常态 fill，聚焦 fillStrong + 近黑描边。 */
    private android.graphics.drawable.StateListDrawable inputBg(float radiusDp) {
        GradientDrawable focused = solid(fillStrongColor(), radiusDp);
        focused.setStroke(Math.max(1, dp(1.5f)), textColor());
        android.graphics.drawable.StateListDrawable sld =
                new android.graphics.drawable.StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, focused);
        sld.addState(new int[]{}, fillBg(radiusDp));
        return sld;
    }

    /** 搜索胶囊背景：白卡底，聚焦近黑描边（暖底上靠白色分层）。 */
    private android.graphics.drawable.StateListDrawable capsuleInputBg() {
        GradientDrawable focused = solid(cardColor(), 999);
        focused.setStroke(Math.max(1, dp(1.5f)), textColor());
        android.graphics.drawable.StateListDrawable sld =
                new android.graphics.drawable.StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_focused}, focused);
        sld.addState(new int[]{}, cardBg(999));
        return sld;
    }

    private RippleDrawable ripple(GradientDrawable bg) {
        // 无遮罩涟漪：按内容 drawable 自身形状裁切（防共享 ConstantState 改色/白条）。
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(
                dark ? 0x33FFFFFF : 0x1A000000), bg, null);
    }

    /** 1px 发丝分隔线，左缩进与文字对齐。 */
    private View hairline(int leftInsetDp) {
        View v = new View(this);
        v.setBackgroundColor(hairlineColor());
        v.setTag("hairline");
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        p.leftMargin = dp(leftInsetDp);
        v.setLayoutParams(p);
        return v;
    }

    /** 按压微缩反馈（0.97，100 进 140 出），与涟漪叠加；行不缩放只 ripple。 */
    private void applyPress(View v) {
        android.animation.StateListAnimator sla = new android.animation.StateListAnimator();
        sla.addState(new int[]{android.R.attr.state_pressed},
                android.animation.ObjectAnimator.ofPropertyValuesHolder(v,
                        android.animation.PropertyValuesHolder.ofFloat("scaleX", 0.97f),
                        android.animation.PropertyValuesHolder.ofFloat("scaleY", 0.97f))
                        .setDuration(100));
        sla.addState(new int[]{},
                android.animation.ObjectAnimator.ofPropertyValuesHolder(v,
                        android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f),
                        android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f))
                        .setDuration(140));
        v.setStateListAnimator(sla);
    }

    private void roundOutline(View v, final float radiusDp) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(radiusDp));
            }
        });
    }

    /** 入口连点守卫：同一入口 400ms 内只开一次，防双击叠开两层。 */
    private boolean guarded(String key) {
        long now = System.currentTimeMillis();
        Long last = openGuard.get(key);
        if (last != null && now - last < 400) return true;
        openGuard.put(key, now);
        return false;
    }

    private FrameLayout circleIconBtn(int iconType, String desc, View.OnClickListener click) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(ripple(cardBg(999)));
        f.setContentDescription(desc);
        NavIconView icon = new NavIconView(iconType);
        icon.setColor(textColor());
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(20), dp(20));
        ip.gravity = Gravity.CENTER;
        f.addView(icon, ip);
        applyPress(f);
        f.setOnClickListener(click);
        return f;
    }

    private TextView tv(String text, float sp, int color, boolean semibold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        // 字重：>=17 用700、其余semibold用600（API28+真字重，旧机回退bold/medium）
        if (semibold) {
            if (Build.VERSION.SDK_INT >= 28) {
                t.setTypeface(Typeface.create(
                        Typeface.create("sans-serif", Typeface.NORMAL),
                        sp >= 17 ? 700 : 600, false));
            } else {
                t.setTypeface(sp >= 20
                        ? Typeface.create("sans-serif", Typeface.BOLD)
                        : Typeface.create("sans-serif-medium", Typeface.NORMAL));
            }
        }
        t.setIncludeFontPadding(false);
        t.setFontFeatureSettings("tnum"); // 等宽数字，金额对齐不跳动
        if (sp >= 28) t.setLetterSpacing(-0.01f); // 大数字/大标题微负字距，对照参考图
        // 行距收紧：大标题 1.0（参考图双行问候贴紧），正文 1.25/1.32
        t.setLineSpacing(0f, sp >= 28 ? 1.0f : sp >= 16 ? 1.25f : 1.32f);
        t.setBackgroundColor(Color.TRANSPARENT); // 文字行不许有底色块（防主题/OEM 默认背景）
        return t;
    }

    private LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private LinearLayout.LayoutParams lpM(int w, int h, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    /** 应用内提示条：无弹层时底部悬浮（底栏上方），有弹层时顶部（不压 footer）。
     *  撤销条独立通道：普通提示不终结删除撤销，两者可同时存在并互相避让。 */
    private void toast(String msg) {
        if (root == null) return;
        if (bannerView != null && bannerView.getParent() != null) {
            ((ViewGroup) bannerView.getParent()).removeView(bannerView);
        }
        final int seq = ++bannerSeq;
        TextView b = tv(msg, 13, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(solid(dark ? 0xFF2E2E30 : 0xFF000000, 999));
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setMinHeight(dp(52));
        b.setMinimumHeight(dp(52));
        b.setClickable(false);
        b.setFocusable(false);
        b.setElevation(0);
        b.setTranslationZ(dp(24) + (layerSeq + 60) * dp(2)); // 永远在当前所有弹层之上
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boolean undoShown = undoBarView != null && undoBarView.getParent() != null;
        if (layers.isEmpty()) {
            bp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            bp.bottomMargin = insetBottomNav + dp(80) + (undoShown ? dp(60) : 0);
        } else {
            bp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            bp.topMargin = Math.max(insetTop, dp(24)) + dp(12);
        }
        bp.leftMargin = dp(20); bp.rightMargin = dp(20);
        bannerView = b;
        root.addView(b, bp);
        b.setAlpha(0f);
        b.setTranslationY(dp(12));
        b.animate().alpha(1f).translationY(0).setDuration(200)
                .setInterpolator(ENTER).start();
        b.postDelayed(() -> {
            if (seq != bannerSeq) return;
            b.animate().alpha(0f).translationY(dp(8)).setDuration(180)
                    .setInterpolator(EXIT)
                    .withEndAction(() -> {
                        if (b.getParent() != null) ((ViewGroup) b.getParent()).removeView(b);
                        if (bannerView == b) bannerView = null;
                    }).start();
        }, 2000);
    }

    private static String safeStr(String v) { return v == null ? "" : v; }

    private long todayEpochDay() {
        Calendar c = Calendar.getInstance();
        return Logic.epochDay(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    // ---------- 生命周期 ----------
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        // 最近任务缩略图防窥：Android 13+ 关闭最近任务截图（账号页不进缩略图），
        // 不用 FLAG_SECURE——那会连用户自己截图报 bug 都截不了。
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        store = new Store(this);
        store.load();
        if (savedInstanceState != null) {
            tab = Math.max(0, Math.min(4, savedInstanceState.getInt("tab", 0)));
            sortMode = Math.max(0, Math.min(3,
                    savedInstanceState.getInt("sortMode", 0)));
            filterMode = Math.max(0, Math.min(4,
                    savedInstanceState.getInt("filterMode", 0)));
            statusMode = Math.max(0, Math.min(2,
                    savedInstanceState.getInt("statusMode", 0)));
            categoryFilter = safeStr(savedInstanceState.getString("categoryFilter", ""));
            searchByTab[0] = safeStr(savedInstanceState.getString("search0", ""));
            searchByTab[1] = safeStr(savedInstanceState.getString("search1", ""));
            searchByTab[2] = safeStr(savedInstanceState.getString("search2", ""));
            searchByTab[3] = safeStr(savedInstanceState.getString("search3", ""));
            searchByTab[4] = safeStr(savedInstanceState.getString("search4", ""));
            globalQuery = safeStr(savedInstanceState.getString("globalQuery", ""));
            searchScope = Math.max(0, Math.min(2,
                    savedInstanceState.getInt("searchScope", 0)));
            searchText = searchByTab[tab];
        }
        // 旧明文数据首次启动立即迁移加密（失败保留原文件，下次启动再试，不丢数据）
        boolean legacyMigFailed = store.legacyPlaintext && !store.dataLost && !store.save();
        buildRoot();
        refreshAll(false);
        if (legacyMigFailed) {
            toast("旧数据加密迁移失败，数据完好，下次启动会重试");
        }
        // 后台：清孤儿照片（只删本次启动前的文件，防误删刚选的）+ 明文照片加密迁移
        final long startCutoff = System.currentTimeMillis();
        final java.util.List<String> referenced = new java.util.ArrayList<>();
        for (Store.Item it : store.items) if (!it.photo.isEmpty()) referenced.add(it.photo);
        for (Store.Checkin c : store.checkins) referenced.addAll(c.photos);
        new Thread(() -> {
            cleanupOrphanPhotos(startCutoff);
            store.migratePlainPhotos(referenced);
        }, "photo-maintain").start();
        if (store.dataLost) {
            toast("本地数据文件损坏，已以空状态启动（坏文件未被覆盖）");
        } else if (store.recoveredFromBackup) {
            toast("主数据文件损坏，已从备份恢复");
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        searchByTab[tab] = searchText;
        outState.putInt("tab", tab);
        outState.putInt("sortMode", sortMode);
        outState.putInt("filterMode", filterMode);
        outState.putInt("statusMode", statusMode);
        outState.putString("categoryFilter", categoryFilter);
        outState.putString("search0", searchByTab[0]);
        outState.putString("search1", searchByTab[1]);
        outState.putString("search2", searchByTab[2]);
        outState.putString("search3", searchByTab[3]);
        outState.putString("search4", searchByTab[4]);
        outState.putString("globalQuery", globalQuery);
        outState.putInt("searchScope", searchScope);
    }

    /** 清理未被任何物品引用的照片文件（表单中途进程被杀/保存失败残留）。
     *  数据从备份恢复或损坏时跳过，避免误删可能还需要的照片。 */
    private void cleanupOrphanPhotos(long cutoffMillis) {
        if (store.recoveredFromBackup || store.dataLost) return;
        try {
            java.util.Set<String> used = new java.util.HashSet<>();
            for (Store.Item it : store.items) if (!it.photo.isEmpty()) used.add(it.photo);
            for (Store.Checkin c : store.checkins) used.addAll(c.photos);
            File[] files = store.photoDir().listFiles();
            if (files == null) return;
            for (File f : files) {
                // 只删启动前就存在且未被引用的（.tmp 残留一并清），
                // 启动后新选的照片 lastModified 更晚，绝不误删
                if (f.isFile() && f.lastModified() < cutoffMillis
                        && !used.contains(f.getName())) f.delete();
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        boolean newDark = (newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        if (newDark != dark) {
            dark = newDark;
            // 深色切换：重建一级界面；弹层若开着则保留其视图（颜色在下次打开时更新）
            boolean hadLayers = !layers.isEmpty();
            View focusBefore = getCurrentFocus();
            int selBefore = focusBefore instanceof EditText
                    ? ((EditText) focusBefore).getSelectionStart() : -1;
            buildRoot();
            refreshAll(false);
            if (hadLayers && focusBefore != null && focusBefore.isAttachedToWindow()
                    && focusBefore != searchView) {
                focusBefore.requestFocus();
                if (focusBefore instanceof EditText && selBefore >= 0) {
                    EditText et = (EditText) focusBefore;
                    et.setSelection(Math.max(0,
                            Math.min(selBefore, et.getText().length())));
                }
            }
            if (hadLayers) toast("已切换深色模式，正在编辑的内容请保存后重开查看新配色");
        } else {
            // 横竖屏：只重排，不丢表单/滚动；导航指示点按新宽重定位
            if (root != null) root.requestLayout();
            for (Layer l : layers) l.overlay.requestLayout();
            refreshNav(false);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 跨天回来：记事今日列表自动重置（打卡按日期判定，无需清数据）
        if (tab == TAB_NOTES && notesShownDay >= 0
                && notesShownDay != todayEpochDay() && layers.isEmpty()) {
            refreshNotes(false);
        }
        // 从选图/选文件等外部界面回来：焦点若串回下层搜索框立刻清掉；
        // 无弹层时焦点停 root，不自动聚焦搜索框。
        if (root == null) return;
        root.post(() -> {
            // 有弹层时搜索框不许持有焦点；无弹层时用户切后台回来保留搜索焦点
            if (!layers.isEmpty() && ((searchView != null && searchView.isFocused())
                    || (globalSearchView != null && globalSearchView.isFocused()))) {
                parkFocusOnRoot();
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (!layers.isEmpty()) {
            closeTopLayer();   // 逐层关闭，绝不从编辑层直接退桌面
        } else {
            super.onBackPressed();
        }
    }

    // ---------- 一级界面 ----------
    private void buildRoot() {
        // 边到边 + 手动 insets：刘海/状态栏/手势条/键盘都由 bottomObstruction 统一处理
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
        if (!dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);

        bannerView = null;
        root = new FrameLayout(this);
        root.setBackgroundColor(bgColor());
        // 【焦点根源修复】一级界面里唯一的 EditText 是搜索框，Android 会把初始焦点
        // 自动给第一个可聚焦控件，于是没点搜索框光标也在里面、键盘连着它，
        // 打开添加表单后打字仍串进下层搜索框。让 root 本身可停靠焦点并优先于
        // 子控件（FOCUS_AFTER_DESCENDANTS 不行、要用 BEFORE 抢在搜索框之前），
        // 进页面/关层回一级时焦点停在 root，不落搜索框、不弹键盘。
        root.setFocusable(true);
        root.setFocusableInTouchMode(true);
        root.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        root.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        root.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 首页（第一屏）：独立滚动容器，与列表页 chrome 按 tab 显隐
        homeScroll = new ScrollView(this);
        homeScroll.setVerticalScrollBarEnabled(false);
        homeBox = new LinearLayout(this);
        homeBox.setOrientation(LinearLayout.VERTICAL);
        homeBox.setPadding(dp(20), dp(2), dp(20), dp(100));
        homeScroll.addView(homeBox, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams hsp = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        hsp.weight = 1;
        homeScroll.setVisibility(View.GONE);
        content.addView(homeScroll, hsp);

        // 记事页：独立滚动容器
        notesScroll = new ScrollView(this);
        notesScroll.setVerticalScrollBarEnabled(false);
        notesBox = new LinearLayout(this);
        notesBox.setOrientation(LinearLayout.VERTICAL);
        notesBox.setPadding(dp(20), dp(2), dp(20), dp(100));
        notesScroll.addView(notesBox, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams nsp2 = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        nsp2.weight = 1;
        notesScroll.setVisibility(View.GONE);
        content.addView(notesScroll, nsp2);

        // 头部：大标题左，右上白色圆形图标按钮（搜索/备份）
        LinearLayout header = new LinearLayout(this);
        headerView = header;
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(6), dp(20), 0);
        header.setMinimumHeight(dp(48));
        titleView = tv("物品", 30, textColor(), true);
        header.addView(titleView, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams) titleView.getLayoutParams()).weight = 1;
        FrameLayout headSearch = circleIconBtn(NavIconView.SEARCH, "搜索",
                v -> switchTab(TAB_SEARCH));
        header.addView(headSearch, lp(dp(40), dp(40)));
        FrameLayout headBackup = circleIconBtn(NavIconView.BACKUP, "备份导出导入",
                v -> openBackupMenu());
        LinearLayout.LayoutParams hbp = lp(dp(40), dp(40));
        hbp.leftMargin = dp(10);
        header.addView(headBackup, hbp);
        content.addView(header, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        overviewBox = new LinearLayout(this);
        overviewBox.setOrientation(LinearLayout.VERTICAL);
        overviewBox.setPadding(dp(20), dp(2), dp(20), 0);
        content.addView(overviewBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 搜索胶囊高 52：浅灰全胶囊，左放大镜，右内嵌清除 ×（44 热区）
        FrameLayout searchRow = new FrameLayout(this);
        searchRowView = searchRow;
        ImageView searchIcon = new ImageView(this);
        searchIcon.setImageResource(R.drawable.ic_search);
        searchIcon.setColorFilter(dimColor());
        FrameLayout.LayoutParams sip = new FrameLayout.LayoutParams(dp(21), dp(21));
        sip.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        sip.leftMargin = dp(16);
        searchIcon.setClickable(false);
        searchView = new EditText(this);
        searchView.setHint("搜索物品");
        searchView.setSingleLine(true);
        searchView.setTextSize(15);
        searchView.setTextColor(textColor());
        searchView.setHintTextColor(dimColor());
        searchView.setBackground(capsuleInputBg()); // 聚焦描边挂在输入框自身才生效
        searchView.setPadding(dp(44), 0, dp(44), 0);
        searchView.setFontFeatureSettings("tnum");
        searchView.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchView.setOnEditorActionListener((v, actionId, event) -> {
            // 按键盘「搜索」后收键盘并把焦点还给 root，免得焦点残留在搜索框
            clearFocusAndHideKeyboard();
            return true;
        });
        searchView.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(60)});
        searchView.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                if (suppressSearchWatcher) return;
                searchText = s.toString().trim();
                searchByTab[tab] = searchText;
                if (clearSearchBtn != null) {
                    boolean show = s.length() > 0;
                    if (show && clearSearchBtn.getVisibility() != View.VISIBLE) {
                        clearSearchBtn.setVisibility(View.VISIBLE);
                        clearSearchBtn.setAlpha(0f);
                        clearSearchBtn.animate().alpha(1f).setDuration(160)
                                .setInterpolator(ENTER).start();
                    } else if (!show) {
                        clearSearchBtn.setVisibility(View.GONE);
                    }
                }
                // 防抖：快速打字不逐字重建整个列表，停顿 90ms 再刷新
                searchView.removeCallbacks(searchRefresh);
                searchView.postDelayed(searchRefresh, 90);
            }
        });
        searchRow.addView(searchView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        // 图标必须在输入框之后添加，否则被输入框背景盖住看不见
        searchRow.addView(searchIcon, sip);
        clearSearchBtn = tv("×", 18, dimColor(), true);
        clearSearchBtn.setGravity(Gravity.CENTER);
        clearSearchBtn.setBackground(ripple(solid(Color.TRANSPARENT, 12)));
        clearSearchBtn.setContentDescription("清除搜索");
        clearSearchBtn.setVisibility(View.GONE);
        applyPress(clearSearchBtn);
        clearSearchBtn.setOnClickListener(v -> {
            searchView.removeCallbacks(searchRefresh);
            searchView.setText("");
            refreshList(false);
        });
        FrameLayout.LayoutParams cbp = new FrameLayout.LayoutParams(dp(44), dp(44));
        cbp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        searchRow.addView(clearSearchBtn, cbp);
        content.addView(searchRow, lpM(ViewGroup.LayoutParams.MATCH_PARENT, dp(44), 20, 12, 20, 0));

        // 筛选文字行高 44：左文字按钮，右计数（不做药丸）
        LinearLayout row = new LinearLayout(this);
        filterRowView = row;
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), 0, dp(20), 0);
        row.setMinimumHeight(dp(36));
        sortFilterBtn = tv("", 13, textColor(), true);
        sortFilterBtn.setGravity(Gravity.CENTER_VERTICAL);
        sortFilterBtn.setBackground(ripple(solid(Color.TRANSPARENT, 12)));
        sortFilterBtn.setPadding(0, 0, dp(12), 0);
        sortFilterBtn.setMinHeight(dp(44));
        sortFilterBtn.setSingleLine(true);
        sortFilterBtn.setAutoSizeTextTypeUniformWithConfiguration(11, 13, 1,
                TypedValue.COMPLEX_UNIT_SP);
        applyPress(sortFilterBtn);
        sortFilterBtn.setOnClickListener(v -> openSortFilterMenu());
        row.addView(sortFilterBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
        statusBtn = tv("", 13, textColor(), true);
        statusBtn.setGravity(Gravity.CENTER_VERTICAL);
        statusBtn.setBackground(ripple(solid(Color.TRANSPARENT, 12)));
        statusBtn.setPadding(dp(12), 0, dp(12), 0);
        statusBtn.setMinHeight(dp(44));
        statusBtn.setSingleLine(true);
        statusBtn.setAutoSizeTextTypeUniformWithConfiguration(11, 13, 1,
                TypedValue.COMPLEX_UNIT_SP);
        applyPress(statusBtn);
        statusBtn.setOnClickListener(v -> openStatusMenu());
        row.addView(statusBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
        countView = tv("", 13, dimColor(), false);
        countView.setSingleLine(true);
        countView.setAutoSizeTextTypeUniformWithConfiguration(8, 13, 1,
                TypedValue.COMPLEX_UNIT_SP);
        countView.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams cp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.weight = 1;
        row.addView(countView, cp);
        content.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 分类筛选 chips（物品页且已有分类时才显示，chip 高 36/热区 44，横向滑动）
        categoryScroll = new HorizontalScrollView(this);
        categoryScroll.setHorizontalScrollBarEnabled(false);
        categoryRow = new LinearLayout(this);
        categoryRow.setOrientation(LinearLayout.HORIZONTAL);
        categoryRow.setGravity(Gravity.CENTER_VERTICAL);
        categoryRow.setPadding(dp(20), 0, dp(20), 0);
        categoryRow.setMinimumHeight(dp(42));
        categoryScroll.addView(categoryRow, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)));
        categoryScroll.setVisibility(View.GONE);
        content.addView(categoryScroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        // 列表：行白底 + 发丝线，行内边距 20，底部留白避开浮动底栏
        listScroll = new ScrollView(this);
        listScroll.setVerticalScrollBarEnabled(false);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(dp(20), dp(2), dp(20), dp(100));
        listScroll.addView(listBox, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams sp = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        sp.weight = 1;
        content.addView(listScroll, sp);

        // ---------- 搜索页 ----------
        searchPage = new LinearLayout(this);
        searchPage.setOrientation(LinearLayout.VERTICAL);
        searchPage.setPadding(dp(20), dp(12), dp(20), 0);
        LinearLayout searchHead = new LinearLayout(this);
        searchHeadView = searchHead;
        searchHead.setOrientation(LinearLayout.HORIZONTAL);
        searchHead.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout searchHeadText = new LinearLayout(this);
        searchHeadText.setOrientation(LinearLayout.VERTICAL);
        TextView searchTitle = tv("搜索", 30, textColor(), true);
        searchHeadText.addView(searchTitle, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView searchSub = tv("名称、标识、备注、网址都能搜", 13, dimColor(), false);
        searchHeadText.addView(searchSub, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
        LinearLayout.LayoutParams shtp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        shtp.weight = 1;
        searchHead.addView(searchHeadText, shtp);
        searchPage.addView(searchHead, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout globalSearchRow = new FrameLayout(this);
        globalSearchView = new EditText(this);
        globalSearchView.setHint("搜物品或账号");
        globalSearchView.setSingleLine(true);
        globalSearchView.setTextSize(15);
        globalSearchView.setTextColor(textColor());
        globalSearchView.setHintTextColor(dimColor());
        globalSearchView.setBackground(capsuleInputBg());
        globalSearchView.setPadding(dp(48), 0, dp(48), 0);
        globalSearchView.setFontFeatureSettings("tnum");
        globalSearchView.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        globalSearchView.setOnEditorActionListener((v, actionId, event) -> {
            clearFocusAndHideKeyboard();
            return true;
        });
        globalSearchView.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(60)});
        globalSearchView.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                globalQuery = s.toString().trim();
                if (globalClearBtn != null) {
                    globalClearBtn.setVisibility(s.length() > 0
                            ? View.VISIBLE : View.GONE);
                }
                globalSearchView.removeCallbacks(globalSearchRefresh);
                globalSearchView.postDelayed(globalSearchRefresh, 90);
            }
        });
        globalSearchRow.addView(globalSearchView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        ImageView globalSearchIcon = new ImageView(this);
        globalSearchIcon.setImageResource(R.drawable.ic_search);
        globalSearchIcon.setColorFilter(dimColor());
        globalSearchIcon.setClickable(false);
        FrameLayout.LayoutParams gsip = new FrameLayout.LayoutParams(dp(22), dp(22));
        gsip.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        gsip.leftMargin = dp(18);
        globalSearchRow.addView(globalSearchIcon, gsip);
        globalClearBtn = tv("×", 18, dimColor(), true);
        globalClearBtn.setGravity(Gravity.CENTER);
        globalClearBtn.setBackground(ripple(solid(Color.TRANSPARENT, 999)));
        globalClearBtn.setContentDescription("清除搜索");
        globalClearBtn.setVisibility(View.GONE);
        applyPress(globalClearBtn);
        globalClearBtn.setOnClickListener(v -> {
            globalSearchView.removeCallbacks(globalSearchRefresh);
            globalSearchView.setText("");
            refreshSearchResults();
        });
        FrameLayout.LayoutParams gcbp = new FrameLayout.LayoutParams(dp(44), dp(44));
        gcbp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        globalSearchRow.addView(globalClearBtn, gcbp);
        searchPage.addView(globalSearchRow, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44), 0, 14, 0, 0));

        LinearLayout scopeRow = new LinearLayout(this);
        scopeRow.setOrientation(LinearLayout.HORIZONTAL);
        scopeRow.setGravity(Gravity.CENTER_VERTICAL);
        String[] scopeNames = {"全部", "物品", "账号"};
        for (int i = 0; i < 3; i++) {
            final int scope = i;
            TextView chip = tv(scopeNames[i], 13, dimColor(), true);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setPadding(dp(18), 0, dp(18), 0);
            applyPress(chip);
            chip.setOnClickListener(v -> {
                if (searchScope == scope) return;
                searchScope = scope;
                styleScopeChips();
                refreshSearchResults();
            });
            scopeChips[i] = chip;
            FrameLayout chipWrap = new FrameLayout(this);
            chipWrap.addView(chip, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34),
                    Gravity.CENTER_VERTICAL));
            chipWrap.setOnClickListener(v -> chip.performClick());
            LinearLayout.LayoutParams scp2 = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
            if (i > 0) scp2.leftMargin = dp(8);
            scopeRow.addView(chipWrap, scp2);
        }
        searchPage.addView(scopeRow, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        styleScopeChips();

        ScrollView searchScroll = new ScrollView(this);
        searchScroll.setVerticalScrollBarEnabled(false);
        searchResultsBox = new LinearLayout(this);
        searchResultsBox.setOrientation(LinearLayout.VERTICAL);
        searchResultsBox.setPadding(0, dp(2), 0, dp(100));
        searchScroll.addView(searchResultsBox, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams ssp = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        ssp.weight = 1;
        searchPage.addView(searchScroll, ssp);
        searchPage.setVisibility(View.GONE);
        LinearLayout.LayoutParams spp = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        spp.weight = 1;
        content.addView(searchPage, spp);
        if (!globalQuery.isEmpty()) {
            globalSearchView.setText(globalQuery);
            globalSearchView.setSelection(globalQuery.length());
            globalClearBtn.setVisibility(View.VISIBLE);
        }
        // 底栏：左下白色胶囊导航（选中浅灰胶囊+图标+文字）+ 右下独立黑圆＋
        tabBar = new LinearLayout(this);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setGravity(Gravity.CENTER_VERTICAL);
        tabBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout navCapsule = new LinearLayout(this);
        navCapsule.setOrientation(LinearLayout.HORIZONTAL);
        navCapsule.setGravity(Gravity.CENTER_VERTICAL);
        navCapsule.setBackground(cardBg(999));
        navCapsule.setPadding(dp(5), dp(5), dp(5), dp(5));
        String[] navNames = {"首页", "记事", "物品", "账号"};
        int[] navTabs = {TAB_HOME, TAB_NOTES, TAB_ITEMS, TAB_ACCOUNT};
        int[] navIconTypes = {NavIconView.HOME, NavIconView.NOTE, NavIconView.BOX,
                NavIconView.PERSON};
        for (int i = 0; i < 4; i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER);
            cell.setPadding(dp(10), 0, dp(10), 0);
            cell.setContentDescription(navNames[i]);
            applyPress(cell);
            NavIconView icon = new NavIconView(navIconTypes[i]);
            icon.setColor(dimColor());
            cell.addView(icon, lp(dp(22), dp(22)));
            TextView label = tv(navNames[i], 13, textColor(), true);
            label.setSingleLine(true);
            LinearLayout.LayoutParams llp = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.leftMargin = dp(6);
            cell.addView(label, llp);
            final int target = navTabs[i];
            cell.setOnClickListener(v -> switchTab(target));
            navSlots[i] = cell;
            navIcons[i] = icon;
            navLabels[i] = label;
            if (i > 0) {
                LinearLayout.LayoutParams cp2 = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(46));
                cp2.leftMargin = dp(2);
                navCapsule.addView(cell, cp2);
            } else {
                navCapsule.addView(cell, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(46)));
            }
        }
        tabBar.addView(navCapsule, lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        View navSpacer = new View(this);
        LinearLayout.LayoutParams nsp = lp(0, 1);
        nsp.weight = 1;
        tabBar.addView(navSpacer, nsp);
        TextView plus = tv("＋", 24, selText(), true);
        plus.setGravity(Gravity.CENTER);
        plus.setBackground(ripple(solid(selBg(), 999)));
        plus.setContentDescription("记一笔");
        applyPress(plus);
        plus.setOnClickListener(v -> openAddMenu());
        tabBar.addView(plus, lp(dp(56), dp(56)));
        navDot = new View(this);
        navDot.setVisibility(View.GONE);
        FrameLayout.LayoutParams tbp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        tbp.leftMargin = dp(20); tbp.rightMargin = dp(20);
        tbp.bottomMargin = dp(12);
        root.addView(tabBar, tbp);

        // 安全区 + 键盘遮挡统一处理
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets sys = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                insetTop = sys.top; insetBottomNav = sys.bottom;
                insetLeft = sys.left; insetRight = sys.right;
                int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
                // 部分输入法窗口含透明工具栏区，IME inset 比键盘视觉高度大，
                // 照单全收会把弹层顶到只剩标题+底栏、表单 body 塌成 0。
                // 用可见区域推算的遮挡封顶：弹层底贴键盘视觉顶部即可。
                android.graphics.Rect frame = new android.graphics.Rect();
                v.getWindowVisibleDisplayFrame(frame);
                int[] loc = new int[2];
                v.getLocationOnScreen(loc);
                int frameObstructed = (loc[1] + v.getHeight()) - frame.bottom;
                int obstruction = Math.max(insetBottomNav, ime);
                if (frameObstructed > insetBottomNav) {
                    obstruction = Math.min(obstruction,
                            Math.max(insetBottomNav, frameObstructed));
                }
                updateObstruction(obstruction);
            } else {
                insetTop = insets.getSystemWindowInsetTop();
                insetBottomNav = insets.getSystemWindowInsetBottom();
                insetLeft = insets.getSystemWindowInsetLeft();
                insetRight = insets.getSystemWindowInsetRight();
                updateObstruction(insetBottomNav);
            }
            applyInsets();
            return insets;
        });
        // API<30 或 adjustResize 差异兜底：可见区域变化推算键盘高度
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            android.graphics.Rect frame = new android.graphics.Rect();
            root.getWindowVisibleDisplayFrame(frame);
            int[] loc = new int[2];
            root.getLocationOnScreen(loc);
            int obstructed = (loc[1] + root.getHeight()) - frame.bottom;
            if (obstructed < 0) obstructed = 0;
            int target = Math.max(insetBottomNav, obstructed);
            if (Math.abs(target - bottomObstruction) > dp(4)) {
                updateObstruction(target);
                applyInsets();
            }
        });

        if (!searchText.isEmpty()) {
            suppressSearchWatcher = true;
            searchView.setText(searchText);
            suppressSearchWatcher = false;
            clearSearchBtn.setVisibility(View.VISIBLE);
        }
        setContentView(root);
        // 重建界面时把已有弹层重新挂到新 root 之上（深色切换不丢表单）
        for (Layer l : layers) {
            if (l.overlay.getParent() != null) ((ViewGroup) l.overlay.getParent()).removeView(l.overlay);
            root.addView(l.overlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        syncChromeVisibility();
        applyInsets();
        // 深色切换重建 root：撤销条重新挂到新 root，撤销机会不丢
        if (undoBarView != null && undoSeq > 0) {
            if (undoBarView.getParent() != null) {
                ((ViewGroup) undoBarView.getParent()).removeView(undoBarView);
            }
            FrameLayout.LayoutParams ubp2 = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            ubp2.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            ubp2.bottomMargin = insetBottomNav + dp(80);
            ubp2.leftMargin = dp(20); ubp2.rightMargin = dp(20);
            root.addView(undoBarView, ubp2);
            syncUndoBarVisibility();
        }
        // 首帧布局后停靠焦点：无弹层停 root（搜索框不自动聚焦）；
        // 有弹层（深色重建）只确保搜索框不持有焦点，不抢表单正在编辑的字段。
        root.post(() -> {
            boolean stray = (searchView != null && searchView.isFocused())
                    || (globalSearchView != null && globalSearchView.isFocused());
            if (layers.isEmpty()) {
                if (tab == TAB_SEARCH) {
                    // 进程恢复/重建后落搜索页：与 switchTab 进搜索页同等聚焦
                    focusGlobalSearchDelayed();
                } else if (stray) parkFocusOnRoot();
            } else if (stray) {
                if (searchView != null) searchView.clearFocus();
                if (globalSearchView != null) globalSearchView.clearFocus();
            }
        });
    }

    /** 焦点停靠 root 并收键盘：一级界面默认态，搜索框不持有焦点。 */
    private void parkFocusOnRoot() {
        View cur = getCurrentFocus();
        if (cur != null && cur != root) cur.clearFocus();
        if (root != null) root.requestFocus();
        hideKeyboard();
    }

    private void hideKeyboard() {
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager)
                        getSystemService(INPUT_METHOD_SERVICE);
        View token = getCurrentFocus();
        if (token == null) token = root;
        if (imm != null && token != null) {
            imm.hideSoftInputFromWindow(token.getWindowToken(), 0);
        }
    }

    /** 清掉当前焦点并收键盘（开无输入弹层/切页/关层回一级时用）。 */
    private void clearFocusAndHideKeyboard() {
        parkFocusOnRoot();
    }

    private static boolean isDescendantOf(View v, View ancestor) {
        View cur = v;
        while (cur != null) {
            if (cur == ancestor) return true;
            cur = cur.getParent() instanceof View ? (View) cur.getParent() : null;
        }
        return false;
    }

    /** 面板内第一个可见 EditText（表单首字段）；隐藏行（GONE）不算。 */
    private static EditText firstVisibleEditText(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                EditText e = firstVisibleEditText(g.getChildAt(i));
                if (e != null) return e;
            }
        }
        return null;
    }

    /** 有弹层（或弹层正在关闭动画中）时隐藏底栏，全部关完才恢复，绝不浮在弹层上。 */
    private void syncChromeVisibility() {
        if (tabBar == null) return;
        tabBar.setVisibility(layers.isEmpty() && closingLayers == 0
                ? View.VISIBLE : View.INVISIBLE);
    }

    private void updateObstruction(int v) {
        // 输入法窗口含透明区时 inset/可见区域都会高估遮挡，弹层会被顶出屏幕
        // （标题把手消失）。封顶保证可用高至少 200dp：标题+内容+底栏，
        // 底栏按钮仍完整露在输入法窗口（含其浮动工具栏）上方。
        if (root != null && root.getHeight() > 0) {
            int maxObstruction = root.getHeight() - insetTop - dp(200);
            if (maxObstruction > insetBottomNav) v = Math.min(v, maxObstruction);
        }
        bottomObstruction = v;
    }

    private void applyInsets() {
        if (content == null) return;
        content.setPadding(insetLeft, insetTop, insetRight, 0);
        FrameLayout.LayoutParams tbp = (FrameLayout.LayoutParams) tabBar.getLayoutParams();
        tbp.bottomMargin = Math.max(insetBottomNav, 0) + dp(12);
        tbp.leftMargin = dp(20) + insetLeft;
        tbp.rightMargin = dp(20) + insetRight;
        tabBar.setLayoutParams(tbp);
        // 底部留白 = 底栏高56 + 距底12 + 间隙32 + 导航栏 inset（视口延伸到
        // 导航栏后，不加 inset 时最后一行会被浮动底栏压住）+ 键盘额外遮挡
        int bottomPad = dp(100) + insetBottomNav
                + Math.max(0, bottomObstruction - insetBottomNav);
        listBox.setPadding(dp(20), dp(2), dp(20), bottomPad);
        if (homeBox != null) homeBox.setPadding(dp(20), dp(2), dp(20), bottomPad);
        if (notesBox != null) notesBox.setPadding(dp(20), dp(2), dp(20), bottomPad);
        if (searchResultsBox != null) {
            searchResultsBox.setPadding(0, dp(2), 0, bottomPad);
        }
        // 键盘弹起时收起搜索标题区，结果首行不被键盘盖住
        if (searchHeadView != null) {
            searchHeadView.setVisibility(bottomObstruction > dp(120)
                    ? View.GONE : View.VISIBLE);
        }
        for (Layer l : layers) {
            l.overlay.setPadding(insetLeft, insetTop, insetRight,
                    Math.max(bottomObstruction, insetBottomNav));
        }
        if (undoBarView != null && undoBarView.getParent() != null
                && undoBarView.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams ubp =
                    (FrameLayout.LayoutParams) undoBarView.getLayoutParams();
            ubp.bottomMargin = insetBottomNav + dp(80); // 底栏上方 + 12dp 间隙
            undoBarView.setLayoutParams(ubp);
        }
    }

    private void clearListSearch(int whichTab) {
        searchByTab[whichTab] = "";
        if (tab == whichTab) {
            searchText = "";
            suppressSearchWatcher = true;
            searchView.setText("");
            suppressSearchWatcher = false;
            clearSearchBtn.setVisibility(View.GONE);
        }
    }

    private void switchTab(int idx) {
        if (tab == idx) {
            // 再点当前页回顶部（首页问候/列表首行）
            if (idx == TAB_HOME && homeScroll != null) homeScroll.smoothScrollTo(0, 0);
            else if (idx == TAB_NOTES && notesScroll != null) notesScroll.smoothScrollTo(0, 0);
            else if (listScroll != null) listScroll.smoothScrollTo(0, 0);
            return;
        }
        // 切页清焦点收键盘：列表搜索框两页共用一个控件，焦点残留会让打字串进另一页
        clearFocusAndHideKeyboard();
        searchByTab[tab] = searchText;
        tab = idx;
        searchText = searchByTab[tab];
        suppressSearchWatcher = true;
        searchView.setText(searchText);
        suppressSearchWatcher = false;
        clearSearchBtn.setVisibility(searchText.isEmpty() ? View.GONE : View.VISIBLE);
        if (tab == TAB_HOME && homeScroll != null) homeScroll.post(() -> homeScroll.scrollTo(0, 0));
        refreshAll(true);
        if (tab == TAB_SEARCH) focusGlobalSearchDelayed();
    }

    /** 进/回搜索页直接可打字（焦点只给搜索页自己的框，不串列表搜索）。 */
    private void focusGlobalSearchDelayed() {
        if (globalSearchView == null) return;
        globalSearchView.postDelayed(() -> {
            if (tab == TAB_SEARCH && layers.isEmpty() && closingLayers == 0) {
                globalSearchView.setSelection(globalSearchView.getText().length());
                focusAndShowKeyboard(globalSearchView);
            }
        }, 120);
    }

    private void refreshAll(boolean animate) {
        boolean listTab = tab == TAB_ITEMS || tab == TAB_ACCOUNT;
        homeScroll.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        if (notesScroll != null) notesScroll.setVisibility(tab == TAB_NOTES ? View.VISIBLE : View.GONE);
        searchPage.setVisibility(tab == TAB_SEARCH ? View.VISIBLE : View.GONE);
        headerView.setVisibility(listTab ? View.VISIBLE : View.GONE);
        overviewBox.setVisibility(listTab ? View.VISIBLE : View.GONE);
        searchRowView.setVisibility(listTab ? View.VISIBLE : View.GONE);
        filterRowView.setVisibility(listTab ? View.VISIBLE : View.GONE);
        listScroll.setVisibility(listTab ? View.VISIBLE : View.GONE);
        if (!listTab) categoryScroll.setVisibility(View.GONE);
        titleView.setText(tab == TAB_ACCOUNT ? "账号" : "物品");
        searchView.setHint(tab == TAB_ACCOUNT ? "搜索账号" : "搜索物品");
        refreshNav(animate);
        if (animate) {
            // 切页淡入 + 轻横滑（只动当前页容器）
            View page = tab == TAB_HOME ? homeScroll
                    : tab == TAB_NOTES ? notesScroll
                    : tab == TAB_SEARCH ? searchPage : listScroll;
            page.setAlpha(0f);
            page.setTranslationX(dp(14));
            page.animate().alpha(1f).translationX(0).setDuration(240)
                    .setInterpolator(ENTER).start();
            if (listTab) {
                titleView.setAlpha(0f);
                titleView.animate().alpha(1f).setDuration(240).setInterpolator(ENTER).start();
                overviewBox.setAlpha(0f);
                overviewBox.setTranslationY(dp(12));
                overviewBox.animate().alpha(1f).translationY(0).setDuration(240)
                        .setInterpolator(ENTER).start();
            }
        }
        if (tab == TAB_HOME) {
            refreshHome(animate || !homeShownOnce);
            homeShownOnce = true;
            return;
        }
        if (tab == TAB_NOTES) {
            refreshNotes(animate);
            return;
        }
        if (tab == TAB_SEARCH) {
            styleScopeChips();
            refreshSearchResults();
            return;
        }
        // 筛选文字按钮：非默认时尾加橙色小圆点，不整字变色
        if (tab == TAB_ITEMS) {
            sortFilterBtn.setText(filterLabel(SORT_NAMES[sortMode], sortMode != 0));
            statusBtn.setVisibility(View.VISIBLE);
            statusBtn.setText(filterLabel(STATUS_NAMES[statusMode], statusMode != 0));
        } else {
            sortFilterBtn.setText(filterLabel(
                    filterMode == 0 ? "全部方式" : FILTER_NAMES[filterMode], filterMode != 0));
            statusBtn.setVisibility(View.GONE);
        }
        refreshOverview();
        refreshCategoryChips();
        refreshList(animate);
    }

    /** 底导航选中态：图标/字变近黑（深色变白），橙色小圆点滑动到槽位中心。 */
    private void refreshNav(boolean animate) {
        int[] navTabs = {TAB_HOME, TAB_NOTES, TAB_ITEMS, TAB_ACCOUNT};
        for (int i = 0; i < 4; i++) {
            boolean sel = navTabs[i] == tab;
            if (navIcons[i] != null) navIcons[i].setColor(sel ? textColor() : dimColor());
            if (navLabels[i] != null) {
                navLabels[i].setTextColor(textColor());
                navLabels[i].setVisibility(sel ? View.VISIBLE : View.GONE);
            }
            if (navSlots[i] != null) {
                navSlots[i].setBackground(ripple(solid(
                        sel ? fillColor() : Color.TRANSPARENT, 999)));
            }
        }
    }

    /** 搜索页范围 chip：选中黑底白字（深色反转），未选白卡灰字。 */
    private void styleScopeChips() {
        for (int i = 0; i < 3; i++) {
            TextView chip = scopeChips[i];
            if (chip == null) continue;
            boolean sel = searchScope == i;
            chip.setTextColor(sel ? selText() : dimColor());
            chip.setBackground(ripple(chipBg(sel)));
        }
    }

    private CharSequence filterLabel(String label, boolean active) {
        String text = label + "  ▾" + (active ? " ●" : "");
        if (!active) return text;
        android.text.SpannableString ss = new android.text.SpannableString(text);
        ss.setSpan(new android.text.style.ForegroundColorSpan(accent()),
                text.length() - 1, text.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        ss.setSpan(new android.text.style.RelativeSizeSpan(0.62f),
                text.length() - 1, text.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ss;
    }

    // ---------- 首页 ----------
    /** 首页：问候 + 小字统计 + 快捷入口 + 接下来 + 分类大卡 + 账号概览。口径与概览一致。 */
    private void refreshHome(boolean animate) {
        if (homeBox == null) return;
        homeBox.removeAllViews();
        long today = todayEpochDay();
        double total = 0, dailyTotal = 0;
        int activeCount = 0, retiredCount = 0;
        Store.Item nearest = null;
        long nearestLeft = Long.MAX_VALUE;
        for (Store.Item it : store.items) {
            if (it.retired) { retiredCount++; continue; }
            activeCount++;
            total += it.value;
            dailyTotal += it.daily(today);
            if (it.hasWarranty()) {
                long left = Logic.warrantyDaysLeft(it.warrantyEpochDay(), today);
                if (left >= 0 && left <= 30 && left < nearestLeft) {
                    nearestLeft = left;
                    nearest = it;
                }
            }
        }
        java.util.List<java.util.List<String>[]> allIds = new java.util.ArrayList<>();
        for (Store.Account ac : store.accounts) allIds.add(ac.identifierLists);
        int[] per = Logic.distinctIdentifierCounts(allIds);

        int stagger = 0;
        // 顶栏：大标题 + 右上白圆搜索/备份
        LinearLayout homeHead = new LinearLayout(this);
        homeHead.setOrientation(LinearLayout.HORIZONTAL);
        homeHead.setGravity(Gravity.CENTER_VERTICAL);
        homeHead.setMinimumHeight(dp(44));
        TextView homeTitle = tv("简账", 30, textColor(), true);
        LinearLayout.LayoutParams htp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        htp.weight = 1;
        homeHead.addView(homeTitle, htp);
        homeHead.addView(circleIconBtn(NavIconView.SEARCH, "搜索",
                v -> switchTab(TAB_SEARCH)), lp(dp(40), dp(40)));
        LinearLayout.LayoutParams hb2 = lp(dp(40), dp(40));
        hb2.leftMargin = dp(10);
        homeHead.addView(circleIconBtn(NavIconView.BACKUP, "备份导出导入",
                v -> openBackupMenu()), hb2);
        homeBox.addView(homeHead, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        homeStagger(homeHead, stagger++, animate);

        // 概览白卡：日均大数字 + 状态 pill + 三列统计
        LinearLayout ov = homeCard();
        ov.setPadding(dp(20), dp(12), dp(20), dp(12));
        LinearLayout ovTop = new LinearLayout(this);
        ovTop.setOrientation(LinearLayout.HORIZONTAL);
        ovTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView ovLabel = tv("平均每日价值", 13, dimColor(), false);
        LinearLayout.LayoutParams olp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.weight = 1;
        ovTop.addView(ovLabel, olp);
        ovTop.addView(statusPill(activeCount > 0 ? "在用 " + activeCount + " 件" : "还没记物品"),
                lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(24)));
        ov.addView(ovTop, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView ovBig = tv(Logic.formatDaily(dailyTotal) + "/天", 40, textColor(), true);
        ovBig.setSingleLine(true);
        fitBigText(ovBig, ovBig.getText().toString(), 40);
        ov.addView(ovBig, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                dp(48), 0, 2, 0, 0));
        // 下三列统计：在用/总投入/账号，数值17/700 标签11灰，细竖线分隔
        View ovDivider = new View(this);
        ovDivider.setBackgroundColor(hairlineColor());
        ov.addView(ovDivider, lpM(ViewGroup.LayoutParams.MATCH_PARENT, 1, 0, 6, 0, 6));
        LinearLayout ovStats = new LinearLayout(this);
        ovStats.setOrientation(LinearLayout.HORIZONTAL);
        String[][] statPairs = {
                {activeCount + " 件", "在用"},
                {Logic.formatMoney(total), "总投入"},
                {store.accounts.size() + " 个", "账号"}};
        for (int i = 0; i < statPairs.length; i++) {
            if (i > 0) {
                View vline = new View(this);
                vline.setBackgroundColor(hairlineColor());
                LinearLayout.LayoutParams vlp = lp(1, dp(34));
                vlp.leftMargin = dp(10); vlp.rightMargin = dp(10);
                ovStats.addView(vline, vlp);
            }
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView sv = tv(statPairs[i][0], 17, textColor(), true);
            sv.setSingleLine(true);
            // 长金额按字符数预降字（autosize 在 weighted 列里不触发实测）
            int svLen = statPairs[i][0].length();
            if (svLen > 10) sv.setTextSize(12);
            else if (svLen > 8) sv.setTextSize(14);
            else if (svLen > 7) sv.setTextSize(15);
            sv.setAutoSizeTextTypeUniformWithConfiguration(10, 17, 1,
                    TypedValue.COMPLEX_UNIT_SP);
            col.addView(sv, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            col.addView(tv(statPairs[i][1], 11, dimColor(), false),
                    lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 0));
            LinearLayout.LayoutParams colp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            colp.weight = 1;
            ovStats.addView(col, colp);
        }
        ov.addView(ovStats, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (retiredCount > 0) {
            ov.addView(tv("已退役 " + retiredCount + " 件不计入", 11, weakColor(), false),
                    lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));
        }
        homeBox.addView(ov, homeCardLp(12));
        homeStagger(ov, stagger++, animate);

        // 接下来分组标题 + 蓝色查看全部
        LinearLayout nextHeadRow = new LinearLayout(this);
        nextHeadRow.setOrientation(LinearLayout.HORIZONTAL);
        nextHeadRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView nextGroup = tv("接下来", 17, textColor(), true);
        LinearLayout.LayoutParams ngp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        ngp.weight = 1;
        nextHeadRow.addView(nextGroup, ngp);
        TextView nextSeeAll = tv("查看全部", 12.5f, accentText(), true);
        nextSeeAll.setPadding(dp(8), dp(6), 0, dp(6));
        nextSeeAll.setBackground(ripple(solid(Color.TRANSPARENT, 999)));
        nextSeeAll.setContentDescription("查看全部物品");
        applyPress(nextSeeAll);
        nextSeeAll.setOnClickListener(v -> switchTab(TAB_ITEMS));
        nextHeadRow.addView(nextSeeAll, lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        homeBox.addView(nextHeadRow, homeCardLp(20));
        homeStagger(nextHeadRow, stagger++, animate);

        // 「接下来」卡：保修 30 天内最近到期（参考 Next up：铃铛+接下来+右上查看全部）
        LinearLayout nextCard = homeCard();
        nextCard.setPadding(dp(18), 0, dp(18), 0);
        nextCard.setGravity(Gravity.CENTER_VERTICAL);
        nextCard.setMinimumHeight(dp(64));
        LinearLayout nextRow = new LinearLayout(this);
        nextRow.setOrientation(LinearLayout.HORIZONTAL);
        nextRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout nextText = new LinearLayout(this);
        nextText.setOrientation(LinearLayout.VERTICAL);
        if (nearest != null) {
            final Store.Item target = nearest;
            TextView nextTitle = tv("「" + nearest.name + "」保修"
                    + (nearestLeft == 0 ? "今天到期" : "还剩 " + nearestLeft + " 天"),
                    15, textColor(), true);
            nextTitle.setMaxLines(1);
            nextTitle.setEllipsize(TextUtils.TruncateAt.END);
            nextText.addView(nextTitle, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView nextSub = tv(Logic.dateLabel(nearest.warrantyYear,
                    nearest.warrantyMonth, nearest.warrantyDay) + " 到期 · 点开看看",
                    13, accentText(), true);
            nextText.addView(nextSub, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 0));
            nextCard.setOnClickListener(v -> openItemDetail(target));
            nextCard.setContentDescription("保修临期：" + nearest.name);
        } else {
            TextView nextTitle = tv("最近没什么要到期的", 15, textColor(), true);
            nextText.addView(nextTitle, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView nextSub = tv(activeCount == 0
                    ? "记下物品和保修日，这里会提前提醒你"
                    : "保修都还远着，放心用", 12.5f, dimColor(), false);
            nextText.addView(nextSub, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 0));
        }
        LinearLayout.LayoutParams ntp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        ntp.weight = 1;
        ntp.leftMargin = 0;
        nextRow.addView(nextText, ntp);
        nextCard.addView(nextRow, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (nearest != null) applyPress(nextCard);
        homeBox.addView(nextCard, homeCardLp(8));
        homeStagger(nextCard, stagger++, animate);

        // 分类 2 列大卡（只数在用：无在用物品的分类/未分类不进首页卡）
        java.util.List<String> cats = new ArrayList<>();
        boolean hasUncategorized = false;
        for (Store.Item it : store.items) {
            if (it.retired) continue;
            cats.add(it.category);
            if (Logic.isUncategorized(it.category)) hasUncategorized = true;
        }
        java.util.List<String> distinct = Logic.distinctCategories(cats);
        if (!distinct.isEmpty() || hasUncategorized) {
            TextView catLabel = tv("分类", 17, textColor(), true);
            catLabel.setPadding(0, dp(20), 0, dp(8));
            homeBox.addView(catLabel, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            homeStagger(catLabel, stagger++, animate);
            java.util.List<String> labels = new ArrayList<>();
            if (hasUncategorized) labels.add(Logic.UNCATEGORIZED_FILTER);
            labels.addAll(distinct);
            for (int i = 0; i < labels.size(); i += 2) {
                LinearLayout gridRow = new LinearLayout(this);
                gridRow.setOrientation(LinearLayout.HORIZONTAL);
                for (int j = 0; j < 2; j++) {
                    if (i + j < labels.size()) {
                        gridRow.addView(homeCategoryCard(labels.get(i + j), today),
                                homeGridLp(j == 1));
                    } else {
                        View spacer = new View(this);
                        gridRow.addView(spacer, homeGridLp(j == 1));
                    }
                }
                LinearLayout.LayoutParams gridLp = homeCardLp(i == 0 ? 0 : 12);
                gridLp.height = dp(92);
                homeBox.addView(gridRow, gridLp);
                homeStagger(gridRow, stagger++, animate);
            }
        }

        // 账号概览行卡：左标题+标识汇总，右个数+箭头
        TextView accountLabel = tv("账号概览", 17, textColor(), true);
        accountLabel.setPadding(0, dp(20), 0, dp(8));
        homeBox.addView(accountLabel, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        homeStagger(accountLabel, stagger++, animate);
        LinearLayout accountCard = homeCard();
        accountCard.setPadding(dp(18), dp(14), dp(18), dp(14));
        accountCard.setMinimumHeight(dp(64));
        accountCard.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout accountRow = new LinearLayout(this);
        accountRow.setOrientation(LinearLayout.HORIZONTAL);
        accountRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout accountText = new LinearLayout(this);
        accountText.setOrientation(LinearLayout.VERTICAL);
        TextView accountNum = tv(store.accounts.size() + " 个账号", 15, textColor(), true);
        accountNum.setSingleLine(true);
        accountText.addView(accountNum, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView accountSub = tv("不同标识：QQ " + per[0] + " · 手机号 " + per[1]
                + " · 微信 " + per[2] + " · 邮箱 " + per[3], 12.5f, dimColor(), false);
        accountSub.setSingleLine(true);
        accountSub.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1,
                TypedValue.COMPLEX_UNIT_SP);
        accountText.addView(accountSub, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 0));
        LinearLayout.LayoutParams atp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        atp.weight = 1;
        accountRow.addView(accountText, atp);
        accountRow.addView(tv("›", 20, weakColor(), false),
                lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        accountCard.addView(accountRow, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        applyPress(accountCard);
        accountCard.setContentDescription("查看全部账号");
        accountCard.setOnClickListener(v -> {
            clearListSearch(TAB_ACCOUNT); // 清旧搜索/方式筛选，跳过去看全部账号
            filterMode = 0;
            switchTab(TAB_ACCOUNT);
        });
        homeBox.addView(accountCard, homeCardLp(0));
        homeStagger(accountCard, stagger, animate);
    }

    private String truncateName(String name, int maxChars) {
        if (name == null) return "";
        if (name.codePointCount(0, name.length()) <= maxChars) return name;
        return name.substring(0, name.offsetByCodePoints(0, maxChars)) + "…";
    }

    private LinearLayout homeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ripple(cardBg(20)));
        card.setPadding(dp(20), dp(16), dp(20), dp(16));
        return card;
    }

    private LinearLayout.LayoutParams homeCardLp(int topDp) {
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(topDp);
        return p;
    }

    private LinearLayout.LayoutParams homeGridLp(boolean second) {
        LinearLayout.LayoutParams p = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.weight = 1;
        if (second) p.leftMargin = dp(12);
        return p;
    }

    /** 首页卡片错落浮现（stagger 40ms），只在切页/首屏时播。 */
    private void homeStagger(View v, int index, boolean animate) {
        if (!animate) return;
        v.setAlpha(0f);
        v.setTranslationY(dp(16));
        v.animate().alpha(1f).translationY(0).setDuration(280)
                .setStartDelay(index * 40L)
                .setInterpolator(ENTER).start();
    }

    private View homeCategoryCard(final String filter, long today) {
        int count = 0;
        double daily = 0;
        for (Store.Item it : store.items) {
            if (it.retired) continue;
            if (!Logic.categoryFilterMatches(filter, it.category)) continue;
            count++;
            daily += it.daily(today);
        }
        String name = Logic.categoryFilterLabel(filter);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(ripple(cardBg(20)));
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.setMinimumHeight(dp(92));
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView nameV = tv(name, 15, textColor(), true);
        nameV.setMaxLines(1);
        nameV.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameP = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameP.weight = 1;
        topRow.addView(nameV, nameP);
        TextView countV = tv(count + " 件", 12.5f, dimColor(), false);
        countV.setSingleLine(true);
        LinearLayout.LayoutParams countP = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        countP.leftMargin = dp(8);
        topRow.addView(countV, countP);
        card.addView(topRow, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        View spacer = new View(this);
        LinearLayout.LayoutParams spp = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        spp.weight = 1;
        card.addView(spacer, spp);
        TextView dailyV = tv(Logic.formatDaily(daily) + "/天", 15, textColor(), true);
        dailyV.setSingleLine(true);
        dailyV.setAutoSizeTextTypeUniformWithConfiguration(11, 15, 1,
                TypedValue.COMPLEX_UNIT_SP);
        card.addView(dailyV, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        applyPress(card);
        card.setContentDescription("查看分类：" + name);
        card.setOnClickListener(v -> {
            categoryFilter = filter;
            statusMode = 1;
            clearListSearch(TAB_ITEMS);
            switchTab(TAB_ITEMS);
        });
        return card;
    }

    /** 搜索页结果：复用现有匹配（物品名称/分类/备注/退役原因，账号 Logic.accountMatches）。 */
    private void refreshSearchResults() {
        if (searchResultsBox == null) return;
        searchResultsBox.removeAllViews();
        String q = globalQuery.toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            LinearLayout hint = homeCard();
            hint.setGravity(Gravity.CENTER_HORIZONTAL);
            int activeItems = 0;
            for (Store.Item it : store.items) if (!it.retired) activeItems++;
            TextView hintText = tv("在用 " + activeItems + " 件物品 · "
                    + store.accounts.size() + " 个账号", 15, textColor(), true);
            hintText.setGravity(Gravity.CENTER);
            hint.addView(hintText, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));
            TextView hintSub = tv("输入关键词，物品和账号一起找", 13, dimColor(), false);
            hintSub.setGravity(Gravity.CENTER);
            hint.addView(hintSub, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
            searchResultsBox.addView(hint, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        long today = todayEpochDay();
        java.util.List<Store.Item> itemHits = new ArrayList<>();
        if (searchScope != 2) {
            for (Store.Item it : store.items) {
                if (it.name.toLowerCase(Locale.ROOT).contains(q)
                        || it.category.toLowerCase(Locale.ROOT).contains(q)
                        || it.note.toLowerCase(Locale.ROOT).contains(q)
                        || safeStr(it.retireReason).toLowerCase(Locale.ROOT).contains(q)) itemHits.add(it);
            }
            Collections.sort(itemHits, (a, b) -> {
                int ra = a.name.toLowerCase(Locale.ROOT).contains(q) ? 0 : 1;
                int rb = b.name.toLowerCase(Locale.ROOT).contains(q) ? 0 : 1;
                if (ra != rb) return ra - rb;
                return a.name.compareTo(b.name);
            });
        }
        java.util.List<Store.Account> accountHits = new ArrayList<>();
        if (searchScope != 1) {
            for (Store.Account ac : store.accounts) {
                if (Logic.accountMatches(ac.appName, ac.identifierLists,
                        ac.note, ac.website, q)) accountHits.add(ac);
            }
            Collections.sort(accountHits, (a, b) -> {
                if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
                int ra = a.appName.toLowerCase(Locale.ROOT).contains(q) ? 0 : 1;
                int rb = b.appName.toLowerCase(Locale.ROOT).contains(q) ? 0 : 1;
                if (ra != rb) return ra - rb;
                return a.appName.toLowerCase(Locale.ROOT)
                        .compareTo(b.appName.toLowerCase(Locale.ROOT));
            });
            if (!accountHits.isEmpty() && !IconLib.isLoaded() && !iconWaiterPending) {
                iconWaiterPending = true;
                IconLib.ensureLoaded(this, () -> {
                    iconWaiterPending = false;
                    if (tab == TAB_SEARCH && layers.isEmpty()) refreshSearchResults();
                    else if (tab == TAB_ACCOUNT && layers.isEmpty()) refreshList(false);
                });
            }
        }
        if (itemHits.isEmpty() && accountHits.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(20), dp(20), dp(20));
            empty.setBackground(dashedBg(20));
            empty.setMinimumHeight(dp(120));
            TextView t = tv("没搜到「" + globalQuery + "」", 15, textColor(), true);
            t.setGravity(Gravity.CENTER);
            empty.addView(t, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
            TextView d = tv("换个关键词，或切换上面的范围试试", 12.5f, dimColor(), false);
            d.setGravity(Gravity.CENTER);
            empty.addView(d, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 0));
            searchResultsBox.addView(empty, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        if (!itemHits.isEmpty()) {
            searchResultsBox.addView(groupTitle("物品 " + itemHits.size()),
                    lp(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            for (Store.Item it : itemHits) {
                searchResultsBox.addView(searchItemRow(it, today), searchRowLp());
            }
        }
        if (!accountHits.isEmpty()) {
            searchResultsBox.addView(groupTitle("账号 " + accountHits.size()),
                    lp(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            for (Store.Account ac : accountHits) {
                searchResultsBox.addView(searchAccountRow(ac, q), searchRowLp());
            }
        }
    }

    private LinearLayout.LayoutParams searchRowLp() {
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = dp(12);
        return p;
    }

    private View searchItemRow(final Store.Item it, long today) {
        LinearLayout card = listRow();
        card.addView(itemThumb(it, 44), lp(dp(44), dp(44)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView name = tv(it.name + (it.retired ? " · 已退役" : ""), 15, textColor(), true);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(name, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        String sub = (Logic.isUncategorized(it.category) ? "未分类" : it.category)
                + " · 持有" + it.heldDays(today) + "天";
        TextView subV = tv(sub, 12.5f, dimColor(), false);
        subV.setMaxLines(1);
        subV.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        mid.addView(subV, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
        LinearLayout.LayoutParams mp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.weight = 1;
        mp.setMargins(dp(12), 0, dp(12), 0);
        card.addView(mid, mp);
        double daily = it.daily(today);
        TextView d = tv(daily < 0 ? "净赚 " + Logic.formatMoney(-daily * it.heldDays(today))
                : Logic.formatDaily(daily) + "/天", 16,
                it.retired ? dimColor() : textColor(), true);
        d.setSingleLine(true);
        d.setGravity(Gravity.END);
        // 金额封顶宽 + 降字，名称（weight=1）不被长金额挤没
        d.setMaxWidth(dp(128));
        d.setAutoSizeTextTypeUniformWithConfiguration(9, 15, 1,
                TypedValue.COMPLEX_UNIT_SP);
        card.addView(d, lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        card.setTag(it.id);
        card.setOnClickListener(v -> openItemDetail(it));
        card.setOnLongClickListener(v -> { openItemMenu(it); return true; });
        return card;
    }

    private View searchAccountRow(final Store.Account ac, String q) {
        LinearLayout card = listRow();
        card.addView(accountTile(ac, 44), lp(dp(44), dp(44)));
        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        TextView name = tv(ac.appName, 15, textColor(), true);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        mid.addView(name, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        String matched = Logic.matchedIdentifier(ac.identifierLists, q);
        TextView subV = tv("", 12.5f, dimColor(), false);
        if (!matched.isEmpty()) {
            android.text.SpannableString ss =
                    new android.text.SpannableString(matched + " · 搜索命中");
            ss.setSpan(new android.text.style.ForegroundColorSpan(textColor()),
                    0, matched.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ss.setSpan(new android.text.style.ForegroundColorSpan(accentText()),
                    matched.length(), ss.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            subV.setText(ss);
        } else {
            subV.setText(accountSubText(ac));
        }
        subV.setMaxLines(1);
        subV.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        mid.addView(subV, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
        LinearLayout.LayoutParams mp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.weight = 1;
        mp.setMargins(dp(12), 0, dp(8), 0);
        card.addView(mid, mp);
        card.addView(tv("›", 20, weakColor(), false),
                lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.setTag(ac.id);
        card.setOnClickListener(v -> openAccountDetail(ac));
        card.setOnLongClickListener(v -> { openAccountMenu(ac); return true; });
        return card;
    }

    /** 中央＋底部菜单：记物品 / 记账号两张大选项卡。 */
    private void openAddMenu() {
        if (tab == TAB_NOTES) { openTaskForm(null); return; }
        if (guarded("addMenu")) return;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        final Layer[] holder = new Layer[1];
        String[] names = {"记任务", "记物品", "记账号"};
        String[] descs = {"每日任务，每天打卡记文字和图片", "名称、价格、购买日，自动算日均", "注册方式、标识、密码一起记"};
        int[] icons = {NavIconView.NOTE, NavIconView.BOX, NavIconView.PERSON};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            LinearLayout option = new LinearLayout(this);
            option.setOrientation(LinearLayout.HORIZONTAL);
            option.setGravity(Gravity.CENTER_VERTICAL);
            option.setBackground(ripple(fillBg(20)));
            option.setPadding(dp(18), dp(16), dp(18), dp(16));
            FrameLayout circle = new FrameLayout(this);
            circle.setBackground(solid(bgColor(), 26));
            NavIconView icon = new NavIconView(icons[i]);
            icon.setColor(textColor());
            FrameLayout.LayoutParams icp = new FrameLayout.LayoutParams(dp(26), dp(26));
            icp.gravity = Gravity.CENTER;
            circle.addView(icon, icp);
            option.addView(circle, lp(dp(56), dp(56)));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(tv(names[i], 15, textColor(), true),
                    lp(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            texts.addView(tv(descs[i], 12.5f, dimColor(), false),
                    lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
            LinearLayout.LayoutParams tp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.weight = 1;
            tp.leftMargin = dp(14);
            option.addView(texts, tp);
            option.addView(tv("›", 20, dimColor(), false),
                    lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            applyPress(option);
            option.setContentDescription(names[i]);
            option.setOnClickListener(v -> {
                closeLayer(holder[0]);
                if (idx == 0) { switchTab(TAB_NOTES); root.postDelayed(() -> openTaskForm(null), 240); }
                else if (idx == 1) openItemForm(null); else openAccountForm(null);
            });
            LinearLayout.LayoutParams op = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) op.topMargin = dp(12);
            body.addView(option, op);
        }
        TextView cancelBtn = secondaryBtn("取消", textColor());
        CappedLayout panel = sheetSkeleton("记一笔", body, cancelBtn, holder,
                -1);
        holder[0] = pushLayer(panel, true, null);
        cancelBtn.setOnClickListener(v -> closeLayer(holder[0]));
    }

    /** 细线图标（Canvas 绘制）：首页/物品盒/账号人像/搜索/备份托盘。 */
    private class NavIconView extends View {
        static final int HOME = 0, BOX = 1, PERSON = 2, SEARCH = 3, BACKUP = 4,
                BELL = 5, LOCK = 6, NOTE = 7;
        private final int type;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        NavIconView(int type) {
            super(MainActivity.this);
            this.type = type;
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setColor(int color) {
            paint.setColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float s = Math.min(w, h) / 24f;
            canvas.save();
            canvas.translate((w - 24f * s) / 2f, (h - 24f * s) / 2f);
            canvas.scale(s, s);
            paint.setStrokeWidth(1.75f / s); // 统一细线：任意图标尺寸下线宽约 1.75dp
            Path p = new Path();
            switch (type) {
                case HOME:
                    p.moveTo(4f, 11f);
                    p.lineTo(12f, 4f);
                    p.lineTo(20f, 11f);
                    p.moveTo(6.5f, 9.5f);
                    p.lineTo(6.5f, 20f);
                    p.lineTo(17.5f, 20f);
                    p.lineTo(17.5f, 9.5f);
                    canvas.drawPath(p, paint);
                    canvas.drawLine(10f, 20f, 10f, 15f, paint);
                    canvas.drawLine(14f, 20f, 14f, 15f, paint);
                    canvas.drawLine(10f, 15f, 14f, 15f, paint);
                    break;
                case BOX:
                    p.moveTo(12f, 3.5f);
                    p.lineTo(20f, 7.5f);
                    p.lineTo(20f, 16.5f);
                    p.lineTo(12f, 20.5f);
                    p.lineTo(4f, 16.5f);
                    p.lineTo(4f, 7.5f);
                    p.close();
                    p.moveTo(4f, 7.5f);
                    p.lineTo(12f, 11.5f);
                    p.lineTo(20f, 7.5f);
                    p.moveTo(12f, 11.5f);
                    p.lineTo(12f, 20.5f);
                    canvas.drawPath(p, paint);
                    break;
                case PERSON:
                    canvas.drawCircle(12f, 8f, 4f, paint);
                    p.moveTo(4.5f, 20.5f);
                    p.cubicTo(5.5f, 15.5f, 8.5f, 13.5f, 12f, 13.5f);
                    p.cubicTo(15.5f, 13.5f, 18.5f, 15.5f, 19.5f, 20.5f);
                    canvas.drawPath(p, paint);
                    break;
                case SEARCH:
                    canvas.drawCircle(10.5f, 10.5f, 6.5f, paint);
                    canvas.drawLine(15.5f, 15.5f, 20.5f, 20.5f, paint);
                    break;
                case NOTE:
                    canvas.drawRoundRect(5.5f, 3.5f, 18.5f, 20.5f, 2.5f, 2.5f, paint);
                    canvas.drawLine(9f, 9f, 15f, 9f, paint);
                    canvas.drawLine(9f, 13f, 15f, 13f, paint);
                    p.moveTo(9f, 17f);
                    p.lineTo(10.4f, 18.4f);
                    p.lineTo(13f, 15.8f);
                    canvas.drawPath(p, paint);
                    break;
                case BELL:
                    p.moveTo(6f, 16.5f);
                    p.cubicTo(6f, 10f, 8f, 5.5f, 12f, 5.5f);
                    p.cubicTo(16f, 5.5f, 18f, 10f, 18f, 16.5f);
                    p.lineTo(19.5f, 19f);
                    p.lineTo(4.5f, 19f);
                    p.close();
                    canvas.drawPath(p, paint);
                    canvas.drawLine(12f, 3.2f, 12f, 5.5f, paint);
                    p.reset();
                    p.moveTo(9.8f, 21.2f);
                    p.cubicTo(10.4f, 22.2f, 13.6f, 22.2f, 14.2f, 21.2f);
                    canvas.drawPath(p, paint);
                    break;
                case LOCK:
                    p.moveTo(8f, 10.5f);
                    p.lineTo(8f, 7.5f);
                    p.cubicTo(8f, 4.8f, 9.8f, 3.2f, 12f, 3.2f);
                    p.cubicTo(14.2f, 3.2f, 16f, 4.8f, 16f, 7.5f);
                    p.lineTo(16f, 10.5f);
                    canvas.drawPath(p, paint);
                    canvas.drawRoundRect(5.5f, 10.5f, 18.5f, 20.5f, 2.5f, 2.5f, paint);
                    canvas.drawCircle(12f, 15.5f, 1.1f, paint);
                    break;
                default: // BACKUP：上箭头 + 托盘
                    canvas.drawLine(12f, 15f, 12f, 4f, paint);
                    p.moveTo(7f, 8.5f);
                    p.lineTo(12f, 3.5f);
                    p.lineTo(17f, 8.5f);
                    p.moveTo(4f, 15f);
                    p.lineTo(4f, 20f);
                    p.lineTo(20f, 20f);
                    p.lineTo(20f, 15f);
                    canvas.drawPath(p, paint);
                    break;
            }
            canvas.restore();
        }
    }

    // ---------- 记事：每日任务 + 打卡 + 历史 ----------
    private final java.util.Set<String> checkinBusy = new java.util.HashSet<>();
    private java.util.function.Consumer<String> checkinPickCallback;
    private boolean checkinPickInProgress;

    private Store.Checkin todayCheckin(String taskId, long today) {
        for (Store.Checkin c : store.checkins) {
            if (c.taskId.equals(taskId) && Logic.isCheckinOnDay(c.epochDay, today)) return c;
        }
        return null;
    }

    private static String fmtTime(long millis) {
        if (millis <= 0) return "";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        return String.format(Locale.US, "%02d:%02d",
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    /** 进度环：黑环（深色白环），400ms ease-out 动画到目标比例。 */
    private class ProgressRingView extends View {
        private float frac;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        ProgressRingView() {
            super(MainActivity.this);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }
        void setFrac(float f, boolean animate) {
            float target = Math.max(0f, Math.min(1f, f));
            if (!animate) { frac = target; invalidate(); return; }
            ValueAnimator va = ValueAnimator.ofFloat(frac, target);
            va.setDuration(400);
            va.setInterpolator(new android.view.animation.DecelerateInterpolator());
            va.addUpdateListener(a -> { frac = (Float) a.getAnimatedValue(); invalidate(); });
            va.start();
        }
        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float r = Math.min(w, h) / 2f - dp(4);
            RectF rect = new RectF(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r);
            paint.setStrokeWidth(dp(6));
            paint.setColor(dark ? 0xFF2A2A2C : 0xFFE7E7E9);
            canvas.drawArc(rect, 0, 360, false, paint);
            if (frac > 0) {
                paint.setColor(selBg());
                canvas.drawArc(rect, -90, 360 * frac, false, paint);
            }
        }
    }

    /** 勾选圈：灰描边空圈 -> 黑底白勾，对勾描边动画 300ms。 */
    private class CheckCircleView extends View {
        private float doneFrac; // 0 未完成 1 已完成
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        CheckCircleView(boolean done) {
            super(MainActivity.this);
            doneFrac = done ? 1f : 0f;
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }
        void animateToDone(Runnable after) {
            ValueAnimator va = ValueAnimator.ofFloat(doneFrac, 1f);
            va.setDuration(300);
            va.setInterpolator(new android.view.animation.DecelerateInterpolator());
            va.addUpdateListener(a -> { doneFrac = (Float) a.getAnimatedValue(); invalidate(); });
            if (after != null) va.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) { after.run(); }
            });
            va.start();
            animate().scaleX(1.12f).scaleY(1.12f).setDuration(140)
                    .withEndAction(() -> animate().scaleX(1f).scaleY(1f)
                            .setDuration(160).start()).start();
        }
        @Override protected void onDraw(Canvas canvas) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f, r = dp(12);
            if (doneFrac > 0) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(selBg());
                canvas.drawCircle(cx, cy, r * (0.6f + 0.4f * doneFrac), paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(2));
            paint.setColor(doneFrac >= 1f ? selBg() : (dark ? 0xFF55555A : 0xFFC9C9CE));
            canvas.drawCircle(cx, cy, r, paint);
            if (doneFrac > 0) {
                // 对勾两段按进度描边
                paint.setColor(selText());
                paint.setStrokeWidth(dp(2.2f));
                float x1 = cx - dp(5.5f), y1 = cy + dp(0.5f);
                float x2 = cx - dp(1.5f), y2 = cy + dp(4.5f);
                float x3 = cx + dp(6f), y3 = cy - dp(4.5f);
                float seg1 = Math.min(1f, doneFrac * 2f);
                canvas.drawLine(x1, y1, x1 + (x2 - x1) * seg1, y1 + (y2 - y1) * seg1, paint);
                if (doneFrac > 0.5f) {
                    float seg2 = (doneFrac - 0.5f) * 2f;
                    canvas.drawLine(x2, y2, x2 + (x3 - x2) * seg2, y2 + (y3 - y2) * seg2, paint);
                }
            }
        }
    }

    private void refreshNotes(boolean animate) {
        if (notesBox == null) return;
        long today = todayEpochDay();
        notesShownDay = today;
        notesBox.removeAllViews();
        int stagger = 0;
        // 顶栏
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinimumHeight(dp(44));
        TextView title = tv("记事", 30, textColor(), true);
        LinearLayout.LayoutParams tp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.weight = 1;
        head.addView(title, tp);
        head.addView(circleIconBtn(NavIconView.SEARCH, "搜索",
                v -> switchTab(TAB_SEARCH)), lp(dp(40), dp(40)));
        FrameLayout bk = circleIconBtn(NavIconView.BACKUP, "备份导出导入",
                v -> openBackupMenu());
        LinearLayout.LayoutParams bkp = lp(dp(40), dp(40));
        bkp.leftMargin = dp(10);
        head.addView(bk, bkp);
        notesBox.addView(head, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        homeStagger(head, stagger++, animate);
        // 段控件 今日/历史
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(solid(fillColor(), 999));
        seg.setPadding(dp(4), dp(4), dp(4), dp(4));
        String[] segNames = {"今日", "历史"};
        for (int i = 0; i < 2; i++) {
            final int mode = i;
            TextView chip = tv(segNames[i], 13,
                    notesMode == i ? selText() : dimColor(), true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(ripple(solid(
                    notesMode == i ? selBg() : Color.TRANSPARENT, 999)));
            applyPress(chip);
            chip.setOnClickListener(v -> {
                if (notesMode == mode) return;
                notesMode = mode;
                refreshNotes(true);
            });
            LinearLayout.LayoutParams cp = lp(0, dp(34));
            cp.weight = 1;
            seg.addView(chip, cp);
        }
        notesBox.addView(seg, lpM(ViewGroup.LayoutParams.MATCH_PARENT, dp(42), 0, 14, 0, 0));
        homeStagger(seg, stagger++, animate);
        if (notesMode == 0) stagger = buildNotesToday(today, animate, stagger);
        else stagger = buildNotesHistory(today, animate, stagger);
    }

    private int buildNotesToday(long today, boolean animate, int stagger) {
        int total = store.tasks.size();
        int done = 0;
        for (Store.Task t : store.tasks) if (todayCheckin(t.id, today) != null) done++;
        // 进度卡
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(cardBg(20));
        card.setPadding(dp(20), dp(16), dp(20), dp(16));
        FrameLayout ringWrap = new FrameLayout(this);
        ProgressRingView ring = new ProgressRingView();
        ringWrap.addView(ring, new FrameLayout.LayoutParams(dp(56), dp(56)));
        TextView pct = tv(Logic.checkinPercent(done, total) + "%", 13, textColor(), true);
        pct.setGravity(Gravity.CENTER);
        ringWrap.addView(pct, new FrameLayout.LayoutParams(dp(56), dp(56)));
        card.addView(ringWrap, lp(dp(56), dp(56)));
        float target = total == 0 ? 0f : (float) done / total;
        ring.setFrac(notesProgressShown < 0 ? 0f : notesProgressShown, false);
        ring.post(() -> ring.setFrac(target, true));
        notesProgressShown = target;
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(tv(done + "/" + total + " 已完成", 20, textColor(), true),
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        String sub = total == 0 ? "添加每日任务，每天打卡记录"
                : done == total ? "今天全部完成" : "还差 " + (total - done) + " 件";
        texts.addView(tv(sub, 12.5f, dimColor(), false),
                lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
        LinearLayout.LayoutParams txp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        txp.weight = 1;
        txp.leftMargin = dp(16);
        card.addView(texts, txp);
        notesBox.addView(card, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));
        homeStagger(card, stagger++, animate);
        if (total == 0) {
            notesBox.addView(notesEmpty("还没有每日任务", "点右下角 + 添加，每天打卡记一笔",
                    "添加任务", v -> openTaskForm(null)),
                    lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));
            return stagger;
        }
        // 未完成在前，已完成在后（各自保持添加顺序）
        java.util.List<Store.Task> ordered = new ArrayList<>();
        for (Store.Task t : store.tasks) if (todayCheckin(t.id, today) == null) ordered.add(t);
        for (Store.Task t : store.tasks) if (todayCheckin(t.id, today) != null) ordered.add(t);
        for (Store.Task t : ordered) {
            View row = taskRow(t, todayCheckin(t.id, today));
            notesBox.addView(row, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
            homeStagger(row, stagger++, animate);
        }
        return stagger;
    }

    private View notesEmpty(String title, String sub, String btnText,
                            View.OnClickListener click) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(dashedBg(20));
        box.setPadding(dp(20), dp(28), dp(20), dp(28));
        box.addView(tv(title, 15, textColor(), true),
                lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView s = tv(sub, 12.5f, dimColor(), false);
        s.setGravity(Gravity.CENTER);
        box.addView(s, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 0));
        if (btnText != null) {
            TextView btn = primaryBtn(btnText);
            btn.setOnClickListener(click);
            box.addView(btn, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48), 0, 16, 0, 0));
        }
        return box;
    }

    private View taskRow(final Store.Task task, final Store.Checkin checkin) {
        boolean done = checkin != null;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(ripple(cardBg(20)));
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setMinimumHeight(dp(68));
        final CheckCircleView circle = new CheckCircleView(done);
        FrameLayout circleWrap = new FrameLayout(this);
        circleWrap.setContentDescription(done ? "已打卡" : "快捷打卡");
        circleWrap.addView(circle, new FrameLayout.LayoutParams(dp(28), dp(28),
                Gravity.CENTER));
        row.addView(circleWrap, lp(dp(44), dp(44)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = tv(task.title, 15, done ? dimColor() : textColor(), true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        if (done) name.setPaintFlags(name.getPaintFlags()
                | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        texts.addView(name, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        String sub;
        if (done) {
            StringBuilder sb = new StringBuilder(fmtTime(checkin.timeMillis));
            if (!checkin.text.isEmpty()) sb.append(" · ").append(checkin.text.replace('\n', ' '));
            else if (!checkin.photos.isEmpty()) sb.append(" · ").append(checkin.photos.size()).append(" 张图片");
            sub = sb.toString();
        } else {
            sub = task.note.isEmpty() ? "点按打卡，可记文字和图片" : task.note;
        }
        TextView subV = tv(sub, 12.5f, dimColor(), false);
        subV.setSingleLine(true);
        subV.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(subV, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 0));
        LinearLayout.LayoutParams txp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        txp.weight = 1;
        txp.leftMargin = dp(6);
        row.addView(texts, txp);
        if (done && !checkin.photos.isEmpty()) {
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            roundOutline(thumb, 10);
            thumb.setBackground(fillBg(10));
            LinearLayout.LayoutParams thp = lp(dp(44), dp(44));
            thp.leftMargin = dp(10);
            row.addView(thumb, thp);
            loadPhotoAsync(thumb, checkin.photos.get(0), 160);
        }
        applyPress(row);
        row.setOnClickListener(v -> openCheckinSheet(task, checkin));
        circleWrap.setOnClickListener(v -> {
            if (done) openCheckinSheet(task, checkin);
            else quickComplete(task, circle);
        });
        row.setOnLongClickListener(v -> {
            showChoiceMenu(task.title, new String[]{"编辑任务", "删除"}, -1, idx -> {
                if (idx == 0) openTaskForm(task);
                else confirmDialog("删除任务？",
                        "「" + task.title + "」将从今日列表消失，以往打卡记录保留在历史里。",
                        "删除", "取消", () -> {
                            store.tasks.remove(task);
                            if (persistOrWarn()) {
                                toast("任务已删除，历史记录保留");
                                refreshNotes(false);
                            } else {
                                store.tasks.add(task);
                            }
                        }, true);
            });
            return true;
        });
        return row;
    }

    /** 点勾选圈快捷完成：动画播完落数据刷新，快速连点不重复。 */
    private void quickComplete(final Store.Task task, CheckCircleView circle) {
        if (!checkinBusy.add(task.id)) return;
        circle.animateToDone(() -> {
            long today = todayEpochDay();
            if (todayCheckin(task.id, today) == null) {
                Store.Checkin c = new Store.Checkin();
                c.taskId = task.id;
                c.taskTitle = task.title;
                c.epochDay = today;
                c.timeMillis = System.currentTimeMillis();
                store.checkins.add(c);
                if (!persistOrWarn()) store.checkins.remove(c);
                else toast("已打卡：" + task.title);
            }
            checkinBusy.remove(task.id);
            refreshNotes(false);
        });
    }

    /** 历史：月历为主，点日期弹当天事件；下方最近记录简列（最多5条）。 */
    private int buildNotesHistory(long today, boolean animate, int stagger) {
        int[] t = Logic.ymdFromEpochDay(today);
        if (calYear == 0) { calYear = t[0]; calMonth = t[1]; }
        if (calSelectedDay < 0) calSelectedDay = today;
        // 当天打卡计数（标记点/完成判定）
        java.util.Map<Long, Integer> doneByDay = new java.util.HashMap<>();
        for (Store.Checkin c : store.checkins) {
            Integer n = doneByDay.get(c.epochDay);
            doneByDay.put(c.epochDay, n == null ? 1 : n + 1);
        }
        CalCard card = new CalCard();
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(cardBg(20));
        card.setPadding(dp(16), dp(12), dp(16), dp(10));
        // 月份标题 + 切月箭头
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView monthTitle = tv(calYear + "年" + calMonth + "月", 20, textColor(), true);
        LinearLayout.LayoutParams mtp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        mtp.weight = 1;
        head.addView(monthTitle, mtp);
        head.addView(calArrow("‹", "上个月", -1), lp(dp(32), dp(32)));
        LinearLayout.LayoutParams nap = lp(dp(32), dp(32));
        nap.leftMargin = dp(8);
        head.addView(calArrow("›", "下个月", 1), nap);
        card.addView(head, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // 星期头
        LinearLayout week = new LinearLayout(this);
        week.setOrientation(LinearLayout.HORIZONTAL);
        String[] wd = {"一", "二", "三", "四", "五", "六", "日"};
        for (String w : wd) {
            TextView wv = tv(w, 11.5f, dimColor(), true);
            wv.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams wp = lp(0, dp(22));
            wp.weight = 1;
            week.addView(wv, wp);
        }
        card.addView(week, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
        // 日期格 6 行
        long[] cells = Logic.calendarCells(calYear, calMonth);
        for (int r = 0; r < 6; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 7; col++) {
                final long day = cells[r * 7 + col];
                View cell = calCell(day, today, doneByDay);
                LinearLayout.LayoutParams cp = lp(0, dp(38));
                cp.weight = 1;
                row.addView(cell, cp);
            }
            card.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));
        }
        // 图例
        LinearLayout legend = new LinearLayout(this);
        legend.setOrientation(LinearLayout.HORIZONTAL);
        legend.setGravity(Gravity.CENTER_VERTICAL);
        legend.addView(calDotView(selBg()), lp(dp(6), dp(6)));
        legend.addView(tv(" 全部完成    ", 11, dimColor(), false),
                lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        legend.addView(calDotView(dark ? 0xFF6E6E73 : 0xFFC7C7CC), lp(dp(6), dp(6)));
        legend.addView(tv(" 部分完成    点日期看当天记录", 11, dimColor(), false),
                lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(legend, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 2, 4, 0, 0));
        notesBox.addView(card, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
        if (calAnimDir != 0) {
            card.setAlpha(0f);
            card.setTranslationX(dp(36 * calAnimDir));
            card.animate().alpha(1f).translationX(0).setDuration(250)
                    .setInterpolator(ENTER).start();
            calAnimDir = 0;
        } else {
            homeStagger(card, stagger++, animate);
        }
        // 最近记录简列
        if (!store.checkins.isEmpty()) {
            TextView head2 = tv("最近记录", 13, dimColor(), true);
            notesBox.addView(head2, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 20, 0, 2));
            homeStagger(head2, stagger++, animate);
            java.util.List<Store.Checkin> sorted = new ArrayList<>(store.checkins);
            Collections.sort(sorted, (a, b) ->
                    Logic.compareCheckinDesc(a.epochDay, a.timeMillis, b.epochDay, b.timeMillis));
            int shown = 0;
            for (Store.Checkin c : sorted) {
                if (shown++ >= 5) break;
                View row = historyRow(c, false);
                notesBox.addView(row, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 8, 0, 0));
                homeStagger(row, stagger++, animate);
            }
        } else {
            TextView hint = tv("还没有打卡记录，在今日页完成任务后，日期下会出现标记点",
                    12.5f, dimColor(), false);
            hint.setGravity(Gravity.CENTER);
            notesBox.addView(hint, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 18, 0, 0));
            homeStagger(hint, stagger++, animate);
        }
        return stagger;
    }

    private View calDotView(int color) {
        View d = new View(this);
        d.setBackground(solid(color, 999));
        return d;
    }

    private TextView calArrow(String glyph, String desc, final int delta) {
        TextView b = tv(glyph, 20, textColor(), true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(ripple(solid(fillColor(), 999)));
        b.setContentDescription(desc);
        applyPress(b);
        b.setOnClickListener(v -> shiftCalendarMonth(delta));
        return b;
    }

    private void shiftCalendarMonth(int delta) {
        int[] ym = Logic.shiftMonth(calYear, calMonth, delta);
        calYear = ym[0]; calMonth = ym[1];
        calAnimDir = delta > 0 ? 1 : -1;
        refreshNotes(false);
    }

    /** 月历卡：横滑切月（只拦截横向手势，不抢竖向滚动与日期点击）。 */
    private class CalCard extends LinearLayout {
        private float downX, downY;
        private boolean swiping;
        CalCard() { super(MainActivity.this); }
        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = e.getX(); downY = e.getY(); swiping = false;
            } else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float dx = e.getX() - downX, dy = e.getY() - downY;
                if (Math.abs(dx) > dp(16) && Math.abs(dx) > Math.abs(dy) * 1.6f) {
                    swiping = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
            }
            return false;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (swiping && e.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = e.getX() - downX;
                swiping = false;
                if (Math.abs(dx) > dp(48)) shiftCalendarMonth(dx < 0 ? 1 : -1);
                return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_CANCEL) swiping = false;
            return swiping;
        }
    }

    private View calCell(final long day, long today,
                         java.util.Map<Long, Integer> doneByDay) {
        int[] ymd = Logic.ymdFromEpochDay(day);
        boolean inMonth = ymd[0] == calYear && ymd[1] == calMonth;
        boolean future = day > today;
        boolean selected = day == calSelectedDay;
        boolean isToday = day == today;
        FrameLayout cell = new FrameLayout(this);
        TextView num = tv(String.valueOf(ymd[2]), 15,
                selected ? selText() : future || !inMonth ? weakColor() : textColor(),
                selected || isToday);
        num.setGravity(Gravity.CENTER);
        if (selected) {
            num.setBackground(solid(selBg(), 999));
        } else if (isToday) {
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setColor(Color.TRANSPARENT);
            ring.setStroke(dp(1.5f), selBg());
            num.setBackground(ring);
        }
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(dp(32), dp(32));
        np.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        np.topMargin = dp(1);
        cell.addView(num, np);
        Integer doneN = doneByDay.get(day);
        int mark = Logic.calendarMark(doneN == null ? 0 : doneN, tasksOnDay(day));
        if (mark > 0 && !future) {
            View dot = calDotView(mark == 2 ? selBg()
                    : (dark ? 0xFF6E6E73 : 0xFFC7C7CC));
            FrameLayout.LayoutParams dp2 = new FrameLayout.LayoutParams(dp(5), dp(5));
            dp2.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            dp2.topMargin = dp(33);
            cell.addView(dot, dp2);
        }
        cell.setContentDescription(ymd[1] + "月" + ymd[2] + "日"
                + (mark > 0 ? "，有打卡记录" : ""));
        if (!future) {
            cell.setOnClickListener(v -> {
                calSelectedDay = day;
                if (!inMonth) { calYear = ymd[0]; calMonth = ymd[1]; }
                v.animate().scaleX(0.88f).scaleY(0.88f).setDuration(90)
                        .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f)
                                .setDuration(140).setInterpolator(ENTER).start())
                        .start();
                refreshNotes(false);
                root.postDelayed(() -> openDayEvents(day), 130);
            });
        }
        return cell;
    }

    /** 某天应打卡的任务数：该日结束前已创建的现存任务（删掉的无从追溯，不计）。 */
    private int tasksOnDay(long day) {
        long dayEnd = dayStartMillis(day + 1);
        int n = 0;
        for (Store.Task t : store.tasks) if (t.createdAt < dayEnd) n++;
        return n;
    }

    private long dayStartMillis(long epochDay) {
        int[] ymd = Logic.ymdFromEpochDay(epochDay);
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(ymd[0], ymd[1] - 1, ymd[2]);
        return c.getTimeInMillis();
    }

    /** 点日期弹当天事件：已打卡行（点进详情）+ 未完成灰行；无记录空状态。 */
    private void openDayEvents(final long day) {
        if (guarded("dayEvents" + day)) return;
        long today = todayEpochDay();
        java.util.List<Store.Checkin> events = new ArrayList<>();
        for (Store.Checkin c : store.checkins) if (c.epochDay == day) events.add(c);
        Collections.sort(events, (a, b) -> Long.compare(a.timeMillis, b.timeMillis));
        java.util.Set<String> doneIds = new java.util.HashSet<>();
        for (Store.Checkin c : events) doneIds.add(c.taskId);
        java.util.List<Store.Task> unfinished = new ArrayList<>();
        long dayEnd = dayStartMillis(day + 1);
        for (Store.Task t : store.tasks) {
            if (t.createdAt < dayEnd && !doneIds.contains(t.id)) unfinished.add(t);
        }
        int total = Math.max(events.size(), events.size() + unfinished.size());
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        String sub = total == 0 ? "这天没有任务"
                : "完成 " + events.size() + "/" + total
                        + (day == today ? " · 今天" : "");
        body.addView(tv(sub, 13, dimColor(), false),
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int stagger = 0;
        if (events.isEmpty()) {
            body.addView(notesEmpty(day == today ? "今天还没打卡" : "这天没有打卡记录",
                    unfinished.isEmpty() ? "换个有标记点的日期看看"
                            : "还有 " + unfinished.size() + " 件任务未完成",
                    null, null),
                    lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));
        }
        for (Store.Checkin c : events) {
            View row = historyRow(c, true);
            body.addView(row, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
            homeStagger(row, stagger++, true);
        }
        for (Store.Task t : unfinished) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(solid(fillColor(), 20));
            row.setPadding(dp(16), dp(12), dp(16), dp(12));
            row.setMinimumHeight(dp(56));
            TextView name = tv(t.title, 15, dimColor(), true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nmp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            nmp.weight = 1;
            row.addView(name, nmp);
            row.addView(tv("未完成", 12, weakColor(), false),
                    lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            body.addView(row, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
            homeStagger(row, stagger++, true);
        }
        final Layer[] holder = new Layer[1];
        TextView closeBtn = primaryBtn("关闭");
        CappedLayout panel = sheetSkeleton(Logic.calendarDayTitle(day, today),
                body, closeBtn, holder);
        holder[0] = pushLayer(panel, true, null);
        closeBtn.setOnClickListener(v -> closeLayer(holder[0]));
    }

    private View historyRow(final Store.Checkin c, boolean inSheet) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(ripple(inSheet ? solid(fillColor(), 20) : cardBg(20)));
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setMinimumHeight(dp(64));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = tv(c.taskTitle, 15, textColor(), true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(name, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        String sub = fmtTime(c.timeMillis)
                + (c.text.isEmpty() ? (c.photos.isEmpty() ? " · 已打卡"
                        : " · " + c.photos.size() + " 张图片")
                        : " · " + c.text.replace('\n', ' '));
        TextView subV = tv(sub, 12.5f, dimColor(), false);
        subV.setSingleLine(true);
        subV.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(subV, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 0));
        LinearLayout.LayoutParams txp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        txp.weight = 1;
        row.addView(texts, txp);
        if (!c.photos.isEmpty()) {
            ImageView thumb = new ImageView(this);
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            roundOutline(thumb, 10);
            thumb.setBackground(fillBg(10));
            LinearLayout.LayoutParams thp = lp(dp(44), dp(44));
            thp.leftMargin = dp(10);
            row.addView(thumb, thp);
            loadPhotoAsync(thumb, c.photos.get(0), 160);
        }
        applyPress(row);
        row.setOnClickListener(v -> openCheckinDetail(c));
        return row;
    }

    private void openTaskForm(final Store.Task existing) {
        if (guarded("taskForm")) return;
        boolean isNew = existing == null;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(fieldLabel("任务标题"));
        final EditText titleIn = input("比如：跑步 30 分钟", InputType.TYPE_CLASS_TEXT, 60);
        titleIn.setText(isNew ? "" : existing.title);
        body.addView(titleIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        body.addView(fieldLabel("备注（可选）"));
        final EditText noteIn = input("比如：小区东门集合",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 500);
        noteIn.setText(isNew ? "" : existing.note);
        noteIn.setMinHeight(dp(76));
        body.addView(noteIn, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView tip = tv("每日任务长期存在，每天出现在今日列表，跨天自动重置完成状态。",
                12.5f, dimColor(), false);
        body.addView(tip, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));
        final Layer[] holder = new Layer[1];
        TextView saveBtn = primaryBtn(isNew ? "添加任务" : "保存");
        CappedLayout panel = sheetSkeleton(isNew ? "添加每日任务" : "编辑任务",
                body, saveBtn, holder);
        holder[0] = pushLayer(panel, true, null, true);
        holder[0].dirtyCheck = () -> !titleIn.getText().toString().trim()
                .equals(isNew ? "" : existing.title)
                || !noteIn.getText().toString().trim()
                .equals(isNew ? "" : existing.note);
        saveBtn.setOnClickListener(v -> {
            String title = titleIn.getText().toString().trim();
            String err = Logic.validateTaskTitle(title);
            if (err != null) { toast(err); return; }
            Store.Task t = isNew ? new Store.Task() : existing;
            String oldTitle = t.title, oldNote = t.note;
            t.title = title;
            t.note = noteIn.getText().toString().trim();
            if (isNew) store.tasks.add(t);
            if (!persistOrWarn()) {
                if (isNew) store.tasks.remove(t);
                else { t.title = oldTitle; t.note = oldNote; }
                return;
            }
            holder[0].dirtyCheck = null;
            closeLayer(holder[0]);
            toast(isNew ? "任务已添加" : "任务已保存");
            if (tab == TAB_NOTES) refreshNotes(false);
        });
    }

    /** 打卡弹层：文字 + 图片（最多3张）+ 保存打卡；未打卡有直接完成，已打卡可取消。 */
    private void openCheckinSheet(final Store.Task task, final Store.Checkin existing) {
        if (guarded("checkin" + task.id)) return;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView taskName = tv(task.title, 20, textColor(), true);
        body.addView(taskName, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (!task.note.isEmpty()) {
            body.addView(tv(task.note, 12.5f, dimColor(), false),
                    lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
        }
        body.addView(fieldLabel("记录一下（可选）"));
        final EditText textIn = input("今天完成得怎么样…",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 1000);
        textIn.setText(existing == null ? "" : existing.text);
        textIn.setMinHeight(dp(96));
        body.addView(textIn, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(fieldLabel("图片（可选，最多 3 张）"));
        final java.util.List<String> photos = new ArrayList<>(
                existing == null ? new ArrayList<>() : existing.photos);
        final LinearLayout photoRow = new LinearLayout(this);
        photoRow.setOrientation(LinearLayout.HORIZONTAL);
        body.addView(photoRow, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(76)));
        final Runnable[] rebuildPhotos = new Runnable[1];
        rebuildPhotos[0] = () -> {
            photoRow.removeAllViews();
            for (int i = 0; i < photos.size(); i++) {
                final String name = photos.get(i);
                FrameLayout cell = new FrameLayout(this);
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                roundOutline(iv, 12);
                iv.setBackground(fillBg(12));
                cell.addView(iv, new FrameLayout.LayoutParams(dp(72), dp(72)));
                loadPhotoAsync(iv, name, 220);
                TextView del = tv("×", 13, Color.WHITE, true);
                del.setGravity(Gravity.CENTER);
                del.setBackground(solid(0x99000000, 999));
                FrameLayout.LayoutParams dp2 = new FrameLayout.LayoutParams(dp(24), dp(24));
                dp2.gravity = Gravity.TOP | Gravity.END;
                dp2.topMargin = dp(4); dp2.rightMargin = dp(4);
                cell.addView(del, dp2);
                del.setOnClickListener(v -> {
                    photos.remove(name);
                    rebuildPhotos[0].run();
                });
                LinearLayout.LayoutParams cp = lp(dp(72), dp(72));
                if (i > 0) cp.leftMargin = dp(10);
                photoRow.addView(cell, cp);
            }
            if (photos.size() < 3) {
                TextView add = tv("＋", 22, dimColor(), true);
                add.setGravity(Gravity.CENTER);
                add.setBackground(ripple(dashedBg(12)));
                add.setContentDescription("添加图片");
                applyPress(add);
                add.setOnClickListener(v -> pickCheckinPhoto(name -> {
                    if (photos.size() < 3 && !photos.contains(name)) {
                        photos.add(name);
                        rebuildPhotos[0].run();
                    }
                }));
                LinearLayout.LayoutParams ap = lp(dp(72), dp(72));
                if (!photos.isEmpty()) ap.leftMargin = dp(10);
                photoRow.addView(add, ap);
            }
        };
        rebuildPhotos[0].run();
        final Layer[] holder = new Layer[1];
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        TextView saveBtn = primaryBtn(existing == null ? "保存打卡" : "保存记录");
        footer.addView(saveBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));
        TextView secondBtn = secondaryBtn(existing == null ? "直接完成" : "取消打卡",
                existing == null ? textColor() : danger());
        footer.addView(secondBtn, lpM(ViewGroup.LayoutParams.MATCH_PARENT, dp(48), 0, 10, 0, 0));
        CappedLayout panel = sheetSkeleton(existing == null ? "打卡" : "今日记录",
                body, footer, holder);
        holder[0] = pushLayer(panel, true, null, false);
        holder[0].dirtyCheck = () -> !textIn.getText().toString().trim()
                .equals(existing == null ? "" : existing.text)
                || !photos.equals(existing == null ? new ArrayList<>() : existing.photos);
        saveBtn.setOnClickListener(v -> {
            long today = todayEpochDay();
            Store.Checkin c = existing;
            boolean isNew = c == null;
            if (isNew) {
                c = new Store.Checkin();
                c.taskId = task.id;
                c.epochDay = today;
                c.timeMillis = System.currentTimeMillis();
            }
            String oldText = c.text;
            java.util.List<String> oldPhotos = new ArrayList<>(c.photos);
            c.taskTitle = task.title;
            c.text = Logic.cleanCheckinText(textIn.getText().toString());
            c.photos.clear();
            c.photos.addAll(Logic.cleanCheckinPhotos(photos));
            if (isNew) store.checkins.add(c);
            if (!persistOrWarn()) {
                if (isNew) store.checkins.remove(c);
                else { c.text = oldText; c.photos.clear(); c.photos.addAll(oldPhotos); }
                return;
            }
            // 被移除的图片若无其他引用则删文件
            for (String name : oldPhotos) {
                if (!c.photos.contains(name)) deletePhotoIfUnreferenced(name);
            }
            holder[0].dirtyCheck = null;
            closeLayer(holder[0]);
            toast(isNew ? "已打卡：" + task.title : "记录已保存");
            refreshNotes(false);
        });
        secondBtn.setOnClickListener(v -> {
            if (existing == null) {
                // 直接完成：不带文字图片（已选图片作废清理）
                long today = todayEpochDay();
                if (todayCheckin(task.id, today) == null) {
                    Store.Checkin c = new Store.Checkin();
                    c.taskId = task.id;
                    c.taskTitle = task.title;
                    c.epochDay = today;
                    c.timeMillis = System.currentTimeMillis();
                    store.checkins.add(c);
                    if (!persistOrWarn()) { store.checkins.remove(c); return; }
                }
                for (String name : photos) deletePhotoIfUnreferenced(name);
                holder[0].dirtyCheck = null;
                closeLayer(holder[0]);
                toast("已打卡：" + task.title);
                refreshNotes(false);
            } else {
                confirmDialog("取消打卡？", "今天的打卡记录（文字和图片）会一起删除。",
                        "取消打卡", "保留", () -> {
                            java.util.List<String> oldPhotos = new ArrayList<>(existing.photos);
                            store.checkins.remove(existing);
                            if (!persistOrWarn()) {
                                store.checkins.add(existing);
                                return;
                            }
                            for (String name : oldPhotos) deletePhotoIfUnreferenced(name);
                            holder[0].dirtyCheck = null;
                            closeLayer(holder[0]);
                            toast("已取消打卡");
                            refreshNotes(false);
                        }, true);
            }
        });
    }

    private void openCheckinDetail(final Store.Checkin c) {
        if (guarded("checkinDetail" + c.id)) return;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(tv(c.taskTitle, 20, textColor(), true),
                lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int[] ymd = Logic.ymdFromEpochDay(c.epochDay);
        body.addView(tv(ymd[0] + "年" + ymd[1] + "月" + ymd[2] + "日 " + fmtTime(c.timeMillis),
                12.5f, dimColor(), false),
                lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
        if (!c.text.isEmpty()) {
            TextView t = tv(c.text, 15, textColor(), false);
            t.setTextIsSelectable(true);
            body.addView(t, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 16, 0, 0));
        }
        for (String name : c.photos) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setAdjustViewBounds(true);
            roundOutline(iv, 16);
            iv.setBackground(fillBg(16));
            body.addView(iv, lpM(ViewGroup.LayoutParams.MATCH_PARENT, dp(240), 0, 14, 0, 0));
            loadPhotoAsync(iv, name, 900);
        }
        if (c.text.isEmpty() && c.photos.isEmpty()) {
            body.addView(tv("这次打卡没有文字和图片记录。", 13, dimColor(), false),
                    lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0, 16, 0, 0));
        }
        final Layer[] holder = new Layer[1];
        boolean isToday = Logic.isCheckinOnDay(c.epochDay, todayEpochDay());
        Store.Task task = null;
        for (Store.Task t : store.tasks) if (t.id.equals(c.taskId)) task = t;
        final Store.Task editTask = task;
        TextView footerBtn = primaryBtn(isToday && editTask != null ? "编辑今日记录" : "关闭");
        CappedLayout panel = sheetSkeleton("打卡记录", body, footerBtn, holder);
        holder[0] = pushLayer(panel, true, null);
        footerBtn.setOnClickListener(v -> {
            closeLayer(holder[0]);
            if (isToday && editTask != null) {
                // 等关闭动画起步再开编辑层，避免两层叠开守卫误挡
                root.postDelayed(() -> openCheckinSheet(editTask, c), 240);
            }
        });
    }

    private void pickCheckinPhoto(java.util.function.Consumer<String> callback) {
        if (checkinPickInProgress) { toast("图片还在处理中，稍等一下"); return; }
        if (guarded("pickCheckin")) return;
        checkinPickCallback = callback;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQ_PICK_CHECKIN);
        } catch (Exception e) {
            checkinPickCallback = null;
            toast("没找到可用的选图应用");
        }
    }

    private void handleCheckinPhotoResult(Uri uri) {
        final java.util.function.Consumer<String> callback = checkinPickCallback;
        checkinPickCallback = null;
        if (uri == null || callback == null) return;
        checkinPickInProgress = true;
        final String fileName = "photo_" + UUID.randomUUID().toString() + ".img";
        final File dest = store.photoFile(fileName);
        new Thread(() -> {
            String error = null;
            File tmp = new File(getCacheDir(), "pick_" + UUID.randomUUID() + ".tmp");
            try {
                long copied;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) { error = "读不到这张图片，请重新选择"; copied = -1; }
                    else copied = copyStreamToFile(in, tmp, 256L * 1024 * 1024);
                } catch (Exception e) {
                    error = "图片读取失败，请重新选择";
                    copied = -1;
                }
                if (error == null && copied <= 0) error = "这张图片太大了或为空，请换一张";
                if (error == null) {
                    String[] errOut = new String[1];
                    byte[] normalized = normalizePickedPhoto(tmp, copied, errOut);
                    if (normalized == null) {
                        error = errOut[0] != null ? errOut[0] : "这张图片处理失败，请换一张";
                    } else {
                        try {
                            store.writePhotoEncrypted(dest, normalized);
                        } catch (Exception e) {
                            error = "图片保存失败，请重试";
                        }
                    }
                }
            } catch (Throwable t) {
                error = "图片处理失败，请重新选择";
            } finally {
                tmp.delete();
            }
            final String err = error;
            runOnUiThread(() -> {
                checkinPickInProgress = false;
                if (err != null) {
                    dest.delete();
                    toast(err);
                    return;
                }
                if (layers.isEmpty()) { // 打卡弹层已关，图片作废
                    dest.delete();
                    return;
                }
                callback.accept(fileName);
            });
        }).start();
    }

    /** 分类筛选行：全部 + 未分类（有没填分类的才出）+ 已有分类（带件数），选中高亮。 */
    private void refreshCategoryChips() {
        if (categoryScroll == null) return;
        java.util.List<String> cats = new ArrayList<>();
        boolean hasUncategorized = false;
        for (Store.Item it : store.items) {
            cats.add(it.category);
            if (Logic.isUncategorized(it.category)) hasUncategorized = true;
        }
        java.util.List<String> distinct = Logic.distinctCategories(cats);
        if (tab != TAB_ITEMS) {
            categoryScroll.setVisibility(View.GONE);
            return;
        }
        if (distinct.isEmpty() && !hasUncategorized) {
            categoryFilter = "";
            categoryScroll.setVisibility(View.GONE);
            return;
        }
        // 当前筛选已不存在（分类补完/删光）自动回全部，不留假空列表
        if (Logic.UNCATEGORIZED_FILTER.equals(categoryFilter)) {
            if (!hasUncategorized) categoryFilter = "";
        } else if (!categoryFilter.isEmpty() && !distinct.contains(categoryFilter)) {
            categoryFilter = "";
        }
        categoryScroll.setVisibility(View.VISIBLE);
        categoryRow.removeAllViews();
        java.util.List<String> labels = new ArrayList<>();
        labels.add("");
        if (hasUncategorized) labels.add(Logic.UNCATEGORIZED_FILTER);
        labels.addAll(distinct);
        for (String cat : labels) {
            final String c = cat;
            int count = 0;
            for (Store.Item it : store.items) {
                if (statusMode == 1 && it.retired) continue;
                if (statusMode == 2 && !it.retired) continue;
                if (Logic.categoryFilterMatches(c, it.category)) count++;
            }
            boolean sel = c.equals(categoryFilter);
            TextView chip = tv("", 13, sel ? selText() : dimColor(), true);
            String chipName = Logic.categoryFilterLabel(c);
            android.text.SpannableString chipText =
                    new android.text.SpannableString(chipName + " " + count);
            chipText.setSpan(new android.text.style.ForegroundColorSpan(
                    sel ? (dark ? 0xB3141310 : 0xB3FFFFFF) : dimColor()),
                    chipName.length(), chipText.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            chip.setText(chipText);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setPadding(dp(16), 0, dp(16), 0);
            chip.setBackground(ripple(chipBg(sel)));
            applyPress(chip);
            chip.setContentDescription("按分类筛选：" + chipName);
            chip.setOnClickListener(v -> {
                if (c.equals(categoryFilter)) return;
                categoryFilter = c;
                refreshCategoryChips();
                refreshList(true);
            });
            // 视觉高 34，热区高 42：外层容器居中承载
            FrameLayout chipWrap = new FrameLayout(this);
            chipWrap.addView(chip, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34),
                    Gravity.CENTER_VERTICAL));
            chipWrap.setOnClickListener(v -> chip.performClick());
            LinearLayout.LayoutParams cp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42));
            if (categoryRow.getChildCount() > 0) cp.leftMargin = dp(8);
            categoryRow.addView(chipWrap, cp);
        }
    }

    /** 概览排版式：一个主数 L1 + 一行副信息 L3 + 可选提示行，无卡无格。 */
    private void refreshOverview() {
        for (ValueAnimator a : overviewAnimators) a.cancel();
        overviewAnimators.clear();
        overviewBox.removeAllViews();
        boolean sameTab = overviewInit && prevOvTab == tab;
        // 参考 My Files：浅灰大卡内超大数字 + 黑胶囊，右侧鸭子
        FrameLayout ovCard = new FrameLayout(this);
        ovCard.setBackground(cardBg(20));
        LinearLayout ovCol = new LinearLayout(this);
        ovCol.setOrientation(LinearLayout.VERTICAL);
        ovCol.setPadding(dp(20), dp(14), dp(20), dp(14));
        ovCard.addView(ovCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout ovTop = new LinearLayout(this);
        ovTop.setOrientation(LinearLayout.HORIZONTAL);
        ovTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView ovLabel = tv(tab == TAB_ACCOUNT ? "账号总览" : "平均每日价值",
                13, dimColor(), false);
        LinearLayout.LayoutParams olp2 = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp2.weight = 1;
        ovTop.addView(ovLabel, olp2);
        ovTop.addView(statusPill(tab == TAB_ACCOUNT ? "本机加密" : "在用"),
                lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(24)));
        ovCol.addView(ovTop, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 4));
        overviewBox.addView(ovCard, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView hero = tv("", 32, textColor(), true);
        hero.setSingleLine(true);
        hero.setTag("ovbig");
        ovCol.addView(hero, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (tab == TAB_ITEMS) {
            // 口径：总价值与日均只计在用物品；已退役单列件数，不计入。
            double total = 0, dailyTotal = 0;
            int activeCount = 0, retiredCount = 0;
            long today = todayEpochDay();
            for (Store.Item it : store.items) {
                if (it.retired) { retiredCount++; continue; }
                activeCount++;
                total += it.value;
                dailyTotal += it.daily(today);
            }
            hero.setText(Logic.formatDaily(dailyTotal) + "/天");
            fitHeroText(hero, hero.getText().toString());
            if (sameTab) animateStat(hero, prevOvDaily, dailyTotal, 1, "/天");
            prevOvCount = activeCount; prevOvTotal = total; prevOvDaily = dailyTotal;
            TextView sub = tv("在用 " + activeCount + " 件 · 总价值 "
                    + Logic.formatMoney(total), 12.5f, dimColor(), false);
            ovCol.addView(sub, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 0));
            int expiring = 0;
            for (Store.Item it : store.items) {
                if (!it.retired && it.hasWarranty()) {
                    long left = Logic.warrantyDaysLeft(it.warrantyEpochDay(), today);
                    if (left >= 0 && left <= 30) expiring++;
                }
            }
            if (expiring > 0) {
                TextView wnote = tv("● " + expiring + " 件保修 30 天内到期",
                        12.5f, accentText(), true);
                ovCol.addView(wnote, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
            }
            if (retiredCount > 0) {
                TextView note = tv("已退役 " + retiredCount + " 件 · 日均冻结，不计入",
                        12.5f, dimColor(), false);
                ovCol.addView(note, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
            }
        } else {
            // 口径：四种方式各显示「不同标识本身有几个」（跨账号汇总、规范化去重），
            // 不是绑了该方式的账号数；同一号码绑多个账号只计 1。
            java.util.List<java.util.List<String>[]> allIds = new java.util.ArrayList<>();
            for (Store.Account ac : store.accounts) allIds.add(ac.identifierLists);
            int[] per = Logic.distinctIdentifierCounts(allIds);
            hero.setText(store.accounts.size() + " 个账号");
            fitHeroText(hero, hero.getText().toString());
            if (sameTab) animateStat(hero, prevOvCount, store.accounts.size(), 2, " 个账号");
            prevOvCount = store.accounts.size();
            TextView sub = tv("不同标识：QQ " + per[0] + " · 手机号 " + per[1]
                    + " · 微信 " + per[2] + " · 邮箱 " + per[3], 12.5f, dimColor(), false);
            ovCol.addView(sub, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
        }
        prevOvTab = tab;
        overviewInit = true;
    }

    /** 列表页概览主数 32，过长实测降字，永不截断。 */
    private void fitHeroText(TextView v, String text) {
        fitBigText(v, text, 32);
    }

    /** 大数字实测降字：Paint.measureText 按可用宽逐档（2sp）降，下限 18sp 不硬裁。 */
    private void fitBigText(TextView v, String text, float base) {
        String t = text == null ? "" : text;
        // 可用宽：已布局用实际宽；未布局按屏宽扣页边距（首页卡再扣卡内边距）
        int avail;
        if (v.getWidth() > 0) {
            avail = v.getWidth() - v.getPaddingLeft() - v.getPaddingRight();
        } else {
            int padDp = "ovbig".equals(v.getTag()) ? 80 : 40;
            avail = getResources().getDisplayMetrics().widthPixels
                    - insetLeft - insetRight - dp(padDp);
        }
        if (avail <= 0) { v.setTextSize(base); return; }
        Paint paint = new Paint(v.getPaint());
        paint.setTypeface(v.getTypeface());
        float scaledDensity = getResources().getDisplayMetrics().scaledDensity;
        float size = base;
        while (size > 18f) {
            paint.setTextSize(size * scaledDensity);
            if (paint.measureText(t) <= avail) break;
            size = Math.max(18f, size - 2f);
        }
        v.setTextSize(size);
    }

    /** 概览主数滚动到新值（type 1=日均 2=计数），300ms，可打断。 */
    private void animateStat(final TextView v, final double from, final double to,
                             final int type, final String suffix) {
        if (Math.abs(from - to) < 0.0001) return;
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(300);
        va.setInterpolator(ENTER);
        va.addUpdateListener(a -> {
            double cur = from + (to - from) * (Float) a.getAnimatedValue();
            if (type == 1) v.setText(Logic.formatDaily(cur) + suffix);
            else v.setText(Math.round(cur) + suffix);
            fitHeroText(v, v.getText().toString());
        });
        overviewAnimators.add(va);
        va.start();
    }

    private LinearLayout.LayoutParams weighted() { return weighted(1f); }

    private LinearLayout.LayoutParams weighted(float w) {
        LinearLayout.LayoutParams p = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.weight = w;
        return p;
    }

    // ---------- 列表 ----------
    private boolean listAnimate;

    private void refreshList(boolean animate) {
        if (tab == TAB_HOME) { refreshHome(false); return; }
        if (tab == TAB_SEARCH) { refreshSearchResults(); return; }
        int scrollY = listScroll.getScrollY();
        listAnimate = animate;
        listBox.removeAllViews();
        if (tab == TAB_ITEMS) refreshItemList(); else refreshAccountList();
        listAnimate = false;
        if (highlightId != null) {
            // 新增落位：滚到新条目并脉冲高亮
            final String hid = highlightId;
            highlightId = null;
            listScroll.post(() -> {
                for (int i = 0; i < listBox.getChildCount(); i++) {
                    View c = listBox.getChildAt(i);
                    if (hid.equals(c.getTag())) {
                        listScroll.smoothScrollTo(0, Math.max(0, c.getTop() - dp(12)));
                        c.setScaleX(0.98f); c.setScaleY(0.98f);
                        c.animate().scaleX(1f).scaleY(1f).setDuration(300)
                                .setInterpolator(ENTER).start();
                        break;
                    }
                }
            });
        } else {
            listScroll.post(() -> listScroll.scrollTo(0, scrollY));
        }
    }

    /** 列表条目入场：前 8 条错峰淡入上浮 12（滚动本身不做逐项入场）。 */
    private void staggerIn(View card, int index) {
        if (!listAnimate || index >= 8) return;
        card.setAlpha(0f);
        card.setTranslationY(dp(12));
        card.animate().alpha(1f).translationY(0).setDuration(220)
                .setStartDelay(index * 24L)
                .setInterpolator(ENTER).start();
    }

    /** 删除收起：先把卡片高度动画收掉，再真正删数据；动画中切页也安全提交。 */
    private void deleteCardCollapse(String id, final Runnable commit) {
        // 首页/搜索页没有列表卡可收起（listBox 里是旧页残留），直接提交
        if (tab == TAB_HOME || tab == TAB_SEARCH) { commit.run(); return; }
        View target = null;
        for (int i = 0; i < listBox.getChildCount(); i++) {
            if (id.equals(listBox.getChildAt(i).getTag())) { target = listBox.getChildAt(i); break; }
        }
        if (target == null || target.getHeight() == 0) { commit.run(); return; }
        final View card = target;
        card.setClickable(false);
        card.setLongClickable(false);
        final int startH = card.getHeight();
        final LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
        final int startMargin = lp.bottomMargin;
        ValueAnimator va = ValueAnimator.ofFloat(1f, 0f);
        va.setDuration(240);
        va.setInterpolator(ENTER);
        va.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            lp.height = Math.max(0, (int) (startH * f));
            lp.bottomMargin = (int) (startMargin * f);
            card.setAlpha(f);
            card.setLayoutParams(lp);
        });
        va.addListener(new AnimatorListenerAdapter() {
            private boolean done;
            @Override public void onAnimationEnd(Animator animation) {
                if (!done) { done = true; commit.run(); }
            }
            @Override public void onAnimationCancel(Animator animation) {
                if (!done) { done = true; commit.run(); }
            }
        });
        va.start();
    }

    private List<Store.Item> visibleItems() {
        List<Store.Item> out = new ArrayList<>();
        String q = searchText.toLowerCase(Locale.ROOT);
        for (Store.Item it : store.items) {
            if (statusMode == 1 && it.retired) continue;
            if (statusMode == 2 && !it.retired) continue;
            if (!Logic.categoryFilterMatches(categoryFilter, it.category)) continue;
            if (q.isEmpty() || it.name.toLowerCase(Locale.ROOT).contains(q)
                    || it.category.toLowerCase(Locale.ROOT).contains(q)
                    || it.note.toLowerCase(Locale.ROOT).contains(q)
                    || safeStr(it.retireReason).toLowerCase(Locale.ROOT).contains(q)) out.add(it);
        }
        final long today = todayEpochDay();
        Comparator<Store.Item> cmp;
        switch (sortMode) {
            case 1: cmp = (a, b) -> Double.compare(b.value, a.value); break;
            case 2: cmp = (a, b) -> Long.compare(b.purchaseEpochDay(), a.purchaseEpochDay()); break;
            case 3: cmp = (a, b) -> Long.compare(b.heldDays(today), a.heldDays(today)); break;
            default: cmp = (a, b) -> Double.compare(b.daily(today), a.daily(today));
        }
        Collections.sort(out, cmp.thenComparing(a -> a.name));
        return out;
    }

    /** 列表副行短日期：同年省略年份，跨年写全。 */
    private static String shortDate(int y, int m, int d, int curYear) {
        return y == curYear ? m + "/" + d : Logic.dateLabel(y, m, d);
    }

    private void refreshItemList() {
        List<Store.Item> list = visibleItems();
        countView.setText(list.size() + " / " + store.items.size() + " 件");
        if (list.isEmpty()) {
            if (store.items.isEmpty()) {
                listBox.addView(emptyView("还没有物品",
                        "点下方 ＋ 添加第一件，自动算平均每日价值", true));
            } else if (!searchText.isEmpty()) {
                listBox.addView(emptyView("没搜到匹配的物品", "换个关键词试试", false));
            } else if (!categoryFilter.isEmpty()) {
                listBox.addView(emptyView("「" + Logic.categoryFilterLabel(categoryFilter)
                                + "」下没有符合的物品",
                        "换个分类或清除筛选看看", false));
            } else if (statusMode == 2) {
                listBox.addView(emptyView("还没有已退役的物品",
                        "编辑物品时可把状态改为已退役", false));
            } else {
                listBox.addView(emptyView("没有在用物品", "切到「全部」看看已退役的", false));
            }
            return;
        }
        long today = todayEpochDay();
        listBox.addView(groupTitle("物品 ITEMS"));
        int index = 0;
        for (Store.Item it : list) {
            long held = it.heldDays(today);       // 退役冻结在退役日
            double daily = it.daily(today);
            LinearLayout card = listRow();
            card.addView(itemThumb(it, 44), lp(dp(44), dp(44)));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView name = tv("", 15, textColor(), true);
            if (it.retired) {
                android.text.SpannableString ns =
                        new android.text.SpannableString(it.name + " · 已退役");
                ns.setSpan(new android.text.style.ForegroundColorSpan(dimColor()),
                        it.name.length(), ns.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                name.setText(ns);
            } else {
                name.setText(it.name);
            }
            name.setMaxLines(1);
            name.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(name, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            // 副行同年只写月日且允许两行：短数据也不再省略号截断
            int curYear = Logic.ymdFromEpochDay(today)[0];
            String sub = it.retired
                    ? shortDate(it.retireYear, it.retireMonth, it.retireDay, curYear) + " 退役"
                            + (it.retireReason.isEmpty() ? "" : "（" + it.retireReason + "）")
                            + " · 共持有" + held + "天"
                            + (it.category.isEmpty() ? "" : " · " + it.category)
                    : shortDate(it.year, it.month, it.day, curYear) + " 购买 · 持有" + held + "天"
                            + (it.category.isEmpty() ? "" : " · " + it.category);
            TextView subV = tv(sub, 12.5f, dimColor(), false);
            subV.setMaxLines(1);
            subV.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(subV, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 0));
            LinearLayout.LayoutParams mp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.weight = 1;
            mp.setMargins(dp(12), 0, dp(12), 0);
            card.addView(mid, mp);
            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.END);
            // 金额墨黑完整显示：右对齐 + 自适应字号下限 13，名称让位不挤金额。
            TextView d = tv(daily < 0 ? "净赚 " + Logic.formatMoney(-daily * held)
                    : Logic.formatDaily(daily) + "/天", 15,
                    it.retired ? dimColor() : textColor(), true);
            d.setSingleLine(true);
            d.setGravity(Gravity.END);
            d.setMaxWidth(dp(132));
            d.setAutoSizeTextTypeUniformWithConfiguration(9, 15, 1,
                    TypedValue.COMPLEX_UNIT_SP);
            right.addView(d, lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView t = tv("共 " + Logic.formatMoney(it.value), 12, dimColor(), false);
            t.setSingleLine(true);
            t.setGravity(Gravity.END);
            t.setMaxWidth(dp(132));
            t.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1,
                    TypedValue.COMPLEX_UNIT_SP);
            right.addView(t, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 0));
            card.addView(right, lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            card.setTag(it.id);
            card.setOnClickListener(v -> openItemDetail(it));
            card.setOnLongClickListener(v -> { openItemMenu(it); return true; });
            LinearLayout.LayoutParams cardLp =
                    lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.bottomMargin = dp(12);
            listBox.addView(card, cardLp);
            staggerIn(card, index++);
        }
    }

    private List<Store.Account> visibleAccounts() {
        List<Store.Account> out = new ArrayList<>();
        final String q = searchText.toLowerCase(Locale.ROOT);
        for (Store.Account ac : store.accounts) {
            if (filterMode > 0 && !ac.hasMethod(filterMode - 1)) continue;
            if (!Logic.accountMatches(ac.appName, ac.identifierLists,
                    ac.note, ac.website, q)) continue;
            out.add(ac);
        }
        // 置顶优先；搜索时名称命中排在标识/备注命中前；其余按名称序
        Collections.sort(out, (a, b) -> {
            if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
            if (!q.isEmpty()) {
                int ra = a.appName.toLowerCase(Locale.ROOT).contains(q) ? 0 : 1;
                int rb = b.appName.toLowerCase(Locale.ROOT).contains(q) ? 0 : 1;
                if (ra != rb) return ra - rb;
            }
            return a.appName.toLowerCase(Locale.ROOT)
                    .compareTo(b.appName.toLowerCase(Locale.ROOT));
        });
        return out;
    }

    private void refreshAccountList() {
        // 图标库懒加载：首次进账号页后台加载，好了刷新列表换上品牌图标
        if (!IconLib.isLoaded() && !iconWaiterPending) {
            iconWaiterPending = true;
            IconLib.ensureLoaded(this, () -> {
                iconWaiterPending = false;
                // 预解析已有账号的图标，滚动时主线程不解析 SVG
                List<String> slugs = new ArrayList<>();
                for (Store.Account ac : store.accounts) {
                    IconMatch.Entry e = resolveIcon(ac.icon, ac.appName);
                    if (e != null) slugs.add(e.slug);
                }
                IconLib.prewarm(slugs.toArray(new String[0]));
                if ((tab == TAB_ACCOUNT || tab == TAB_SEARCH) && layers.isEmpty()) {
                    refreshList(false);
                }
            });
        }
        List<Store.Account> list = visibleAccounts();
        countView.setText(list.size() + " / " + store.accounts.size() + " 个");
        if (list.isEmpty()) {
            if (store.accounts.isEmpty()) {
                listBox.addView(emptyView("还没有账号",
                        "点下方 ＋ 记录一个账号的注册方式", true));
            } else {
                listBox.addView(emptyView("没有符合条件的账号",
                        "换个关键词或筛选试试", false));
            }
            return;
        }
        // 置顶分组（搜索态不分组，避免误导）；取消置顶标签，行高恒定 72
        boolean grouping = searchText.isEmpty()
                && list.stream().anyMatch(a -> a.pinned);
        if (!grouping) listBox.addView(groupTitle("账号 ACCOUNTS"));
        int index = 0;
        Boolean lastPinned = null;
        for (Store.Account ac : list) {
            if (grouping && (lastPinned == null || lastPinned != ac.pinned)) {
                listBox.addView(groupTitle(ac.pinned ? "置顶" : "全部账号"));
                lastPinned = ac.pinned;
            }
            LinearLayout card = listRow();
            card.addView(accountTile(ac, 44), lp(dp(44), dp(44)));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView name = tv(ac.appName, 15, textColor(), true);
            name.setMaxLines(1);
            name.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(name, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            // 副行：标识墨黑在前，方式 dim 在后（取消彩色标签行）
            String matched = searchText.isEmpty() ? ""
                    : Logic.matchedIdentifier(ac.identifierLists,
                            searchText.toLowerCase(Locale.ROOT));
            TextView subV = tv("", 12.5f, dimColor(), false);
            if (!matched.isEmpty()) {
                android.text.SpannableString ss =
                        new android.text.SpannableString(matched + " · 搜索命中");
                ss.setSpan(new android.text.style.ForegroundColorSpan(textColor()),
                        0, matched.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ss.setSpan(new android.text.style.ForegroundColorSpan(accentText()),
                        matched.length(), ss.length(),
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                subV.setText(ss);
            } else {
                subV.setText(accountSubText(ac));
            }
            subV.setMaxLines(1);
            subV.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            mid.addView(subV, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 0));
            LinearLayout.LayoutParams mp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.weight = 1;
            mp.setMargins(dp(12), 0, dp(8), 0);
            card.addView(mid, mp);
            TextView chev = tv("›", 20, dimColor(), false);
            card.addView(chev, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            card.setTag(ac.id);
            card.setOnClickListener(v -> openAccountDetail(ac));
            card.setOnLongClickListener(v -> { openAccountMenu(ac); return true; });
            LinearLayout.LayoutParams cardLp =
                    lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cardLp.bottomMargin = dp(12);
            listBox.addView(card, cardLp);
            staggerIn(card, index++);
        }
    }

    /** 账号副行：首个标识（墨黑）+ 方式汇总（dim），同方式多标识带个数。 */
    private CharSequence accountSubText(Store.Account ac) {
        String first = "";
        int firstCount = 0;
        StringBuilder methods = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            java.util.List<String> ids = Logic.cleanIdentifiers(i, ac.identifierLists[i]);
            if (ids.isEmpty()) continue;
            if (first.isEmpty()) { first = ids.get(0); firstCount = ids.size(); }
            if (methods.length() > 0) methods.append("、");
            methods.append(Logic.METHOD_NAMES[i]);
            if (ids.size() > 1) methods.append(" ×").append(ids.size());
        }
        if (first.isEmpty()) return "未记录标识";
        String head = first + (firstCount > 1 ? " 等 " + firstCount + " 个" : "");
        String text = head + " · " + methods;
        android.text.SpannableString ss = new android.text.SpannableString(text);
        ss.setSpan(new android.text.style.ForegroundColorSpan(textColor()),
                0, head.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return ss;
    }

    private TextView groupTitle(String text) {
        String clean = text.replace(" ITEMS", "").replace(" ACCOUNTS", "");
        TextView t = tv(clean, 13, dimColor(), true);
        t.setGravity(Gravity.BOTTOM);
        t.setPadding(0, dp(20), 0, dp(8));
        return t;
    }

    /** 列表行卡：白卡圆角20，高72内距14，只 ripple 不缩放。 */
    private LinearLayout listRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(ripple(cardBg(20)));
        row.setPadding(dp(14), dp(14), dp(14), dp(14));
        row.setMinimumHeight(dp(72));
        return row;
    }

    /** 空状态：虚线卡高120 + 下方黑胶囊添加（筛选无结果时为清除按钮）。 */
    private View emptyView(String title, String desc, boolean showAdd) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(20), dp(20), dp(20), dp(20));
        box.setBackground(dashedBg(20));
        box.setMinimumHeight(dp(120));
        TextView t = tv(title, 15, textColor(), true);
        t.setGravity(Gravity.CENTER);
        box.addView(t, lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView d = tv(desc, 12.5f, dimColor(), false);
        d.setGravity(Gravity.CENTER);
        box.addView(d, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 8, 6, 8, 0));
        wrap.addView(box, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        boolean filtered = !searchText.isEmpty()
                || (tab == TAB_ITEMS && (statusMode != 0 || !categoryFilter.isEmpty()))
                || (tab == TAB_ACCOUNT && filterMode != 0);
        if (!showAdd && filtered) {
            TextView clearBtn = secondaryBtn("清除搜索/筛选", textColor());
            clearBtn.setOnClickListener(v -> {
                searchText = ""; searchByTab[tab] = "";
                statusMode = 0; filterMode = 0; categoryFilter = "";
                suppressSearchWatcher = true;
                searchView.setText("");
                suppressSearchWatcher = false;
                clearSearchBtn.setVisibility(View.GONE);
                refreshAll(true);
            });
            LinearLayout.LayoutParams cbp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
            cbp.topMargin = dp(12);
            wrap.addView(clearBtn, cbp);
        }
        if (showAdd) {
            TextView btn = primaryBtn(tab == TAB_ACCOUNT ? "添加账号" : "添加物品");
            btn.setMinimumWidth(dp(168));
            btn.setMinHeight(dp(48));
            btn.setMinimumHeight(dp(48));
            btn.setOnClickListener(v -> {
                if (tab == TAB_ACCOUNT) openAccountForm(null); else openItemForm(null);
            });
            LinearLayout.LayoutParams bbp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48));
            bbp.topMargin = dp(12);
            wrap.addView(btn, bbp);
        }
        if (listAnimate) {
            wrap.setAlpha(0f);
            wrap.setTranslationY(dp(12));
            wrap.animate().alpha(1f).translationY(0).setDuration(220)
                    .setInterpolator(ENTER).start();
        }
        wrap.setLayoutParams(lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 0));
        return wrap;
    }

    private static final int[] METHOD_ICONS = {
            R.drawable.ic_method_qq, R.drawable.ic_method_phone,
            R.drawable.ic_method_wechat, R.drawable.ic_method_mail};

    private Drawable methodIcon(int i, int color, int sizeDp) {
        Drawable d = getDrawable(METHOD_ICONS[i]).mutate();
        d.setTint(color);
        d.setBounds(0, 0, dp(sizeDp), dp(sizeDp));
        return d;
    }

    private View letterTile(String name, int sizeDp) {
        TextView t = tv(Logic.firstGlyph(name),
                sizeDp >= 48 ? 20 : sizeDp >= 36 ? 18 : 15, textColor(), true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(solid(fillColor(), 14));
        return t;
    }

    /** 账号图标：手动选的 slug > 按名称自动匹配 > 首字母瓷砖。 */
    private View accountTile(Store.Account ac, int sizeDp) {
        IconMatch.Entry e = resolveIcon(ac.icon, ac.appName);
        if (e != null) return new IconLib.TileView(this, e);
        return letterTile(ac.appName, sizeDp);
    }

    private IconMatch.Entry resolveIcon(String slug, String appName) {
        if (!IconLib.isLoaded()) return null;
        if (slug != null && !slug.isEmpty()) {
            IconMatch.Entry e = IconLib.get(slug);
            if (e != null) return e;
        }
        return IconLib.matchByName(appName);
    }

    /** 图标选择器（三级弹层）：搜索中文/英文名，点选回填表单。 */
    private void openIconPicker(final java.util.function.Consumer<IconMatch.Entry> onPick) {
        if (guarded("iconPicker")) return;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        final EditText searchIn = input("搜索图标",
                InputType.TYPE_CLASS_TEXT, 40);
        searchIn.setSingleLine(true);
        searchIn.setPadding(dp(40), dp(12), dp(16), dp(12));
        FrameLayout searchWrap = new FrameLayout(this);
        searchWrap.addView(searchIn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        ImageView searchIcon = new ImageView(this);
        searchIcon.setImageResource(R.drawable.ic_search);
        searchIcon.setColorFilter(dimColor());
        searchIcon.setClickable(false);
        FrameLayout.LayoutParams sip = new FrameLayout.LayoutParams(dp(20), dp(20));
        sip.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        sip.leftMargin = dp(12);
        searchWrap.addView(searchIcon, sip);
        body.addView(searchWrap, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        TextView hint = tv(IconLib.isLoaded()
                ? "图标库 " + IconLib.count() + " 个 · 离线可用"
                : "图标库加载中…", 13, dimColor(), false);
        hint.setPadding(0, dp(12), 0, dp(8));
        body.addView(hint);
        final LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        body.addView(grid, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final Layer[] holder = new Layer[1];
        TextView closeBtn = secondaryBtn("取消", textColor());
        CappedLayout panel = sheetSkeleton("选择图标", body, closeBtn, holder);
        // 浏览型弹层不自动弹键盘遮网格；点搜索框再打字，关层恢复表单字段
        holder[0] = pushLayer(panel, true, null);
        closeBtn.setOnClickListener(v -> closeLayer(holder[0]));

        final Runnable render = () -> {
            grid.removeAllViews();
            if (!IconLib.isLoaded()) return;
            String q = searchIn.getText().toString().trim();
            List<IconMatch.Entry> results;
            if (q.isEmpty()) {
                // 默认展示常用中国 App（清单在 IconMatch，测试校验 slug 存在）
                results = new ArrayList<>();
                for (String slug : IconMatch.HOT_SLUGS) {
                    IconMatch.Entry e = IconLib.get(slug);
                    if (e != null) results.add(e);
                }
            } else {
                results = IconMatch.search(q, IconLib.entries(), IconLib.bySlug(), 60);
            }
            if (results.isEmpty()) {
                TextView none = tv("没找到这个图标，换个名字试试", 16, dimColor(), false);
                none.setGravity(Gravity.CENTER);
                none.setPadding(0, dp(24), 0, dp(24));
                grid.addView(none);
                return;
            }
            int cols = 5;
            for (int i = 0; i < results.size(); i += cols) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int j = 0; j < cols; j++) {
                    LinearLayout cell = new LinearLayout(this);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    cell.setGravity(Gravity.CENTER_HORIZONTAL);
                    cell.setPadding(dp(4), dp(8), dp(4), dp(8));
                    if (i + j < results.size()) {
                        final IconMatch.Entry e = results.get(i + j);
                        cell.addView(new IconLib.TileView(this, e), lp(dp(48), dp(48)));
                        TextView label = tv(e.title, 13, dimColor(), false);
                        label.setSingleLine(true);
                        label.setEllipsize(TextUtils.TruncateAt.END);
                        label.setGravity(Gravity.CENTER);
                        cell.addView(label, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 0));
                        cell.setBackground(ripple(solid(Color.TRANSPARENT, 12)));
                        applyPress(cell);
                        cell.setOnClickListener(v -> {
                            onPick.accept(e);
                            closeLayer(holder[0]);
                        });
                    }
                    LinearLayout.LayoutParams cp = lp(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    cp.weight = 1;
                    row.addView(cell, cp);
                }
                grid.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        };
        render.run();
        if (!IconLib.isLoaded()) {
            IconLib.ensureLoaded(this, () -> {
                hint.setText("图标库 " + IconLib.count() + " 个 · 离线可用");
                render.run();
            });
        }
        final Runnable[] debounce = new Runnable[1];
        searchIn.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {
                if (debounce[0] != null) searchIn.removeCallbacks(debounce[0]);
                debounce[0] = render;
                searchIn.postDelayed(render, 150);
            }
            @Override public void afterTextChanged(Editable e) {}
        });
    }

    private View itemThumb(Store.Item it, int sizeDp) {
        if (!it.photo.isEmpty() && store.photoFile(it.photo).exists()) {
            FrameLayout box = new FrameLayout(this);
            box.addView(letterTile(it.name, sizeDp), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
                }
            });
            box.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            loadPhotoAsync(iv, it.photo, 220);
            return box;
        }
        return letterTile(it.name, sizeDp);
    }

    private Bitmap cacheGet(String key) {
        synchronized (photoCache) {
            Bitmap b = photoCache.get(key);
            return (b != null && !b.isRecycled()) ? b : null;
        }
    }

    private void cachePut(String key, Bitmap bmp) {
        synchronized (photoCache) {
            photoCache.put(key, bmp);
            long total = 0;
            for (Bitmap b : photoCache.values()) total += b.getByteCount();
            java.util.Iterator<Map.Entry<String, Bitmap>> it =
                    photoCache.entrySet().iterator();
            while (total > PHOTO_CACHE_MAX_BYTES && photoCache.size() > 1 && it.hasNext()) {
                Map.Entry<String, Bitmap> e = it.next();
                if (e.getKey().equals(key)) continue;
                total -= e.getValue().getByteCount();
                it.remove();
            }
        }
    }

    /**
     * 异步加载照片（解密+采样解码全在后台线程，列表滚动不卡主线程）。
     * ImageView 用 tag 记目标 key，快速滚动/复用时过期结果不回填。
     */
    private void loadPhotoAsync(final ImageView iv, final String fileName, final int targetPx) {
        final String key = fileName + "@" + targetPx;
        iv.setTag(key);
        Bitmap cached = cacheGet(key);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }
        iv.setImageBitmap(null);
        if (!photoInFlight.add(key)) {
            // 已有同图在解码：轮询等缓存（最多约 3 秒），避免重复解码
            photoExecutor.execute(() -> {
                for (int i = 0; i < 60; i++) {
                    Bitmap b = cacheGet(key);
                    if (b != null) {
                        runOnUiThread(() -> {
                            if (key.equals(iv.getTag())) iv.setImageBitmap(b);
                        });
                        return;
                    }
                    try { Thread.sleep(50); } catch (InterruptedException e) { return; }
                }
            });
            return;
        }
        photoExecutor.execute(() -> {
            Bitmap bmp = null;
            try {
                bmp = decodePhoto(fileName, targetPx);
            } catch (Exception ignored) {
            } finally {
                photoInFlight.remove(key);
            }
            if (bmp == null) return;
            cachePut(key, bmp);
            final Bitmap result = bmp;
            runOnUiThread(() -> {
                if (key.equals(iv.getTag())) {
                    iv.setAlpha(0.35f);
                    iv.setImageBitmap(result);
                    iv.animate().alpha(1f).setDuration(200).setInterpolator(ENTER).start();
                }
            });
        });
    }

    /** 后台线程调用：读照片（加密自动解密）-> 按目标尺寸采样解码 -> EXIF 方向修正。 */
    private Bitmap decodePhoto(String fileName, int targetPx) throws Exception {
        byte[] plain = store.readPhotoPlainBytes(fileName, 64L * 1024 * 1024);
        if (plain == null) return null;
        Bitmap bmp = decodeSampled(plain, null, targetPx);
        if (bmp == null) return null;
        return applyExifOrientation(bmp,
                () -> new java.io.ByteArrayInputStream(plain));
    }

    private interface StreamSupplier { InputStream open() throws Exception; }

    /** EXIF 方向修正（8 种含镜像）；无 EXIF/读不到按原样返回。 */
    private Bitmap applyExifOrientation(Bitmap bmp, StreamSupplier supplier) {
        try (InputStream in = supplier.open()) {
            android.media.ExifInterface exif = new android.media.ExifInterface(in);
            int ori = exif.getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,
                    android.media.ExifInterface.ORIENTATION_NORMAL);
            android.graphics.Matrix m = new android.graphics.Matrix();
            switch (ori) {
                case android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL:
                    m.postScale(-1, 1); break;
                case android.media.ExifInterface.ORIENTATION_ROTATE_180:
                    m.postRotate(180); break;
                case android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL:
                    m.postScale(1, -1); break;
                case android.media.ExifInterface.ORIENTATION_TRANSPOSE:
                    m.postRotate(90); m.postScale(-1, 1); break;
                case android.media.ExifInterface.ORIENTATION_ROTATE_90:
                    m.postRotate(90); break;
                case android.media.ExifInterface.ORIENTATION_TRANSVERSE:
                    m.postRotate(270); m.postScale(-1, 1); break;
                case android.media.ExifInterface.ORIENTATION_ROTATE_270:
                    m.postRotate(270); break;
                default: break;
            }
            if (!m.isIdentity()) {
                Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0,
                        bmp.getWidth(), bmp.getHeight(), m, true);
                if (rotated != bmp) bmp.recycle();
                return rotated;
            }
        } catch (Exception ignored) {
            // 无 EXIF 的图片按原样显示
        }
        return bmp;
    }

    private static int sampleFor(int w, int h, int targetLong) {
        int sample = 1;
        while (Math.max(w, h) / (sample * 2) >= targetLong && sample < 1024) sample *= 2;
        return sample;
    }

    /**
     * 采样解码（bytes 与 file 二选一）：先 BitmapFactory，失败再 ImageDecoder
     * （API 28+，覆盖 HEIC/HEIF、AVIF、动画 WebP/GIF 首帧等 BitmapFactory 解不了的格式）。
     * OOM 时加大采样重试，不把正常大图误判为失败。解码长边约落在 [target, 2*target)。
     */
    private Bitmap decodeSampled(byte[] raw, File file, int targetLong) {
        // 第一轮：BitmapFactory
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            if (file != null) BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
            else BitmapFactory.decodeByteArray(raw, 0, raw.length, bounds);
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                int sample = sampleFor(bounds.outWidth, bounds.outHeight, targetLong);
                for (int attempt = 0; attempt < 4; attempt++) {
                    try {
                        BitmapFactory.Options opt = new BitmapFactory.Options();
                        opt.inSampleSize = sample;
                        Bitmap bmp = file != null
                                ? BitmapFactory.decodeFile(file.getAbsolutePath(), opt)
                                : BitmapFactory.decodeByteArray(raw, 0, raw.length, opt);
                        if (bmp != null) return bmp;
                        break; // 解码返回 null 是格式问题，加采样没用，落到 ImageDecoder
                    } catch (OutOfMemoryError oom) {
                        sample *= 2; // 内存不够就缩得更小重试
                    }
                }
            }
        } catch (OutOfMemoryError ignored) {
            // 落到 ImageDecoder 再试
        }
        // 第二轮：ImageDecoder（HEIC/AVIF 等）
        if (Build.VERSION.SDK_INT >= 28) {
            int extraSample = 1;
            for (int attempt = 0; attempt < 4; attempt++) {
                final int extra = extraSample;
                try {
                    android.graphics.ImageDecoder.Source src = file != null
                            ? android.graphics.ImageDecoder.createSource(file)
                            : android.graphics.ImageDecoder.createSource(raw);
                    return android.graphics.ImageDecoder.decodeBitmap(src,
                            (decoder, info, source) -> {
                                decoder.setAllocator(
                                        android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE);
                                android.util.Size size = info.getSize();
                                decoder.setTargetSampleSize(
                                        sampleFor(size.getWidth(), size.getHeight(), targetLong)
                                                * extra);
                            });
                } catch (OutOfMemoryError oom) {
                    extraSample *= 2;
                } catch (Exception e) {
                    return null;
                }
            }
        }
        return null;
    }

    /**
     * 新照片入库规范化（后台线程）：采样解码（BitmapFactory+ImageDecoder 双路，
     * HEIC/AVIF/WebP/GIF/PNG/JPEG 都能进）-> EXIF 摆正 -> 长边压到 2048 ->
     * JPEG 88 重编码（剥 EXIF 位置信息）。失败返回 null（导入路径用）。
     */
    private byte[] normalizePhotoBytes(byte[] raw) {
        try {
            Bitmap bmp = decodeSampled(raw, null, 2048);
            if (bmp == null) return null;
            bmp = applyExifOrientation(bmp, () -> new java.io.ByteArrayInputStream(raw));
            return flattenToJpeg(bmp);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 摆正后压到长边 2048、透明垫白底、JPEG 88 编码。入参 bitmap 由本方法回收。 */
    private byte[] flattenToJpeg(Bitmap bmp) {
        try {
            int longest = Math.max(bmp.getWidth(), bmp.getHeight());
            if (longest > 2048) {
                float f = 2048f / longest;
                Bitmap scaled = Bitmap.createScaledBitmap(bmp,
                        Math.max(1, Math.round(bmp.getWidth() * f)),
                        Math.max(1, Math.round(bmp.getHeight() * f)), true);
                if (scaled != bmp) bmp.recycle();
                bmp = scaled;
            }
            Bitmap flat = Bitmap.createBitmap(bmp.getWidth(), bmp.getHeight(),
                    Bitmap.Config.ARGB_8888);
            android.graphics.Canvas canvas = new android.graphics.Canvas(flat);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(bmp, 0, 0, null);
            if (flat != bmp) bmp.recycle();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            boolean ok = flat.compress(Bitmap.CompressFormat.JPEG, 88, bos);
            flat.recycle();
            return ok ? bos.toByteArray() : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 选图入库（后台线程）：临时文件 -> 采样解码转 JPEG；解码不了但文件头是
     * 已知图片格式且不超 64MB 时保留原图加密存（显示走 ImageDecoder 兜底），
     * 不让正常照片因为转码失败被拒。失败时 errorOut[0] 是具体原因文案。
     */
    private byte[] normalizePickedPhoto(File tmp, long fileSize, String[] errorOut) {
        Bitmap bmp = decodeSampled(null, tmp, 2048);
        if (bmp != null) {
            bmp = applyExifOrientation(bmp, () -> new java.io.FileInputStream(tmp));
            byte[] jpeg = flattenToJpeg(bmp);
            if (jpeg != null) return jpeg;
            // 转码失败落到保留原图
        }
        byte[] head = new byte[512];
        int headLen = 0;
        try (InputStream in = new java.io.FileInputStream(tmp)) {
            int n;
            while (headLen < head.length && (n = in.read(head, headLen, head.length - headLen)) > 0) {
                headLen += n;
            }
        } catch (Exception ignored) {
        }
        String format = Logic.sniffImageFormat(
                java.util.Arrays.copyOf(head, headLen));
        if ("SVG".equals(format)) {
            errorOut[0] = "SVG 图片不支持，请换一张 JPG 或 PNG 照片";
            return null;
        }
        if (!format.isEmpty() && fileSize <= 64L * 1024 * 1024) {
            try {
                return readFileBytes(tmp, 64L * 1024 * 1024);
            } catch (Exception e) {
                errorOut[0] = "照片读取失败，请重新选择这张照片";
                return null;
            }
        }
        if (!format.isEmpty()) {
            errorOut[0] = "这张" + format + "照片太大了，请换一张小一点的";
        } else {
            errorOut[0] = "这张照片的格式不支持或文件已损坏，请换一张 JPG、PNG 或 HEIC 照片";
        }
        return null;
    }

    private static byte[] readFileBytes(File f, long maxBytes) throws Exception {
        if (f.length() > maxBytes) throw new IllegalStateException("too large");
        byte[] buf = new byte[(int) f.length()];
        try (InputStream in = new java.io.FileInputStream(f)) {
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n < 0) break;
                off += n;
            }
            return off == buf.length ? buf : java.util.Arrays.copyOf(buf, off);
        }
    }

    // ---------- 二三级窗口层栈 ----------
    private static final class Layer {
        FrameLayout overlay;
        View panel;
        boolean sheet;        // true=底部弹层（可下滑关） false=居中对话框
        boolean locked;       // true=不可关闭（导入进行中，防期间编辑被覆盖）
        boolean closing;
        boolean finished;
        long openedAt;
        ValueAnimator scrimAnimator;
        Runnable onClose;
        View previousFocus;   // 打开前在下层弹层里的焦点字段（关层时恢复；一级搜索框不记）
        int previousSelection; // 恢复时光标位置，不甩到末尾
        boolean focusFirstInput; // 表单类弹层打开后首字段获焦弹键盘
        java.util.function.BooleanSupplier dirtyCheck; // 表单未保存改动检测
        boolean forceClose;      // 已确认放弃修改，关层不再拦截
        boolean returnFocusToSearch; // 详情层：关回搜索页时恢复搜索框聚焦
    }

    private final List<Layer> layers = new ArrayList<>();

    /** 高度封顶容器：小屏/横屏/键盘弹起时内容滚动、底部按钮始终可达。 */
    private class CappedLayout extends LinearLayout {
        float maxFraction = 0.94f;
        int minCapDp = 0; // 底部弹层设下限：键盘很高时 body 也不许塌成 0
        CappedLayout() { super(MainActivity.this); setOrientation(VERTICAL); }
        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int avail = MeasureSpec.getSize(hSpec);
            int cap = Math.max((int) (avail * maxFraction), dp(minCapDp));
            int capped = MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST);
            super.onMeasure(wSpec, capped);
        }
    }

    private Layer pushLayer(View panel, boolean sheet, Runnable onClose) {
        return pushLayer(panel, sheet, onClose, false);
    }

    /**
     * 打开弹层统一管焦点：先清下层焦点（搜索框/下层表单字段都不许在遮罩下
     * 继续接收输入）；focusFirstInput 的表单首字段获焦弹键盘，其余弹层
     * （详情/菜单/日期/确认）收键盘。关层时若下层还是弹层则恢复其字段，
     * 回到一级绝不把焦点还给搜索框。
     */
    private Layer pushLayer(View panel, boolean sheet, Runnable onClose,
                            boolean focusFirstInput) {
        final Layer layer = new Layer();
        layer.panel = panel;
        layer.sheet = sheet;
        layer.onClose = onClose;
        layer.focusFirstInput = focusFirstInput;
        View curFocus = getCurrentFocus();
        if (curFocus != null && !layers.isEmpty()
                && isDescendantOf(curFocus, layers.get(layers.size() - 1).overlay)) {
            layer.previousFocus = curFocus;
            if (curFocus instanceof EditText) {
                layer.previousSelection = ((EditText) curFocus).getSelectionStart();
            }
        }
        if (curFocus != null && curFocus != root) curFocus.clearFocus();
        if (!focusFirstInput) hideKeyboard();
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.argb(0, 0, 0, 0));
        overlay.setClickable(true);
        overlay.setOnClickListener(v -> {
            // 点遮罩只关最顶层，不越级；打开后 350ms 内的点击是连点残留，不关层
            if (System.currentTimeMillis() - layer.openedAt < 350) return;
            if (!layers.isEmpty() && layers.get(layers.size() - 1) == layer) closeTopLayer();
        });
        panel.setClickable(true); // 吃掉面板内点击，不穿透到遮罩
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (sheet) {
            pp.gravity = Gravity.BOTTOM; // 贴底全宽，不再漂浮留边
        } else {
            pp.gravity = Gravity.CENTER;
            pp.leftMargin = dp(32); pp.rightMargin = dp(32);
        }
        overlay.addView(panel, pp);
        layer.overlay = overlay;
        overlay.setPadding(insetLeft, insetTop, insetRight,
                Math.max(bottomObstruction, insetBottomNav));
        // 【根源修复】底栏 tabBar 是 root 直接子 View 且 elevation=10dp，Android 按
        // Z=elevation+translationZ 排序、与 addView 顺序无关；overlay 原先 Z=0，
        // 面板自身的 elevation 只在 overlay 内部生效，抬不起 overlay，所以底栏
        // 永远浮在所有二三级弹层之上遮挡按钮。给每个 overlay 单调递增的
        // translationZ（>底栏 10dp），后开的层永远在先开的之上，关闭动画中的
        // 旧层也不会盖住新层；同时隐藏底栏双保险。
        overlay.setTranslationZ(dp(24) + (++layerSeq) * dp(2));
        layer.openedAt = System.currentTimeMillis();
        layers.add(layer);
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        syncChromeVisibility();
        syncUndoBarVisibility(); // 有弹层时撤销条临时隐藏，不压弹层底栏
        attachFocusScroll(panel);
        if (focusFirstInput) {
            // 等面板挂上窗口再聚焦；用户已先点别的字段则不抢
            panel.postDelayed(() -> {
                if (layer.closing || layer.finished) return;
                if (layers.isEmpty() || layers.get(layers.size() - 1) != layer) return;
                View now = getCurrentFocus();
                if (now != null && now != root && isDescendantOf(now, layer.overlay)) return;
                EditText first = firstVisibleEditText(panel);
                if (first != null) {
                    first.setSelection(first.getText().length());
                    focusAndShowKeyboard(first);
                }
            }, 80);
        }
        // 入场动画（等首次布局拿到面板高度再滑入，避免 height=0 时动画失效）
        animateScrim(layer, 0, dark ? 150 : 110, sheet ? 280 : 200);
        if (sheet) panel.setAlpha(0f);
        panel.getViewTreeObserver().addOnGlobalLayoutListener(
                new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override public void onGlobalLayout() {
                        panel.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                        if (layer.closing || layer.finished) { panel.setAlpha(1f); return; }
                        if (sheet) {
                            panel.setAlpha(1f);
                            panel.setTranslationY(panel.getHeight() + dp(30));
                            panel.animate().translationY(0).setDuration(280)
                                    .setInterpolator(ENTER).start();
                        } else {
                            panel.setAlpha(0f);
                            panel.setScaleX(0.96f); panel.setScaleY(0.96f);
                            panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200)
                                    .setInterpolator(ENTER).start();
                        }
                    }
                });
        return layer;
    }

    private void attachFocusScroll(View v) {
        if (v instanceof EditText) {
            final EditText et = (EditText) v;
            et.setOnFocusChangeListener((view, hasFocus) -> {
                if (!hasFocus) return;
                view.postDelayed(() -> {
                    View p = (View) view.getParent();
                    while (p != null && !(p instanceof ScrollView)) {
                        p = p.getParent() instanceof View ? (View) p.getParent() : null;
                    }
                    if (p instanceof ScrollView) {
                        int[] loc = new int[2];
                        view.getLocationOnScreen(loc);
                        int[] sloc = new int[2];
                        p.getLocationOnScreen(sloc);
                        int target = ((ScrollView) p).getScrollY() + (loc[1] - sloc[1]) - dp(64);
                        ((ScrollView) p).smoothScrollTo(0, Math.max(0, target));
                    }
                }, 360);
            });
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) attachFocusScroll(g.getChildAt(i));
        }
    }

    private void animateScrim(final Layer layer, int from, int to, int dur) {
        if (layer.scrimAnimator != null) layer.scrimAnimator.cancel();
        ValueAnimator va = ValueAnimator.ofInt(from, to);
        va.setDuration(dur);
        va.addUpdateListener(a -> layer.overlay.setBackgroundColor(
                Color.argb((Integer) a.getAnimatedValue(), 0, 0, 0)));
        layer.scrimAnimator = va;
        va.start();
    }

    private void closeTopLayer() {
        if (layers.isEmpty()) return;
        Layer top = layers.get(layers.size() - 1);
        if (top.locked) return; // 导入等锁定层：返回/点遮罩都不关
        closeLayer(top);
    }

    private void closeLayer(final Layer layer) {
        if (layer.closing) return;
        // 表单有未保存改动：遮罩/下滑/返回/取消都先确认，不直接丢弃填写成果
        if (!layer.forceClose && layer.dirtyCheck != null
                && layer.dirtyCheck.getAsBoolean()) {
            layer.panel.animate().translationY(0).setDuration(200).setInterpolator(ENTER).start();
            confirmDialog("放弃修改？", "填写的内容还没有保存，确定放弃吗？",
                    "放弃", "继续编辑", () -> {
                        layer.forceClose = true;
                        closeLayer(layer);
                    }, true);
            return;
        }
        layer.closing = true;
        openGuard.clear(); // 关层后立刻重开同一入口不被连点守卫误挡
        layers.remove(layer);
        closingLayers++;
        syncChromeVisibility();
        syncUndoBarVisibility(); // 关闭动画中仍隐藏，finish 后未过期再恢复
        // 焦点：清掉本层字段；下层还是弹层且打开前有字段则恢复它（日期/图标/
        // 确认关掉回表单继续填）；回到一级停 root 收键盘，绝不串回搜索框。
        View curFocus = getCurrentFocus();
        if (curFocus != null && isDescendantOf(curFocus, layer.overlay)) {
            curFocus.clearFocus();
        }
        View restore = layer.previousFocus;
        if (!layers.isEmpty() && restore != null && restore.isAttachedToWindow()
                && isDescendantOf(restore, layers.get(layers.size() - 1).overlay)
                && restore.getVisibility() == View.VISIBLE) {
            if (restore instanceof EditText) {
                EditText et = (EditText) restore;
                int sel = Math.max(0, Math.min(layer.previousSelection,
                        et.getText().length()));
                et.setSelection(sel);
                focusAndShowKeyboard(et);
            } else {
                restore.requestFocus();
            }
        } else if (layers.isEmpty() && layer.returnFocusToSearch
                && tab == TAB_SEARCH) {
            // 详情关回搜索页：动画结束后恢复搜索框聚焦（期间新开弹层则放弃）
            parkFocusOnRoot();
            if (root != null) root.postDelayed(() -> {
                if (layers.isEmpty() && closingLayers == 0 && tab == TAB_SEARCH) {
                    focusGlobalSearchDelayed();
                }
            }, 280);
        } else {
            parkFocusOnRoot();
        }
        animateScrim(layer, dark ? 150 : 110, 0, layer.sheet ? 220 : 160);
        Runnable finish = () -> {
            if (layer.finished) return;
            layer.finished = true;
            closingLayers = Math.max(0, closingLayers - 1);
            if (layer.scrimAnimator != null) layer.scrimAnimator.cancel();
            if (layer.overlay.getParent() != null) {
                ((ViewGroup) layer.overlay.getParent()).removeView(layer.overlay);
            }
            syncChromeVisibility();
            syncUndoBarVisibility(); // 弹层全关完：撤销条未过期则恢复显示
            if (layer.onClose != null) layer.onClose.run();
        };
        if (layer.sheet) {
            layer.panel.animate().translationY(layer.panel.getHeight() + dp(30))
                    .setDuration(220).setInterpolator(EXIT)
                    .withEndAction(finish).start();
        } else {
            layer.panel.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f)
                    .setDuration(160).setInterpolator(EXIT).withEndAction(finish).start();
        }
        // 兜底：动画被打断/视图被摘时也保证收尾，遮罩不残留、底栏能恢复
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(finish, 340);
    }

    private void closeAllLayers() {
        openGuard.clear();
        parkFocusOnRoot(); // 全部关完回一级：焦点停 root，不落搜索框
        java.util.List<Runnable> closes = new ArrayList<>();
        while (!layers.isEmpty()) {
            Layer l = layers.remove(layers.size() - 1);
            l.closing = true;
            l.finished = true;
            if (l.scrimAnimator != null) l.scrimAnimator.cancel();
            l.panel.animate().cancel();
            if (l.overlay.getParent() != null) {
                ((ViewGroup) l.overlay.getParent()).removeView(l.overlay);
            }
            if (l.onClose != null) closes.add(l.onClose);
        }
        syncChromeVisibility();
        syncUndoBarVisibility();
        for (Runnable r : closes) r.run();
    }

    private CappedLayout sheetSkeleton(String title, LinearLayout body, View footer,
                                       final Layer[] holder) {
        return sheetSkeleton(title, body, footer, holder, -1);
    }

    /** 弹层骨架：贴底白卡、顶部圆角 28，把手 + 标题行（吉祥物探头/关闭 ×）+ 滚动内容 + 底部按钮。 */
    private CappedLayout sheetSkeleton(String title, LinearLayout body, View footer,
                                       final Layer[] holder, int mascotPose) {
        CappedLayout panel = new CappedLayout();
        panel.minCapDp = 260; // 把手+标题+至少约 96dp 内容+底栏
        panel.setBackground(sheetBg());
        panel.setElevation(0);
        panel.setClipToOutline(true);
        panel.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                // 仅顶部圆角：底部延伸出界，底角保持直角贴边
                outline.setRoundRect(0, 0, view.getWidth(),
                        view.getHeight() + dp(28), dp(28));
            }
        });
        FrameLayout handleArea = new FrameLayout(this);
        View handle = new View(this);
        handle.setBackground(solid(fillStrongColor(), 3));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(dp(36), dp(5));
        hp.gravity = Gravity.CENTER;
        handleArea.addView(handle, hp);
        handleArea.setPadding(0, dp(8), 0, 0);
        handleArea.setMinimumHeight(dp(20));
        panel.addView(handleArea, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding(dp(20), dp(4), dp(20), 0);
        titleRow.setMinimumHeight(dp(48));
        TextView closeBtn = tv("×", 16, textColor(), true);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setBackground(ripple(solid(fillColor(), 999)));
        closeBtn.setContentDescription("关闭");
        applyPress(closeBtn);
        closeBtn.setOnClickListener(v -> {
            if (holder[0] != null) closeLayer(holder[0]);
        });
        titleRow.addView(closeBtn, lp(dp(32), dp(32)));
        TextView titleV = tv(title, 17, textColor(), true);
        titleV.setGravity(Gravity.CENTER);
        titleV.setMaxLines(1);
        titleV.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tvp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        tvp.weight = 1;
        titleRow.addView(titleV, tvp);
        View titleSpacer = new View(this);
        titleRow.addView(titleSpacer, lp(dp(32), dp(32)));
        panel.addView(titleRow, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        body.setPadding(dp(20), dp(8), dp(20), dp(36));
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scp = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        scp.weight = 1;
        panel.addView(scroll, scp);
        if (footer != null) {
            // footer 内边距挂容器不挂按钮本身（单按钮时防背景贴边撑高）
            LinearLayout footerWrap = new LinearLayout(this);
            footerWrap.setOrientation(LinearLayout.VERTICAL);
            footerWrap.setPadding(dp(20), dp(12), dp(20), dp(16));
            footerWrap.addView(footer, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    footer instanceof TextView ? dp(54)
                            : ViewGroup.LayoutParams.WRAP_CONTENT));
            panel.addView(footerWrap, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        // 下滑关闭：只在把手+标题区拖动，避免和内容滚动打架（关闭钮点击不受影响）
        View.OnTouchListener drag = new View.OnTouchListener() {
            float startY, startTrans;
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (holder[0] == null || holder[0].closing) return false;
                if (layers.isEmpty() || layers.get(layers.size() - 1) != holder[0]) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        panel.animate().cancel();
                        startY = e.getRawY();
                        startTrans = panel.getTranslationY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dy = e.getRawY() - startY;
                        panel.setTranslationY(Math.max(0, startTrans + dy));
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (panel.getTranslationY() > dp(110)) {
                            closeLayer(holder[0]);
                        } else {
                            panel.animate().translationY(0).setDuration(200)
                                    .setInterpolator(ENTER).start();
                        }
                        return true;
                }
                return false;
            }
        };
        handleArea.setOnTouchListener(drag);
        titleRow.setOnTouchListener(drag);
        return panel;
    }

    /** 主按钮：整宽黑胶囊（深色白底黑字），高54字15，每弹层至多一个。 */
    private TextView primaryBtn(String text) {
        TextView b = tv(text, 15, selText(), true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(ripple(solid(selBg(), 999)));
        b.setPadding(dp(24), 0, dp(24), 0);
        b.setMinHeight(dp(54));
        b.setMinimumHeight(dp(54));
        b.setSingleLine(true);
        b.setAutoSizeTextTypeUniformWithConfiguration(12, 15, 1,
                TypedValue.COMPLEX_UNIT_SP);
        applyPress(b);
        return b;
    }

    /** 次按钮：fill 底胶囊，危险动作 danger 字。 */
    private TextView secondaryBtn(String text, int color) {
        TextView b = tv(text, 15, color, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(ripple(fillBg(999)));
        b.setPadding(dp(24), 0, dp(24), 0);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setSingleLine(true);
        b.setAutoSizeTextTypeUniformWithConfiguration(12, 15, 1,
                TypedValue.COMPLEX_UNIT_SP);
        applyPress(b);
        return b;
    }

    /** 文字按钮：无底，热区 ≥44。 */
    private TextView textBtn(String text, int color) {
        TextView b = tv(text, 13, color, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(ripple(solid(Color.TRANSPARENT, 999)));
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setMinHeight(dp(44));
        b.setMinimumHeight(dp(44));
        b.setSingleLine(true);
        applyPress(b);
        return b;
    }

    private LinearLayout footerPair(TextView left, TextView right) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp1 = lp(0, dp(54));
        lp1.weight = 1;
        f.addView(left, lp1);
        LinearLayout.LayoutParams lp2 = lp(0, dp(54));
        lp2.weight = 1;
        lp2.leftMargin = dp(12);
        f.addView(right, lp2);
        return f;
    }

    private EditText input(String hint, int inputType) {
        return input(hint, inputType, 0);
    }

    private EditText input(String hint, int inputType, int maxLen) {
        EditText e = new EditText(this);
        if (maxLen > 0) {
            e.setFilters(new android.text.InputFilter[]{
                    new android.text.InputFilter.LengthFilter(maxLen)});
        }
        e.setHint(hint);
        e.setTextSize(15);
        e.setTextColor(textColor());
        e.setHintTextColor(dimColor());
        e.setBackground(inputBg(14));
        boolean multi = (inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        e.setGravity(multi ? Gravity.TOP | Gravity.START
                : Gravity.CENTER_VERTICAL | Gravity.START);
        e.setPadding(dp(16), multi ? dp(12) : 0, dp(16), multi ? dp(12) : 0);
        e.setMinHeight(dp(50));
        e.setMinimumHeight(dp(50));
        e.setFontFeatureSettings("tnum");
        e.setInputType(inputType);
        return e;
    }

    /** 日期选择行：输入框样式，右 ▾。 */
    private TextView dateFieldBtn(String text) {
        TextView b = tv(text, 15, textColor(), false);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setBackground(ripple(fillBg(14)));
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setMinHeight(dp(50));
        b.setMinimumHeight(dp(50));
        b.setSingleLine(true);
        b.setAutoSizeTextTypeUniformWithConfiguration(12, 15, 1,
                TypedValue.COMPLEX_UNIT_SP);
        applyPress(b);
        return b;
    }

    /** 表单组标题：11sp 字距拉开的灰色小标签。 */
    private TextView groupLabel(String text, boolean first) {
        TextView t = tv(text, 11, dimColor(), true);
        t.setLetterSpacing(0.12f);
        t.setPadding(0, dp(first ? 8 : 24), 0, dp(4));
        return t;
    }

    private TextView fieldLabel(String text) {
        TextView t = tv(text, 13, dimColor(), true);
        t.setPadding(0, dp(16), 0, dp(8));
        return t;
    }

    /** 详情字段行：高52，标签13灰，值15可选中，分隔线由 addDetailRow 补。 */
    private View detailRow(String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(8), 0, dp(8));
        r.setMinimumHeight(dp(52));
        TextView l = tv(label, 13, dimColor(), false);
        r.addView(l, lp(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView v = tv(value, 15, textColor(), false);
        v.setTextIsSelectable(true);
        v.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        LinearLayout.LayoutParams vp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        vp.weight = 1;
        r.addView(v, vp);
        return r;
    }

    /** 往详情 body 加一行，自动在上方补发丝线（不重复）。 */
    private void addDetailRow(LinearLayout body, String label, String value) {
        int n = body.getChildCount();
        if (n == 0 || !"hairline".equals(body.getChildAt(n - 1).getTag())) {
            body.addView(hairline(0));
        }
        body.addView(detailRow(label, value));
    }

    /** 复制到剪贴板并标记敏感（Android 13+ 系统预览不显示内容），60 秒后自动清。 */
    private void copySensitive(String label, String text, String toastMsg) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        ClipData clip = ClipData.newPlainText(label, text);
        if (Build.VERSION.SDK_INT >= 33) {
            android.os.PersistableBundle extras = new android.os.PersistableBundle();
            extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        cm.setPrimaryClip(clip);
        toast(toastMsg);
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            try {
                ClipboardManager c2 = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (c2 == null || !c2.hasPrimaryClip()) return;
                ClipData cur = c2.getPrimaryClip();
                if (cur != null && cur.getItemCount() > 0
                        && text.equals(String.valueOf(cur.getItemAt(0).getText()))) {
                    if (Build.VERSION.SDK_INT >= 28) c2.clearPrimaryClip();
                    else c2.setPrimaryClip(ClipData.newPlainText("", ""));
                }
            } catch (Exception ignored) {
            }
        }, 60000);
    }

    private void copyText(String label, String text) {
        copySensitive(label, text, label + "已复制（60 秒后自动清除剪贴板）");
    }

    /** 复制密码：60 秒后自动清剪贴板，且只清自己写入的这份内容。 */
    private void copyPassword(final String text) {
        copySensitive("密码", text, "密码已复制（60 秒后自动清除剪贴板）");
    }

    // ---------- 物品详情 / 表单（二级） ----------
    // ---------- 删除撤销 ----------
    private Runnable pendingUndoExpire;
    private int undoSeq;
    private int undoSeqCounter;
    private View undoBarView;
    private final java.util.Map<String, Integer> undoProtectedPhotos =
            new HashMap<>();

    /** 撤销条避让弹层：有弹层/关闭动画中临时隐藏（计时不停），全关完未过期恢复。 */
    private void syncUndoBarVisibility() {
        if (undoBarView == null || undoSeq <= 0) return;
        boolean show = layers.isEmpty() && closingLayers == 0;
        undoBarView.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
        if (undoBarView.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams ubp =
                    (FrameLayout.LayoutParams) undoBarView.getLayoutParams();
            ubp.bottomMargin = insetBottomNav + dp(80); // 底栏上方 + 12dp 间隙
            undoBarView.setLayoutParams(ubp);
        }
    }

    /** 物品是否被物品页当前搜索/状态/分类筛选藏住（按目标 tab 状态判断，
     *  与当前所在 tab 无关；当前就在物品页时以输入框实时值为准）。 */
    private boolean itemHiddenByTargetFilter(Store.Item it) {
        String q = (tab == TAB_ITEMS ? searchText : safeStr(searchByTab[TAB_ITEMS]))
                .toLowerCase(Locale.ROOT);
        if (statusMode == 1 && it.retired) return true;
        if (statusMode == 2 && !it.retired) return true;
        if (!Logic.categoryFilterMatches(categoryFilter, it.category)) return true;
        return !q.isEmpty()
                && !it.name.toLowerCase(Locale.ROOT).contains(q)
                && !it.category.toLowerCase(Locale.ROOT).contains(q)
                && !it.note.toLowerCase(Locale.ROOT).contains(q)
                && !safeStr(it.retireReason).toLowerCase(Locale.ROOT).contains(q);
    }

    /** 账号是否被账号页当前搜索/方式筛选藏住（同上，按目标 tab 状态判断）。 */
    private boolean accountHiddenByTargetFilter(Store.Account ac) {
        String q = (tab == TAB_ACCOUNT ? searchText : safeStr(searchByTab[TAB_ACCOUNT]))
                .toLowerCase(Locale.ROOT);
        if (filterMode > 0 && !ac.hasMethod(filterMode - 1)) return true;
        return !Logic.accountMatches(ac.appName, ac.identifierLists,
                ac.note, ac.website, q);
    }

    /** 删除后 5 秒撤销条：点撤销恢复；超时/被下一条顶掉时执行收尾（如真删照片）。 */
    private void showUndoToast(String msg, final Runnable onUndo,
                               final Runnable onExpire) {
        if (pendingUndoExpire != null) {
            Runnable prev = pendingUndoExpire;
            pendingUndoExpire = null;
            prev.run();
        }
        if (undoBarView != null && undoBarView.getParent() != null) {
            ((ViewGroup) undoBarView.getParent()).removeView(undoBarView);
        }
        final int seq = ++undoSeqCounter;
        undoSeq = seq;
        pendingUndoExpire = onExpire;
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(solid(dark ? 0xFF3A3A3C : 0xFF141310, 999));
        bar.setPadding(dp(16), dp(4), dp(4), dp(4));
        bar.setMinimumHeight(dp(52));
        bar.setElevation(0);
        bar.setTranslationZ(dp(24) + (layerSeq + 60) * dp(2));
        TextView t = tv(msg, 13, Color.WHITE, true);
        LinearLayout.LayoutParams tp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.weight = 1;
        bar.addView(t, tp);
        TextView undoBtn = tv("撤销", 13, 0xFFFFB37A, true); // 深色条上用浅橙保对比度
        undoBtn.setGravity(Gravity.CENTER);
        undoBtn.setMinHeight(dp(44));
        undoBtn.setMinWidth(dp(64));
        undoBtn.setPadding(dp(12), 0, dp(12), 0);
        undoBtn.setBackground(ripple(solid(Color.TRANSPARENT, 12)));
        undoBtn.setContentDescription("撤销删除");
        applyPress(undoBtn);
        bar.addView(undoBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        bp.bottomMargin = insetBottomNav + dp(92); // 底栏上方 + 8dp 间隙，不压标题/备份
        bp.leftMargin = dp(20); bp.rightMargin = dp(20);
        undoBarView = bar;
        root.addView(bar, bp);
        syncUndoBarVisibility(); // 开着弹层时先隐藏，关完未过期恢复
        bar.setAlpha(0f);
        bar.setTranslationY(dp(12));
        bar.animate().alpha(1f).translationY(0).setDuration(200)
                .setInterpolator(ENTER).start();
        undoBtn.setOnClickListener(v -> {
            if (seq != undoSeq) return;
            for (Layer l : layers) {
                if (l.locked) { toast("导入进行中，稍后再撤销"); return; }
            }
            pendingUndoExpire = null;
            undoSeq = -1;
            if (bar.getParent() != null) ((ViewGroup) bar.getParent()).removeView(bar);
            if (undoBarView == bar) undoBarView = null;
            if (onUndo != null) onUndo.run();
        });
        bar.postDelayed(() -> {
            if (seq != undoSeq) return;
            undoSeq = -1;
            Runnable expire = pendingUndoExpire;
            pendingUndoExpire = null;
            bar.animate().alpha(0f).translationY(dp(8)).setDuration(180)
                    .setInterpolator(EXIT)
                    .withEndAction(() -> {
                        if (bar.getParent() != null) {
                            ((ViewGroup) bar.getParent()).removeView(bar);
                        }
                        if (undoBarView == bar) undoBarView = null;
                    }).start();
            if (expire != null) expire.run();
        }, 5000);
    }

    private void unprotectPhoto(String photo) {
        if (photo == null || photo.isEmpty()) return;
        Integer n = undoProtectedPhotos.get(photo);
        if (n == null) return;
        if (n <= 1) undoProtectedPhotos.remove(photo);
        else undoProtectedPhotos.put(photo, n - 1);
    }

    /** 删除物品（确认→收起动画→落盘→5 秒可撤销，照片撤销窗口过后才真删）。 */
    private void deleteItemFlow(final Store.Item it) {
        confirmDelete("删除物品",
                "确定删除「" + it.name + "」？照片也会一起删掉。", () -> {
                    closeAllLayers();
                    deleteCardCollapse(it.id, () -> {
                        int idx = store.items.indexOf(it);
                        store.items.remove(it);
                        if (!persistOrWarn()) {
                            store.items.add(Math.max(0, idx), it);
                            refreshAll(false);
                            return;
                        }
                        refreshAll(false);
                        if (!it.photo.isEmpty()) {
                            undoProtectedPhotos.put(it.photo,
                                    undoProtectedPhotos.containsKey(it.photo)
                                            ? undoProtectedPhotos.get(it.photo) + 1 : 1);
                        }
                        showUndoToast("已删除「" + it.name + "」", () -> {
                            unprotectPhoto(it.photo);
                            store.items.add(Math.min(Math.max(0, idx),
                                    store.items.size()), it);
                            if (!persistOrWarn()) {
                                store.items.remove(it);
                                deletePhotoIfUnreferenced(it.photo);
                                refreshAll(false);
                                return;
                            }
                            // 跨 tab 不设高亮，免得切回列表页时旧高亮突然脉冲
                            if (tab == TAB_ITEMS) highlightId = it.id;
                            boolean hidden = itemHiddenByTargetFilter(it);
                            if (hidden) {
                                clearListSearch(TAB_ITEMS);
                                statusMode = 0; categoryFilter = "";
                            }
                            refreshAll(false);
                            toast(hidden ? "已恢复（已清除搜索/筛选以便显示）"
                                    : "已恢复");
                        }, () -> {
                            unprotectPhoto(it.photo);
                            // 另一条待撤销删除还护着同一张照片时不删
                            if (!undoProtectedPhotos.containsKey(it.photo)) {
                                deletePhotoIfUnreferenced(it.photo);
                            }
                        });
                    });
                });
    }

    /** 删除账号（确认→收起动画→落盘→5 秒可撤销）。 */
    private void deleteAccountFlow(final Store.Account ac) {
        confirmDelete("删除账号",
                "确定删除「" + ac.appName + "」的记录？", () -> {
                    closeAllLayers();
                    deleteCardCollapse(ac.id, () -> {
                        int idx = store.accounts.indexOf(ac);
                        store.accounts.remove(ac);
                        if (!persistOrWarn()) {
                            store.accounts.add(Math.max(0, idx), ac);
                            refreshAll(false);
                            return;
                        }
                        refreshAll(false);
                        showUndoToast("已删除「" + ac.appName + "」", () -> {
                            store.accounts.add(Math.min(Math.max(0, idx),
                                    store.accounts.size()), ac);
                            if (!persistOrWarn()) {
                                store.accounts.remove(ac);
                                refreshAll(false);
                                return;
                            }
                            if (tab == TAB_ACCOUNT) highlightId = ac.id;
                            boolean hidden = accountHiddenByTargetFilter(ac);
                            if (hidden) {
                                clearListSearch(TAB_ACCOUNT);
                                filterMode = 0;
                            }
                            refreshAll(false);
                            toast(hidden ? "已恢复（已清除搜索/筛选以便显示）"
                                    : "已恢复");
                        }, null);
                    });
                });
    }

    /** 物品卡片长按菜单：编辑 / 退役或恢复在用 / 删除。 */
    private void openItemMenu(final Store.Item it) {
        if (guarded("itemMenu" + it.id)) return;
        String[] options = {"编辑", it.retired ? "恢复在用" : "退役…", "删除"};
        showChoiceMenu(it.name, options, -1, idx -> {
            if (idx == 0) openItemForm(it);
            else if (idx == 1) {
                if (it.retired) {
                    boolean oRetired = it.retired;
                    int oRY = it.retireYear, oRM = it.retireMonth, oRD = it.retireDay;
                    String oReason = it.retireReason;
                    double oResale = it.resaleValue;
                    it.retired = false;
                    it.retireYear = 0; it.retireMonth = 0; it.retireDay = 0;
                    it.retireReason = ""; // 转手价保留，再退役时还在
                    if (!persistOrWarn()) {
                        it.retired = oRetired;
                        it.retireYear = oRY; it.retireMonth = oRM; it.retireDay = oRD;
                        it.retireReason = oReason; it.resaleValue = oResale;
                        refreshAll(false);
                        return;
                    }
                    refreshAll(false);
                    toast("已恢复在用");
                } else {
                    openItemForm(it, true);
                }
            } else {
                deleteItemFlow(it);
            }
        });
    }

    /** 账号卡片长按菜单：置顶切换 / 复制首个标识 / 编辑 / 删除。 */
    private void openAccountMenu(final Store.Account ac) {
        if (guarded("accountMenu" + ac.id)) return;
        String[] options = {ac.pinned ? "取消置顶" : "置顶", "复制首个标识",
                "编辑", "删除"};
        showChoiceMenu(ac.appName, options, -1, idx -> {
            if (idx == 0) togglePin(ac);
            else if (idx == 1) {
                for (int i = 0; i < 4; i++) {
                    String first = ac.firstIdentifier(i);
                    if (!first.isEmpty()) {
                        copyText(Logic.METHOD_NAMES[i] + "账号", first);
                        return;
                    }
                }
                toast("没有可复制的标识");
            } else if (idx == 2) openAccountForm(ac);
            else deleteAccountFlow(ac);
        });
    }

    private void togglePin(final Store.Account ac) {
        ac.pinned = !ac.pinned;
        if (!persistOrWarn()) {
            ac.pinned = !ac.pinned;
            refreshAll(false);
            return;
        }
        refreshAll(false);
        toast(ac.pinned ? "已置顶" : "已取消置顶");
    }

    private void openItemDetail(final Store.Item it) {
        if (guarded("itemDetail" + it.id)) return;
        long today = todayEpochDay();
        long held = it.heldDays(today);
        double daily = it.daily(today);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        if (!it.photo.isEmpty() && store.photoFile(it.photo).exists()) {
            ImageView iv = new ImageView(this);
            iv.setBackground(solid(fillColor(), 20));
            loadPhotoAsync(iv, it.photo, 900);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
                }
            });
            body.addView(iv, lpM(ViewGroup.LayoutParams.MATCH_PARENT, dp(240), 0, 0, 0, 16));
        }
        // 日均升为主数，总价值/持有天数并入副行（取消三格统计卡）
        TextView hero = tv(daily < 0 ? "净赚 " + Logic.formatMoney(-daily * held)
                : Logic.formatDaily(daily) + "/天", 32, textColor(), true);
        hero.setSingleLine(true);
        fitBigText(hero, hero.getText().toString(), 32);
        body.addView(hero, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        String heroLabel = daily < 0 ? "转手净赚"
                : it.retired ? "退役时平均每日价值" : "平均每日价值";
        TextView heroSub = tv(heroLabel + " · 总价值 " + Logic.formatMoney(it.value)
                + " · " + (it.retired ? "共持有 " : "已持有 ") + held + " 天",
                12.5f, dimColor(), false);
        body.addView(heroSub, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 14));
        body.addView(miniCards(new String[][]{
                {"总价值", Logic.formatMoney(it.value)},
                {"持有", held + " 天"},
                {"状态", it.retired ? "已退役" : "在用"}}),
                lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 10));
        addDetailRow(body, "名称", it.name);
        addDetailRow(body, "购买时间", Logic.dateLabel(it.year, it.month, it.day));
        addDetailRow(body, "状态", it.retired
                ? "已退役" + (it.retireReason.isEmpty() ? "" : "（" + it.retireReason + "）")
                : "在用");
        if (it.retired) {
            addDetailRow(body, "退役时间",
                    Logic.dateLabel(it.retireYear, it.retireMonth, it.retireDay));
        }
        addDetailRow(body, "分类", Logic.isUncategorized(it.category)
                ? "未分类（点编辑补上）" : it.category);
        if (it.retired && it.resaleValue > 0) {
            addDetailRow(body, "转手价", Logic.formatMoney(it.resaleValue)
                    + "（日均按净成本 " + Logic.formatMoney(it.value - it.resaleValue)
                    + " 计算）");
        }
        if (it.hasWarranty()) {
            long left = Logic.warrantyDaysLeft(it.warrantyEpochDay(), today);
            addDetailRow(body, "保修到期",
                    Logic.dateLabel(it.warrantyYear, it.warrantyMonth, it.warrantyDay)
                            + (left > 0 ? "（还剩 " + left + " 天）"
                            : left == 0 ? "（今天到期）"
                            : "（已过期 " + (-left) + " 天）"));
        }
        if (!it.retired) {
            double target = Logic.nextDailyTarget(daily);
            if (target > 0) {
                long leftDays = Logic.daysToDailyTarget(it.value, held, target);
                int[] reach = Logic.ymdFromEpochDay(today + leftDays);
                addDetailRow(body, "日均里程碑",
                        "再持有 " + leftDays + " 天"
                                + (reach[0] <= 2100 ? "（" + Logic.dateLabel(
                                        reach[0], reach[1], reach[2]) + "）" : "")
                                + "日均降到 " + Logic.formatDaily(target) + "/天");
            } else {
                addDetailRow(body, "日均里程碑", "已摊到 ¥0.50/天以内");
            }
        }
        if (!it.note.isEmpty()) addDetailRow(body, "备注", it.note);

        TextView delBtn = secondaryBtn("删除", danger());
        TextView editBtn = primaryBtn("编辑");
        final Layer[] holder = new Layer[1];
        CappedLayout panel = sheetSkeleton(it.name, body, footerPair(delBtn, editBtn), holder,
                -1);
        holder[0] = pushLayer(panel, true, null);
        holder[0].returnFocusToSearch = true;
        editBtn.setOnClickListener(v -> openItemForm(it));
        delBtn.setOnClickListener(v -> deleteItemFlow(it));
    }

    // 表单照片状态（一次只开一个物品表单）
    private String formOriginalPhoto = "";
    private String formPendingPhoto = "";
    private ImageView formPhotoPreview;
    private TextView formPhotoBtn;
    private TextView formRemovePhotoBtn;
    private boolean formSaved;
    private int formSession;
    private int formPickSeq;
    private boolean formOpen;
    private boolean formPickInProgress;

    private void openItemForm(final Store.Item editing) {
        openItemForm(editing, false);
    }

    private void openItemForm(final Store.Item editing, boolean presetRetired) {
        if (guarded("itemForm" + (editing == null ? "new" : editing.id))) return;
        final boolean isNew = editing == null;
        final Store.Item draft = isNew ? new Store.Item() : editing;
        Calendar now = Calendar.getInstance();
        final int[] ymd = isNew
                ? new int[]{now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH)}
                : new int[]{draft.year, draft.month, draft.day};
        formOriginalPhoto = isNew ? "" : draft.photo;
        formPendingPhoto = formOriginalPhoto;
        formSaved = false;
        formSession++;
        formOpen = true;

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        // 照片行：64 缩略图 + 文字按钮，首字段进首屏
        LinearLayout photoRow = new LinearLayout(this);
        photoRow.setOrientation(LinearLayout.HORIZONTAL);
        photoRow.setGravity(Gravity.CENTER_VERTICAL);
        formPhotoPreview = new ImageView(this);
        formPhotoPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        formPhotoPreview.setClipToOutline(true);
        formPhotoPreview.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(12));
            }
        });
        formPhotoPreview.setContentDescription("物品照片，点此选择");
        photoRow.addView(formPhotoPreview, lp(dp(64), dp(64)));
        LinearLayout photoBtns = new LinearLayout(this);
        photoBtns.setOrientation(LinearLayout.HORIZONTAL);
        photoBtns.setGravity(Gravity.CENTER_VERTICAL);
        formPhotoBtn = textBtn("选照片", textColor());
        photoBtns.addView(formPhotoBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        formRemovePhotoBtn = textBtn("删除照片", danger());
        photoBtns.addView(formRemovePhotoBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        LinearLayout.LayoutParams pbp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbp.weight = 1;
        pbp.leftMargin = dp(8);
        photoRow.addView(photoBtns, pbp);
        // 照片行挪到日期之后加入（见下方）：名称框自动聚焦滚动时不再把照片行切成一条
        updateFormPhotoPreview(draft.name);
        formPhotoBtn.setOnClickListener(v -> pickPhoto());
        formPhotoPreview.setOnClickListener(v -> pickPhoto());
        formRemovePhotoBtn.setOnClickListener(v -> {
            formPendingPhoto = "";
            updateFormPhotoPreview(draft.name);
        });

        body.addView(fieldLabel("物品名称 *"));
        final EditText nameIn = input("比如：手机、耳机、自行车", InputType.TYPE_CLASS_TEXT, 60);
        nameIn.setSingleLine(true);
        if (!isNew) nameIn.setText(draft.name);
        nameIn.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                if (formPendingPhoto.isEmpty()) updateFormPhotoPreview(s.toString());
            }
        });
        body.addView(nameIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        body.addView(fieldLabel("购买价值（¥）*"));
        final EditText valueIn = input("比如：4999 或 129.50",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 20);
        valueIn.setSingleLine(true);
        if (!isNew) valueIn.setText(trimNumber(draft.value));
        body.addView(valueIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        body.addView(fieldLabel("购买日期 *"));
        final TextView dateBtn = dateFieldBtn(Logic.dateLabel(ymd[0], ymd[1], ymd[2]) + "  ▾");
        body.addView(dateBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        dateBtn.setOnClickListener(v -> openDatePicker("购买日期", ymd, () ->
                dateBtn.setText(Logic.dateLabel(ymd[0], ymd[1], ymd[2]) + "  ▾")));
        body.addView(fieldLabel("照片（可选）"));
        body.addView(photoRow, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        body.addView(groupLabel("分类与保修", false));
        body.addView(fieldLabel("分类（可选）"));
        final EditText catIn = input("点下方分类或自己填", InputType.TYPE_CLASS_TEXT, 30);
        catIn.setSingleLine(true);
        if (!isNew) catIn.setText(draft.category);
        body.addView(catIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // 按名称建议分类：关键词库命中且分类未填时出现，点选才填，不静默改数据
        final LinearLayout suggestRow = new LinearLayout(this);
        suggestRow.setOrientation(LinearLayout.HORIZONTAL);
        suggestRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView suggestLabel = tv("按名称建议", 13, dimColor(), false);
        suggestRow.addView(suggestLabel, lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final TextView suggestChip = tv("", 13, textColor(), true);
        suggestChip.setGravity(Gravity.CENTER);
        suggestChip.setSingleLine(true);
        suggestChip.setEllipsize(TextUtils.TruncateAt.END);
        suggestChip.setPadding(dp(14), 0, dp(14), 0);
        suggestChip.setBackground(ripple(fillBg(999)));
        applyPress(suggestChip);
        FrameLayout suggestWrap = new FrameLayout(this);
        suggestWrap.addView(suggestChip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36), Gravity.CENTER_VERTICAL));
        suggestWrap.setOnClickListener(v -> suggestChip.performClick());
        LinearLayout.LayoutParams swp = lp(0, dp(44));
        swp.weight = 1;
        swp.leftMargin = dp(8);
        suggestRow.addView(suggestWrap, swp);
        suggestRow.setVisibility(View.GONE);
        body.addView(suggestRow, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final String[] suggestedCat = {""};
        final Runnable updateSuggest = () -> {
            String cur = catIn.getText().toString().trim();
            String sug = Logic.isUncategorized(cur)
                    ? Logic.suggestCategory(nameIn.getText().toString()) : "";
            suggestedCat[0] = sug;
            if (sug.isEmpty()) {
                suggestRow.setVisibility(View.GONE);
            } else {
                suggestChip.setText(sug);
                suggestChip.setContentDescription("采用建议分类：" + sug);
                suggestRow.setVisibility(View.VISIBLE);
            }
        };
        suggestChip.setOnClickListener(v -> {
            if (suggestedCat[0].isEmpty()) return;
            catIn.setText(suggestedCat[0]);
            catIn.setSelection(suggestedCat[0].length());
        });
        TextWatcher suggestWatcher = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { updateSuggest.run(); }
        };
        nameIn.addTextChangedListener(suggestWatcher);
        catIn.addTextChangedListener(suggestWatcher);
        updateSuggest.run();
        // 分类一键填：已有自定义优先 + 常用分类体系补齐，写法统一不碎片化
        java.util.List<String> existingCats = new ArrayList<>();
        for (Store.Item x : store.items) existingCats.add(x.category);
        java.util.List<String> catOptions = Logic.categoryOptions(existingCats);
        if (!catOptions.isEmpty()) {
            HorizontalScrollView catScroll = new HorizontalScrollView(this);
            catScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout catRow = new LinearLayout(this);
            catRow.setOrientation(LinearLayout.HORIZONTAL);
            final TextView[] catChips = new TextView[catOptions.size()];
            final Runnable styleCatChips = () -> {
                String cur = catIn.getText().toString().trim();
                for (int i = 0; i < catOptions.size(); i++) {
                    boolean sel = catOptions.get(i).equals(cur);
                    catChips[i].setTextColor(sel ? selText() : dimColor());
                    catChips[i].setBackground(ripple(sel
                            ? solid(selBg(), 999) : fillBg(999)));
                }
            };
            for (int ci = 0; ci < catOptions.size(); ci++) {
                final String c = catOptions.get(ci);
                TextView chip = tv(c, 13, dimColor(), true);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setPadding(dp(14), 0, dp(14), 0);
                applyPress(chip);
                chip.setOnClickListener(v -> {
                    catIn.setText(c);
                    catIn.setSelection(c.length());
                    styleCatChips.run();
                });
                catChips[ci] = chip;
                FrameLayout chipWrap = new FrameLayout(this);
                chipWrap.addView(chip, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(36),
                        Gravity.CENTER_VERTICAL));
                chipWrap.setOnClickListener(v -> chip.performClick());
                LinearLayout.LayoutParams ccp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
                if (catRow.getChildCount() > 0) ccp.leftMargin = dp(8);
                catRow.addView(chipWrap, ccp);
            }
            styleCatChips.run();
            catIn.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                public void onTextChanged(CharSequence s, int a, int b, int c) {}
                public void afterTextChanged(Editable s) { styleCatChips.run(); }
            });
            catScroll.addView(catRow, new HorizontalScrollView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams csp = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            csp.topMargin = dp(8);
            body.addView(catScroll, csp);
        }
        // 保修到期（可选）：详情显示剩余天数，概览提示 30 天内到期
        body.addView(fieldLabel("保修到期（可选）"));
        final int[] wymd = (!isNew && draft.hasWarranty())
                ? new int[]{draft.warrantyYear, draft.warrantyMonth, draft.warrantyDay}
                : new int[]{0, 0, 0};
        LinearLayout warrantyRow = new LinearLayout(this);
        warrantyRow.setOrientation(LinearLayout.HORIZONTAL);
        warrantyRow.setGravity(Gravity.CENTER_VERTICAL);
        final TextView warrantyBtn = dateFieldBtn(wymd[0] == 0 ? "未设置，点此选择"
                : Logic.dateLabel(wymd[0], wymd[1], wymd[2]) + "  ▾");
        LinearLayout.LayoutParams wbp = lp(0, dp(50));
        wbp.weight = 1;
        warrantyRow.addView(warrantyBtn, wbp);
        final TextView warrantyClear = textBtn("清除", dimColor());
        LinearLayout.LayoutParams wcp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        wcp.leftMargin = dp(4);
        warrantyClear.setVisibility(wymd[0] == 0 ? View.GONE : View.VISIBLE);
        warrantyRow.addView(warrantyClear, wcp);
        body.addView(warrantyRow, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        warrantyBtn.setOnClickListener(v -> {
            // 临时数组承接选择：取消时不把默认今天误存成保修到期
            final int[] tmp = wymd[0] == 0
                    ? new int[]{Calendar.getInstance().get(Calendar.YEAR),
                            Calendar.getInstance().get(Calendar.MONTH) + 1,
                            Calendar.getInstance().get(Calendar.DAY_OF_MONTH)}
                    : new int[]{wymd[0], wymd[1], wymd[2]};
            openDatePicker("保修到期", tmp, () -> {
                wymd[0] = tmp[0]; wymd[1] = tmp[1]; wymd[2] = tmp[2];
                warrantyBtn.setText(Logic.dateLabel(wymd[0], wymd[1], wymd[2]) + "  ▾");
                warrantyClear.setVisibility(View.VISIBLE);
            }, true);
        });
        warrantyClear.setOnClickListener(v -> {
            wymd[0] = 0; wymd[1] = 0; wymd[2] = 0;
            warrantyBtn.setText("未设置，点此选择");
            warrantyClear.setVisibility(View.GONE);
        });

        body.addView(groupLabel("备注", false));
        body.addView(fieldLabel("备注（可选）"));
        final EditText noteIn = input("购买渠道、保修期等", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 500);
        noteIn.setMinLines(2);
        if (!isNew) noteIn.setText(draft.note);
        body.addView(noteIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 状态：在用 / 已退役（退役后日均冻结在退役日，不再继续摊薄）
        body.addView(groupLabel("状态", false));
        final boolean[] retiredSel = {presetRetired || (!isNew && draft.retired)};
        final String[] reasonSel = {draft.retireReason == null || draft.retireReason.isEmpty()
                ? (presetRetired ? "其他" : "") : draft.retireReason};
        Calendar rnow = Calendar.getInstance();
        final int[] rymd = (!isNew && draft.retired)
                ? new int[]{draft.retireYear, draft.retireMonth, draft.retireDay}
                : new int[]{rnow.get(Calendar.YEAR), rnow.get(Calendar.MONTH) + 1,
                        rnow.get(Calendar.DAY_OF_MONTH)};
        LinearLayout statusChips = new LinearLayout(this);
        statusChips.setOrientation(LinearLayout.HORIZONTAL);
        statusChips.setBackground(fillBg(999));
        statusChips.setPadding(dp(4), dp(4), dp(4), dp(4));
        final TextView[] statusViews = new TextView[2];
        String[] statusLabels = {"在用", "已退役"};
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            TextView chip = tv(statusLabels[i], 14, dimColor(), true);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(dp(36));
            LinearLayout.LayoutParams chp = lp(0, dp(36));
            chp.weight = 1;
            if (i > 0) chp.leftMargin = dp(4);
            statusChips.addView(chip, chp);
            statusViews[i] = chip;
            applyPress(chip);
        }
        body.addView(statusChips, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final LinearLayout retireBox = new LinearLayout(this);
        retireBox.setOrientation(LinearLayout.VERTICAL);
        retireBox.addView(fieldLabel("退役原因"));
        LinearLayout reasonChips = new LinearLayout(this);
        reasonChips.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] reasonViews = new TextView[Logic.RETIRE_REASONS.length];
        for (int i = 0; i < Logic.RETIRE_REASONS.length; i++) {
            final int idx = i;
            TextView chip = tv(Logic.RETIRE_REASONS[i], 14, dimColor(), true);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(dp(36));
            chip.setSingleLine(true);
            LinearLayout.LayoutParams chp = lp(0, dp(36));
            chp.weight = 1;
            if (i > 0) chp.leftMargin = dp(8);
            reasonChips.addView(chip, chp);
            reasonViews[i] = chip;
            applyPress(chip);
            chip.setOnClickListener(v -> {
                reasonSel[0] = Logic.RETIRE_REASONS[idx];
                styleChoiceChips(reasonViews, Logic.RETIRE_REASONS, reasonSel[0]);
            });
        }
        retireBox.addView(reasonChips, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        retireBox.addView(fieldLabel("退役日期 *"));
        final TextView retireDateBtn = dateFieldBtn(
                Logic.dateLabel(rymd[0], rymd[1], rymd[2]) + "  ▾");
        retireDateBtn.setOnClickListener(v -> openDatePicker("退役日期", rymd, () ->
                retireDateBtn.setText(Logic.dateLabel(rymd[0], rymd[1], rymd[2]) + "  ▾")));
        retireBox.addView(retireDateBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        retireBox.addView(fieldLabel("转手价（可选，¥）"));
        final EditText resaleIn = input("卖掉拿回的钱，填了日均按净成本算",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, 20);
        resaleIn.setSingleLine(true);
        if (!isNew && draft.resaleValue > 0) resaleIn.setText(trimNumber(draft.resaleValue));
        retireBox.addView(resaleIn, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView retireHint = tv("退役后日均冻结，不计入概览", 13, dimColor(), false);
        retireHint.setPadding(0, dp(12), 0, 0);
        retireBox.addView(retireHint);
        retireBox.setVisibility(retiredSel[0] ? View.VISIBLE : View.GONE);
        body.addView(retireBox, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        styleSegmented(statusViews, statusLabels, retiredSel[0] ? "已退役" : "在用");
        styleChoiceChips(reasonViews, Logic.RETIRE_REASONS, reasonSel[0]);
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            statusViews[i].setOnClickListener(v -> {
                retiredSel[0] = idx == 1;
                if (retiredSel[0] && reasonSel[0].isEmpty()) {
                    reasonSel[0] = "其他"; // 默认原因，不留空
                    styleChoiceChips(reasonViews, Logic.RETIRE_REASONS, reasonSel[0]);
                }
                styleSegmented(statusViews, statusLabels, retiredSel[0] ? "已退役" : "在用");
                animateRowVisibility(retireBox, retiredSel[0]);
            });
        }

        TextView cancelBtn = secondaryBtn("取消", textColor());
        final TextView saveBtn = primaryBtn(isNew ? "添加" : "保存");
        final Layer[] holder = new Layer[1];
        CappedLayout panel = sheetSkeleton(isNew ? "添加物品" : "编辑物品", body,
                saveBtn, holder);
        holder[0] = pushLayer(panel, true, () -> {
            formOpen = false;
            // 未保存就关层：清掉临时选的照片，不留垃圾文件
            if (!formSaved && !formPendingPhoto.isEmpty()
                    && !formPendingPhoto.equals(formOriginalPhoto)) {
                evictPhoto(formPendingPhoto);
                store.photoFile(formPendingPhoto).delete();
            }
        }, true);
        // 未保存改动签名：任一字段与打开时不同，关层先确认放弃
        final java.util.function.Supplier<String> itemSignature = () ->
                nameIn.getText() + "|" + valueIn.getText() + "|" + ymd[0] + "-" + ymd[1]
                        + "-" + ymd[2] + "|" + catIn.getText() + "|" + noteIn.getText()
                        + "|" + retiredSel[0] + "|"
                        + (retiredSel[0] ? reasonSel[0] + "|" + rymd[0] + "-"
                                + rymd[1] + "-" + rymd[2] + "|" + resaleIn.getText()
                                : "")
                        + "|" + wymd[0] + "-" + wymd[1] + "-" + wymd[2]
                        + "|" + formPendingPhoto;
        final String itemInitialSignature = itemSignature.get();
        holder[0].dirtyCheck = () -> !formSaved
                && !itemInitialSignature.equals(itemSignature.get());
        cancelBtn.setOnClickListener(v -> closeLayer(holder[0]));
        final boolean[] dupConfirmed = {false};
        saveBtn.setOnClickListener(v -> {
            if (saving) return; // 连点不重复建条
            if (!isNew && !store.items.contains(draft)) {
                toast("这件物品已被删除，无法保存");
                return;
            }
            if (formPickInProgress) { toast("照片还在处理中，稍等一下"); return; }
            String name = nameIn.getText().toString().trim();
            double value = Logic.parseMoney(valueIn.getText().toString());
            long purchaseDay = Logic.epochDay(ymd[0], ymd[1], ymd[2]);
            String err = Logic.validateItem(name, value, purchaseDay, todayEpochDay());
            if (err != null) { toast(err); return; }
            if (retiredSel[0]) {
                String rerr = Logic.validateRetire(purchaseDay,
                        Logic.epochDay(rymd[0], rymd[1], rymd[2]), todayEpochDay());
                if (rerr != null) { toast(rerr); return; }
            }
            if (catIn.getText().toString().trim().length() > 30) { toast("分类太长了（最多 30 字）"); return; }
            if (noteIn.getText().toString().trim().length() > 500) { toast("备注太长了（最多 500 字）"); return; }
            String resaleRaw = resaleIn.getText().toString().trim();
            double resale = resaleRaw.isEmpty() ? 0 : Logic.parseMoney(resaleRaw);
            if (retiredSel[0]) {
                String serr = Logic.validateResale(resaleRaw.isEmpty(), resale);
                if (serr != null) { toast(serr); return; }
            }
            // 重复录入提醒（不拦截）：已有同名物品先确认
            boolean dupName = false;
            for (Store.Item x : store.items) {
                if (x != draft && Logic.sameName(x.name, name)) { dupName = true; break; }
            }
            if (dupName && !dupConfirmed[0]) {
                confirmDialog("确认一下",
                        "已经有一件叫「" + name + "」的物品了，确定再添加一件吗？",
                        "仍要保存", "返回修改", () -> {
                            dupConfirmed[0] = true;
                            saveBtn.performClick();
                        });
                return;
            }
            saving = true;
            saveBtn.setEnabled(false);
            // 全字段快照：保存失败完整回滚，不把未落盘的值留在内存里
            String oName = draft.name, oCat = draft.category, oNote = draft.note;
            double oValue = draft.value;
            int oY = draft.year, oM = draft.month, oD = draft.day;
            boolean oRetired = draft.retired;
            int oRY = draft.retireYear, oRM = draft.retireMonth, oRD = draft.retireDay;
            String oReason = draft.retireReason;
            double oResale = draft.resaleValue;
            int oWY = draft.warrantyYear, oWM = draft.warrantyMonth, oWD = draft.warrantyDay;
            boolean fromDetail = !isNew && layers.size() >= 2;
            draft.name = name;
            draft.value = value;
            draft.year = ymd[0]; draft.month = ymd[1]; draft.day = ymd[2];
            draft.category = catIn.getText().toString().trim();
            draft.note = noteIn.getText().toString().trim();
            draft.retired = retiredSel[0];
            if (retiredSel[0]) {
                draft.retireYear = rymd[0]; draft.retireMonth = rymd[1]; draft.retireDay = rymd[2];
                draft.retireReason = reasonSel[0];
            } else {
                draft.retireYear = 0; draft.retireMonth = 0; draft.retireDay = 0;
                draft.retireReason = "";
            }
            // 在用时保留原转手价（隐藏字段不拦保存也不被误改），再退役不用重填
            if (retiredSel[0]) draft.resaleValue = resale;
            draft.warrantyYear = wymd[0];
            draft.warrantyMonth = wymd[1];
            draft.warrantyDay = wymd[2];
            String oldPhoto = draft.photo;
            draft.photo = formPendingPhoto;
            if (isNew) store.items.add(draft);
            if (!persistOrWarn()) {
                if (isNew) store.items.remove(draft);
                draft.name = oName; draft.value = oValue;
                draft.year = oY; draft.month = oM; draft.day = oD;
                draft.category = oCat; draft.note = oNote;
                draft.retired = oRetired;
                draft.retireYear = oRY; draft.retireMonth = oRM; draft.retireDay = oRD;
                draft.retireReason = oReason;
                draft.resaleValue = oResale;
                draft.warrantyYear = oWY; draft.warrantyMonth = oWM; draft.warrantyDay = oWD;
                draft.photo = oldPhoto;
                saving = false;
                saveBtn.setEnabled(true);
                return;
            }
            formSaved = true;
            if (!oldPhoto.isEmpty() && !oldPhoto.equals(formPendingPhoto)) {
                deletePhotoIfUnreferenced(oldPhoto);
            }
            saving = false;
            closeAllLayers();
            if (isNew && tab == TAB_ITEMS) highlightId = draft.id;
            // 新条目被当前搜索/状态筛选藏住时清掉筛选让它可见，不让用户以为没加上
            boolean hiddenNew = tab == TAB_ITEMS && !visibleItems().contains(draft);
            if (hiddenNew) {
                clearListSearch(TAB_ITEMS);
                statusMode = 0;
                categoryFilter = "";
            }
            refreshAll(isNew);
            toast(hiddenNew ? (isNew ? "已添加" : "已保存")
                            + "（已清除搜索/筛选以便显示）"
                    : isNew ? "已添加" : "已保存");
            if (fromDetail) { openGuard.remove("itemDetail" + draft.id); openItemDetail(draft); }
        });
    }

    private String trimNumber(double v) {
        if (v == Math.floor(v)) return String.valueOf((long) v);
        return String.format(Locale.US, "%.2f", v);
    }

    private void updateFormPhotoPreview(String nameForTile) {
        if (formPhotoPreview == null) return;
        boolean hasPhoto = !formPendingPhoto.isEmpty()
                && store.photoFile(formPendingPhoto).exists();
        if (formRemovePhotoBtn != null) {
            formRemovePhotoBtn.setVisibility(hasPhoto ? View.VISIBLE : View.GONE);
        }
        if (hasPhoto) {
            formPhotoPreview.setBackground(solid(fillColor(), 16));
            loadPhotoAsync(formPhotoPreview, formPendingPhoto, 900);
            if (formPhotoBtn != null) formPhotoBtn.setText("换照片");
            return;
        }
        formPhotoPreview.setTag(null);
        formPhotoPreview.setImageBitmap(null);
        int tint = dark ? fillColor()
                : fillColor();
        formPhotoPreview.setBackground(solid(tint, 16));
        if (formPhotoBtn != null) formPhotoBtn.setText("选照片");
    }

    private void pickPhoto() {
        if (formPickInProgress) { toast("照片还在处理中，稍等一下"); return; }
        if (guarded("pickPhoto")) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        try {
            startActivityForResult(intent, REQ_PICK_PHOTO);
        } catch (Exception e) {
            toast("没找到可用的选图应用");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_EXPORT) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                writeExportTo(data.getData());
            } else {
                pendingExportText = null;
            }
            return;
        }
        if (requestCode == REQ_IMPORT) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                readImportFrom(data.getData());
            }
            return;
        }
        if (requestCode == REQ_PICK_CHECKIN) {
            if (resultCode == RESULT_OK && data != null) handleCheckinPhotoResult(data.getData());
            else checkinPickCallback = null;
            return;
        }
        if (requestCode != REQ_PICK_PHOTO || resultCode != RESULT_OK || data == null) return;
        final Uri uri = data.getData();
        if (uri == null) return;
        final int session = formSession;
        final int pickSeq = ++formPickSeq;
        formPickInProgress = true;
        final String fileName = "photo_" + UUID.randomUUID().toString() + ".img";
        final File dest = store.photoFile(fileName);
        if (formPhotoBtn != null) formPhotoBtn.setText("处理中…");
        // 照片读取+压缩+加密放后台线程：先流式落临时文件（不整图进内存，
        // 大图/云相册原图也不会因为 40MB 上限被误拒），再采样解码转 JPEG 入库加密。
        // 失败文案分阶段说清原因，不再笼统一句「照片保存失败」。
        new Thread(() -> {
            String error = null;
            File tmp = new File(getCacheDir(), "pick_" + UUID.randomUUID() + ".tmp");
            try {
                long copied;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) {
                        error = "读不到这张照片，请重新选择";
                        copied = -1;
                    } else {
                        copied = copyStreamToFile(in, tmp, 256L * 1024 * 1024);
                    }
                } catch (SecurityException se) {
                    error = "没有读取这张照片的权限，请重新选择";
                    copied = -1;
                } catch (java.io.IOException ioe) {
                    error = "照片读取失败，请重新选择这张照片";
                    copied = -1;
                }
                if (error == null && copied < 0) {
                    error = "这张照片太大了（超过 256MB），请换一张小一点的";
                }
                if (error == null && copied == 0) {
                    error = "这张照片是空文件，请换一张";
                }
                if (error == null) {
                    String[] errOut = new String[1];
                    byte[] normalized = normalizePickedPhoto(tmp, copied, errOut);
                    if (normalized == null) {
                        error = errOut[0] != null ? errOut[0]
                                : "这张照片处理失败，请换一张 JPG、PNG 或 HEIC 照片";
                    } else {
                        try {
                            store.writePhotoEncrypted(dest, normalized);
                        } catch (java.io.IOException ioe) {
                            error = "照片写入失败，请检查手机存储空间后重试";
                        } catch (Exception e) {
                            String diag = Store.lastPhotoCryptoDiagnostic();
                            error = "照片加密失败" + (diag.isEmpty() ? "" : "（" + diag + "）")
                                    + "，请重试；仍失败请把这句提示截图反馈";
                        }
                    }
                }
            } catch (OutOfMemoryError oom) {
                error = "这张照片太大了，手机内存不够处理，请换一张小一点的";
            } catch (Throwable t) {
                error = "照片处理失败，请重新选择这张照片";
            } finally {
                tmp.delete();
            }
            final String err = error;
            runOnUiThread(() -> {
                if (pickSeq == formPickSeq) formPickInProgress = false;
                // 表单已关闭/已重开/又选了新图：这份拷贝作废删掉，不串表单
                if (session != formSession || !formOpen || pickSeq != formPickSeq) {
                    dest.delete();
                    return;
                }
                if (err != null) {
                    dest.delete();
                    toast(err);
                    updateFormPhotoPreview("");
                    return;
                }
                if (!formPendingPhoto.isEmpty() && !formPendingPhoto.equals(formOriginalPhoto)) {
                    evictPhoto(formPendingPhoto);
                    store.photoFile(formPendingPhoto).delete();
                }
                formPendingPhoto = fileName;
                updateFormPhotoPreview("");
            });
        }).start();
    }

    /** 流式复制到文件，超上限返回 -1（不整图进内存）。 */
    private static long copyStreamToFile(InputStream in, File dest, long maxBytes)
            throws java.io.IOException {
        long total = 0;
        byte[] buf = new byte[65536];
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(dest)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > maxBytes) return -1;
                out.write(buf, 0, n);
            }
        }
        return total;
    }

    /** 删照片文件前查引用：导入备份可能让多件物品共用同一照片文件，
     *  还有别的物品在用就只保留文件，避免删一件拖死另一件的照片。 */
    private void deletePhotoIfUnreferenced(String fileName) {
        if (fileName == null || fileName.isEmpty()) return;
        for (Store.Item other : store.items) {
            if (fileName.equals(other.photo)) return;
        }
        for (Store.Checkin c : store.checkins) {
            if (c.photos.contains(fileName)) return;
        }
        evictPhoto(fileName);
        store.photoFile(fileName).delete();
    }

    private void evictPhoto(String fileName) {
        synchronized (photoCache) {
            java.util.Iterator<String> it = photoCache.keySet().iterator();
            while (it.hasNext()) if (it.next().startsWith(fileName + "@")) it.remove();
        }
    }

    private boolean persistOrWarn() {
        boolean ok = store.save();
        if (!ok) toast("保存失败，数据没写进去，请重试");
        return ok;
    }

    /** 打开账号网址：只允许 http/https，无协议头自动补 https，防 intent 注入。 */
    private void openWebsite(String raw) {
        String url = raw == null ? "" : raw.trim();
        if (url.isEmpty()) return;
        String lower = url.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            if (lower.contains("://") || lower.startsWith("javascript:")
                    || lower.startsWith("file:") || lower.startsWith("intent:")) {
                toast("这个网址格式不安全，已拦截");
                return;
            }
            url = "https://" + url;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("没找到可打开网址的应用");
        }
    }

    // ---------- 账号详情 / 表单（二级） ----------
    private void openAccountDetail(final Store.Account ac) {
        if (guarded("accountDetail" + ac.id)) return;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        if (!IconLib.isLoaded()) {
            IconLib.ensureLoaded(this, () -> {
                if ((tab == TAB_ACCOUNT || tab == TAB_SEARCH) && layers.isEmpty()) {
                    refreshList(false);
                }
            });
        }
        // 头部：图标 56 + 置顶文字按钮（标题行已是账号名，不重复大名）
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, dp(4), 0, dp(12));
        head.addView(accountTile(ac, 56), lp(dp(56), dp(56)));
        View headSpacer = new View(this);
        LinearLayout.LayoutParams hsp = lp(0, 1);
        hsp.weight = 1;
        head.addView(headSpacer, hsp);
        final TextView pinBtn = textBtn(ac.pinned ? "✓ 已置顶" : "置顶",
                ac.pinned ? accentText() : dimColor());
        pinBtn.setOnClickListener(v -> {
            togglePin(ac);
            pinBtn.setText(ac.pinned ? "✓ 已置顶" : "置顶");
            pinBtn.setTextColor(ac.pinned ? accentText() : dimColor());
        });
        head.addView(pinBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        body.addView(head);
        int methodCount = 0, idCount = 0;
        for (int i = 0; i < 4; i++) {
            java.util.List<String> ids0 = Logic.cleanIdentifiers(i, ac.identifierLists[i]);
            if (!ids0.isEmpty()) methodCount++;
            idCount += ids0.size();
        }
        body.addView(miniCards(new String[][]{
                {"注册方式", methodCount + " 种"},
                {"标识", idCount + " 个"},
                {"密码", ac.passwordEnc.isEmpty() ? "未记录" : "已加密"}}),
                lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 10));
        for (int i = 0; i < 4; i++) {
            java.util.List<String> ids = Logic.cleanIdentifiers(i, ac.identifierLists[i]);
            for (int j = 0; j < ids.size(); j++) {
                final int idx = i;
                final String idValue = ids.get(j);
                body.addView(hairline(0));
                LinearLayout r = new LinearLayout(this);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setMinimumHeight(dp(52));
                // 方式名纯文字 L3 dim 宽 64，同方式后续行留空对齐
                TextView tag = tv(j == 0 ? Logic.METHOD_NAMES[i] : "", 13, dimColor(), false);
                tag.setSingleLine(true);
                r.addView(tag, lp(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
                // 标识不开放长按复制：复制走右侧按钮（敏感标记+60 秒自动清）
                TextView v = tv(idValue, 15, textColor(), false);
                LinearLayout.LayoutParams vp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
                vp.weight = 1;
                vp.setMargins(0, 0, dp(4), 0);
                r.addView(v, vp);
                TextView copy = textBtn("复制", textColor());
                copy.setOnClickListener(x -> copyText(Logic.METHOD_NAMES[idx] + "账号", idValue));
                r.addView(copy, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
                body.addView(r);
            }
        }
        // 密码行：默认掩码，显示切换，复制（plain 关层时清掉）
        final String[] plain = {null};
        if (!ac.passwordEnc.isEmpty()) {
            body.addView(hairline(0));
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(dp(52));
            TextView l = tv("密码", 13, dimColor(), false);
            r.addView(l, lp(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
            final TextView v = tv("••••••••", 15, textColor(), false);
            LinearLayout.LayoutParams vp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            vp.weight = 1;
            vp.setMargins(0, 0, dp(4), 0);
            r.addView(v, vp);
            final boolean[] shown = {false};
            TextView eye = textBtn("显示", textColor());
            eye.setOnClickListener(x -> {
                if (!shown[0]) {
                    if (plain[0] == null) {
                        try {
                            plain[0] = Store.decryptPassword(ac.passwordEnc);
                        } catch (Exception e) {
                            showInfoDialog("密码解密失败",
                                    "这条密码解不开了（可能是系统密钥被清除）。账号其他信息完好，"
                                            + "点「编辑」重新设置密码即可，旧密码无法恢复。");
                            return;
                        }
                    }
                    v.setText(plain[0]);
                    eye.setText("隐藏");
                    shown[0] = true;
                } else {
                    v.setText("••••••••");
                    eye.setText("显示");
                    shown[0] = false;
                    plain[0] = null; // 隐藏即清掉内存里的明文
                }
                v.setAlpha(0.25f);
                v.animate().alpha(1f).setDuration(160).setInterpolator(ENTER).start();
            });
            r.addView(eye, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
            TextView copy = textBtn("复制", textColor());
            copy.setOnClickListener(x -> {
                try {
                    String pw = plain[0] != null ? plain[0] : Store.decryptPassword(ac.passwordEnc);
                    plain[0] = pw;
                    copyPassword(pw);
                } catch (Exception e) {
                    showInfoDialog("密码解密失败",
                            "这条密码解不开了（可能是系统密钥被清除）。点「编辑」重新设置密码即可。");
                }
            });
            r.addView(copy, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
            body.addView(r);
        } else {
            addDetailRow(body, "密码", "未记录");
        }
        if (!ac.website.isEmpty()) {
            body.addView(hairline(0));
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setPadding(0, dp(12), 0, dp(12));
            r.setMinimumHeight(dp(52));
            r.setBackground(ripple(solid(Color.TRANSPARENT, 0)));
            TextView l = tv("网址", 13, dimColor(), false);
            r.addView(l, lp(dp(88), ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView v = tv(ac.website, 15, textColor(), true);
            LinearLayout.LayoutParams vp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            vp.weight = 1;
            r.addView(v, vp);
            r.setOnClickListener(x -> openWebsite(ac.website));
            body.addView(r);
        }
        if (!ac.note.isEmpty()) addDetailRow(body, "备注", ac.note);
        TextView hint = tv("密码加密存本机", 13, dimColor(), false);
        hint.setPadding(0, dp(16), 0, 0);
        body.addView(hint);

        TextView delBtn = secondaryBtn("删除", danger());
        TextView editBtn = primaryBtn("编辑");
        final Layer[] holder = new Layer[1];
        CappedLayout panel = sheetSkeleton(ac.appName, body, footerPair(delBtn, editBtn), holder,
                -1);
        holder[0] = pushLayer(panel, true, () -> plain[0] = null);
        holder[0].returnFocusToSearch = true;
        editBtn.setOnClickListener(v -> openAccountForm(ac));
        delBtn.setOnClickListener(v -> deleteAccountFlow(ac));
    }

    private void openAccountForm(final Store.Account editing) {
        if (guarded("accountForm" + (editing == null ? "new" : editing.id))) return;
        final boolean isNew = editing == null;
        final Store.Account draft = isNew ? new Store.Account() : editing;
        final boolean[] selected = new boolean[4];
        for (int i = 0; i < 4; i++) selected[i] = draft.hasMethod(i);
        if (isNew) selected[1] = true; // 新建预选最常用的手机号，少点一步

        // 编辑时预解密密码回填；失败明确提示并允许重设
        String existingPlain = "";
        boolean decryptFailed = false;
        if (!isNew && !draft.passwordEnc.isEmpty()) {
            try {
                existingPlain = Store.decryptPassword(draft.passwordEnc);
            } catch (Exception e) {
                decryptFailed = true;
            }
        }

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.addView(fieldLabel("账号名称 *"));
        final EditText nameIn = input("账号名称", InputType.TYPE_CLASS_TEXT, 60);
        nameIn.setSingleLine(true);
        if (!isNew) nameIn.setText(draft.appName);
        body.addView(nameIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 图标预览行：输入名称自动匹配品牌图标，可手动选/恢复自动
        final String[] chosenIcon = {draft.icon == null ? "" : draft.icon};
        final boolean[] iconManual = {!chosenIcon[0].isEmpty()};
        body.addView(fieldLabel("图标"));
        LinearLayout iconRow = new LinearLayout(this);
        iconRow.setOrientation(LinearLayout.HORIZONTAL);
        iconRow.setGravity(Gravity.CENTER_VERTICAL);
        final FrameLayout iconPreview = new FrameLayout(this);
        iconRow.addView(iconPreview, lp(dp(56), dp(56)));
        final TextView iconState = tv("", 13, dimColor(), false);
        LinearLayout.LayoutParams isp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        isp.weight = 1;
        isp.setMargins(dp(12), 0, dp(4), 0);
        iconRow.addView(iconState, isp);
        TextView pickBtn = textBtn("选择图标", textColor());
        iconRow.addView(pickBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
        body.addView(iconRow, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final Runnable refreshIconPreview = () -> {
            iconPreview.removeAllViews();
            String name = nameIn.getText().toString().trim();
            IconMatch.Entry e = null;
            if (IconLib.isLoaded()) {
                if (iconManual[0] && !chosenIcon[0].isEmpty()) {
                    e = IconLib.get(chosenIcon[0]);
                    // 手动 slug 失效时与列表 resolveIcon 同口径回退自动匹配
                    if (e == null && !name.isEmpty()) e = IconLib.matchByName(name);
                } else if (!name.isEmpty()) {
                    e = IconLib.matchByName(name);
                }
            }
            if (e != null) {
                iconPreview.addView(new IconLib.TileView(this, e),
                        new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT));
                iconState.setText((iconManual[0] ? "已手动选择：" : "已自动匹配：")
                        + e.title + (iconManual[0]
                                ? "\n点图标恢复自动匹配"
                                : "\n改名会自动重新匹配"));
            } else {
                iconPreview.addView(letterTile(name.isEmpty() ? "?" : name, 56),
                        new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT));
                iconState.setText(!IconLib.isLoaded() ? "图标库加载中…"
                        : name.isEmpty() ? "填名称后自动匹配图标"
                        : "没匹配到品牌图标，用首字母；也可手动选");
            }
        };
        refreshIconPreview.run();
        if (!IconLib.isLoaded()) IconLib.ensureLoaded(this, refreshIconPreview);
        iconPreview.setOnClickListener(v -> {
            if (iconManual[0]) {
                iconManual[0] = false;
                chosenIcon[0] = "";
                refreshIconPreview.run();
                toast("已恢复自动匹配");
            }
        });
        pickBtn.setOnClickListener(v -> openIconPicker(e -> {
            chosenIcon[0] = e.slug;
            iconManual[0] = true;
            refreshIconPreview.run();
        }));
        nameIn.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {
                if (!iconManual[0]) refreshIconPreview.run();
            }
            @Override public void afterTextChanged(Editable e) {}
        });

        body.addView(groupLabel("注册方式", false));
        body.addView(fieldLabel("注册方式（可多选，至少一种）*"));
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.VERTICAL);
        final TextView[] chipViews = new TextView[3];
        final LinearLayout[] idRows = new LinearLayout[4];
        final LinearLayout[] idListBoxes = new LinearLayout[4];
        @SuppressWarnings("unchecked")
        final java.util.List<EditText>[] idInputs = new java.util.List[4];
        for (int i = 0; i < 4; i++) idInputs[i] = new ArrayList<>();
        // 快捷填入：汇总现有账号各方式已添加过的标识（去重保原文），点一下填入
        final Runnable[] quickRefreshers = new Runnable[4];
        final java.util.List<java.util.List<String>[]> allAccountIds = new ArrayList<>();
        for (Store.Account ac : store.accounts) allAccountIds.add(ac.identifierLists);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView chip = tv(Logic.METHOD_NAMES[i], 14, dimColor(), true);
            chip.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            chip.setPadding(dp(16), 0, dp(12), 0);
            chip.setMinHeight(dp(36));
            chip.setSingleLine(true);
            chip.setCompoundDrawablePadding(dp(8));
            chipViews[i] = chip;
            applyPress(chip);
            chip.setOnClickListener(v -> {
                selected[idx] = !selected[idx];
                if (!selected[idx]) {
                    // 焦点若在将被隐藏的行里先清掉收键盘，免得焦点串回搜索框。
                    // 标识只隐藏不清空：手滑点错重新勾选即恢复；
                    // 保存时未选方式不落盘（doSave 按 selected 取舍）。
                    View cur = getCurrentFocus();
                    if (cur != null && idRows[idx] != null
                            && isDescendantOf(cur, idRows[idx])) {
                        clearFocusAndHideKeyboard();
                    }
                }
                styleMethodChips(chipViews, selected);
                animateRowVisibility(idRows[idx], selected[idx]);
                if (selected[idx] && !idInputs[idx].isEmpty()) {
                    focusAndShowKeyboard(idInputs[idx].get(0));
                }
            });
        }
        for (int r = 0; r < 2; r++) {
            LinearLayout chipRow = new LinearLayout(this);
            chipRow.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 2; c++) {
                LinearLayout.LayoutParams chp = lp(0, dp(36));
                chp.weight = 1;
                if (c > 0) chp.leftMargin = dp(8);
                chipRow.addView(chipViews[r * 2 + c], chp);
            }
            LinearLayout.LayoutParams crp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
            if (r > 0) crp.topMargin = dp(8);
            chips.addView(chipRow, crp);
        }
        body.addView(chips, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout rowBox = new LinearLayout(this);
            rowBox.setOrientation(LinearLayout.VERTICAL);
            rowBox.addView(fieldLabel(Logic.METHOD_NAMES[i] + "账号 *"));
            LinearLayout listBox = new LinearLayout(this);
            listBox.setOrientation(LinearLayout.VERTICAL);
            rowBox.addView(listBox, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            idListBoxes[i] = listBox;
            java.util.List<String> existing = isNew
                    ? new ArrayList<>() : Logic.cleanIdentifiers(i, draft.identifierLists[i]);
            final Runnable onIdsChanged = () -> {
                if (quickRefreshers[idx] != null) quickRefreshers[idx].run();
            };
            if (existing.isEmpty()) {
                addIdentifierRow(listBox, idInputs[i], i, "", false, onIdsChanged);
            } else {
                for (String v : existing) {
                    addIdentifierRow(listBox, idInputs[i], i, v, false, onIdsChanged);
                }
            }
            // 已添加过的该方式标识：横向滚动 chips，点一下一键填入；
            // 已在本表单填过的置灰打勾防重复（规范化比较，+86/大小写算同一个）
            final java.util.List<String> quickValues =
                    Logic.distinctIdentifiers(idx, allAccountIds);
            if (!quickValues.isEmpty()) {
                TextView quickLabel = tv("已添加过的" + Logic.METHOD_NAMES[idx],
                        13, dimColor(), false);
                quickLabel.setPadding(0, dp(12), 0, dp(4));
                rowBox.addView(quickLabel);
                HorizontalScrollView quickScroll = new HorizontalScrollView(this);
                quickScroll.setHorizontalScrollBarEnabled(false);
                LinearLayout quickRow = new LinearLayout(this);
                quickRow.setOrientation(LinearLayout.HORIZONTAL);
                final java.util.List<TextView> quickChips = new ArrayList<>();
                for (String qv : quickValues) {
                    final String value = qv;
                    TextView qc = tv(value, 13, dimColor(), true);
                    qc.setGravity(Gravity.CENTER);
                    qc.setSingleLine(true);
                    qc.setEllipsize(TextUtils.TruncateAt.END);
                    qc.setMaxWidth(dp(230));
                    qc.setPadding(dp(14), 0, dp(14), 0);
                    qc.setBackground(ripple(fillBg(999)));
                    applyPress(qc);
                    qc.setContentDescription("填入已添加过的" + Logic.METHOD_NAMES[idx]
                            + " " + value);
                    qc.setOnLongClickListener(v -> {
                        toast(value); // 长按看全文（长邮箱省略时辨认）
                        return true;
                    });
                    qc.setOnClickListener(v -> {
                        if (Logic.identifierAlreadyIn(idx, value,
                                collectInputs(idInputs[idx]))) {
                            toast("这个" + Logic.METHOD_NAMES[idx] + "已经填了");
                            if (quickRefreshers[idx] != null) quickRefreshers[idx].run();
                            return;
                        }
                        int target = Logic.quickFillTarget(collectInputs(idInputs[idx]));
                        EditText filled;
                        if (target >= 0) {
                            filled = idInputs[idx].get(target);
                            filled.setText(value);
                        } else if (target == -1) {
                            filled = addIdentifierRow(idListBoxes[idx], idInputs[idx],
                                    idx, value, true, onIdsChanged);
                        } else {
                            toast(Logic.METHOD_NAMES[idx] + "最多添加 "
                                    + Logic.MAX_IDENTIFIERS_PER_METHOD + " 个");
                            return;
                        }
                        filled.setSelection(filled.getText().length());
                        focusAndShowKeyboard(filled);
                        if (quickRefreshers[idx] != null) quickRefreshers[idx].run();
                    });
                    FrameLayout qcWrap = new FrameLayout(this);
                    qcWrap.addView(qc, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, dp(36),
                            Gravity.CENTER_VERTICAL));
                    qcWrap.setOnClickListener(v -> qc.performClick());
                    qcWrap.setOnLongClickListener(v -> qc.performLongClick());
                    LinearLayout.LayoutParams qcp = lp(
                            ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
                    if (!quickChips.isEmpty()) qcp.leftMargin = dp(8);
                    quickRow.addView(qcWrap, qcp);
                    quickChips.add(qc);
                }
                quickScroll.addView(quickRow, new HorizontalScrollView.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                rowBox.addView(quickScroll, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                quickRefreshers[idx] = () -> {
                    java.util.Set<String> currentKeys = new java.util.HashSet<>();
                    for (String cur : collectInputs(idInputs[idx])) {
                        String key = Logic.normalizeIdentifier(idx, cur);
                        if (!key.isEmpty()) currentKeys.add(key);
                    }
                    for (int k = 0; k < quickChips.size(); k++) {
                        boolean already = currentKeys.contains(
                                Logic.normalizeIdentifier(idx, quickValues.get(k)));
                        TextView qc = quickChips.get(k);
                        qc.setText((already ? "✓ " : "") + quickValues.get(k));
                        qc.setTextColor(dimColor());
                        qc.setAlpha(already ? 0.45f : 1f);
                        qc.setContentDescription((already ? "已填入 " : "填入已添加过的"
                                + Logic.METHOD_NAMES[idx] + " ") + quickValues.get(k));
                    }
                };
                quickRefreshers[idx].run();
            }
            TextView addBtn = textBtn("＋ 添加" + Logic.METHOD_NAMES[i], textColor());
            addBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            addBtn.setPadding(0, 0, dp(12), 0);
            addBtn.setOnClickListener(v -> {
                if (idInputs[idx].size() >= Logic.MAX_IDENTIFIERS_PER_METHOD) {
                    toast(Logic.METHOD_NAMES[idx] + "最多添加 "
                            + Logic.MAX_IDENTIFIERS_PER_METHOD + " 个");
                    return;
                }
                EditText added = addIdentifierRow(
                        idListBoxes[idx], idInputs[idx], idx, "", true,
                        () -> { if (quickRefreshers[idx] != null) quickRefreshers[idx].run(); });
                focusAndShowKeyboard(added);
            });
            LinearLayout.LayoutParams abp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
            abp.topMargin = dp(4);
            rowBox.addView(addBtn, abp);
            rowBox.setVisibility(selected[i] ? View.VISIBLE : View.GONE);
            body.addView(rowBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            idRows[i] = rowBox;
        }
        styleMethodChips(chipViews, selected);

        body.addView(groupLabel("密码", false));
        body.addView(fieldLabel("密码（可选，加密存本机）"));
        LinearLayout pwRow = new LinearLayout(this);
        pwRow.setOrientation(LinearLayout.HORIZONTAL);
        pwRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText pwIn = input(decryptFailed ? "旧密码解密失败，请重新设置" : "登录密码",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 256);
        pwIn.setSingleLine(true);
        pwIn.setText(existingPlain);
        LinearLayout.LayoutParams pwp = weighted();
        pwRow.addView(pwIn, pwp);
        final boolean[] pwShown = {false};
        TextView eye = textBtn("显示", textColor());
        eye.setMinWidth(dp(52));
        LinearLayout.LayoutParams eyp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        eyp.leftMargin = dp(4);
        eye.setOnClickListener(v -> {
            pwShown[0] = !pwShown[0];
            int sel = pwIn.getSelectionEnd();
            pwIn.setInputType(InputType.TYPE_CLASS_TEXT | (pwShown[0]
                    ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    : InputType.TYPE_TEXT_VARIATION_PASSWORD));
            pwIn.setSelection(Math.max(0, sel));
            eye.setText(pwShown[0] ? "隐藏" : "显示");
        });
        pwRow.addView(eye, eyp);
        TextView genBtn = textBtn("生成", textColor());
        genBtn.setMinWidth(dp(52));
        genBtn.setContentDescription("生成强密码");
        LinearLayout.LayoutParams gbp = lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44));
        gbp.leftMargin = dp(4);
        pwRow.addView(genBtn, gbp);
        body.addView(pwRow, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final Runnable doGenerate = () -> {
            pwIn.setText(Logic.generatePassword(16, new java.security.SecureRandom()));
            if (!pwShown[0]) eye.performClick(); // 生成后直接显示，方便抄录核对
            pwIn.setSelection(pwIn.getText().length());
            toast("已生成强密码，保存后加密存本机");
        };
        genBtn.setOnClickListener(v -> {
            if (pwIn.getText().toString().isEmpty()) {
                doGenerate.run();
            } else {
                confirmDialog("生成新密码？", "会覆盖当前填写的密码，确定吗？",
                        "生成", "取消", doGenerate);
            }
        });
        if (decryptFailed) {
            TextView warn = tv("⚠ 这条旧密码解密失败，保存时将用上面新填的密码覆盖；留空则清除密码记录。",
                    13, danger(), false);
            warn.setPadding(0, dp(8), 0, 0);
            body.addView(warn);
        }

        body.addView(groupLabel("其他", false));
        body.addView(fieldLabel("网址（可选）"));
        final EditText webIn = input("比如：example.com",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, 200);
        webIn.setSingleLine(true);
        if (!isNew) webIn.setText(draft.website);
        body.addView(webIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        body.addView(fieldLabel("备注（可选）"));
        final EditText noteIn = input("注册时间、绑定信息等",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 500);
        noteIn.setMinLines(2);
        if (!isNew) noteIn.setText(draft.note);
        body.addView(noteIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView cancelBtn = secondaryBtn("取消", textColor());
        final TextView saveBtn = primaryBtn(isNew ? "添加" : "保存");
        final Layer[] holder = new Layer[1];
        CappedLayout panel = sheetSkeleton(isNew ? "添加账号" : "编辑账号", body,
                saveBtn, holder);
        holder[0] = pushLayer(panel, true, () -> pwIn.setText(""), true);
        final java.util.function.Supplier<String> accountSignature = () -> {
            StringBuilder sb = new StringBuilder();
            sb.append(nameIn.getText()).append('|');
            for (int i = 0; i < 4; i++) {
                java.util.List<String> vals = collectInputs(idInputs[i]);
                boolean any = false;
                for (String v : vals) if (!v.trim().isEmpty()) any = true;
                // 勾了空方式不算改动（什么都没填关层不误报）
                sb.append(selected[i] && any).append(':');
                for (String v : vals) sb.append(v).append(',');
                sb.append('|');
            }
            sb.append(pwIn.getText()).append('|').append(webIn.getText())
                    .append('|').append(noteIn.getText()).append('|')
                    .append(iconManual[0]).append(':').append(chosenIcon[0]);
            return sb.toString();
        };
        final boolean decryptFailedFinal = decryptFailed;
        final String existingPlainFinal = existingPlain;
        final String accountInitialSignature = accountSignature.get();
        final boolean[] accountSaved = {false};
        holder[0].dirtyCheck = () -> !accountSaved[0]
                && !accountInitialSignature.equals(accountSignature.get());
        cancelBtn.setOnClickListener(v -> closeLayer(holder[0]));

        final Runnable doSave = () -> {
            if (saving) return;
            saving = true;
            saveBtn.setEnabled(false);
            String oldName = draft.appName;
            java.util.List<String>[] oldIds = draft.copyIdentifierLists();
            String oldEnc = draft.passwordEnc, oldWeb = draft.website, oldNote = draft.note;
            String oldIcon = draft.icon;
            boolean fromDetail = !isNew && layers.size() >= 2;
            try {
                // 先加密成功再改 draft：加密失败时内存数据原样不动
                String newEnc = Store.encryptPassword(pwIn.getText().toString());
                draft.appName = nameIn.getText().toString().trim();
                for (int i = 0; i < 4; i++) {
                    draft.identifierLists[i] = selected[i]
                            ? Logic.cleanIdentifiers(i, collectInputs(idInputs[i]))
                            : new ArrayList<>();
                }
                draft.passwordEnc = newEnc;
                draft.website = webIn.getText().toString().trim();
                draft.note = noteIn.getText().toString().trim();
                // 只存手动选的 slug；自动匹配不落盘（存空），列表/详情按名称
                // 实时匹配，改名后图标自动跟随，不会把自动结果误认成手动选择
                draft.icon = iconManual[0]
                        ? IconMatch.sanitizeSlug(chosenIcon[0]) : "";
            } catch (Exception e) {
                // 加密后赋值若异常也回滚内存，不留未落盘的假数据
                draft.appName = oldName;
                draft.identifierLists = oldIds;
                draft.passwordEnc = oldEnc;
                draft.website = oldWeb;
                draft.note = oldNote;
                draft.icon = oldIcon;
                saving = false;
                saveBtn.setEnabled(true);
                showInfoDialog("密码加密失败",
                        "系统密钥加密出错，密码没有被明文保存。请重试，或先清空密码再保存其他信息。");
                return;
            }
            if (isNew) store.accounts.add(draft);
            if (!persistOrWarn()) {
                if (isNew) store.accounts.remove(draft);
                draft.appName = oldName;
                draft.identifierLists = oldIds;
                draft.passwordEnc = oldEnc;
                draft.website = oldWeb;
                draft.note = oldNote;
                draft.icon = oldIcon;
                saving = false;
                saveBtn.setEnabled(true);
                return;
            }
            saving = false;
            accountSaved[0] = true;
            closeAllLayers();
            if (isNew && tab == TAB_ACCOUNT) highlightId = draft.id;
            boolean hiddenNew = tab == TAB_ACCOUNT && !visibleAccounts().contains(draft);
            if (hiddenNew) {
                clearListSearch(TAB_ACCOUNT);
                filterMode = 0;
            }
            refreshAll(isNew);
            toast(hiddenNew ? (isNew ? "已添加" : "已保存")
                            + "（已清除搜索/筛选以便显示）"
                    : isNew ? "已添加" : "已保存");
            if (fromDetail) { openGuard.remove("accountDetail" + draft.id); openAccountDetail(draft); }
        };

        saveBtn.setOnClickListener(v -> {
            if (saving) return;
            if (!isNew && !store.accounts.contains(draft)) {
                toast("这条账号已被删除，无法保存");
                return;
            }
            @SuppressWarnings("unchecked")
            java.util.List<String>[] ids = new java.util.List[4];
            for (int i = 0; i < 4; i++) ids[i] = collectInputs(idInputs[i]);
            String err = Logic.validateAccountMulti(nameIn.getText().toString(), selected, ids);
            if (err != null) { toast(err); return; }
            if (pwIn.getText().toString().length() > 256) { toast("密码太长了（最多 256 字）"); return; }
            if (webIn.getText().toString().trim().length() > 200) { toast("网址太长了"); return; }
            if (noteIn.getText().toString().trim().length() > 500) { toast("备注太长了（最多 500 字）"); return; }
            // 格式提醒（三级确认）：不拦截，确认后照常保存，表单不丢
            StringBuilder warn = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                if (!selected[i]) continue;
                if (Logic.hasDuplicateIdentifiers(i, ids[i])) {
                    if (warn.length() > 0) warn.append("\n");
                    warn.append("· ").append(Logic.METHOD_NAMES[i])
                            .append("有重复的，保存时自动去重");
                }
                for (String idv : Logic.cleanIdentifiers(i, ids[i])) {
                    String w = Logic.identifierWarning(i, idv);
                    if (w != null) {
                        if (warn.length() > 0) warn.append("\n");
                        warn.append("· ").append(idv).append("：").append(w);
                    }
                }
            }
            // 重复录入 / 弱密码 / 复用密码 / 清空密码提醒（都不拦截，合并一次确认）
            String appName = nameIn.getText().toString().trim();
            for (Store.Account x : store.accounts) {
                if (x == draft) continue;
                if (Logic.sameName(x.appName, appName)) {
                    if (warn.length() > 0) warn.append("\n");
                    warn.append("· 已经有一条「").append(appName)
                            .append("」的账号记录了，确定再建一条吗？");
                    break;
                }
            }
            for (int i = 0; i < 4; i++) {
                if (!selected[i]) continue;
                for (String idv : Logic.cleanIdentifiers(i, ids[i])) {
                    String key = Logic.normalizeIdentifier(i, idv);
                    for (Store.Account x : store.accounts) {
                        if (x == draft) continue;
                        boolean dup = false;
                        for (String other : Logic.cleanIdentifiers(i,
                                x.identifierLists[i])) {
                            if (key.equals(Logic.normalizeIdentifier(i, other))) {
                                dup = true; break;
                            }
                        }
                        if (dup) {
                            if (warn.length() > 0) warn.append("\n");
                            warn.append("· ").append(Logic.METHOD_NAMES[i])
                                    .append(" ").append(idv).append(" 已绑在「")
                                    .append(x.appName).append("」上");
                            break;
                        }
                    }
                }
            }
            String pwText = pwIn.getText().toString();
            boolean pwChanged = isNew || !pwText.equals(existingPlainFinal);
            String weakness = pwChanged ? Logic.passwordWeakness(pwText) : null;
            if (weakness != null) {
                if (warn.length() > 0) warn.append("\n");
                warn.append("· ").append(weakness);
            }
            if (pwChanged && !pwText.isEmpty()) {
                for (Store.Account x : store.accounts) {
                    if (x == draft || x.passwordEnc.isEmpty()) continue;
                    try {
                        if (pwText.equals(Store.decryptPassword(x.passwordEnc))) {
                            if (warn.length() > 0) warn.append("\n");
                            warn.append("· 这个密码和「").append(x.appName)
                                    .append("」用的是同一个，建议换一个");
                            break;
                        }
                    } catch (Exception ignored) {
                        // 旧密码解不开就跳过复用检测，不拦保存
                    }
                }
            }
            if (!isNew && pwText.isEmpty() && !draft.passwordEnc.isEmpty()
                    && !decryptFailedFinal) {
                if (warn.length() > 0) warn.append("\n");
                warn.append("· 密码已清空，保存后这条账号将没有密码记录");
            }
            if (warn.length() > 0) {
                confirmDialog("确认一下", warn.toString(), "仍要保存", "返回修改", doSave);
            } else {
                doSave.run();
            }
        });
    }

    /** 聚焦并弹出键盘（requestFocus 本身不保证键盘弹出）。 */
    private void focusAndShowKeyboard(final EditText et) {
        et.requestFocus();
        et.postDelayed(() -> {
            // 延迟期间层可能已关/焦点已清（如确认删除后 closeAll），
            // 此时绝不能把键盘又弹到列表页上
            if (!et.isFocused() || !et.isAttachedToWindow()) return;
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager)
                            getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(et, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            }
        }, 120);
    }

    /** 收集一组标识输入框的原始文本（校验/清洗在 Logic）。 */
    private static java.util.List<String> collectInputs(java.util.List<EditText> inputs) {
        java.util.List<String> out = new ArrayList<>();
        for (EditText in : inputs) out.add(in.getText().toString());
        return out;
    }

    /**
     * 往某方式的列表里加一行标识输入（输入框 + 删除钮）。
     * 只剩一行时删除钮隐藏（占位不跳版）；删行先收起动画再移除；
     * 新增行展开动画与 chips 展开一致（230ms 减速，只动高度/透明度）。
     */
    private EditText addIdentifierRow(final LinearLayout listBox,
                                      final java.util.List<EditText> inputs,
                                      int method, String value, boolean animate,
                                      final Runnable onChanged) {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int type = InputType.TYPE_CLASS_TEXT;
        if (method == 0) type = InputType.TYPE_CLASS_NUMBER;
        if (method == 1) type = InputType.TYPE_CLASS_PHONE;
        if (method == 3) type = InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS | InputType.TYPE_CLASS_TEXT;
        final EditText in = input("填" + Logic.METHOD_HINTS[method], type, 80);
        in.setSingleLine(true);
        in.setText(value == null ? "" : value);
        attachFocusScroll(in); // 动态新增行也要焦点滚动跟随（初始行靠 pushLayer 遍历）
        if (onChanged != null) {
            // 文本变化刷新快捷 chips 的已填置灰状态
            in.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
                @Override public void onTextChanged(CharSequence c, int a, int b, int d) {}
                @Override public void afterTextChanged(Editable e) { onChanged.run(); }
            });
        }
        row.addView(in, weighted());
        final TextView del = tv("×", 18, dimColor(), true);
        del.setGravity(Gravity.CENTER);
        del.setMinWidth(dp(44));
        del.setMinHeight(dp(44));
        del.setBackground(ripple(solid(Color.TRANSPARENT, 12)));
        del.setContentDescription("删除这一行");
        applyPress(del);
        LinearLayout.LayoutParams dp2 = lp(dp(44), dp(44));
        dp2.leftMargin = dp(4);
        row.addView(del, dp2);
        in.setTag(del);
        final boolean[] rowDeleted = {false};
        del.setOnClickListener(v -> {
            if (rowDeleted[0]) return; // 收起动画中连点不误伤其他行
            if (inputs.size() <= 1) {
                in.setText("");
                return;
            }
            rowDeleted[0] = true;
            del.setEnabled(false);
            boolean wasFocused = in.isFocused();
            inputs.remove(in);
            refreshIdentifierDeleteButtons(inputs);
            // 删掉正聚焦的行：焦点转到剩余第一行，免得视图移除后焦点串回搜索框
            if (wasFocused) {
                if (!inputs.isEmpty()) {
                    EditText next = inputs.get(0);
                    next.setSelection(next.getText().length());
                    focusAndShowKeyboard(next);
                } else {
                    clearFocusAndHideKeyboard();
                }
            }
            animateRowVisibility(row, false);
            row.postDelayed(() -> listBox.removeView(row), 240);
            if (onChanged != null) onChanged.run();
        });
        LinearLayout.LayoutParams rp = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        if (!inputs.isEmpty()) rp.topMargin = dp(8);
        inputs.add(in);
        listBox.addView(row, rp);
        refreshIdentifierDeleteButtons(inputs);
        if (animate) animateRowVisibility(row, true);
        return in;
    }

    private void refreshIdentifierDeleteButtons(java.util.List<EditText> inputs) {
        for (EditText in : inputs) {
            Object tag = in.getTag();
            if (tag instanceof View) {
                ((View) tag).setVisibility(
                        inputs.size() > 1 ? View.VISIBLE : View.INVISIBLE);
            }
        }
    }

    /** 选择块样式（退役原因）：选中墨黑底白字 ✓，未选 fill 底 dim 字。 */
    private void styleChoiceChips(TextView[] chips, String[] labels, String selectedLabel) {
        for (int i = 0; i < chips.length; i++) {
            boolean sel = labels[i].equals(selectedLabel);
            chips[i].setTextColor(sel ? selText() : dimColor());
            chips[i].setBackground(ripple(sel ? solid(selBg(), 999) : fillBg(999)));
            chips[i].setText((sel ? "✓ " : "") + labels[i]);
        }
    }

    /** 分段控件样式（状态）：轨道 fill，指示块白底 + 轻影，选中墨黑字。 */
    private void styleSegmented(TextView[] chips, String[] labels, String selectedLabel) {
        for (int i = 0; i < chips.length; i++) {
            boolean sel = labels[i].equals(selectedLabel);
            chips[i].setTextColor(sel ? textColor() : dimColor());
            chips[i].setBackground(ripple(sel
                    ? solid(dark ? 0xFF3A3A3C : Color.WHITE, 999)
                    : solid(Color.TRANSPARENT, 999)));
            chips[i].setElevation(0);
            chips[i].setText(labels[i]);
        }
    }

    /** 注册方式选择块：选中墨黑底白字 ✓，未选 fill 底 dim 字，图标随字色。 */
    private void styleMethodChips(TextView[] chips, boolean[] selected) {
        for (int i = 0; i < 4; i++) {
            if (selected[i]) {
                chips[i].setTextColor(selText());
                chips[i].setBackground(ripple(solid(selBg(), 999)));
                chips[i].setText("✓ " + Logic.METHOD_NAMES[i]);
                chips[i].setCompoundDrawables(methodIcon(i, selText(), 18), null, null, null);
            } else {
                chips[i].setTextColor(dimColor());
                chips[i].setBackground(ripple(fillBg(999)));
                chips[i].setText(Logic.METHOD_NAMES[i]);
                chips[i].setCompoundDrawables(methodIcon(i, dimColor(), 18), null, null, null);
            }
        }
    }

    private void animateRowVisibility(final View row, boolean show) {
        Object prev = row.getTag();
        if (prev instanceof ValueAnimator) ((ValueAnimator) prev).cancel();
        if (show) {
            row.setVisibility(View.VISIBLE);
            row.setAlpha(0f);
            int w = row.getWidth() > 0 ? row.getWidth()
                    : getResources().getDisplayMetrics().widthPixels - dp(88);
            row.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            final int target = row.getMeasuredHeight();
            final LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
            lp.height = 0;
            row.setLayoutParams(lp);
            ValueAnimator va = ValueAnimator.ofInt(0, target);
            va.setDuration(240);
            va.setInterpolator(ENTER);
            va.addUpdateListener(a -> {
                lp.height = (Integer) a.getAnimatedValue();
                row.setLayoutParams(lp);
            });
            va.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) {
                    if (row.getTag() != animation) return; // 已被反向动画接管
                    lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    row.setLayoutParams(lp);
                }
            });
            row.setTag(va);
            va.start();
            row.animate().alpha(1f).setDuration(240).setInterpolator(ENTER).start();
        } else {
            final int startH = row.getHeight();
            if (startH == 0) { row.setVisibility(View.GONE); return; }
            final LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
            ValueAnimator va = ValueAnimator.ofInt(startH, 0);
            va.setDuration(240);
            va.setInterpolator(EXIT);
            va.addUpdateListener(a -> {
                lp.height = (Integer) a.getAnimatedValue();
                row.setLayoutParams(lp);
            });
            va.addListener(new AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator animation) {
                    if (row.getTag() != animation) return; // 已被反向动画接管
                    row.setVisibility(View.GONE);
                    lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                    row.setLayoutParams(lp);
                    row.setAlpha(1f);
                }
            });
            row.setTag(va);
            va.start();
            row.animate().alpha(0f).setDuration(180).setInterpolator(EXIT).start();
        }
    }

    // ---------- 三级窗口：日期 / 删除确认 / 菜单 / 提醒 ----------
    private void openDatePicker(final String title, final int[] ymd, final Runnable onPicked) {
        openDatePicker(title, ymd, onPicked, false);
    }

    private void openDatePicker(final String title, final int[] ymd,
                                final Runnable onPicked, boolean allowFuture) {
        if (guarded("datePicker")) return;
        // 三行选择（年/月/日各一行点开菜单）：系统 DatePicker 在部分机型
        // 无视 spinner 设置渲染英文蓝头日历，与 app 语言不一致，故不用。
        final int[] sel = {ymd[0], ymd[1], ymd[2]};
        final int curYear = Calendar.getInstance().get(Calendar.YEAR);
        final int maxYear = allowFuture ? curYear + 30 : curYear; // 保修可未来 30 年
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        final TextView[] valueViews = new TextView[3];
        final String[] partNames = {"年", "月", "日"};
        final Runnable refreshValues = () -> {
            sel[2] = Math.min(sel[2], Logic.daysInMonth(sel[0], sel[1]));
            valueViews[0].setText(sel[0] + " 年");
            valueViews[1].setText(sel[1] + " 月");
            valueViews[2].setText(sel[2] + " 日");
        };
        for (int i = 0; i < 3; i++) {
            final int part = i;
            if (i > 0) body.addView(hairline(0));
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(dp(52));
            r.setBackground(ripple(solid(Color.TRANSPARENT, 0)));
            TextView label = tv(partNames[i], 13, dimColor(), false);
            r.addView(label, lp(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView value = tv("", 16, textColor(), false);
            valueViews[i] = value;
            r.addView(value, weighted());
            r.addView(tv("▾", 13, dimColor(), false),
                    lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            r.setOnClickListener(v -> {
                if (guarded("datePart" + title + part)) return;
                final int from = part == 0 ? 1970 : 1;
                final int to = part == 0 ? maxYear
                        : part == 1 ? 12 : Logic.daysInMonth(sel[0], sel[1]);
                String[] options = new String[to - from + 1];
                for (int k = 0; k < options.length; k++) {
                    options[k] = (from + k) + " " + partNames[part];
                }
                showChoiceMenu(title + " · " + partNames[part], options,
                        sel[part] - from, idx -> {
                            sel[part] = from + idx;
                            refreshValues.run();
                        });
            });
            body.addView(r, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        }
        refreshValues.run();
        TextView cancelBtn = secondaryBtn("取消", textColor());
        TextView okBtn = primaryBtn("确定");
        final Layer[] holder = new Layer[1];
        CappedLayout panel = sheetSkeleton(title, body, footerPair(cancelBtn, okBtn), holder);
        holder[0] = pushLayer(panel, true, null);
        cancelBtn.setOnClickListener(v -> closeLayer(holder[0]));
        okBtn.setOnClickListener(v -> {
            int y = sel[0], m = sel[1], d = sel[2];
            if (!allowFuture && Logic.epochDay(y, m, d) > todayEpochDay()) {
                toast(title + "不能是未来");
                return;
            }
            ymd[0] = y; ymd[1] = m; ymd[2] = d;
            closeLayer(holder[0]);   // 只关三级，二级表单原样保留
            if (onPicked != null) onPicked.run();
        });
    }

    private void confirmDelete(String title, String msg, Runnable onConfirm) {
        confirmDialog(title, msg, "删除", "取消", onConfirm, true);
    }

    private void confirmDialog(String title, String msg, String okText, String cancelText,
                               Runnable onConfirm) {
        confirmDialog(title, msg, okText, cancelText, onConfirm, false);
    }

    private void confirmDialog(String title, String msg, String okText, String cancelText,
                               final Runnable onConfirm, boolean destructive) {
        if (guarded("confirm" + title)) return;
        CappedLayout panel = new CappedLayout();
        panel.maxFraction = 0.86f;
        panel.setBackground(surface(20, cardColor()));
        panel.setElevation(0);
        roundOutline(panel, 20);
        panel.setPadding(dp(24), dp(24), dp(24), dp(24));
        TextView t = tv(title, 17, textColor(), true);
        panel.addView(t);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        TextView m = tv(msg, 14, textColor(), false);
        m.setLineSpacing(dp(4), 1.15f);
        scroll.addView(m, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scp = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        scp.weight = 1;
        scp.topMargin = dp(12);
        panel.addView(scroll, scp);
        TextView cancelBtn = secondaryBtn(cancelText, textColor());
        // 危险确认：次按钮 + danger 字（不做红底），靠颜色与位置区分
        TextView okBtn = destructive ? secondaryBtn(okText, danger()) : primaryBtn(okText);
        if (onConfirm == null) {
            // 纯信息提示：只有一个知道了按钮
            LinearLayout.LayoutParams okp = lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
            okp.topMargin = dp(24);
            panel.addView(okBtn, okp);
        } else {
            LinearLayout footer = footerPair(cancelBtn, okBtn);
            LinearLayout.LayoutParams fp = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            fp.topMargin = dp(24);
            panel.addView(footer, fp);
        }
        final Layer layer = pushLayer(panel, false, null);
        cancelBtn.setOnClickListener(v -> closeLayer(layer));
        okBtn.setOnClickListener(v -> {
            okBtn.setEnabled(false);
            cancelBtn.setEnabled(false);
            closeLayer(layer);
            if (onConfirm != null) onConfirm.run();
        });
    }

    private void showInfoDialog(String title, String msg) {
        confirmDialog(title, msg, "知道了", "关闭", null);
    }

    /** 菜单弹层（长按/排序/筛选共用）：行 + 发丝线，选中 ✓ accent，删除 danger。 */
    private void showChoiceMenu(String title, String[] options, int current,
                                final java.util.function.IntConsumer onPick) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        final Layer[] holder = new Layer[1];
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            if (i > 0) body.addView(hairline(0));
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(dp(52));
            r.setBackground(ripple(solid(Color.TRANSPARENT, 0)));
            boolean destructive = "删除".equals(options[i]);
            TextView name = tv(options[i], 16,
                    destructive ? danger() : textColor(), idx == current);
            r.addView(name, weighted());
            if (idx == current) r.addView(tv("✓", 16, accentText(), true),
                    lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            r.setOnClickListener(v -> {
                closeLayer(holder[0]);
                onPick.accept(idx);
            });
            body.addView(r, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        }
        TextView cancelBtn = secondaryBtn("取消", textColor());
        CappedLayout panel = sheetSkeleton(title, body, cancelBtn, holder);
        holder[0] = pushLayer(panel, true, null);
        cancelBtn.setOnClickListener(v -> closeLayer(holder[0]));
        // 长菜单（年份）打开即滚到当前项附近，不让用户从 1970 往下找
        if (current > 6 && panel.getChildCount() > 2
                && panel.getChildAt(2) instanceof ScrollView) {
            final ScrollView menuScroll = (ScrollView) panel.getChildAt(2);
            menuScroll.post(() -> menuScroll.scrollTo(0,
                    Math.max(0, current * dp(57) - dp(168))));
        }
    }

    private void openSortFilterMenu() {
        if (guarded("sortFilterMenu")) return;
        final boolean isSort = tab == TAB_ITEMS;
        showChoiceMenu(isSort ? "排序方式" : "按注册方式筛选",
                isSort ? SORT_NAMES : FILTER_NAMES, isSort ? sortMode : filterMode, idx -> {
                    if (isSort) sortMode = idx; else filterMode = idx;
                    refreshAll(true);
                });
    }

    private void openStatusMenu() {
        if (guarded("statusMenu")) return;
        showChoiceMenu("按状态筛选", STATUS_NAMES, statusMode, idx -> {
            statusMode = idx;
            refreshAll(true);
        });
    }

    // ---------- 六一云盘 WebDAV 云同步 ----------
    // 端点内置，账号密码由用户在 app 内输入；密码 Keystore 加密存本机，
    // 不进备份、不打日志。同步内容是整库口令加密备份，云端只存密文。
    private boolean cloudBusy;

    private android.content.SharedPreferences cloudPrefs() {
        return getSharedPreferences("cloud_sync", Context.MODE_PRIVATE);
    }

    private String cloudEmail() { return cloudPrefs().getString("email", ""); }

    private String cloudPassword() {
        String enc = cloudPrefs().getString("pass_enc", "");
        if (enc == null || enc.isEmpty()) return null;
        try { return Store.decryptPassword(enc); } catch (Exception e) { return null; }
    }

    private String cloudBackupPass() {
        String enc = cloudPrefs().getString("backup_pass_enc", "");
        if (enc == null || enc.isEmpty()) return null;
        try { return Store.decryptPassword(enc); } catch (Exception e) { return null; }
    }

    private boolean cloudLoggedIn() {
        return !cloudEmail().isEmpty() && cloudPassword() != null;
    }

    private String fmtSyncTime(long ms) {
        if (ms <= 0) return "还没同步过";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return String.format(Locale.US, "%d年%d月%d日 %02d:%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1,
                c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY),
                c.get(Calendar.MINUTE));
    }

    private String cloudErrorText(WebDav.Result r) {
        String step = r.step == null || r.step.isEmpty() ? "云同步" : r.step;
        if (r.authFailed()) return step + "失败（" + r.code
                + "）：账号或密码不对，请检查邮箱和 WebDAV 专属密码";
        if (r.code == -1) return step + "失败：网络不通，请检查网络后重试";
        if (r.notFound()) return step + "失败（404）：云端还没有备份文件，先同步一次";
        return step + "失败：服务器返回错误（" + r.code + "），稍后再试";
    }

    /** 备份弹层内的云同步区。 */
    private void addCloudSection(LinearLayout body, final Layer[] holder) {
        TextView label = groupLabel("云同步 · 六一云盘", false);
        body.addView(label, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (!cloudLoggedIn()) {
            TextView info = tv("登录同一六一云盘账号后，可把加密备份同步到云盘，"
                    + "换手机登录同一账号即可恢复。密码是账户的 WebDAV 专属密码，"
                    + "只加密存在本机。", 13, dimColor(), false);
            info.setLineSpacing(dp(4), 1.15f);
            body.addView(info, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 12));
            final EditText emailIn = input("邮箱（六一云盘账号）",
                    InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 128);
            emailIn.setSingleLine(true);
            // 只预填本机已保存的账号；任意账号都能登录，密码不内置
            emailIn.setText(cloudEmail());
            body.addView(emailIn, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout passRow = new LinearLayout(this);
            passRow.setOrientation(LinearLayout.HORIZONTAL);
            passRow.setGravity(Gravity.CENTER_VERTICAL);
            final EditText passIn = input("WebDAV 专属密码",
                    InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_VARIATION_PASSWORD, 128);
            passIn.setSingleLine(true);
            LinearLayout.LayoutParams pp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            pp.weight = 1;
            passRow.addView(passIn, pp);
            final TextView showBtn = textBtn("显示", dimColor());
            showBtn.setOnClickListener(v -> {
                boolean showing = (passIn.getInputType()
                        & InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) != 0;
                passIn.setInputType(InputType.TYPE_CLASS_TEXT | (showing
                        ? InputType.TYPE_TEXT_VARIATION_PASSWORD
                        : InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
                showBtn.setText(showing ? "显示" : "隐藏");
                passIn.setSelection(passIn.getText().length());
            });
            passRow.addView(showBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
            body.addView(passRow, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 12));
            final TextView loginBtn = primaryBtn("登录并测试连接");
            loginBtn.setOnClickListener(v -> {
                if (cloudBusy) return;
                final String email = emailIn.getText().toString().trim();
                final String pass = passIn.getText().toString();
                if (!email.contains("@") || email.length() < 3) {
                    toast("请输入六一云盘账号邮箱"); return;
                }
                if (pass.isEmpty()) { toast("请输入 WebDAV 专属密码"); return; }
                cloudBusy = true;
                loginBtn.setText("连接中…");
                loginBtn.setAlpha(0.6f);
                new Thread(() -> {
                    WebDav.Result r = WebDav.testConnection(email, pass);
                    runOnUiThread(() -> {
                        cloudBusy = false;
                        loginBtn.setAlpha(1f);
                        if (r.ok()) {
                            try {
                                cloudPrefs().edit()
                                        .putString("email", email)
                                        .putString("pass_enc",
                                                Store.encryptPassword(pass))
                                        .apply();
                            } catch (Exception e) {
                                loginBtn.setText("登录并测试连接");
                                showInfoDialog("登录失败",
                                        "密码加密保存失败，没有保存任何凭据。");
                                return;
                            }
                            passIn.setText("");
                            toast("已登录六一云盘");
                            if (holder[0] != null) closeLayer(holder[0]);
                            openGuard.remove("backupMenu");
                            openBackupMenu();
                        } else {
                            loginBtn.setText("登录并测试连接");
                            showInfoDialog("连接失败", cloudErrorText(r));
                        }
                    });
                }).start();
            });
            body.addView(loginBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));
        } else {
            TextView info = tv("已登录 " + cloudEmail()
                    + "\n上次同步：" + fmtSyncTime(
                            cloudPrefs().getLong("last_sync_at", 0))
                    + "\n备份存入云盘 jianzhang 文件夹，云端存的是加密备份，"
                    + "云盘里看不到明文。", 13, dimColor(), false);
            info.setLineSpacing(dp(4), 1.15f);
            body.addView(info, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 4, 0, 12));
            final TextView upBtn = primaryBtn("同步到云端");
            upBtn.setOnClickListener(v -> cloudUpload(holder, upBtn));
            body.addView(upBtn, lpM(ViewGroup.LayoutParams.MATCH_PARENT, dp(54),
                    0, 0, 0, 12));
            final TextView downBtn = secondaryBtn("从云端恢复", textColor());
            downBtn.setOnClickListener(v -> cloudDownload(downBtn));
            body.addView(downBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            TextView logoutBtn = textBtn("退出登录", danger());
            logoutBtn.setOnClickListener(v -> confirmDialog("退出登录？",
                    "将清除本机保存的云盘账号密码和备份密码，云端备份文件保留。",
                    "退出", "取消", () -> {
                        cloudPrefs().edit().clear().apply();
                        toast("已退出登录");
                        if (holder[0] != null) closeLayer(holder[0]);
                        openGuard.remove("backupMenu");
                        openBackupMenu();
                    }, true));
            body.addView(logoutBtn, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44),
                    0, 8, 0, 0));
        }
    }

    /** 同步到云端：先查远端时间，冲突提醒；备份密码首次设置后加密存本机。 */
    private void cloudUpload(final Layer[] holder, final TextView btn) {
        if (cloudBusy) return;
        String saved = cloudBackupPass();
        if (saved == null || saved.isEmpty()) {
            promptPassphrase("设置备份密码",
                    "云端备份用这个密码加密，换手机恢复时也要输入。"
                            + "忘记将无法恢复，请记牢。密码只加密存在本机。",
                    "继续同步", true, 8, pass -> {
                        try {
                            cloudPrefs().edit().putString("backup_pass_enc",
                                    Store.encryptPassword(new String(pass))).apply();
                        } catch (Exception e) {
                            showInfoDialog("同步失败", "备份密码加密保存失败。");
                            java.util.Arrays.fill(pass, '\0');
                            return;
                        }
                        cloudUploadWithPass(holder, btn, pass);
                    });
        } else {
            cloudUploadWithPass(holder, btn, saved.toCharArray());
        }
    }

    private void cloudUploadWithPass(final Layer[] holder, final TextView btn,
                                     final char[] backupPass) {
        final String email = cloudEmail();
        final String pass = cloudPassword();
        if (pass == null) {
            java.util.Arrays.fill(backupPass, '\0');
            toast("登录已失效，请重新登录");
            return;
        }
        cloudBusy = true;
        btn.setText("检查云端…");
        btn.setAlpha(0.6f);
        new Thread(() -> {
            WebDav.Result info = WebDav.remoteInfo(email, pass);
            long lastSync = cloudPrefs().getLong("last_sync_at", 0);
            long lastRemote = cloudPrefs().getLong("last_remote_modified", 0);
            boolean conflict = info.ok()
                    && WebDav.isConflict(info.lastModified,
                            Math.max(lastSync, lastRemote));
            runOnUiThread(() -> {
                if (!info.ok() && !info.notFound()) {
                    cloudBusy = false;
                    btn.setText("同步到云端");
                    btn.setAlpha(1f);
                    java.util.Arrays.fill(backupPass, '\0');
                    showInfoDialog("同步失败", cloudErrorText(info));
                    return;
                }
                if (conflict) {
                    cloudBusy = false;
                    btn.setText("同步到云端");
                    btn.setAlpha(1f);
                    confirmDialog("云端有更新的备份",
                            "云端备份更新于 " + fmtSyncTime(info.lastModified)
                                    + "，比这台手机上次同步新，可能是另一台手机同步的。\n"
                                    + "继续同步会覆盖云端版本。确定覆盖？",
                            "覆盖云端", "取消",
                            () -> doCloudUpload(holder, btn, backupPass),
                            true);
                    // 取消时备份密码数组由 doCloudUpload 负责清；取消则在此清
                    // （confirmDialog 取消无回调，延迟清理不影响已复制的引用使用窗口外）
                    return;
                }
                doCloudUpload(holder, btn, backupPass);
            });
        }).start();
    }

    private void doCloudUpload(final Layer[] holder, final TextView btn,
                               final char[] backupPass) {
        final String email = cloudEmail();
        final String pass = cloudPassword();
        cloudBusy = true;
        btn.setText("生成加密备份…");
        btn.setAlpha(0.6f);
        buildBackupText(backupPass, text -> {
            btn.setText("上传中…");
            new Thread(() -> {
                WebDav.Result r = WebDav.upload(email, pass,
                        text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                long remoteMod = 0;
                if (r.ok()) {
                    WebDav.Result info = WebDav.remoteInfo(email, pass);
                    if (info.ok()) remoteMod = info.lastModified;
                }
                final long rm = remoteMod;
                runOnUiThread(() -> {
                    cloudBusy = false;
                    btn.setAlpha(1f);
                    if (r.ok()) {
                        long now = System.currentTimeMillis();
                        cloudPrefs().edit()
                                .putLong("last_sync_at", now)
                                .putLong("last_remote_modified",
                                        rm > 0 ? rm : now)
                                .apply();
                        toast(r.fallbackRoot
                                ? "已同步到云端（建文件夹失败，存入云盘根目录）"
                                : "已同步到云端（存入 jianzhang 文件夹）");
                        if (holder[0] != null) closeLayer(holder[0]);
                        openGuard.remove("backupMenu");
                        openBackupMenu();
                    } else {
                        btn.setText("同步到云端");
                        showInfoDialog("同步失败", cloudErrorText(r));
                    }
                });
            }).start();
        }, () -> {
            cloudBusy = false;
            btn.setText("同步到云端");
            btn.setAlpha(1f);
        });
    }

    /** 从云端恢复：下载后走现有解密+覆盖确认，确认才覆盖。 */
    private void cloudDownload(final TextView btn) {
        if (cloudBusy) return;
        final String email = cloudEmail();
        final String pass = cloudPassword();
        if (pass == null) { toast("登录已失效，请重新登录"); return; }
        cloudBusy = true;
        btn.setText("下载中…");
        btn.setAlpha(0.6f);
        new Thread(() -> {
            WebDav.Result r = WebDav.download(email, pass);
            runOnUiThread(() -> {
                cloudBusy = false;
                btn.setText("从云端恢复");
                btn.setAlpha(1f);
                if (r.ok() && r.body != null) {
                    if (r.lastModified > 0) {
                        cloudPrefs().edit()
                                .putLong("last_remote_modified", r.lastModified)
                                .putLong("last_sync_at", System.currentTimeMillis())
                                .apply();
                    }
                    String text = new String(r.body,
                            java.nio.charset.StandardCharsets.UTF_8);
                    importFromBackupText(text, true);
                } else {
                    showInfoDialog("恢复失败", cloudErrorText(r));
                }
            });
        }).start();
    }

    // ---------- 备份导出/导入（入口：右上角「备份」；底栏不加页签） ----------
    // 导出必须口令加密（PBKDF2 + AES-GCM），不提供明文导出；
    // 备份含物品+账号+照片，导入覆盖前确认，密码导入时重新用本机密钥加密。
    private void openBackupMenu() {
        if (guarded("backupMenu")) return;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView info = tv("包含全部物品、账号（含密码）、记事和照片，导出文件用备份密码加密。"
                + "导入会覆盖当前数据，覆盖前会确认。", 13, dimColor(), false);
        info.setLineSpacing(dp(4), 1.15f);
        body.addView(info, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 20));
        TextView exportBtn = primaryBtn("导出加密备份");
        exportBtn.setOnClickListener(v -> startExport());
        body.addView(exportBtn, lpM(ViewGroup.LayoutParams.MATCH_PARENT, dp(48), 0, 0, 0, 12));
        TextView importBtn = secondaryBtn("导入备份", textColor());
        importBtn.setOnClickListener(v -> startImport());
        body.addView(importBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        TextView cancelBtn = secondaryBtn("取消", textColor());
        final Layer[] holder = new Layer[1];
        addCloudSection(body, holder);
        CappedLayout panel = sheetSkeleton("备份", body, cancelBtn, holder);
        holder[0] = pushLayer(panel, true, null);
        cancelBtn.setOnClickListener(v -> closeLayer(holder[0]));
    }

    /** 口令输入弹层（导出设密码需二次确认防打错，导入输密码不确认）。 */
    private void promptPassphrase(String title, String hint, String okText, boolean confirm,
                                  int minLen,
                                  final java.util.function.Consumer<char[]> onOk) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView info = tv(hint, 13, dimColor(), false);
        info.setLineSpacing(dp(4), 1.15f);
        body.addView(info, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 16));
        final EditText passIn = input("备份密码（至少 " + minLen + " 位）",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, 128);
        passIn.setSingleLine(true);
        body.addView(passIn, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final EditText confirmIn = confirm
                ? input("再输入一次确认", InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_VARIATION_PASSWORD, 128) : null;
        if (confirmIn != null) {
            confirmIn.setSingleLine(true);
            body.addView(confirmIn, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 12, 0, 0));
        }
        TextView cancelBtn = secondaryBtn("取消", textColor());
        TextView okBtn = primaryBtn(okText);
        final Layer[] holder = new Layer[1];
        CappedLayout panel = sheetSkeleton(title, body, footerPair(cancelBtn, okBtn), holder);
        holder[0] = pushLayer(panel, true, () -> {
            passIn.setText("");
            if (confirmIn != null) confirmIn.setText("");
        }, true);
        cancelBtn.setOnClickListener(v -> closeLayer(holder[0]));
        okBtn.setOnClickListener(v -> {
            String pw = passIn.getText().toString();
            if (pw.length() < minLen) { toast("备份密码至少 " + minLen + " 位"); return; }
            if (confirmIn != null && !pw.equals(confirmIn.getText().toString())) {
                toast("两次输入的备份密码不一致");
                return;
            }
            passIn.setText("");
            if (confirmIn != null) confirmIn.setText("");
            closeLayer(holder[0]);
            onOk.accept(pw.toCharArray());
        });
    }

    private void startExport() {
        if (guarded("startExport")) return;
        promptPassphrase("设置备份密码",
                "导出文件将用这个密码加密，里面含账号密码和照片。"
                        + "忘记备份密码将无法导入，请记牢。", "导出", true, 8,
                pass -> buildBackupText(pass, text -> {
                    pendingExportText = text;
                    launchCreateDocument();
                }, null));
    }

    /** 生成整库口令加密备份文本（导出文件与云同步共用，云端只存密文）。 */
    private void buildBackupText(final char[] pass,
                                 final java.util.function.Consumer<String> onDone,
                                 final Runnable onError) {
    // 深拷贝快照：导出线程与 UI 编辑互不干扰，不导出半新半旧数据
    final List<Store.Item> snapItems = new ArrayList<>();
    for (Store.Item it : store.items) {
        Store.Item c = new Store.Item();
        c.id = it.id; c.name = it.name; c.value = it.value;
        c.year = it.year; c.month = it.month; c.day = it.day;
        c.category = it.category; c.note = it.note; c.photo = it.photo;
        c.createdAt = it.createdAt; c.retired = it.retired;
        c.retireYear = it.retireYear; c.retireMonth = it.retireMonth;
        c.retireDay = it.retireDay; c.retireReason = it.retireReason;
        c.resaleValue = it.resaleValue;
        c.warrantyYear = it.warrantyYear;
        c.warrantyMonth = it.warrantyMonth;
        c.warrantyDay = it.warrantyDay;
        snapItems.add(c);
    }
    final List<Store.Task> snapTasks = new ArrayList<>();
    for (Store.Task t : store.tasks) {
        Store.Task c = new Store.Task();
        c.id = t.id; c.title = t.title; c.note = t.note;
        c.createdAt = t.createdAt;
        snapTasks.add(c);
    }
    final List<Store.Checkin> snapCheckins = new ArrayList<>();
    for (Store.Checkin ck : store.checkins) {
        Store.Checkin c = new Store.Checkin();
        c.id = ck.id; c.taskId = ck.taskId; c.taskTitle = ck.taskTitle;
        c.epochDay = ck.epochDay; c.timeMillis = ck.timeMillis;
        c.text = ck.text; c.photos.addAll(ck.photos);
        snapCheckins.add(c);
    }
    final List<Store.Account> snapAccounts = new ArrayList<>();
    for (Store.Account ac : store.accounts) {
        Store.Account c = new Store.Account();
        c.id = ac.id; c.appName = ac.appName;
        c.identifierLists = ac.copyIdentifierLists();
        c.passwordEnc = ac.passwordEnc; c.website = ac.website;
        c.note = ac.note; c.createdAt = ac.createdAt;
        c.icon = ac.icon; c.pinned = ac.pinned;
        snapAccounts.add(c);
    }
    new Thread(() -> {
    List<String> plains = new ArrayList<>();
    try {
        // 解密全部密码（任一失败中止导出，不静默丢密码）
        for (Store.Account ac : snapAccounts) {
            plains.add(ac.passwordEnc.isEmpty() ? ""
                    : Store.decryptPassword(ac.passwordEnc));
        }
        java.util.Map<String, String> photos = new HashMap<>();
        int missingPhotos = 0;
        for (Store.Item it : snapItems) {
            if (it.photo.isEmpty() || photos.containsKey(it.photo)) continue;
            try {
                byte[] bytes = store.readPhotoPlainBytes(
                        it.photo, 64L * 1024 * 1024);
                if (bytes == null) { missingPhotos++; continue; }
                photos.put(it.photo, java.util.Base64.getEncoder()
                        .encodeToString(bytes));
            } catch (Exception e) {
                missingPhotos++; // 单张坏/过大只计数，不拖垮整份备份
            }
        }
        for (Store.Checkin ck : snapCheckins) {
            for (String name : ck.photos) {
                if (photos.containsKey(name)) continue;
                try {
                    byte[] bytes = store.readPhotoPlainBytes(
                            name, 64L * 1024 * 1024);
                    if (bytes == null) { missingPhotos++; continue; }
                    photos.put(name, java.util.Base64.getEncoder()
                            .encodeToString(bytes));
                } catch (Exception e) {
                    missingPhotos++;
                }
            }
        }
        String json = store.exportBackupJson(snapItems, snapAccounts, plains, photos,
                snapTasks, snapCheckins);
        String enc = Logic.encryptBackup(json, pass);
        JSONObject wrap = new JSONObject();
        wrap.put("app", "简账");
        wrap.put("format", "jianzhang-backup-encrypted");
        wrap.put("version", 2);
        wrap.put("iterations", Logic.BACKUP_ITERATIONS);
        wrap.put("data", enc);
        final String wrapText = wrap.toString();
        final int missing = missingPhotos;
        runOnUiThread(() -> {
            if (missing > 0) toast("有 " + missing + " 张照片文件缺失，未包含在备份中");
            onDone.accept(wrapText);
        });
    } catch (OutOfMemoryError oom) {
        runOnUiThread(() -> {
            if (onError != null) onError.run();
            showInfoDialog("生成备份失败",
                    "照片太多内存不够生成备份，没有生成任何文件。删减照片后重试。");
        });
    } catch (Exception e) {
        runOnUiThread(() -> {
            if (onError != null) onError.run();
            showInfoDialog("生成备份失败",
                    "生成备份时出错（可能是某条密码解密失败），没有生成任何文件。");
        });
    } finally {
        java.util.Arrays.fill(pass, '\0');
        for (int i = 0; i < plains.size(); i++) plains.set(i, null);
        plains.clear();
    }
    }).start();
    }

    private void launchCreateDocument() {
        Calendar c = Calendar.getInstance();
        pendingExportName = String.format(Locale.US, "jianzhang-backup-%04d%02d%02d.json",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, pendingExportName);
        try {
            startActivityForResult(intent, REQ_EXPORT);
        } catch (Exception e) {
            pendingExportText = null;
            toast("没找到可用的文件保存应用");
        }
    }

    private void writeExportTo(final Uri uri) {
        final String text = pendingExportText;
        pendingExportText = null;
        if (text == null) { toast("备份内容已失效，请重新导出"); return; }
        new Thread(() -> {
            try {
                java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt");
                if (out == null) throw new IllegalStateException("no stream");
                out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                out.flush();
                out.close();
                runOnUiThread(() -> toast("加密备份已导出"));
            } catch (Exception e) {
                runOnUiThread(() -> toast("备份写入失败，请换个位置重试"));
            }
        }).start();
    }

    private void startImport() {
        if (guarded("startImport")) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_IMPORT);
        } catch (Exception e) {
            toast("没找到可用的文件选择应用");
        }
    }

    private void readImportFrom(final Uri uri) {
        new Thread(() -> {
            try {
                InputStream in = getContentResolver().openInputStream(uri);
                if (in == null) throw new IllegalStateException("no stream");
                byte[] bytes = readStreamBytes(in, 200L * 1024 * 1024);
                in.close();
                String text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                runOnUiThread(() -> importFromBackupText(text, false));
            } catch (OutOfMemoryError oom) {
                runOnUiThread(() -> showInfoDialog("导入失败",
                        "备份文件太大内存不够读入，没有改动任何现有数据。"));
            } catch (Exception e) {
                runOnUiThread(() -> showInfoDialog("导入失败",
                        "读不了这个文件（可能太大或已损坏），没有改动任何现有数据。"));
            }
        }).start();
    }

    /** 解析加密备份文本并走解密+覆盖确认（文件导入与云端恢复共用）。 */
    private void importFromBackupText(String text, boolean useSavedPass) {
        try {
            JSONObject wrap = new JSONObject(text);
            if (!"jianzhang-backup-encrypted".equals(wrap.optString("format", ""))) {
                showInfoDialog("导入失败",
                        "这不是简账的加密备份文件，没有改动任何现有数据。");
                return;
            }
            final String enc = wrap.getString("data");
            final int iterations = Math.max(10000, Math.min(1200000,
                    wrap.optInt("iterations", Logic.BACKUP_ITERATIONS_LEGACY)));
            String saved = useSavedPass ? cloudBackupPass() : null;
            if (saved != null && !saved.isEmpty()) {
                decryptAndConfirmImport(enc, saved.toCharArray(), iterations);
            } else {
                promptPassphrase("输入备份密码",
                        "输入导出时设置的备份密码。密码错误不会损坏现有数据。",
                        "解密导入", false, 6,
                        pass -> decryptAndConfirmImport(enc, pass, iterations));
            }
        } catch (Exception e) {
            showInfoDialog("导入失败",
                    "读不了这个备份（可能已损坏），没有改动任何现有数据。");
        }
    }

    private void decryptAndConfirmImport(final String enc, final char[] pass,
                                         final int iterations) {
        new Thread(() -> {
            try {
                String json = Logic.decryptBackup(enc, pass, iterations);
                final Store.BackupData data = Store.parseBackupJson(json);
                runOnUiThread(() -> {
                    String when = "";
                    if (data.exportedAt > 0
                            && data.exportedAt < System.currentTimeMillis()
                                    + 86400000L) {
                        Calendar ec = Calendar.getInstance();
                        ec.setTimeInMillis(data.exportedAt);
                        when = "备份导出于 " + ec.get(Calendar.YEAR) + "年"
                                + (ec.get(Calendar.MONTH) + 1) + "月"
                                + ec.get(Calendar.DAY_OF_MONTH) + "日 "
                                + String.format(Locale.US, "%02d:%02d",
                                        ec.get(Calendar.HOUR_OF_DAY),
                                        ec.get(Calendar.MINUTE)) + "。\n";
                    }
                    String msg = when + "备份里有 " + data.items.size() + " 件物品、"
                            + data.accounts.size() + " 个账号、" + data.tasks.size() + " 个每日任务、"
                            + data.checkins.size() + " 条打卡记录、" + data.photos.size() + " 张照片"
                            + (data.skipped > 0 ? "（另有 " + data.skipped + " 条不合法记录将被跳过）" : "")
                            + "。\n\n导入将覆盖当前全部数据（"
                            + store.items.size() + " 件物品、" + store.accounts.size()
                            + " 个账号、" + store.tasks.size() + " 个每日任务、"
                            + store.checkins.size() + " 条打卡记录），此操作不可撤销。确定导入？";
                    confirmDialog("确认导入", msg, "覆盖导入", "取消",
                            () -> applyImport(data), true);
                });
            } catch (OutOfMemoryError oom) {
                runOnUiThread(() -> showInfoDialog("解密失败",
                        "备份太大内存不够解密，没有改动任何现有数据。"));
            } catch (Exception e) {
                runOnUiThread(() -> showInfoDialog("解密失败",
                        "备份密码不对或文件已损坏，没有改动任何现有数据。"));
            } finally {
                java.util.Arrays.fill(pass, '\0');
            }
        }).start();
    }

    /** 应用导入：先预加密全部密码、照片写新文件名，全部就绪才替换并保存；失败回滚。 */
    private void applyImport(final Store.BackupData data) {
        // 锁定层：导入期间禁止一切编辑，避免导入完成覆盖期间新增/修改的数据
        LinearLayout progress = new LinearLayout(this);
        progress.setOrientation(LinearLayout.VERTICAL);
        progress.setGravity(Gravity.CENTER);
        progress.setPadding(dp(24), dp(32), dp(24), dp(32));
        progress.setBackground(surface(16, cardColor()));
        progress.setElevation(0);
        roundOutline(progress, 16);
        TextView progressText = tv("正在导入，请稍候…\n导入完成前请不要关闭应用",
                16, textColor(), true);
        progressText.setGravity(Gravity.CENTER);
        progress.addView(progressText);
        final Layer importLayer = pushLayer(progress, false, null);
        importLayer.locked = true;
        new Thread(() -> {
            final List<File> writtenPhotos = new ArrayList<>();
            try {
                // 1) 密码预加密（失败中止，现有数据不动）
                for (int i = 0; i < data.accounts.size(); i++) {
                    data.accounts.get(i).passwordEnc =
                            Store.encryptPassword(data.plainPasswords.get(i));
                    data.plainPasswords.set(i, null); // 明文用完即清
                }
                data.plainPasswords.clear();
                // 2) 照片写到新文件名（不覆盖现有照片），校验是真图片
                java.util.Map<String, String> nameMap = new HashMap<>();
                for (java.util.Map.Entry<String, String> e : data.photos.entrySet()) {
                    byte[] bytes = java.util.Base64.getDecoder().decode(e.getValue());
                    if (bytes.length > 64L * 1024 * 1024) continue;
                    byte[] normalized = normalizePhotoBytes(bytes);
                    if (normalized == null) {
                        // 转码不了但文件头是已知图片格式：保留原图（显示走 ImageDecoder）
                        String fmt = Logic.sniffImageFormat(bytes);
                        if (!fmt.isEmpty() && !"SVG".equals(fmt)) normalized = bytes;
                        else continue; // 假图片丢弃，不丢整份导入
                    }
                    String newName = "photo_" + UUID.randomUUID().toString() + ".img";
                    File dest = store.photoFile(newName);
                    store.writePhotoEncrypted(dest, normalized);
                    writtenPhotos.add(dest);
                    nameMap.put(e.getKey(), newName);
                }
                for (Store.Item it : data.items) {
                    it.photo = nameMap.containsKey(it.photo) ? nameMap.get(it.photo) : "";
                }
                for (Store.Checkin ck : data.checkins) {
                    java.util.List<String> mapped = new ArrayList<>();
                    for (String name : ck.photos) {
                        if (nameMap.containsKey(name)) mapped.add(nameMap.get(name));
                    }
                    ck.photos.clear();
                    ck.photos.addAll(mapped);
                }
                runOnUiThread(() -> {
                    List<Store.Item> oldItems = new ArrayList<>(store.items);
                    List<Store.Account> oldAccounts = new ArrayList<>(store.accounts);
                    List<Store.Task> oldTasks = new ArrayList<>(store.tasks);
                    List<Store.Checkin> oldCheckins = new ArrayList<>(store.checkins);
                    java.util.Set<String> oldPhotos = new java.util.HashSet<>();
                    for (Store.Item it : oldItems) if (!it.photo.isEmpty()) oldPhotos.add(it.photo);
                    for (Store.Checkin ck : oldCheckins) oldPhotos.addAll(ck.photos);
                    store.items.clear(); store.items.addAll(data.items);
                    store.accounts.clear(); store.accounts.addAll(data.accounts);
                    store.tasks.clear(); store.tasks.addAll(data.tasks);
                    store.checkins.clear(); store.checkins.addAll(data.checkins);
                    if (!persistOrWarn()) {
                        store.items.clear(); store.items.addAll(oldItems);
                        store.accounts.clear(); store.accounts.addAll(oldAccounts);
                        store.tasks.clear(); store.tasks.addAll(oldTasks);
                        store.checkins.clear(); store.checkins.addAll(oldCheckins);
                        for (File f : writtenPhotos) f.delete();
                        closeLayer(importLayer);
                        refreshAll(false);
                        return;
                    }
                    // 保存成功后清掉旧照片与缓存
                    synchronized (photoCache) { photoCache.clear(); }
                    for (String name : oldPhotos) store.photoFile(name).delete();
                    closeAllLayers();
                    refreshAll(true);
                    toast("导入完成：" + data.items.size() + " 件物品、"
                            + data.accounts.size() + " 个账号、"
                            + data.tasks.size() + " 个每日任务、"
                            + data.checkins.size() + " 条打卡记录");
                });
            } catch (OutOfMemoryError oom) {
                for (File f : writtenPhotos) f.delete();
                runOnUiThread(() -> {
                    closeLayer(importLayer);
                    showInfoDialog("导入失败",
                            "备份照片太多内存不够导入，现有数据没有被改动。");
                });
            } catch (Exception e) {
                for (File f : writtenPhotos) f.delete();
                runOnUiThread(() -> {
                    closeLayer(importLayer);
                    showInfoDialog("导入失败",
                            "导入中途出错，现有数据没有被改动。");
                });
            }
        }).start();
    }

    private static byte[] readStreamBytes(InputStream in, long maxBytes) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        long total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > maxBytes) throw new IllegalStateException("too large");
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }
}
