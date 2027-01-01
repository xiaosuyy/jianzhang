package com.ro.wupinzhanghao;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 账号 App 图标库：assets/appicons.txt（内置离线矢量图标 3290 个
 * + 中国常用 App 品牌色文字瓷砖 151 个），离线打包、运行时零网络。
 * 懒加载：首次进账号页/账号表单时后台线程读入并建索引，冷启动（物品页）不碰；
 * path 按偏移懒解码 + LRU 缓存 Path 对象，列表滚动不重复解析。
 */
public final class IconLib {

    private static volatile boolean loaded;
    private static volatile boolean loading;
    private static volatile long lastFailAt; // 加载失败时刻，30 秒内不重试防死循环
    private static byte[] data;
    private static List<IconMatch.Entry> entries = new ArrayList<>();
    private static Map<String, IconMatch.Entry> bySlug = new java.util.HashMap<>();
    private static final List<Runnable> waiters = new ArrayList<>();
    private static final LinkedHashMap<String, Path> PATH_CACHE =
            new LinkedHashMap<>(64, 0.75f, true);

    private IconLib() {}

    public static boolean isLoaded() { return loaded; }
    public static int count() { return entries.size(); }
    public static List<IconMatch.Entry> entries() { return entries; }
    public static Map<String, IconMatch.Entry> bySlug() { return bySlug; }
    public static IconMatch.Entry get(String slug) {
        return slug == null ? null : bySlug.get(slug);
    }

    /** 确保图标库已加载；未加载则后台加载，完成后在主线程回调（回调可为 null）。 */
    public static void ensureLoaded(final Context ctx, final Runnable onReady) {
        if (loaded) {
            if (onReady != null) onReady.run();
            return;
        }
        synchronized (IconLib.class) {
            if (loaded) {
                if (onReady != null) onReady.run();
                return;
            }
            if (System.currentTimeMillis() - lastFailAt < 30000) {
                // 刚失败过：先回退首字母瓷砖，30 秒后下次调用再重试
                if (onReady != null) onReady.run();
                return;
            }
            if (onReady != null) waiters.add(onReady);
            if (loading) return;
            loading = true;
        }
        final Context app = ctx.getApplicationContext();
        Thread t = new Thread(() -> {
            List<IconMatch.Entry> list = new ArrayList<>();
            byte[] bytes = null;
            try {
                InputStream in = app.getAssets().open("appicons.txt");
                ByteArrayOutputStream bos = new ByteArrayOutputStream(4 * 1024 * 1024);
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                in.close();
                bytes = bos.toByteArray();
                int start = 0;
                for (int i = 0; i <= bytes.length; i++) {
                    if (i == bytes.length || bytes[i] == '\n') {
                        if (i > start && bytes[start] != '#') {
                            parseLine(bytes, start, i, list);
                        }
                        start = i + 1;
                    }
                }
            } catch (Exception ignored) {
                // 图标库读不到时全部回退首字母瓷砖，不影响账号功能
                list = new ArrayList<>();
                bytes = null;
            }
            List<Runnable> cbs;
            boolean ok = !list.isEmpty();
            synchronized (IconLib.class) {
                if (ok) {
                    data = bytes;
                    entries = list;
                    bySlug = IconMatch.indexBySlug(list);
                    loaded = true;
                } else {
                    // 失败不置 loaded：30 秒后可重试，不至于进程内永久无图标
                    lastFailAt = System.currentTimeMillis();
                }
                loading = false;
                cbs = new ArrayList<>(waiters);
                waiters.clear();
            }
            if (ok) prewarm(IconMatch.HOT_SLUGS);
            if (!cbs.isEmpty()) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                    for (Runnable r : cbs) {
                        try { r.run(); } catch (Exception ignored) {}
                    }
                });
            }
        }, "iconlib-load");
        t.setDaemon(true);
        t.start();
    }

    private static void parseLine(byte[] bytes, int start, int end,
                                  List<IconMatch.Entry> out) {
        // 字段：slug \t hex \t title \t aliases \t path
        int[] tabs = new int[4];
        int ti = 0;
        for (int i = start; i < end && ti < 4; i++) {
            if (bytes[i] == '\t') tabs[ti++] = i;
        }
        if (ti < 4) return;
        String slug = str(bytes, start, tabs[0]);
        String hex = str(bytes, tabs[0] + 1, tabs[1]);
        String title = str(bytes, tabs[1] + 1, tabs[2]);
        String aliasStr = str(bytes, tabs[2] + 1, tabs[3]);
        String[] aliases = aliasStr.isEmpty() ? new String[0] : aliasStr.split("\\|");
        out.add(new IconMatch.Entry(slug, hex, title, aliases,
                tabs[3] + 1, end - tabs[3] - 1));
    }

    private static String str(byte[] b, int from, int to) {
        return new String(b, from, to - from, StandardCharsets.UTF_8);
    }

    /** 取条目的 SVG path 字符串（文字瓷砖以 @ 开头）。 */
    public static String pathData(IconMatch.Entry e) {
        if (e == null || data == null) return "";
        return str(data, e.offset, e.offset + e.length);
    }

    /** 解析并缓存 24x24 坐标系的 Path；解析失败返回 null（回退首字母）。 */
    public static Path pathFor(IconMatch.Entry e) {
        if (e == null) return null;
        synchronized (PATH_CACHE) {
            Path p = PATH_CACHE.get(e.slug);
            if (p != null) return p;
        }
        String d = pathData(e);
        if (d.isEmpty() || d.charAt(0) == '@') return null;
        Path p;
        try {
            p = SvgPath.parse(d);
        } catch (Exception ex) {
            return null;
        }
        synchronized (PATH_CACHE) {
            PATH_CACHE.put(e.slug, p);
            while (PATH_CACHE.size() > 256) {
                java.util.Iterator<String> it = PATH_CACHE.keySet().iterator();
                it.next();
                it.remove();
            }
        }
        return p;
    }

    /** 后台预解析常用图标 Path 进缓存，列表/选择器首帧不在主线程解析 SVG。 */
    public static void prewarm(final String[] slugs) {
        if (!loaded || slugs == null) return;
        Thread t = new Thread(() -> {
            for (String slug : slugs) {
                IconMatch.Entry e = bySlug.get(slug);
                if (e != null) pathFor(e);
            }
        }, "iconlib-prewarm");
        t.setDaemon(true);
        t.start();
    }

    private static final java.util.Map<String, String> MATCH_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** 按名称匹配（带缓存，列表滚动/逐字输入不重复全库扫描）。 */
    public static IconMatch.Entry matchByName(String appName) {
        if (!loaded || appName == null) return null;
        String key = IconMatch.normalize(appName);
        if (key.isEmpty()) return null;
        String slug = MATCH_CACHE.get(key);
        if (slug == null) {
            String m = IconMatch.match(appName, entries, bySlug);
            slug = m == null ? "" : m;
            if (MATCH_CACHE.size() > 512) MATCH_CACHE.clear();
            MATCH_CACHE.put(key, slug);
        }
        return slug.isEmpty() ? null : bySlug.get(slug);
    }

    public static int brandColor(IconMatch.Entry e) {
        try {
            return Color.parseColor("#" + e.hex);
        } catch (Exception ex) {
            return 0xFF5E5CE6;
        }
    }

    /** 瓷砖上图形/文字颜色：品牌色亮（黄/浅）用深字，暗用白字，保证可辨。 */
    public static int onBrandColor(int brand) {
        double lum = (0.299 * Color.red(brand) + 0.587 * Color.green(brand)
                + 0.114 * Color.blue(brand)) / 255.0;
        return lum > 0.72 ? 0xFF1C1C1E : Color.WHITE;
    }

    /** 品牌图标瓷砖 View：圆角品牌色底 + 白色矢量图形 / 品牌色文字。 */
    public static final class TileView extends View {
        private final IconMatch.Entry entry;
        private final String pathStr;
        private final float density;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public TileView(Context ctx, IconMatch.Entry entry) {
            super(ctx);
            this.entry = entry;
            this.pathStr = pathData(entry);
            this.density = ctx.getResources().getDisplayMetrics().density;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0 || entry == null) return;
            int brand = brandColor(entry);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(brand);
            rect.set(0, 0, w, h);
            float radius = 18.5f * density * Math.min(w, h) / (58f * density); // 44dp tile -> r14
            canvas.drawRoundRect(rect, radius, radius, paint);
            // 发丝描边：纯白/纯黑品牌瓷砖在白卡/深色卡上也有边界，不悬空
            double lum = (0.299 * Color.red(brand) + 0.587 * Color.green(brand)
                    + 0.114 * Color.blue(brand)) / 255.0;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, density * 0.75f));
            paint.setColor(lum > 0.5 ? 0x1A000000 : 0x26FFFFFF);
            float inset = paint.getStrokeWidth() / 2f;
            rect.set(inset, inset, w - inset, h - inset);
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setStyle(Paint.Style.FILL);
            String d = pathStr;
            int fg = onBrandColor(brand);
            if (!d.isEmpty() && d.charAt(0) == '@') {
                String label = d.substring(1);
                paint.setColor(fg);
                paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
                paint.setTextAlign(Paint.Align.CENTER);
                float size = Math.min(w, h) * (label.length() <= 2 ? 0.40f
                        : label.length() <= 3 ? 0.32f : label.length() <= 4 ? 0.27f : 0.22f);
                paint.setTextSize(size);
                // 长标签（ChatGPT/QQ音乐）按实测宽度缩字，绝不溢出瓷砖
                float tw = paint.measureText(label);
                if (tw > w * 0.88f) {
                    paint.setTextSize(size * (w * 0.88f / tw));
                }
                Paint.FontMetrics fm = paint.getFontMetrics();
                canvas.drawText(label, w / 2f,
                        h / 2f - (fm.ascent + fm.descent) / 2f, paint);
                return;
            }
            Path p = pathFor(entry);
            if (p == null) return;
            float box = Math.min(w, h) * 0.64f;
            float scale = box / 24f;
            canvas.save();
            canvas.translate((w - box) / 2f, (h - box) / 2f);
            canvas.scale(scale, scale);
            paint.setColor(fg);
            canvas.drawPath(p, paint);
            canvas.restore();
        }
    }

    /** SVG path 解析（单 path，24x24）：M/L/H/V/C/S/Q/T/A/Z 大小写全支持。 */
    static final class SvgPath {
        private final String s;
        private int pos;
        private final Path path = new Path();
        private float cx, cy;       // 当前点
        private float sx, sy;       // 子路径起点
        private float pcx, pcy;     // 上一控制点（S/T 反射）
        private char prevCmd;

        private SvgPath(String s) { this.s = s; }

        static Path parse(String d) {
            SvgPath p = new SvgPath(d);
            p.run();
            return p.path;
        }

        private void run() {
            char cmd = 0;
            while (true) {
                skipSep();
                if (pos >= s.length()) break;
                char c = s.charAt(pos);
                if (isCmd(c)) {
                    cmd = c;
                    pos++;
                    if (cmd == 'Z' || cmd == 'z') {
                        path.close();
                        cx = sx; cy = sy;
                        prevCmd = cmd;
                        cmd = 0;
                        continue;
                    }
                } else if (cmd == 0) {
                    throw new IllegalArgumentException("path must start with command");
                }
                exec(cmd);
                prevCmd = cmd;
                // M 后续坐标按 L 处理
                if (cmd == 'M') cmd = 'L';
                else if (cmd == 'm') cmd = 'l';
            }
        }

        private void exec(char cmd) {
            boolean rel = Character.isLowerCase(cmd);
            switch (Character.toUpperCase(cmd)) {
                case 'M': {
                    float x = num(), y = num();
                    if (rel) { x += cx; y += cy; }
                    path.moveTo(x, y);
                    cx = sx = x; cy = sy = y;
                    pcx = cx; pcy = cy;
                    break;
                }
                case 'L': {
                    float x = num(), y = num();
                    if (rel) { x += cx; y += cy; }
                    path.lineTo(x, y);
                    cx = x; cy = y; pcx = cx; pcy = cy;
                    break;
                }
                case 'H': {
                    float x = num();
                    if (rel) x += cx;
                    path.lineTo(x, cy);
                    cx = x; pcx = cx; pcy = cy;
                    break;
                }
                case 'V': {
                    float y = num();
                    if (rel) y += cy;
                    path.lineTo(cx, y);
                    cy = y; pcx = cx; pcy = cy;
                    break;
                }
                case 'C': {
                    float x1 = num(), y1 = num(), x2 = num(), y2 = num(), x = num(), y = num();
                    if (rel) { x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy; }
                    path.cubicTo(x1, y1, x2, y2, x, y);
                    pcx = x2; pcy = y2; cx = x; cy = y;
                    break;
                }
                case 'S': {
                    float x2 = num(), y2 = num(), x = num(), y = num();
                    if (rel) { x2 += cx; y2 += cy; x += cx; y += cy; }
                    float x1 = cx, y1 = cy;
                    if (prevCmd == 'C' || prevCmd == 'c' || prevCmd == 'S' || prevCmd == 's') {
                        x1 = 2 * cx - pcx;
                        y1 = 2 * cy - pcy;
                    }
                    path.cubicTo(x1, y1, x2, y2, x, y);
                    pcx = x2; pcy = y2; cx = x; cy = y;
                    break;
                }
                case 'Q': {
                    float x1 = num(), y1 = num(), x = num(), y = num();
                    if (rel) { x1 += cx; y1 += cy; x += cx; y += cy; }
                    path.quadTo(x1, y1, x, y);
                    pcx = x1; pcy = y1; cx = x; cy = y;
                    break;
                }
                case 'T': {
                    float x = num(), y = num();
                    if (rel) { x += cx; y += cy; }
                    float x1 = cx, y1 = cy;
                    if (prevCmd == 'Q' || prevCmd == 'q' || prevCmd == 'T' || prevCmd == 't') {
                        x1 = 2 * cx - pcx;
                        y1 = 2 * cy - pcy;
                    }
                    path.quadTo(x1, y1, x, y);
                    pcx = x1; pcy = y1; cx = x; cy = y;
                    break;
                }
                case 'A': {
                    float rx = num(), ry = num(), rot = num();
                    boolean large = flag(), sweep = flag();
                    float x = num(), y = num();
                    if (rel) { x += cx; y += cy; }
                    arcTo(rx, ry, rot, large, sweep, x, y);
                    pcx = cx = x; pcy = cy = y;
                    break;
                }
                default:
                    throw new IllegalArgumentException("unsupported cmd " + cmd);
            }
        }

        /** 椭圆弧 -> 三次贝塞尔分段（SVG 规范 F.6.5）。 */
        private void arcTo(float rxF, float ryF, float rotDeg,
                           boolean largeArc, boolean sweep, float x2, float y2) {
            double rx = rxF, ry = ryF;
            double x1 = cx, y1 = cy;
            if (rx == 0 || ry == 0) { path.lineTo(x2, y2); return; }
            rx = Math.abs(rx); ry = Math.abs(ry);
            double phi = Math.toRadians(rotDeg % 360);
            double cosP = Math.cos(phi), sinP = Math.sin(phi);
            double dx = (x1 - x2) / 2.0, dy = (y1 - y2) / 2.0;
            double x1p = cosP * dx + sinP * dy;
            double y1p = -sinP * dx + cosP * dy;
            double lambda = x1p * x1p / (rx * rx) + y1p * y1p / (ry * ry);
            if (lambda > 1) {
                double s = Math.sqrt(lambda);
                rx *= s; ry *= s;
            }
            double num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p;
            double den = rx * rx * y1p * y1p + ry * ry * x1p * x1p;
            double co = Math.sqrt(Math.max(0, num / den));
            if (largeArc == sweep) co = -co;
            double cxp = co * rx * y1p / ry;
            double cyp = -co * ry * x1p / rx;
            double ccx = cosP * cxp - sinP * cyp + (x1 + x2) / 2.0;
            double ccy = sinP * cxp + cosP * cyp + (y1 + y2) / 2.0;
            double theta1 = angle(1, 0, (x1p - cxp) / rx, (y1p - cyp) / ry);
            double dTheta = angle((x1p - cxp) / rx, (y1p - cyp) / ry,
                    (-x1p - cxp) / rx, (-y1p - cyp) / ry);
            if (!sweep && dTheta > 0) dTheta -= 2 * Math.PI;
            if (sweep && dTheta < 0) dTheta += 2 * Math.PI;
            int segs = Math.max(1, (int) Math.ceil(Math.abs(dTheta) / (Math.PI / 2)));
            double seg = dTheta / segs;
            double t = 8.0 / 3.0 * Math.sin(seg / 4) * Math.sin(seg / 4) / Math.sin(seg / 2);
            double theta = theta1;
            for (int i = 0; i < segs; i++) {
                double cosT = Math.cos(theta), sinT = Math.sin(theta);
                double cosT2 = Math.cos(theta + seg), sinT2 = Math.sin(theta + seg);
                double ex = ccx + rx * cosP * cosT2 - ry * sinP * sinT2;
                double ey = ccy + rx * sinP * cosT2 + ry * cosP * sinT2;
                double c1x = x1 + t * (-rx * cosP * sinT - ry * sinP * cosT);
                double c1y = y1 + t * (-rx * sinP * sinT + ry * cosP * cosT);
                double c2x = ex - t * (-rx * cosP * sinT2 - ry * sinP * cosT2);
                double c2y = ey - t * (-rx * sinP * sinT2 + ry * cosP * cosT2);
                path.cubicTo((float) c1x, (float) c1y, (float) c2x, (float) c2y,
                        (float) ex, (float) ey);
                x1 = ex; y1 = ey;
                theta += seg;
            }
        }

        private static double angle(double ux, double uy, double vx, double vy) {
            double dot = ux * vx + uy * vy;
            double len = Math.sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy));
            double a = Math.acos(Math.max(-1, Math.min(1, dot / len)));
            if (ux * vy - uy * vx < 0) a = -a;
            return a;
        }

        private boolean isCmd(char c) {
            return "MmLlHhVvCcSsQqTtAaZz".indexOf(c) >= 0;
        }

        private void skipSep() {
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c == ' ' || c == ',' || c == '\n' || c == '\t' || c == '\r') pos++;
                else break;
            }
        }

        private boolean flag() {
            skipSep();
            if (pos >= s.length()) throw new IllegalArgumentException("flag expected");
            char c = s.charAt(pos);
            if (c != '0' && c != '1') throw new IllegalArgumentException("flag expected");
            pos++;
            return c == '1';
        }

        private float num() {
            skipSep();
            int start = pos;
            if (pos < s.length() && (s.charAt(pos) == '-' || s.charAt(pos) == '+')) pos++;
            boolean dot = false;
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (c >= '0' && c <= '9') pos++;
                else if (c == '.' && !dot) { dot = true; pos++; }
                else break;
            }
            if (pos < s.length() && (s.charAt(pos) == 'e' || s.charAt(pos) == 'E')) {
                int save = pos;
                pos++;
                if (pos < s.length() && (s.charAt(pos) == '-' || s.charAt(pos) == '+')) pos++;
                if (pos < s.length() && Character.isDigit(s.charAt(pos))) {
                    while (pos < s.length() && Character.isDigit(s.charAt(pos))) pos++;
                } else {
                    pos = save;
                }
            }
            if (pos == start) throw new IllegalArgumentException("number expected at " + pos);
            return Float.parseFloat(s.substring(start, pos));
        }
    }
}
