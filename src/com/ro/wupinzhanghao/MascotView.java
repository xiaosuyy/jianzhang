package com.ro.wupinzhanghao;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * 吉祥物白鸭：AI 生成角色设定图切出的透明 PNG 素材（assets/mascot/），
 * 同一只鸭 7 姿势：WAVE 拿闹钟（首页）/ MAGNIFIER 举放大镜（搜索/列表）/
 * LIE 躺平 Zzz（空状态）/ BOX 扛箱子（备份）/ PEEK 探头（卡片弹层）/
 * PLANE 纸飞机 / COIN 抱金币（分类大卡轮换）。
 * Bitmap 全局缓存，View 内等比居中绘制，不裁切、不变形。
 */
public class MascotView extends View {

    public static final int WAVE = 0;
    public static final int MAGNIFIER = 1;
    public static final int LIE = 2;
    public static final int BOX = 3;
    public static final int PEEK = 4;
    public static final int PLANE = 5;
    public static final int COIN = 6;

    private static final String[] FILES = {
            "mascot/alarm.png", "mascot/magnifier.png", "mascot/lie.png",
            "mascot/box.png", "mascot/peek.png", "mascot/plane.png",
            "mascot/coin.png"
    };
    private static final Map<String, Bitmap> CACHE = new HashMap<>();

    private final Bitmap bitmap;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

    public MascotView(Context context, int pose) {
        super(context);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        String file = FILES[Math.max(0, Math.min(pose, FILES.length - 1))];
        Bitmap bmp = CACHE.get(file);
        if (bmp == null) {
            try (InputStream in = context.getAssets().open(file)) {
                bmp = BitmapFactory.decodeStream(in);
            } catch (Exception e) {
                bmp = null;
            }
            if (bmp != null) CACHE.put(file, bmp);
        }
        bitmap = bmp;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap == null) return;
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float scale = Math.min(w / bitmap.getWidth(), h / bitmap.getHeight());
        float dw = bitmap.getWidth() * scale, dh = bitmap.getHeight() * scale;
        float left = (w - dw) / 2f, top = (h - dh) / 2f;
        canvas.drawBitmap(bitmap, null, new RectF(left, top, left + dw, top + dh), paint);
    }
}
