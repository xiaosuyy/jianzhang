package com.ro.wupinzhanghao;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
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
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.DatePicker;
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
    private int tab;                 // 0 物品 1 账号
    private int sortMode;            // 0 日均 1 总价 2 购买新 3 持有久
    private int filterMode;          // 0 全部 1..4 对应四种方式
    private int statusMode;          // 物品状态筛选 0 全部 1 在用 2 已退役
    private String searchText = "";
    private final String[] searchByTab = {"", ""};
    private boolean suppressSearchWatcher;
    private final Runnable searchRefresh = () -> refreshList(false);
    private boolean saving;
    private boolean iconWaiterPending; // 图标库加载回调只挂一个，防搜索打字堆回调

    private FrameLayout root;
    private LinearLayout content;
    private TextView titleView;
    private LinearLayout overviewBox;
    private EditText searchView;
    private TextView sortFilterBtn;
    private TextView statusBtn;
    private TextView countView;
    private ScrollView listScroll;
    private LinearLayout listBox;
    private FrameLayout tabBar;
    private View tabIndicator;
    private TextView clearSearchBtn;
    private TextView bannerView;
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
    private final TextView[] tabViews = new TextView[2];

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
    private static final int REQ_EXPORT = 43;
    private static final int REQ_IMPORT = 44;
    private static final String[] STATUS_NAMES = {"全部", "在用", "已退役"};
    private String pendingExportText;   // 待写入文件的备份内容（导出选文件期间暂存）
    private String pendingExportName;
    private static final String[] SORT_NAMES = {"日均高 → 低", "总价高 → 低", "购买新 → 旧", "持有最久"};
    private static final String[] FILTER_NAMES = {"全部", "QQ", "手机号", "微信", "邮箱"};
    private static final int[][] TILE_GRADIENTS = {
            {0xFF2563EB, 0xFF6D28D9}, {0xFFC2410C, 0xFFBE185D}, {0xFF0F766E, 0xFF0369A1},
            {0xFFB45309, 0xFFC2410C}, {0xFF7C3AED, 0xFFA21CAF}, {0xFF15803D, 0xFF0F766E},
            {0xFFDC2626, 0xFFC2410C}, {0xFF1D4ED8, 0xFF0369A1}}; // 加深：白字大字母对比度 >=3

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private int textColor() { return dark ? 0xFFF2F2F7 : 0xFF1C1C1E; }
    private int dimColor() { return dark ? 0xCCEBEBF5 : 0xCC3C3C43; } // alpha 0.72->0.8：浅色 dim 对比度 4.39->5.4
    private int accent() { return 0xFF0066D6; } // 按钮底色：白字对比度 5.42（原 #007AFF 仅 4.02）
    private int accentText() { return dark ? 0xFF409CFF : 0xFF0062CC; } // 蓝字：浅 5.01 / 深 5.77（原 3.47/4.48）
    private int danger() { return dark ? 0xFFFF6961 : 0xFFD70015; } // 红字：浅 4.65 / 深 5.79（原 3.07/4.80）

    /**
     * 干净白底实色表面（v1.3 设计转向，用户要求背景白、不要硬凑液态玻璃）：
     * 页面纯白 #FFFFFF，卡片 #F5F5F7，弹层/对话框/底栏纯白+发丝边+轻阴影，
     * 输入框/chip/次按钮 #F2F2F5。深色：页面近黑灰 #0F0F12，卡片 #1C1C21，
     * 弹层 #1E1E24，输入/chip #26262E。
     * 【方形白底条根源】旧版每张卡是半透明玻璃渐变（白 alpha190~238）+
     * elevation 阴影 + clipToOutline + 白色涟漪遮罩四层叠加，ColorOS 上
     * 文字行后出现横贯卡片的直角白条。现整栈拆除：表面全实色、无渐变、
     * 涟漪无遮罩（见 ripple）、卡片不 clipToOutline、TextView 背景强制透明
     * （见 tv），文字行本身不留任何底色块的来源。
     * alpha 参数保留作表面层级标记：>=235 弹层，>=220 底栏，>=175 卡片，
     * 其余输入/chip/次按钮。
     */
    private GradientDrawable glass(float radiusDp, int alpha) {
        int color;
        if (dark) {
            color = alpha >= 200 ? 0xFF1E1E24 : alpha >= 140 ? 0xFF1C1C21 : 0xFF26262E;
        } else {
            color = alpha >= 220 ? 0xFFFFFFFF : alpha >= 175 ? 0xFFF5F5F7 : 0xFFF2F2F5;
        }
        return surface(radiusDp, color);
    }

    /** 实色圆角表面 + 发丝边。 */
    private GradientDrawable surface(float radiusDp, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(Math.max(1, dp(0.7f)), dark ? 0x24FFFFFF : 0xFFE3E3E8);
        return g;
    }

    private GradientDrawable solid(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private RippleDrawable ripple(GradientDrawable bg) {
        // 无遮罩涟漪：涟漪按内容 drawable 自身形状（实色圆角）裁切。
        // 旧版白色 mask 与背景共享 ConstantState 曾把卡片改黑（v1.1），
        // 且白色遮罩层是文字行方形白底条的嫌疑来源之一（v1.2），整层去掉。
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(
                dark ? 0x33FFFFFF : 0x1F0066D6), bg, null);
    }

    /** 按压缩放反馈（0.97），与涟漪叠加；系统动画缩放关闭时自动无动画。 */
    private void applyPress(View v) {
        android.animation.StateListAnimator sla = new android.animation.StateListAnimator();
        sla.addState(new int[]{android.R.attr.state_pressed},
                android.animation.ObjectAnimator.ofPropertyValuesHolder(v,
                        android.animation.PropertyValuesHolder.ofFloat("scaleX", 0.97f),
                        android.animation.PropertyValuesHolder.ofFloat("scaleY", 0.97f))
                        .setDuration(110));
        sla.addState(new int[]{},
                android.animation.ObjectAnimator.ofPropertyValuesHolder(v,
                        android.animation.PropertyValuesHolder.ofFloat("scaleX", 1f),
                        android.animation.PropertyValuesHolder.ofFloat("scaleY", 1f))
                        .setDuration(160));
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

    private TextView tv(String text, float sp, int color, boolean semibold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (semibold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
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

    /** 应用内顶部提示条：浮在所有层之上但不挡底部按钮，上浮淡入、自动消失、不吃点击。 */
    private void toast(String msg) {
        if (root == null) return;
        if (bannerView != null && bannerView.getParent() != null) {
            ((ViewGroup) bannerView.getParent()).removeView(bannerView);
        }
        final int seq = ++bannerSeq;
        TextView b = tv(msg, 14, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(solid(dark ? 0xE63A3A44 : 0xE61C1C24, 22));
        b.setPadding(dp(18), dp(11), dp(18), dp(11));
        b.setClickable(false);
        b.setFocusable(false);
        b.setElevation(dp(12));
        b.setTranslationZ(dp(24) + (layerSeq + 60) * dp(2)); // 永远在当前所有弹层之上
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        bp.topMargin = Math.max(insetTop, dp(24)) + dp(12);
        bp.leftMargin = dp(24); bp.rightMargin = dp(24);
        bannerView = b;
        root.addView(b, bp);
        b.setAlpha(0f);
        b.setTranslationY(dp(-16));
        b.animate().alpha(1f).translationY(0).setDuration(220)
                .setInterpolator(new DecelerateInterpolator()).start();
        b.postDelayed(() -> {
            if (seq != bannerSeq) return;
            b.animate().alpha(0f).translationY(dp(-12)).setDuration(200)
                    .withEndAction(() -> {
                        if (b.getParent() != null) ((ViewGroup) b.getParent()).removeView(b);
                        if (bannerView == b) bannerView = null;
                    }).start();
        }, 2000);
    }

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
            tab = savedInstanceState.getInt("tab", 0);
            sortMode = savedInstanceState.getInt("sortMode", 0);
            filterMode = savedInstanceState.getInt("filterMode", 0);
            statusMode = savedInstanceState.getInt("statusMode", 0);
            searchByTab[0] = savedInstanceState.getString("search0", "");
            searchByTab[1] = savedInstanceState.getString("search1", "");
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
        outState.putString("search0", searchByTab[0]);
        outState.putString("search1", searchByTab[1]);
    }

    /** 清理未被任何物品引用的照片文件（表单中途进程被杀/保存失败残留）。
     *  数据从备份恢复或损坏时跳过，避免误删可能还需要的照片。 */
    private void cleanupOrphanPhotos(long cutoffMillis) {
        if (store.recoveredFromBackup || store.dataLost) return;
        try {
            java.util.Set<String> used = new java.util.HashSet<>();
            for (Store.Item it : store.items) if (!it.photo.isEmpty()) used.add(it.photo);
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
            // 横竖屏：只重排，不丢表单/滚动
            if (root != null) root.requestLayout();
            for (Layer l : layers) l.overlay.requestLayout();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从选图/选文件等外部界面回来：焦点若串回下层搜索框立刻清掉；
        // 无弹层时焦点停 root，不自动聚焦搜索框。
        if (root == null) return;
        root.post(() -> {
            // 有弹层时搜索框不许持有焦点；无弹层时用户切后台回来保留搜索焦点
            if (!layers.isEmpty() && searchView != null && searchView.isFocused()) {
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
        root.setBackgroundColor(dark ? 0xFF0F0F12 : 0xFFFFFFFF); // 纯白/近黑灰页面底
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

        // 头部：标题 + 添加
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(10), dp(16), dp(4));
        titleView = tv("物品", 30, textColor(), true);
        header.addView(titleView, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT));
        ((LinearLayout.LayoutParams) titleView.getLayoutParams()).weight = 1;
        // 备份入口在右上角（不占底栏，底栏只留物品/账号两页签）
        TextView backupBtn = tv("备份", 14, accentText(), true);
        backupBtn.setGravity(Gravity.CENTER);
        backupBtn.setBackground(ripple(glass(20, dark ? 140 : 180)));
        backupBtn.setPadding(dp(16), dp(13), dp(16), dp(13));
        backupBtn.setMinHeight(dp(48));
        backupBtn.setContentDescription("备份导出导入");
        applyPress(backupBtn);
        backupBtn.setOnClickListener(v -> openBackupMenu());
        LinearLayout.LayoutParams bbp = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        bbp.rightMargin = dp(10);
        header.addView(backupBtn, bbp);
        TextView addBtn = tv("＋", 24, Color.WHITE, true);
        addBtn.setGravity(Gravity.CENTER);
        addBtn.setBackground(ripple(solid(accent(), 22)));
        addBtn.setContentDescription("添加");
        applyPress(addBtn);
        addBtn.setOnClickListener(v -> {
            if (tab == 0) openItemForm(null); else openAccountForm(null);
        });
        header.addView(addBtn, lp(dp(48), dp(48)));
        content.addView(header, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        overviewBox = new LinearLayout(this);
        overviewBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(overviewBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 搜索胶囊
        searchView = new EditText(this);
        searchView.setHint("搜索");
        searchView.setSingleLine(true);
        searchView.setTextSize(16);
        searchView.setTextColor(textColor());
        searchView.setHintTextColor(dimColor());
        searchView.setBackground(glass(24, dark ? 150 : 190));
        searchView.setPadding(dp(18), dp(12), dp(18), dp(12));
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
                        clearSearchBtn.setScaleX(0.7f); clearSearchBtn.setScaleY(0.7f);
                        clearSearchBtn.animate().alpha(1f).scaleX(1f).scaleY(1f)
                                .setDuration(180).start();
                    } else if (!show) {
                        clearSearchBtn.setVisibility(View.GONE);
                    }
                }
                // 防抖：快速打字不逐字重建整个列表，停顿 90ms 再刷新
                searchView.removeCallbacks(searchRefresh);
                searchView.postDelayed(searchRefresh, 90);
            }
        });
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams svp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        svp.weight = 1;
        searchRow.addView(searchView, svp);
        clearSearchBtn = tv("✕", 15, dimColor(), true);
        clearSearchBtn.setGravity(Gravity.CENTER);
        clearSearchBtn.setBackground(ripple(glass(20, dark ? 150 : 190)));
        clearSearchBtn.setContentDescription("清除搜索");
        clearSearchBtn.setVisibility(View.GONE);
        applyPress(clearSearchBtn);
        clearSearchBtn.setOnClickListener(v -> {
            searchView.removeCallbacks(searchRefresh);
            searchView.setText("");
            refreshList(false);
        });
        LinearLayout.LayoutParams cbp = lp(dp(48), dp(48));
        cbp.leftMargin = dp(8);
        searchRow.addView(clearSearchBtn, cbp);
        content.addView(searchRow, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 16, 10, 16, 0));

        // 排序/筛选按钮 + 计数
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(10), dp(16), dp(2));
        sortFilterBtn = tv("", 14, accentText(), true);
        sortFilterBtn.setBackground(ripple(glass(18, dark ? 140 : 180)));
        sortFilterBtn.setPadding(dp(14), dp(12), dp(14), dp(12));
        sortFilterBtn.setMinHeight(dp(48));
        applyPress(sortFilterBtn);
        sortFilterBtn.setOnClickListener(v -> openSortFilterMenu());
        row.addView(sortFilterBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        statusBtn = tv("", 14, accentText(), true);
        statusBtn.setBackground(ripple(glass(18, dark ? 140 : 180)));
        statusBtn.setPadding(dp(14), dp(12), dp(14), dp(12));
        statusBtn.setMinHeight(dp(48));
        applyPress(statusBtn);
        statusBtn.setOnClickListener(v -> openStatusMenu());
        LinearLayout.LayoutParams stp = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.leftMargin = dp(8);
        row.addView(statusBtn, stp);
        countView = tv("", 13, dimColor(), false);
        countView.setGravity(Gravity.END);
        LinearLayout.LayoutParams cp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.weight = 1;
        row.addView(countView, cp);
        content.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 列表
        listScroll = new ScrollView(this);
        listScroll.setVerticalScrollBarEnabled(false);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(dp(16), dp(8), dp(16), dp(110));
        listScroll.addView(listBox, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams sp = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        sp.weight = 1;
        content.addView(listScroll, sp);

        // 底部双标签（浮动玻璃胶囊 + 滑动选中指示块）
        // 注意：tabBar 是 root 的直接子 View 且 elevation=10，弹层 overlay 必须用
        // 更高的 translationZ 才能盖住它（见 pushLayer），否则底栏浮在弹层之上。
        tabBar = new FrameLayout(this);
        // 指示块按 translationX 从左滑动，RTL 语言下也固定 LTR 防错位滑出
        tabBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        tabBar.setBackground(glass(30, dark ? 215 : 225));
        tabBar.setPadding(dp(6), dp(6), dp(6), dp(6));
        tabBar.setElevation(dp(10));
        tabIndicator = new View(this);
        tabIndicator.setBackground(solid(accent(), 24));
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(96), dp(48));
        ip.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        tabBar.addView(tabIndicator, ip);
        tabIndicator.setTranslationX(tab * dp(96));
        LinearLayout tabLabels = new LinearLayout(this);
        tabLabels.setOrientation(LinearLayout.HORIZONTAL);
        String[] names = {"物品", "账号"};
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            TextView t = tv(names[i], 16, dimColor(), true);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(dp(6), dp(11), dp(6), dp(11));
            t.setBackground(ripple(solid(Color.TRANSPARENT, 24)));
            t.setOnClickListener(v -> switchTab(idx));
            tabViews[i] = t;
            tabLabels.addView(t, lp(dp(96), dp(48)));
        }
        tabBar.addView(tabLabels, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams tbp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        tbp.bottomMargin = dp(16);
        root.addView(tabBar, tbp);

        // 安全区 + 键盘遮挡统一处理
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets sys = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                insetTop = sys.top; insetBottomNav = sys.bottom;
                insetLeft = sys.left; insetRight = sys.right;
                int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
                updateObstruction(Math.max(insetBottomNav, ime));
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
        // 首帧布局后停靠焦点：无弹层停 root（搜索框不自动聚焦）；
        // 有弹层（深色重建）只确保搜索框不持有焦点，不抢表单正在编辑的字段。
        root.post(() -> {
            if (layers.isEmpty()) {
                if (searchView != null && searchView.isFocused()) parkFocusOnRoot();
            } else if (searchView != null && searchView.isFocused()) {
                searchView.clearFocus();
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

    private void updateObstruction(int v) { bottomObstruction = v; }

    private void applyInsets() {
        if (content == null) return;
        content.setPadding(insetLeft, insetTop, insetRight, 0);
        FrameLayout.LayoutParams tbp = (FrameLayout.LayoutParams) tabBar.getLayoutParams();
        tbp.bottomMargin = Math.max(insetBottomNav, 0) + dp(14);
        tabBar.setLayoutParams(tbp);
        // 键盘弹起时一级列表底部留白，避免最后一张卡被键盘盖住
        listBox.setPadding(dp(16), dp(8), dp(16),
                dp(110) + Math.max(0, bottomObstruction - insetBottomNav));
        for (Layer l : layers) {
            l.overlay.setPadding(insetLeft, insetTop, insetRight,
                    Math.max(bottomObstruction, insetBottomNav));
        }
    }

    private void switchTab(int idx) {
        if (tab == idx) return;
        // 切页清焦点收键盘：搜索框两页共用一个控件，焦点残留会让打字串进另一页搜索
        clearFocusAndHideKeyboard();
        searchByTab[tab] = searchText;
        tab = idx;
        searchText = searchByTab[tab];
        suppressSearchWatcher = true;
        searchView.setText(searchText);
        suppressSearchWatcher = false;
        clearSearchBtn.setVisibility(searchText.isEmpty() ? View.GONE : View.VISIBLE);
        refreshAll(true);
    }

    private void refreshAll(boolean animate) {
        titleView.setText(tab == 0 ? "物品" : "账号");
        searchView.setHint(tab == 0 ? "搜索物品名称 / 分类" : "搜索 App / 账号");
        for (int i = 0; i < 2; i++) {
            tabViews[i].setTextColor(i == tab ? Color.WHITE : dimColor());
        }
        if (tabIndicator != null) {
            float target = tab * dp(96);
            if (animate && Math.abs(tabIndicator.getTranslationX() - target) > 1) {
                tabIndicator.animate().translationX(target).setDuration(260)
                        .setInterpolator(new DecelerateInterpolator()).start();
            } else if (!animate) {
                tabIndicator.animate().cancel();
                tabIndicator.setTranslationX(target);
            }
        }
        if (animate) {
            titleView.setAlpha(0f);
            titleView.animate().alpha(1f).setDuration(240).start();
            overviewBox.setAlpha(0f);
            overviewBox.setTranslationY(dp(10));
            overviewBox.animate().alpha(1f).translationY(0).setDuration(260)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
        sortFilterBtn.setText(tab == 0 ? "排序：" + SORT_NAMES[sortMode] + "  ▾"
                : "筛选：" + FILTER_NAMES[filterMode] + "  ▾");
        if (statusBtn != null) {
            statusBtn.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
            statusBtn.setText("状态：" + STATUS_NAMES[statusMode] + "  ▾");
        }
        refreshOverview();
        refreshList(animate);
    }

    private void refreshOverview() {
        for (ValueAnimator a : overviewAnimators) a.cancel();
        overviewAnimators.clear();
        overviewBox.removeAllViews();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackground(glass(28, dark ? 165 : 200));
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        card.setElevation(dp(2));
        boolean sameTab = overviewInit && prevOvTab == tab;
        if (tab == 0) {
            // 口径：总价值与全部日均只计在用物品；已退役单列件数，不计入。
            double total = 0, dailyTotal = 0;
            int activeCount = 0, retiredCount = 0;
            long today = todayEpochDay();
            for (Store.Item it : store.items) {
                if (it.retired) { retiredCount++; continue; }
                activeCount++;
                total += it.value;
                dailyTotal += it.daily(today);
            }
            View c1 = statCell(activeCount + " 件", "在用物品");
            View c2 = statCell(Logic.formatMoney(total), "在用总价值");
            View c3 = statCell(Logic.formatDaily(dailyTotal) + "/天", "在用日均合计");
            card.addView(c1, weighted()); card.addView(c2, weighted()); card.addView(c3, weighted());
            if (sameTab) {
                animateStat((TextView) ((LinearLayout) c1).getChildAt(0),
                        prevOvCount, activeCount, 2, " 件");
                animateStat((TextView) ((LinearLayout) c2).getChildAt(0),
                        prevOvTotal, total, 0, "");
                animateStat((TextView) ((LinearLayout) c3).getChildAt(0),
                        prevOvDaily, dailyTotal, 1, "/天");
            }
            prevOvCount = activeCount; prevOvTotal = total; prevOvDaily = dailyTotal;
        } else {
            // 口径：四种方式各显示「不同标识本身有几个」（跨账号汇总、规范化去重），
            // 不是绑了该方式的 App 数；同一号码绑多个 App 只计 1。
            java.util.List<java.util.List<String>[]> allIds = new java.util.ArrayList<>();
            for (Store.Account ac : store.accounts) allIds.add(ac.identifierLists);
            int[] per = Logic.distinctIdentifierCounts(allIds);
            View c1 = statCell(store.accounts.size() + " 个", "账号");
            card.addView(c1, weighted(0.65f));
            card.addView(statCell("QQ " + per[0] + " · 手机号 " + per[1],
                    "不同标识个数", 11), weighted(1.2f));
            card.addView(statCell("微信 " + per[2] + " · 邮箱 " + per[3],
                    "不同标识个数", 11), weighted(1.2f));
            if (sameTab) {
                animateStat((TextView) ((LinearLayout) c1).getChildAt(0),
                        prevOvCount, store.accounts.size(), 2, " 个");
            }
            prevOvCount = store.accounts.size();
        }
        prevOvTab = tab;
        overviewInit = true;
        overviewBox.addView(card, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 16, 8, 16, 0));
        if (tab == 0) {
            int rc = 0;
            for (Store.Item it : store.items) if (it.retired) rc++;
            if (rc > 0) {
                TextView note = tv("已退役 " + rc + " 件 · 日均冻结在退役日，不计入上面的总价值与日均",
                        12, dimColor(), false);
                note.setPadding(dp(20), dp(7), dp(20), 0);
                overviewBox.addView(note, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
        }
    }

    /** 概览数字滚动到新值（type 0=总价 1=日均 2=计数），300ms 减速，可打断。 */
    private void animateStat(final TextView v, final double from, final double to,
                             final int type, final String suffix) {
        if (Math.abs(from - to) < 0.0001) return;
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(300);
        va.setInterpolator(new DecelerateInterpolator());
        va.addUpdateListener(a -> {
            double cur = from + (to - from) * (Float) a.getAnimatedValue();
            if (type == 0) v.setText(Logic.formatMoney(cur));
            else if (type == 1) v.setText(Logic.formatDaily(cur) + suffix);
            else v.setText(Math.round(cur) + suffix);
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

    private View statCell(String value, String label) { return statCell(value, label, 13); }

    private View statCell(String value, String label, int minSp) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        TextView v = tv(value, 19, textColor(), true);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setAutoSizeTextTypeUniformWithConfiguration(minSp, 19, 1,
                TypedValue.COMPLEX_UNIT_SP);
        TextView l = tv(label, 12, dimColor(), false);
        c.addView(v);
        c.addView(l, lpM(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 3, 0, 0));
        return c;
    }

    // ---------- 列表 ----------
    private boolean listAnimate;

    private void refreshList(boolean animate) {
        int scrollY = listScroll.getScrollY();
        listAnimate = animate;
        listBox.removeAllViews();
        if (tab == 0) refreshItemList(); else refreshAccountList();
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
                        c.setScaleX(0.96f); c.setScaleY(0.96f);
                        c.animate().scaleX(1f).scaleY(1f).setDuration(300)
                                .setInterpolator(new DecelerateInterpolator()).start();
                        break;
                    }
                }
            });
        } else {
            listScroll.post(() -> listScroll.scrollTo(0, scrollY));
        }
    }

    /** 列表条目入场：逐条淡入上浮（前 10 条错峰，其余直接显示防长列表拖沓）。 */
    private void staggerIn(View card, int index) {
        if (!listAnimate || index >= 10) return;
        card.setAlpha(0f);
        card.setTranslationY(dp(18));
        card.animate().alpha(1f).translationY(0).setDuration(240)
                .setStartDelay(index * 28L)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    /** 删除收起：先把卡片高度动画收掉，再真正删数据；动画中切页也安全提交。 */
    private void deleteCardCollapse(String id, final Runnable commit) {
        View target = null;
        for (int i = 0; i < listBox.getChildCount(); i++) {
            if (id.equals(listBox.getChildAt(i).getTag())) { target = listBox.getChildAt(i); break; }
        }
        if (target == null || target.getHeight() == 0) { commit.run(); return; }
        final View card = target;
        card.setClickable(false);
        final int startH = card.getHeight();
        final LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) card.getLayoutParams();
        final int startMargin = lp.bottomMargin;
        ValueAnimator va = ValueAnimator.ofFloat(1f, 0f);
        va.setDuration(230);
        va.setInterpolator(new DecelerateInterpolator());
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
            if (q.isEmpty() || it.name.toLowerCase(Locale.ROOT).contains(q)
                    || it.category.toLowerCase(Locale.ROOT).contains(q)
                    || it.retireReason.contains(searchText)) out.add(it);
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

    private void refreshItemList() {
        List<Store.Item> list = visibleItems();
        countView.setText(list.size() + " / " + store.items.size() + " 件");
        if (list.isEmpty()) {
            listBox.addView(emptyView(store.items.isEmpty()
                    ? "还没有物品\n点右上角 ＋ 添加第一件，自动算平均每日价值"
                    : statusMode == 2 ? "还没有已退役的物品\n编辑物品时可把状态改为已退役"
                    : statusMode == 1 ? "没有在用物品\n切到「全部」看看已退役的"
                    : "没搜到匹配的物品\n换个关键词试试", store.items.isEmpty()));
            return;
        }
        long today = todayEpochDay();
        int index = 0;
        for (Store.Item it : list) {
            long held = it.heldDays(today);       // 退役冻结在退役日
            double daily = it.daily(today);
            LinearLayout card = cardRow();
            card.addView(itemThumb(it, 58), lp(dp(58), dp(58)));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView name = tv(it.name + (it.retired ? "  · 已退役" : ""), 17,
                    it.retired ? dimColor() : textColor(), true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(name, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            String sub = it.retired
                    ? Logic.dateLabel(it.retireYear, it.retireMonth, it.retireDay) + " 退役"
                            + (it.retireReason.isEmpty() ? "" : "（" + it.retireReason + "）")
                            + " · 共持有 " + held + " 天"
                    : Logic.dateLabel(it.year, it.month, it.day) + " 购买 · 已持有 " + held + " 天"
                            + (it.category.isEmpty() ? "" : " · " + it.category);
            TextView subV = tv(sub, 13, dimColor(), false);
            subV.setSingleLine(true);
            subV.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(subV, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 5, 0, 0));
            LinearLayout.LayoutParams mp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.weight = 1;
            mp.setMargins(dp(14), 0, dp(10), 0);
            card.addView(mid, mp);
            LinearLayout right = new LinearLayout(this);
            right.setOrientation(LinearLayout.VERTICAL);
            right.setGravity(Gravity.END);
            // 金额列完整显示：右对齐 + 自适应字号（长金额先缩字号不截断），
            // mid 列 weight=1 且子项 MATCH_PARENT 省略，名称让位不挤金额。
            TextView d = tv(Logic.formatDaily(daily) + "/天", 17,
                    it.retired ? dimColor() : accentText(), true);
            d.setSingleLine(true);
            d.setGravity(Gravity.END);
            d.setAutoSizeTextTypeUniformWithConfiguration(12, 17, 1,
                    TypedValue.COMPLEX_UNIT_SP);
            right.addView(d, lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView t = tv("共 " + Logic.formatMoney(it.value), 13, dimColor(), false);
            t.setSingleLine(true);
            t.setGravity(Gravity.END);
            t.setAutoSizeTextTypeUniformWithConfiguration(11, 13, 1,
                    TypedValue.COMPLEX_UNIT_SP);
            right.addView(t, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 5, 0, 0));
            LinearLayout.LayoutParams rlp = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.setMargins(dp(4), 0, 0, 0);
            card.addView(right, rlp);
            card.setTag(it.id);
            card.setOnClickListener(v -> openItemDetail(it));
            listBox.addView(card, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 12));
            staggerIn(card, index++);
        }
    }

    private List<Store.Account> visibleAccounts() {
        List<Store.Account> out = new ArrayList<>();
        String q = searchText.toLowerCase(Locale.ROOT);
        for (Store.Account ac : store.accounts) {
            if (filterMode > 0 && !ac.hasMethod(filterMode - 1)) continue;
            if (!Logic.accountMatches(ac.appName, ac.identifierLists, q)) continue;
            out.add(ac);
        }
        Collections.sort(out, Comparator.comparing(a -> a.appName.toLowerCase(Locale.ROOT)));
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
                if (tab == 1 && layers.isEmpty()) refreshList(false);
            });
        }
        List<Store.Account> list = visibleAccounts();
        countView.setText(list.size() + " / " + store.accounts.size() + " 个");
        if (list.isEmpty()) {
            listBox.addView(emptyView(store.accounts.isEmpty()
                    ? "还没有账号\n点右上角 ＋ 记录一个 App 的注册方式"
                    : "没有符合条件的账号\n换个关键词或筛选试试", store.accounts.isEmpty()));
            return;
        }
        int index = 0;
        for (Store.Account ac : list) {
            LinearLayout card = cardRow();
            card.addView(accountTile(ac, 58), lp(dp(58), dp(58)));
            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            TextView name = tv(ac.appName, 17, textColor(), true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(name, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            // 绑定方式小标签（每行最多 2 个，四方式全绑也不横向溢出被裁）
            LinearLayout tags = new LinearLayout(this);
            tags.setOrientation(LinearLayout.VERTICAL);
            LinearLayout tagRow = null;
            int tagInRow = 0;
            for (int i = 0; i < 4; i++) {
                if (!ac.hasMethod(i)) continue;
                if (tagRow == null || tagInRow >= 2) {
                    tagRow = new LinearLayout(this);
                    tagRow.setOrientation(LinearLayout.HORIZONTAL);
                    tags.addView(tagRow, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 0,
                            tags.getChildCount() > 0 ? 5 : 0, 0, 0));
                    tagInRow = 0;
                }
                tagInRow++;
                TextView tag = tv(Logic.METHOD_NAMES[i]
                        + (Logic.cleanIdentifiers(i, ac.identifierLists[i]).size() > 1
                                ? " ×" + Logic.cleanIdentifiers(i, ac.identifierLists[i]).size() : ""),
                        11, Color.WHITE, true);
                tag.setBackground(solid(tileColor(i), 9));
                tag.setPadding(dp(7), dp(3), dp(8), dp(3));
                tag.setCompoundDrawables(methodIcon(i, Color.WHITE, 12), null, null, null);
                tag.setCompoundDrawablePadding(dp(3));
                tagRow.addView(tag, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 6, 0));
            }
            mid.addView(tags, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 6, 0, 0));
            TextView subV = tv(Logic.identifierSummary(ac.identifierLists), 13, dimColor(), false);
            subV.setSingleLine(true);
            subV.setEllipsize(TextUtils.TruncateAt.END);
            mid.addView(subV, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 5, 0, 0));
            LinearLayout.LayoutParams mp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.weight = 1;
            mp.setMargins(dp(14), 0, dp(6), 0);
            card.addView(mid, mp);
            TextView chev = tv("›", 22, dimColor(), false);
            card.addView(chev, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            card.setTag(ac.id);
            card.setOnClickListener(v -> openAccountDetail(ac));
            listBox.addView(card, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 12));
            staggerIn(card, index++);
        }
    }

    private LinearLayout cardRow() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(ripple(glass(24, dark ? 150 : 190)));
        card.setPadding(dp(14), dp(14), dp(16), dp(14));
        card.setElevation(dp(2));
        applyPress(card);
        return card;
    }

    private View emptyView(String text, boolean showAdd) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(glass(28, dark ? 140 : 180));
        box.setPadding(dp(24), dp(40), dp(24), dp(40));
        ImageView illo = new ImageView(this);
        illo.setImageResource(tab == 0 ? R.drawable.empty_items : R.drawable.empty_accounts);
        illo.setAlpha(dark ? 0.85f : 1f);
        box.addView(illo, lp(dp(132), dp(99)));
        TextView t = tv(text, 15, dimColor(), false);
        t.setGravity(Gravity.CENTER);
        t.setLineSpacing(dp(4), 1f);
        box.addView(t, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 14, 0, 0));
        if (listAnimate) {
            box.setAlpha(0f);
            box.setTranslationY(dp(14));
            box.animate().alpha(1f).translationY(0).setDuration(260)
                    .setInterpolator(new DecelerateInterpolator()).start();
        }
        if (showAdd) {
            TextView btn = primaryBtn(tab == 0 ? "添加物品" : "添加账号");
            btn.setOnClickListener(v -> {
                if (tab == 0) openItemForm(null); else openAccountForm(null);
            });
            box.addView(btn, lpM(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 20, 0, 0));
        }
        LinearLayout.LayoutParams p = lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 24, 0, 0);
        box.setLayoutParams(p);
        return box;
    }

    private int tileColor(int i) {
        int[] c = {0xFF0277BD, 0xFF1B7A43, 0xFF067A46, 0xFFB25E00}; // 白字对比度 >=4.67
        return c[i % 4];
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
                sizeDp * 0.42f, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        int[] g = TILE_GRADIENTS[Logic.tileIndex(name, TILE_GRADIENTS.length)];
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, g);
        gd.setCornerRadius(dp(16));
        t.setBackground(gd);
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
        final EditText searchIn = input("搜索图标：支付宝 / 微信 / GitHub…",
                InputType.TYPE_CLASS_TEXT, 40);
        searchIn.setSingleLine(true);
        body.addView(searchIn, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView hint = tv(IconLib.isLoaded()
                ? "图标库 " + IconLib.count() + " 个，离线可用；点一个选用"
                : "图标库加载中…", 12, dimColor(), false);
        hint.setPadding(dp(4), dp(10), dp(4), dp(6));
        body.addView(hint);
        final LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        body.addView(grid, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final Layer[] holder = new Layer[1];
        TextView closeBtn = glassBtn("取消", dimColor());
        TextView doneBtn = primaryBtn("完成");
        CappedLayout panel = sheetSkeleton("选择图标", body,
                footerPair(closeBtn, doneBtn), holder);
        // 浏览型弹层不自动弹键盘遮网格；点搜索框再打字，关层恢复表单字段
        holder[0] = pushLayer(panel, true, null);
        closeBtn.setOnClickListener(v -> closeLayer(holder[0]));
        doneBtn.setOnClickListener(v -> closeLayer(holder[0]));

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
                TextView none = tv("没找到这个图标，换个名字试试", 14, dimColor(), false);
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
                    cell.setPadding(dp(2), dp(8), dp(2), dp(8));
                    if (i + j < results.size()) {
                        final IconMatch.Entry e = results.get(i + j);
                        cell.addView(new IconLib.TileView(this, e), lp(dp(52), dp(52)));
                        TextView label = tv(e.title, 11, dimColor(), false);
                        label.setSingleLine(true);
                        label.setEllipsize(TextUtils.TruncateAt.END);
                        label.setGravity(Gravity.CENTER);
                        cell.addView(label, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 5, 0, 0));
                        cell.setBackground(ripple(glass(18, dark ? 90 : 140)));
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
                hint.setText("图标库 " + IconLib.count() + " 个，离线可用；点一个选用");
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
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(16));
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
                    iv.animate().alpha(1f).setDuration(200).start();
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
    }

    private final List<Layer> layers = new ArrayList<>();

    /** 高度封顶容器：小屏/横屏/键盘弹起时内容滚动、底部按钮始终可达。 */
    private class CappedLayout extends LinearLayout {
        float maxFraction = 0.94f;
        CappedLayout() { super(MainActivity.this); setOrientation(VERTICAL); }
        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int avail = MeasureSpec.getSize(hSpec);
            int cap = (int) (avail * maxFraction);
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
            pp.gravity = Gravity.BOTTOM;
            pp.leftMargin = dp(10); pp.rightMargin = dp(10); pp.bottomMargin = dp(10);
        } else {
            pp.gravity = Gravity.CENTER;
            pp.leftMargin = dp(28); pp.rightMargin = dp(28);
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
        animateScrim(layer, 0, dark ? 150 : 110, 220);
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
                                    .setInterpolator(new DecelerateInterpolator()).start();
                        } else {
                            panel.setAlpha(0f);
                            panel.setScaleX(0.92f); panel.setScaleY(0.92f);
                            panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220)
                                    .setInterpolator(new DecelerateInterpolator()).start();
                        }
                    }
                });
        return layer;
    }

    private void attachFocusScroll(View v) {
        if (v instanceof DatePicker) return; // 不覆盖转轮内部焦点监听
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
                        int target = ((ScrollView) p).getScrollY() + (loc[1] - sloc[1]) - dp(70);
                        ((ScrollView) p).smoothScrollTo(0, Math.max(0, target));
                    }
                }, 280);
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
        layer.closing = true;
        openGuard.clear(); // 关层后立刻重开同一入口不被连点守卫误挡
        layers.remove(layer);
        closingLayers++;
        syncChromeVisibility();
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
        } else {
            parkFocusOnRoot();
        }
        animateScrim(layer, dark ? 150 : 110, 0, 200);
        Runnable finish = () -> {
            if (layer.finished) return;
            layer.finished = true;
            closingLayers = Math.max(0, closingLayers - 1);
            if (layer.scrimAnimator != null) layer.scrimAnimator.cancel();
            if (layer.overlay.getParent() != null) {
                ((ViewGroup) layer.overlay.getParent()).removeView(layer.overlay);
            }
            syncChromeVisibility();
            if (layer.onClose != null) layer.onClose.run();
        };
        if (layer.sheet) {
            layer.panel.animate().translationY(layer.panel.getHeight() + dp(30))
                    .setDuration(230).setInterpolator(new DecelerateInterpolator())
                    .withEndAction(finish).start();
        } else {
            layer.panel.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f)
                    .setDuration(180).withEndAction(finish).start();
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
        for (Runnable r : closes) r.run();
    }

    /** 弹层骨架：把手（可下滑关）+ 标题 + 可滚动内容 + 固定底部按钮区。 */
    private CappedLayout sheetSkeleton(String title, LinearLayout body, View footer, final Layer[] holder) {
        CappedLayout panel = new CappedLayout();
        panel.setBackground(glass(32, dark ? 235 : 242));
        panel.setElevation(dp(16));
        roundOutline(panel, 32);
        // 把手
        FrameLayout handleArea = new FrameLayout(this);
        View handle = new View(this);
        handle.setBackground(solid(dark ? 0x66FFFFFF : 0x33000000, 3));
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(dp(42), dp(5));
        hp.gravity = Gravity.CENTER;
        handleArea.addView(handle, hp);
        handleArea.setPadding(0, dp(10), 0, dp(4));
        panel.addView(handleArea, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView titleV = tv(title, 20, textColor(), true);
        titleV.setPadding(dp(22), dp(4), dp(22), dp(8));
        titleV.setSingleLine(true);
        titleV.setEllipsize(TextUtils.TruncateAt.END);
        panel.addView(titleV, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        body.setPadding(dp(22), dp(2), dp(22), dp(14));
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scp = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        scp.weight = 1;
        panel.addView(scroll, scp);
        if (footer != null) {
            footer.setPadding(dp(22), dp(8), dp(22), dp(18));
            panel.addView(footer, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        // 下滑关闭：只在把手+标题区拖动，避免和内容滚动打架
        View.OnTouchListener drag = new View.OnTouchListener() {
            float startY, startTrans;
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (holder[0] == null || holder[0].closing) return false;
                // 只有最顶层能被拖关
                if (layers.isEmpty() || layers.get(layers.size() - 1) != holder[0]) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        panel.animate().cancel(); // 打断入场动画，跟手不打架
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
                                    .setInterpolator(new DecelerateInterpolator()).start();
                        }
                        return true;
                }
                return false;
            }
        };
        handleArea.setOnTouchListener(drag);
        titleV.setOnTouchListener(drag);
        return panel;
    }

    private TextView primaryBtn(String text) {
        TextView b = tv(text, 16, Color.WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(ripple(solid(accent(), 24)));
        b.setPadding(dp(26), dp(14), dp(26), dp(14));
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        applyPress(b);
        return b;
    }

    private TextView glassBtn(String text, int color) {
        TextView b = tv(text, 16, color, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(ripple(glass(24, dark ? 120 : 170)));
        b.setPadding(dp(22), dp(14), dp(22), dp(14));
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        applyPress(b);
        return b;
    }

    private LinearLayout footerPair(TextView left, TextView right) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp1 = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp1.weight = 1;
        f.addView(left, lp1);
        LinearLayout.LayoutParams lp2 = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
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
        e.setTextSize(16);
        e.setTextColor(textColor());
        e.setHintTextColor(dimColor());
        e.setBackground(glass(18, dark ? 110 : 165));
        e.setPadding(dp(16), dp(13), dp(16), dp(13));
        e.setInputType(inputType);
        return e;
    }

    private TextView fieldLabel(String text) { return fieldLabel(text, 0); }

    private TextView fieldLabel(String text, int iconRes) {
        TextView t = tv(text, 13, dimColor(), true);
        t.setPadding(dp(4), dp(16), dp(4), dp(7));
        if (iconRes != 0) {
            Drawable d = getDrawable(iconRes).mutate();
            d.setTint(dimColor());
            d.setBounds(0, 0, dp(15), dp(15));
            t.setCompoundDrawables(d, null, null, null);
            t.setCompoundDrawablePadding(dp(5));
            t.setGravity(Gravity.CENTER_VERTICAL);
        }
        return t;
    }

    private View detailRow(String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(2), dp(11), dp(2), dp(11));
        TextView l = tv(label, 15, dimColor(), false);
        r.addView(l, lp(dp(96), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView v = tv(value, 16, textColor(), false);
        v.setTextIsSelectable(true);
        LinearLayout.LayoutParams vp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        vp.weight = 1;
        r.addView(v, vp);
        return r;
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
    private void openItemDetail(final Store.Item it) {
        if (guarded("itemDetail" + it.id)) return;
        long today = todayEpochDay();
        long held = it.heldDays(today);
        double daily = it.daily(today);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        if (!it.photo.isEmpty() && store.photoFile(it.photo).exists()) {
            ImageView iv = new ImageView(this);
            iv.setBackground(solid(dark ? 0xFF2C2C34 : 0xFFE8E8EE, 24));
            loadPhotoAsync(iv, it.photo, 900);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setClipToOutline(true);
            iv.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(24));
                }
            });
            body.addView(iv, lpM(ViewGroup.LayoutParams.MATCH_PARENT, dp(210), 0, 2, 0, 14));
        }
        LinearLayout hi = new LinearLayout(this);
        hi.setOrientation(LinearLayout.HORIZONTAL);
        hi.setBackground(glass(22, dark ? 120 : 175));
        hi.setPadding(dp(16), dp(14), dp(16), dp(14));
        hi.addView(statCell(Logic.formatDaily(daily) + "/天",
                it.retired ? "退役时平均每日价值" : "平均每日价值"), weighted());
        hi.addView(statCell(Logic.formatMoney(it.value), "总价值"), weighted());
        hi.addView(statCell(held + " 天", it.retired ? "共持有" : "已持有"), weighted());
        body.addView(hi, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(detailRow("购买时间", Logic.dateLabel(it.year, it.month, it.day)));
        body.addView(detailRow("状态", it.retired
                ? "已退役" + (it.retireReason.isEmpty() ? "" : "（" + it.retireReason + "）")
                : "在用"));
        if (it.retired) {
            body.addView(detailRow("退役时间",
                    Logic.dateLabel(it.retireYear, it.retireMonth, it.retireDay)));
        }
        if (!it.category.isEmpty()) body.addView(detailRow("分类", it.category));
        if (!it.note.isEmpty()) body.addView(detailRow("备注", it.note));

        TextView delBtn = glassBtn("删除", danger());
        TextView editBtn = primaryBtn("编辑");
        final Layer[] holder = new Layer[1];
        CappedLayout panel = sheetSkeleton(it.name, body, footerPair(delBtn, editBtn), holder);
        holder[0] = pushLayer(panel, true, null);
        editBtn.setOnClickListener(v -> openItemForm(it));
        delBtn.setOnClickListener(v -> confirmDelete("删除物品",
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
                        deletePhotoIfUnreferenced(it.photo);
                        refreshAll(false);
                        toast("已删除");
                    });
                }));
    }

    // 表单照片状态（一次只开一个物品表单）
    private String formOriginalPhoto = "";
    private String formPendingPhoto = "";
    private ImageView formPhotoPreview;
    private TextView formPhotoBtn;
    private boolean formSaved;
    private int formSession;
    private int formPickSeq;
    private boolean formOpen;
    private boolean formPickInProgress;

    private void openItemForm(final Store.Item editing) {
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

        // 照片区
        formPhotoPreview = new ImageView(this);
        formPhotoPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        formPhotoPreview.setClipToOutline(true);
        formPhotoPreview.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(22));
            }
        });
        body.addView(formPhotoPreview, lpM(ViewGroup.LayoutParams.MATCH_PARENT, dp(170), 0, 2, 0, 10));
        LinearLayout photoBtns = new LinearLayout(this);
        photoBtns.setOrientation(LinearLayout.HORIZONTAL);
        formPhotoBtn = glassBtn("选照片", accentText());
        TextView removePhotoBtn = glassBtn("删除照片", danger());
        photoBtns.addView(formPhotoBtn, weighted());
        LinearLayout.LayoutParams rp = weighted();
        rp.leftMargin = dp(12);
        photoBtns.addView(removePhotoBtn, rp);
        body.addView(photoBtns, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        updateFormPhotoPreview(draft.name);
        formPhotoBtn.setOnClickListener(v -> pickPhoto());
        formPhotoPreview.setOnClickListener(v -> pickPhoto());
        removePhotoBtn.setOnClickListener(v -> {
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

        body.addView(fieldLabel("购买日期 *", R.drawable.ic_field_calendar));
        final TextView dateBtn = glassBtn(Logic.dateLabel(ymd[0], ymd[1], ymd[2]) + "  ▾", textColor());
        dateBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        body.addView(dateBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dateBtn.setOnClickListener(v -> openDatePicker("购买日期", ymd, () ->
                dateBtn.setText(Logic.dateLabel(ymd[0], ymd[1], ymd[2]) + "  ▾")));

        body.addView(fieldLabel("分类（可选）", R.drawable.ic_field_tag));
        final EditText catIn = input("比如：数码、家居、交通", InputType.TYPE_CLASS_TEXT, 30);
        catIn.setSingleLine(true);
        if (!isNew) catIn.setText(draft.category);
        body.addView(catIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        body.addView(fieldLabel("备注（可选）", R.drawable.ic_field_note));
        final EditText noteIn = input("购买渠道、保修期等", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 500);
        noteIn.setMinLines(2);
        if (!isNew) noteIn.setText(draft.note);
        body.addView(noteIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 状态：在用 / 已退役（退役后日均冻结在退役日，不再继续摊薄）
        body.addView(fieldLabel("状态"));
        final boolean[] retiredSel = {!isNew && draft.retired};
        final String[] reasonSel = {draft.retireReason == null ? "" : draft.retireReason};
        Calendar rnow = Calendar.getInstance();
        final int[] rymd = (!isNew && draft.retired)
                ? new int[]{draft.retireYear, draft.retireMonth, draft.retireDay}
                : new int[]{rnow.get(Calendar.YEAR), rnow.get(Calendar.MONTH) + 1,
                        rnow.get(Calendar.DAY_OF_MONTH)};
        LinearLayout statusChips = new LinearLayout(this);
        statusChips.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] statusViews = new TextView[2];
        String[] statusLabels = {"在用", "已退役"};
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            TextView chip = tv(statusLabels[i], 15, dimColor(), true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(6), dp(12), dp(6), dp(12));
            chip.setMinHeight(dp(48));
            LinearLayout.LayoutParams chp = weighted();
            if (i > 0) chp.leftMargin = dp(8);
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
            chip.setPadding(dp(4), dp(12), dp(4), dp(12));
            chip.setMinHeight(dp(48));
            chip.setSingleLine(true);
            LinearLayout.LayoutParams chp = weighted();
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
        retireBox.addView(fieldLabel("退役日期 *", R.drawable.ic_field_calendar));
        final TextView retireDateBtn = glassBtn(
                Logic.dateLabel(rymd[0], rymd[1], rymd[2]) + "  ▾", textColor());
        retireDateBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        retireDateBtn.setOnClickListener(v -> openDatePicker("退役日期", rymd, () ->
                retireDateBtn.setText(Logic.dateLabel(rymd[0], rymd[1], rymd[2]) + "  ▾")));
        retireBox.addView(retireDateBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView retireHint = tv("退役后平均每日价值冻结在退役日，不再继续摊薄；"
                + "概览总价值与日均只计在用物品。", 12, dimColor(), false);
        retireHint.setPadding(dp(4), dp(8), dp(4), 0);
        retireBox.addView(retireHint);
        retireBox.setVisibility(retiredSel[0] ? View.VISIBLE : View.GONE);
        body.addView(retireBox, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        styleChoiceChips(statusViews, statusLabels, retiredSel[0] ? "已退役" : "在用");
        styleChoiceChips(reasonViews, Logic.RETIRE_REASONS, reasonSel[0]);
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            statusViews[i].setOnClickListener(v -> {
                retiredSel[0] = idx == 1;
                if (retiredSel[0] && reasonSel[0].isEmpty()) {
                    reasonSel[0] = "其他"; // 默认原因，不留空
                    styleChoiceChips(reasonViews, Logic.RETIRE_REASONS, reasonSel[0]);
                }
                styleChoiceChips(statusViews, statusLabels, retiredSel[0] ? "已退役" : "在用");
                animateRowVisibility(retireBox, retiredSel[0]);
            });
        }

        TextView cancelBtn = glassBtn("取消", dimColor());
        final TextView saveBtn = primaryBtn(isNew ? "添加" : "保存");
        final Layer[] holder = new Layer[1];
        CappedLayout panel = sheetSkeleton(isNew ? "添加物品" : "编辑物品", body,
                footerPair(cancelBtn, saveBtn), holder);
        holder[0] = pushLayer(panel, true, () -> {
            formOpen = false;
            // 未保存就关层：清掉临时选的照片，不留垃圾文件
            if (!formSaved && !formPendingPhoto.isEmpty()
                    && !formPendingPhoto.equals(formOriginalPhoto)) {
                evictPhoto(formPendingPhoto);
                store.photoFile(formPendingPhoto).delete();
            }
        }, true);
        cancelBtn.setOnClickListener(v -> closeLayer(holder[0]));
        saveBtn.setOnClickListener(v -> {
            if (saving) return; // 连点不重复建条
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
            saving = true;
            saveBtn.setEnabled(false);
            // 全字段快照：保存失败完整回滚，不把未落盘的值留在内存里
            String oName = draft.name, oCat = draft.category, oNote = draft.note;
            double oValue = draft.value;
            int oY = draft.year, oM = draft.month, oD = draft.day;
            boolean oRetired = draft.retired;
            int oRY = draft.retireYear, oRM = draft.retireMonth, oRD = draft.retireDay;
            String oReason = draft.retireReason;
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
            if (isNew) highlightId = draft.id;
            // 新条目被当前搜索/状态筛选藏住时清掉筛选让它可见，不让用户以为没加上
            boolean hiddenNew = isNew && !visibleItems().contains(draft);
            if (hiddenNew) {
                searchText = ""; searchByTab[tab] = ""; statusMode = 0;
                suppressSearchWatcher = true;
                searchView.setText("");
                suppressSearchWatcher = false;
                clearSearchBtn.setVisibility(View.GONE);
            }
            refreshAll(isNew);
            toast(hiddenNew ? "已添加（已清除搜索/筛选以便显示）"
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
        if (!formPendingPhoto.isEmpty() && store.photoFile(formPendingPhoto).exists()) {
            formPhotoPreview.setBackground(solid(dark ? 0xFF2C2C34 : 0xFFE8E8EE, 22));
            loadPhotoAsync(formPhotoPreview, formPendingPhoto, 900);
            if (formPhotoBtn != null) formPhotoBtn.setText("换照片");
            return;
        }
        formPhotoPreview.setTag(null);
        formPhotoPreview.setImageBitmap(null);
        int[] g = TILE_GRADIENTS[Logic.tileIndex(nameForTile, TILE_GRADIENTS.length)];
        GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, g);
        gd.setCornerRadius(dp(22));
        formPhotoPreview.setBackground(gd);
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
        // 头部：品牌图标 + App 名（图标库未加载完先首字母，加载完重开详情即换）
        if (!IconLib.isLoaded()) {
            IconLib.ensureLoaded(this, () -> {
                if (tab == 1 && layers.isEmpty()) refreshList(false);
            });
        }
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(2), dp(6), dp(2), dp(12));
        head.addView(accountTile(ac, 64), lp(dp(64), dp(64)));
        TextView headName = tv(ac.appName, 22, textColor(), true);
        headName.setSingleLine(true);
        headName.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams hnp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        hnp.weight = 1;
        hnp.setMargins(dp(16), 0, 0, 0);
        head.addView(headName, hnp);
        body.addView(head);
        for (int i = 0; i < 4; i++) {
            java.util.List<String> ids = Logic.cleanIdentifiers(i, ac.identifierLists[i]);
            for (int j = 0; j < ids.size(); j++) {
                final int idx = i;
                final String idValue = ids.get(j);
                LinearLayout r = new LinearLayout(this);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                r.setPadding(dp(2), dp(11), dp(2), dp(11));
                if (j == 0) {
                    TextView tag = tv(Logic.METHOD_NAMES[i], 12, Color.WHITE, true);
                    tag.setBackground(solid(tileColor(i), 9));
                    tag.setPadding(dp(8), dp(4), dp(9), dp(4));
                    tag.setGravity(Gravity.CENTER);
                    tag.setSingleLine(true);
                    tag.setMinWidth(dp(76));
                    tag.setCompoundDrawables(methodIcon(i, Color.WHITE, 13), null, null, null);
                    tag.setCompoundDrawablePadding(dp(4));
                    r.addView(tag, lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                } else {
                    // 同方式后续条目：留空位对齐，不重复标签
                    View spacer = new View(this);
                    spacer.setMinimumWidth(dp(76));
                    r.addView(spacer, lp(dp(76), dp(1)));
                }
                // 标识不开放长按复制：复制走右侧按钮（敏感标记+60 秒自动清）
                TextView v = tv(idValue, 16, textColor(), false);
                LinearLayout.LayoutParams vp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
                vp.weight = 1;
                vp.setMargins(dp(12), 0, dp(8), 0);
                r.addView(v, vp);
                TextView copy = tv("复制", 14, accentText(), true);
                copy.setBackground(ripple(glass(14, dark ? 110 : 165)));
                copy.setPadding(dp(14), dp(11), dp(14), dp(11));
                copy.setOnClickListener(x -> copyText(Logic.METHOD_NAMES[idx] + "账号", idValue));
                r.addView(copy, lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                body.addView(r);
            }
        }
        // 密码行：默认掩码，眼睛切换，复制（plain 提升到方法级，关层时清掉）
        final String[] plain = {null};
        if (!ac.passwordEnc.isEmpty()) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(2), dp(11), dp(2), dp(11));
            TextView l = tv("密码", 15, dimColor(), false);
            r.addView(l, lp(dp(64), ViewGroup.LayoutParams.WRAP_CONTENT));
            final TextView v = tv("••••••••", 16, textColor(), false);
            LinearLayout.LayoutParams vp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
            vp.weight = 1;
            vp.setMargins(dp(12), 0, dp(8), 0);
            r.addView(v, vp);
            final boolean[] shown = {false};
            TextView eye = tv("显示", 14, accentText(), true);
            eye.setBackground(ripple(glass(14, dark ? 110 : 165)));
            eye.setPadding(dp(14), dp(11), dp(14), dp(11));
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
                v.animate().alpha(1f).setDuration(180).start();
            });
            r.addView(eye, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView copy = tv("复制", 14, accentText(), true);
            copy.setBackground(ripple(glass(14, dark ? 110 : 165)));
            copy.setPadding(dp(14), dp(11), dp(14), dp(11));
            LinearLayout.LayoutParams cp2 = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            cp2.leftMargin = dp(8);
            copy.setOnClickListener(x -> {
                try {
                    String p = plain[0] != null ? plain[0] : Store.decryptPassword(ac.passwordEnc);
                    plain[0] = p;
                    copyPassword(p);
                } catch (Exception e) {
                    showInfoDialog("密码解密失败",
                            "这条密码解不开了（可能是系统密钥被清除）。点「编辑」重新设置密码即可。");
                }
            });
            r.addView(copy, cp2);
            body.addView(r);
        } else {
            body.addView(detailRow("密码", "未记录"));
        }
        if (!ac.website.isEmpty()) {
            View webRow = detailRow("网址", ac.website);
            webRow.setOnClickListener(v -> openWebsite(ac.website));
            body.addView(webRow);
        }
        if (!ac.note.isEmpty()) body.addView(detailRow("备注", ac.note));
        TextView hint = tv("密码经系统密钥加密后只存本机；重要账号仍建议另用专业密码管理器。",
                12, dimColor(), false);
        hint.setPadding(dp(2), dp(14), dp(2), dp(2));
        body.addView(hint);

        TextView delBtn = glassBtn("删除", danger());
        TextView editBtn = primaryBtn("编辑");
        final Layer[] holder = new Layer[1];
        CappedLayout panel = sheetSkeleton(ac.appName, body, footerPair(delBtn, editBtn), holder);
        holder[0] = pushLayer(panel, true, () -> plain[0] = null);
        editBtn.setOnClickListener(v -> openAccountForm(ac));
        delBtn.setOnClickListener(v -> confirmDelete("删除账号",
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
                        toast("已删除");
                    });
                }));
    }

    private void openAccountForm(final Store.Account editing) {
        if (guarded("accountForm" + (editing == null ? "new" : editing.id))) return;
        final boolean isNew = editing == null;
        final Store.Account draft = isNew ? new Store.Account() : editing;
        final boolean[] selected = new boolean[4];
        for (int i = 0; i < 4; i++) selected[i] = draft.hasMethod(i);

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
        body.addView(fieldLabel("App 名称 *"));
        final EditText nameIn = input("比如：支付宝、微信、淘宝、B站", InputType.TYPE_CLASS_TEXT, 60);
        nameIn.setSingleLine(true);
        if (!isNew) nameIn.setText(draft.appName);
        body.addView(nameIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 图标预览行：输入名称自动匹配品牌图标，可手动选/恢复自动
        final String[] chosenIcon = {draft.icon == null ? "" : draft.icon};
        final boolean[] iconManual = {!chosenIcon[0].isEmpty()};
        body.addView(fieldLabel("App 图标"));
        LinearLayout iconRow = new LinearLayout(this);
        iconRow.setOrientation(LinearLayout.HORIZONTAL);
        iconRow.setGravity(Gravity.CENTER_VERTICAL);
        final FrameLayout iconPreview = new FrameLayout(this);
        iconRow.addView(iconPreview, lp(dp(58), dp(58)));
        final TextView iconState = tv("", 13, dimColor(), false);
        LinearLayout.LayoutParams isp = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        isp.weight = 1;
        isp.setMargins(dp(14), 0, dp(10), 0);
        iconRow.addView(iconState, isp);
        TextView pickBtn = tv("选择图标", 14, accentText(), true);
        pickBtn.setBackground(ripple(glass(16, dark ? 110 : 165)));
        pickBtn.setPadding(dp(16), dp(12), dp(16), dp(12));
        pickBtn.setMinHeight(dp(48));
        pickBtn.setGravity(Gravity.CENTER);
        applyPress(pickBtn);
        iconRow.addView(pickBtn, lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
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
                iconPreview.addView(letterTile(name.isEmpty() ? "?" : name, 58),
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

        body.addView(fieldLabel("注册方式（可多选，至少一种）*"));
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        final TextView[] chipViews = new TextView[4];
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
            TextView chip = tv(Logic.METHOD_NAMES[i], 15, dimColor(), true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(6), dp(12), dp(6), dp(12));
            chip.setMinHeight(dp(48));
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.END);
            chip.setCompoundDrawablePadding(dp(4));
            LinearLayout.LayoutParams chp = weighted();
            if (i > 0) chp.leftMargin = dp(8);
            chips.addView(chip, chp);
            chipViews[i] = chip;
            applyPress(chip);
            chip.setOnClickListener(v -> {
                chip.setScaleX(0.94f); chip.setScaleY(0.94f);
                chip.animate().scaleX(1f).scaleY(1f).setDuration(180)
                        .setInterpolator(new DecelerateInterpolator()).start();
                selected[idx] = !selected[idx];
                if (!selected[idx]) {
                    // 焦点若在将被清掉的行里先清掉收键盘，免得焦点串回搜索框
                    View cur = getCurrentFocus();
                    if (cur != null && idRows[idx] != null
                            && isDescendantOf(cur, idRows[idx])) {
                        clearFocusAndHideKeyboard();
                    }
                    // 取消勾选清全部标识不残留，只留一行空的
                    idListBoxes[idx].removeAllViews();
                    idInputs[idx].clear();
                    addIdentifierRow(idListBoxes[idx], idInputs[idx], idx, "", false,
                            () -> { if (quickRefreshers[idx] != null) quickRefreshers[idx].run(); });
                    if (quickRefreshers[idx] != null) quickRefreshers[idx].run();
                }
                styleMethodChips(chipViews, selected);
                animateRowVisibility(idRows[idx], selected[idx]);
                if (selected[idx] && !idInputs[idx].isEmpty()) {
                    focusAndShowKeyboard(idInputs[idx].get(0));
                }
            });
        }
        body.addView(chips, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        for (int i = 0; i < 4; i++) {
            final int idx = i;
            LinearLayout rowBox = new LinearLayout(this);
            rowBox.setOrientation(LinearLayout.VERTICAL);
            rowBox.addView(fieldLabel(Logic.METHOD_NAMES[i] + "账号 *（可添加多个）"));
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
                TextView quickLabel = tv("已添加过的" + Logic.METHOD_NAMES[idx]
                        + "，点一下填入", 12, dimColor(), false);
                quickLabel.setPadding(dp(4), dp(10), dp(4), dp(6));
                rowBox.addView(quickLabel);
                HorizontalScrollView quickScroll = new HorizontalScrollView(this);
                quickScroll.setHorizontalScrollBarEnabled(false);
                LinearLayout quickRow = new LinearLayout(this);
                quickRow.setOrientation(LinearLayout.HORIZONTAL);
                final java.util.List<TextView> quickChips = new ArrayList<>();
                for (String qv : quickValues) {
                    final String value = qv;
                    TextView qc = tv(value, 14, accentText(), true);
                    qc.setGravity(Gravity.CENTER);
                    qc.setSingleLine(true);
                    qc.setEllipsize(TextUtils.TruncateAt.END);
                    qc.setMaxWidth(dp(230));
                    qc.setMinHeight(dp(48));
                    qc.setPadding(dp(16), dp(12), dp(16), dp(12));
                    qc.setBackground(ripple(glass(18, dark ? 110 : 165)));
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
                    LinearLayout.LayoutParams qcp = lp(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (!quickChips.isEmpty()) qcp.leftMargin = dp(8);
                    quickRow.addView(qc, qcp);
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
                        qc.setTextColor(already ? dimColor() : accentText());
                        qc.setAlpha(already ? 0.45f : 1f);
                        qc.setContentDescription((already ? "已填入 " : "填入已添加过的"
                                + Logic.METHOD_NAMES[idx] + " ") + quickValues.get(k));
                    }
                };
                quickRefreshers[idx].run();
            }
            TextView addBtn = tv("＋ 添加" + Logic.METHOD_NAMES[i], 14, accentText(), true);
            addBtn.setBackground(ripple(glass(16, dark ? 110 : 165)));
            addBtn.setPadding(dp(16), dp(12), dp(16), dp(12));
            addBtn.setMinHeight(dp(48));
            addBtn.setGravity(Gravity.CENTER);
            applyPress(addBtn);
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
            LinearLayout.LayoutParams abp = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            abp.topMargin = dp(8);
            rowBox.addView(addBtn, abp);
            rowBox.setVisibility(selected[i] ? View.VISIBLE : View.GONE);
            body.addView(rowBox, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            idRows[i] = rowBox;
        }
        styleMethodChips(chipViews, selected);

        body.addView(fieldLabel("密码（可选，加密存本机）", R.drawable.ic_field_lock));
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
        TextView eye = tv("显示", 14, accentText(), true);
        eye.setBackground(ripple(glass(16, dark ? 110 : 165)));
        eye.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams eyp = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        eyp.leftMargin = dp(10);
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
        body.addView(pwRow, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (decryptFailed) {
            TextView warn = tv("⚠ 这条旧密码解密失败，保存时将用上面新填的密码覆盖；留空则清除密码记录。",
                    13, danger(), false);
            warn.setPadding(dp(4), dp(8), dp(4), dp(0));
            body.addView(warn);
        }

        body.addView(fieldLabel("网址（可选）", R.drawable.ic_field_globe));
        final EditText webIn = input("比如：example.com",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, 200);
        webIn.setSingleLine(true);
        if (!isNew) webIn.setText(draft.website);
        body.addView(webIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        body.addView(fieldLabel("备注（可选）", R.drawable.ic_field_note));
        final EditText noteIn = input("注册时间、绑定信息等",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 500);
        noteIn.setMinLines(2);
        if (!isNew) noteIn.setText(draft.note);
        body.addView(noteIn, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView cancelBtn = glassBtn("取消", dimColor());
        final TextView saveBtn = primaryBtn(isNew ? "添加" : "保存");
        final Layer[] holder = new Layer[1];
        CappedLayout panel = sheetSkeleton(isNew ? "添加账号" : "编辑账号", body,
                footerPair(cancelBtn, saveBtn), holder);
        holder[0] = pushLayer(panel, true, () -> pwIn.setText(""), true);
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
            closeAllLayers();
            if (isNew) highlightId = draft.id;
            boolean hiddenNew = isNew && !visibleAccounts().contains(draft);
            if (hiddenNew) {
                searchText = ""; searchByTab[tab] = ""; filterMode = 0;
                suppressSearchWatcher = true;
                searchView.setText("");
                suppressSearchWatcher = false;
                clearSearchBtn.setVisibility(View.GONE);
            }
            refreshAll(isNew);
            toast(hiddenNew ? "已添加（已清除搜索/筛选以便显示）"
                    : isNew ? "已添加" : "已保存");
            if (fromDetail) { openGuard.remove("accountDetail" + draft.id); openAccountDetail(draft); }
        };

        saveBtn.setOnClickListener(v -> {
            if (saving) return;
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
        final TextView del = tv("✕", 16, dimColor(), true);
        del.setGravity(Gravity.CENTER);
        del.setMinWidth(dp(48));
        del.setMinHeight(dp(48));
        del.setBackground(ripple(glass(16, dark ? 110 : 165)));
        applyPress(del);
        LinearLayout.LayoutParams dp2 = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dp2.leftMargin = dp(8);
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
            row.postDelayed(() -> listBox.removeView(row), 220);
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

    /** 单选 chips 样式（状态/退役原因共用）。 */
    private void styleChoiceChips(TextView[] chips, String[] labels, String selectedLabel) {
        for (int i = 0; i < chips.length; i++) {
            boolean sel = labels[i].equals(selectedLabel);
            chips[i].setTextColor(sel ? Color.WHITE : dimColor());
            chips[i].setBackground(ripple(sel ? solid(accent(), 18)
                    : glass(18, dark ? 110 : 165)));
            chips[i].setText((sel ? "✓ " : "") + labels[i]);
        }
    }

    private void styleMethodChips(TextView[] chips, boolean[] selected) {
        for (int i = 0; i < 4; i++) {
            if (selected[i]) {
                chips[i].setTextColor(Color.WHITE);
                chips[i].setBackground(ripple(solid(tileColor(i), 18)));
                chips[i].setText("✓ " + Logic.METHOD_NAMES[i]);
                chips[i].setCompoundDrawables(methodIcon(i, Color.WHITE, 15), null, null, null);
            } else {
                chips[i].setTextColor(dimColor());
                chips[i].setBackground(ripple(glass(18, dark ? 110 : 165)));
                chips[i].setText(Logic.METHOD_NAMES[i]);
                chips[i].setCompoundDrawables(methodIcon(i, dimColor(), 15), null, null, null);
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
            va.setDuration(230);
            va.setInterpolator(new DecelerateInterpolator());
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
            row.animate().alpha(1f).setDuration(200).start();
        } else {
            final int startH = row.getHeight();
            if (startH == 0) { row.setVisibility(View.GONE); return; }
            final LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) row.getLayoutParams();
            ValueAnimator va = ValueAnimator.ofInt(startH, 0);
            va.setDuration(200);
            va.setInterpolator(new DecelerateInterpolator());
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
            row.animate().alpha(0f).setDuration(160).start();
        }
    }

    // ---------- 三级窗口：日期 / 删除确认 / 菜单 / 提醒 ----------
    private void openDatePicker(final String title, final int[] ymd, final Runnable onPicked) {
        if (guarded("datePicker")) return;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        final DatePicker picker = new DatePicker(this);
        picker.setCalendarViewShown(false);
        picker.setSpinnersShown(true);
        Calendar max = Calendar.getInstance();
        picker.setMaxDate(max.getTimeInMillis());
        Calendar min = Calendar.getInstance();
        min.set(1970, 0, 1);
        picker.setMinDate(min.getTimeInMillis());
        picker.init(ymd[0], ymd[1] - 1, ymd[2], null);
        body.addView(picker, lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView cancelBtn = glassBtn("取消", dimColor());
        TextView okBtn = primaryBtn("确定");
        final Layer[] holder = new Layer[1];
        CappedLayout panel = sheetSkeleton(title, body, footerPair(cancelBtn, okBtn), holder);
        holder[0] = pushLayer(panel, true, null);
        cancelBtn.setOnClickListener(v -> closeLayer(holder[0]));
        okBtn.setOnClickListener(v -> {
            int y = picker.getYear(), m = picker.getMonth() + 1, d = picker.getDayOfMonth();
            if (Logic.epochDay(y, m, d) > todayEpochDay()) {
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
        panel.setBackground(glass(28, dark ? 240 : 245));
        panel.setElevation(dp(18));
        roundOutline(panel, 28);
        panel.setPadding(dp(24), dp(22), dp(24), dp(20));
        TextView t = tv(title, 19, textColor(), true);
        panel.addView(t);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        TextView m = tv(msg, 15, dimColor(), false);
        m.setLineSpacing(dp(3), 1f);
        scroll.addView(m, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scp = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0);
        scp.weight = 1;
        scp.topMargin = dp(10);
        panel.addView(scroll, scp);
        TextView cancelBtn = glassBtn(cancelText, dimColor());
        TextView okBtn = destructive ? glassBtn(okText, danger()) : primaryBtn(okText);
        LinearLayout footer = footerPair(cancelBtn, okBtn);
        footer.setPadding(0, dp(18), 0, 0);
        panel.addView(footer, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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

    /** 单选菜单（三级）：排序/筛选/状态共用，当前项高亮+对勾。 */
    private void showChoiceMenu(String title, String[] options, int current,
                                final java.util.function.IntConsumer onPick) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        final Layer[] holder = new Layer[1];
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(16), dp(15), dp(16), dp(15));
            r.setMinimumHeight(dp(52));
            r.setBackground(ripple(surface(18, idx == current
                    ? (dark ? 0xFF1D2A3D : 0xFFE3EEFD) : (dark ? 0xFF26262E : 0xFFF5F5F7))));
            TextView name = tv(options[i], 16, idx == current ? accentText() : textColor(),
                    idx == current);
            r.addView(name, weighted());
            if (idx == current) r.addView(tv("✓", 17, accentText(), true),
                    lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            applyPress(r);
            r.setOnClickListener(v -> {
                closeLayer(holder[0]);
                onPick.accept(idx);
            });
            body.addView(r, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 10));
        }
        TextView cancelBtn = glassBtn("取消", dimColor());
        CappedLayout panel = sheetSkeleton(title, body, cancelBtn, holder);
        holder[0] = pushLayer(panel, true, null);
        cancelBtn.setOnClickListener(v -> closeLayer(holder[0]));
    }

    private void openSortFilterMenu() {
        if (guarded("sortFilterMenu")) return;
        final boolean isSort = tab == 0;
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

    // ---------- 备份导出/导入（入口：右上角「备份」；底栏不加页签） ----------
    // 导出必须口令加密（PBKDF2 + AES-GCM），不提供明文导出；
    // 备份含物品+账号+照片，导入覆盖前确认，密码导入时重新用本机密钥加密。
    private void openBackupMenu() {
        if (guarded("backupMenu")) return;
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        TextView info = tv("备份包含全部物品、账号（含密码）和照片，导出文件用你设置的"
                + "备份密码加密（PBKDF2 + AES-GCM），没有明文导出。导入会覆盖当前全部数据，"
                + "覆盖前会先让你确认。", 14, dimColor(), false);
        info.setLineSpacing(dp(3), 1f);
        body.addView(info, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 2, 2, 2, 16));
        TextView exportBtn = primaryBtn("导出加密备份");
        exportBtn.setOnClickListener(v -> startExport());
        body.addView(exportBtn, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 12));
        TextView importBtn = glassBtn("导入备份", accentText());
        importBtn.setOnClickListener(v -> startImport());
        body.addView(importBtn, lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView cancelBtn = glassBtn("取消", dimColor());
        final Layer[] holder = new Layer[1];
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
        TextView info = tv(hint, 14, dimColor(), false);
        info.setLineSpacing(dp(3), 1f);
        body.addView(info, lpM(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, 2, 2, 2, 12));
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
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 10, 0, 0));
        }
        TextView cancelBtn = glassBtn("取消", dimColor());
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
                pass -> {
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
                        snapItems.add(c);
                    }
                    final List<Store.Account> snapAccounts = new ArrayList<>();
                    for (Store.Account ac : store.accounts) {
                        Store.Account c = new Store.Account();
                        c.id = ac.id; c.appName = ac.appName;
                        c.identifierLists = ac.copyIdentifierLists();
                        c.passwordEnc = ac.passwordEnc; c.website = ac.website;
                        c.note = ac.note; c.createdAt = ac.createdAt;
                        c.icon = ac.icon;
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
                        String json = store.exportBackupJson(snapItems, snapAccounts, plains, photos);
                        String enc = Logic.encryptBackup(json, pass);
                        JSONObject wrap = new JSONObject();
                        wrap.put("app", "简账");
                        wrap.put("format", "jianzhang-backup-encrypted");
                        wrap.put("version", 2);
                        wrap.put("iterations", Logic.BACKUP_ITERATIONS);
                        wrap.put("data", enc);
                        pendingExportText = wrap.toString();
                        final int missing = missingPhotos;
                        runOnUiThread(() -> {
                            if (missing > 0) toast("有 " + missing + " 张照片文件缺失，未包含在备份中");
                            launchCreateDocument();
                        });
                    } catch (OutOfMemoryError oom) {
                        runOnUiThread(() -> showInfoDialog("导出失败",
                                "照片太多内存不够生成备份，没有导出任何文件。删减照片后重试。"));
                    } catch (Exception e) {
                        runOnUiThread(() -> showInfoDialog("导出失败",
                                "生成备份时出错（可能是某条密码解密失败），没有导出任何文件。"));
                    } finally {
                        java.util.Arrays.fill(pass, '\0');
                        for (int i = 0; i < plains.size(); i++) plains.set(i, null);
                        plains.clear();
                    }
                    }).start();
                });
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
                JSONObject wrap = new JSONObject(text);
                if (!"jianzhang-backup-encrypted".equals(wrap.optString("format", ""))) {
                    runOnUiThread(() -> showInfoDialog("导入失败",
                            "这不是简账的加密备份文件，没有改动任何现有数据。"));
                    return;
                }
                final String enc = wrap.getString("data");
                final int iterations = Math.max(10000, Math.min(1200000,
                        wrap.optInt("iterations", Logic.BACKUP_ITERATIONS_LEGACY)));
                runOnUiThread(() -> promptPassphrase("输入备份密码",
                        "输入导出时设置的备份密码。密码错误不会损坏现有数据。",
                        "解密导入", false, 6,
                        pass -> decryptAndConfirmImport(enc, pass, iterations)));
            } catch (OutOfMemoryError oom) {
                runOnUiThread(() -> showInfoDialog("导入失败",
                        "备份文件太大内存不够读入，没有改动任何现有数据。"));
            } catch (Exception e) {
                runOnUiThread(() -> showInfoDialog("导入失败",
                        "读不了这个文件（可能太大或已损坏），没有改动任何现有数据。"));
            }
        }).start();
    }

    private void decryptAndConfirmImport(final String enc, final char[] pass,
                                         final int iterations) {
        new Thread(() -> {
            try {
                String json = Logic.decryptBackup(enc, pass, iterations);
                final Store.BackupData data = Store.parseBackupJson(json);
                runOnUiThread(() -> {
                    String msg = "备份里有 " + data.items.size() + " 件物品、"
                            + data.accounts.size() + " 个账号、" + data.photos.size() + " 张照片"
                            + (data.skipped > 0 ? "（另有 " + data.skipped + " 条不合法记录将被跳过）" : "")
                            + "。\n\n导入将覆盖当前全部数据（"
                            + store.items.size() + " 件物品、" + store.accounts.size()
                            + " 个账号），此操作不可撤销。确定导入？";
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
        progress.setPadding(dp(28), dp(30), dp(28), dp(30));
        progress.setBackground(glass(28, dark ? 235 : 242));
        progress.setElevation(dp(16));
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
                runOnUiThread(() -> {
                    List<Store.Item> oldItems = new ArrayList<>(store.items);
                    List<Store.Account> oldAccounts = new ArrayList<>(store.accounts);
                    java.util.Set<String> oldPhotos = new java.util.HashSet<>();
                    for (Store.Item it : oldItems) if (!it.photo.isEmpty()) oldPhotos.add(it.photo);
                    store.items.clear(); store.items.addAll(data.items);
                    store.accounts.clear(); store.accounts.addAll(data.accounts);
                    if (!persistOrWarn()) {
                        store.items.clear(); store.items.addAll(oldItems);
                        store.accounts.clear(); store.accounts.addAll(oldAccounts);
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
                            + data.accounts.size() + " 个账号");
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
