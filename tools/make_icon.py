#!/usr/bin/env python3
"""简账图标 v2（full-bleed，桌面不露白）。

源图：蓝紫磨砂圆角瓷砖 + 乳白钱包 + 橙卡 + 蓝钥匙孔扣，四周白边。
旧版把整块瓷砖塞进 adaptive 前景：瓷砖自身圆角描边/高光 rim 会在桌面
遮罩下露成一圈浅边，且前景不透明盖死背景。
新版：
  - adaptive background = 蓝紫渐变全幅铺满四边四角（采样源瓷砖颜色）；
  - adaptive foreground = 只抠钱包主体（乳白钱包+橙卡+蓝扣），透明底，
    缩放进安全区（66dp 圆内），任何遮罩裁切都不缺角；
  - legacy 方/圆 = 全幅渐变底 + 钱包居中，方形不预裁圆角（系统自己裁），
    圆形只裁 alpha、四角透明但底色铺满到圆边。
源图瓷砖外的白色区域一律不进入成品；生成后逐密度验四角/边缘非近白，
并渲染方形/圆形/圆角三种遮罩预览自查。
"""
from PIL import Image, ImageDraw, ImageFilter
import numpy as np
from collections import deque
import os

SRC = "icon-candidates/media-generation-apk-0-98cd78cb-ffaf-4ce9-8a5c-467433964ebb.webp"
im = Image.open(SRC).convert("RGB")
W, H = im.size
a = np.array(im).astype(int)
R, G, B = a[:, :, 0], a[:, :, 1], a[:, :, 2]

# ---- 定位瓷砖（非近白区域） ----
nonwhite = a.min(axis=2) < 200
rows = np.where(nonwhite.sum(axis=1) > 400)[0]
cols = np.where(nonwhite.sum(axis=0) > 400)[0]
y0, y1, x0, x1 = rows.min(), rows.max(), cols.min(), cols.max()
print("tile bbox", x0, y0, x1, y1)

# ---- 背景蓝判定：瓷砖底色 B 远大于 R/G；钱包乳白 R>=B，橙卡 R 高 ----
bg_blue = (B > 140) & ((B - R) > 65) & ((B - G) > 35)
near_white = (a.min(axis=2) > 232) & ((a.max(axis=2) - a.min(axis=2)) < 28)

# 从图像四边 flood-fill 背景（白边 + 瓷砖蓝底 + 钱包投影的连通蓝区）；
# 钱包/橙卡/蓝扣被乳白包围不连通，保留为前景。蓝扣与底色相近但被包围，不会被吞。
floodable = bg_blue | near_white
seen = np.zeros((H, W), bool)
dq = deque()
for x in range(W):
    for y in (0, H - 1):
        if floodable[y, x] and not seen[y, x]:
            seen[y, x] = True; dq.append((x, y))
for y in range(H):
    for x in (0, W - 1):
        if floodable[y, x] and not seen[y, x]:
            seen[y, x] = True; dq.append((x, y))
while dq:
    x, y = dq.popleft()
    for nx, ny in ((x+1, y), (x-1, y), (x, y+1), (x, y-1)):
        if 0 <= nx < W and 0 <= ny < H and not seen[ny, nx] and floodable[ny, nx]:
            seen[ny, nx] = True; dq.append((nx, ny))

fg_mask = ~seen
# 只保留最大连通块（钱包主体），去掉噪点/残影碎片
lab = np.zeros((H, W), int)
best, best_size, cur = 0, 0, 0
for sy in range(H):
    for sx in range(W):
        if fg_mask[sy, sx] and lab[sy, sx] == 0:
            cur += 1
            dq = deque([(sx, sy)]); lab[sy, sx] = cur; size = 0
            while dq:
                x, y = dq.popleft(); size += 1
                for nx, ny in ((x+1, y), (x-1, y), (x, y+1), (x, y-1)):
                    if 0 <= nx < W and 0 <= ny < H and fg_mask[ny, nx] and lab[ny, nx] == 0:
                        lab[ny, nx] = cur; dq.append((nx, ny))
            if size > best_size:
                best, best_size = cur, size
fg_mask = lab == best
ys, xs = np.where(fg_mask)
print("wallet bbox", xs.min(), ys.min(), xs.max(), ys.max(), "px", best_size)

# 去钱包投影残影：暗蓝像素（投影）一律透明，蓝扣区域除外（扣被乳白包围，单独保）
yy0, xx0 = np.mgrid[0:H, 0:W]
buckle = ((xx0 - 560) / 105.0) ** 2 + ((yy0 - 575) / 105.0) ** 2 < 1.0
shadow_blue = ((B - R) > 45) & (R < 105) & ~buckle
fg_mask = fg_mask & ~shadow_blue
alpha = (fg_mask * 255).astype(np.uint8)
alpha_img = Image.fromarray(alpha)
# 收边去蓝 fringe：腐蚀 2px 后羽化 1.2px
# 开运算去投影碎点（右缘暗蓝小块），再收边羽化
alpha_img = alpha_img.filter(ImageFilter.MinFilter(7)).filter(ImageFilter.MaxFilter(7))
alpha_img = alpha_img.filter(ImageFilter.MinFilter(5)).filter(ImageFilter.GaussianBlur(1.2))
wallet = im.convert("RGBA")
wallet.putalpha(alpha_img)
wallet = wallet.crop((xs.min(), ys.min(), xs.max() + 1, ys.max() + 1))
print("wallet crop", wallet.size)

# ---- 背景渐变：采样瓷砖内侧四角颜色，双线性铺满全幅 ----
def sample(x, y):
    patch = np.array(im.crop((x - 18, y - 18, x + 18, y + 18))).reshape(-1, 3)
    return patch.mean(axis=0)

inset = int((x1 - x0) * 0.09)
tl = sample(x0 + inset, y0 + inset); tr = sample(x1 - inset, y0 + inset)
bl = sample(x0 + inset, y1 - inset); br = sample(x1 - inset, y1 - inset)
print("gradient corners tl/tr/bl/br", tl, tr, bl, br)

def make_bg(size):
    yy, xx = np.mgrid[0:size, 0:size].astype(float)
    fx, fy = xx / max(1, size - 1), yy / max(1, size - 1)
    grad = np.zeros((size, size, 3))
    for c in range(3):
        grad[:, :, c] = (tl[c]*(1-fx)*(1-fy) + tr[c]*fx*(1-fy)
                         + bl[c]*(1-fx)*fy + br[c]*fx*fy)
    return Image.fromarray(grad.astype(np.uint8)).convert("RGBA")

def place_wallet(canvas_size, wallet_frac):
    """透明画布上居中放钱包，钱包长边占画布 wallet_frac。"""
    canvas = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
    target = int(canvas_size * wallet_frac)
    scale = target / max(wallet.size)
    nw, nh = max(1, round(wallet.size[0] * scale)), max(1, round(wallet.size[1] * scale))
    w = wallet.resize((nw, nh), Image.LANCZOS)
    canvas.alpha_composite(w, ((canvas_size - nw) // 2, (canvas_size - nh) // 2))
    return canvas

def circle_alpha(size):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).ellipse([0, 0, size - 1, size - 1], fill=255)
    return m

densities = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
# adaptive 画布 108dp，可见区中央 72dp，安全圆直径 66dp：
# 钱包长边 54dp（占画布 0.5，可见区 72dp 内占 75%，对角不超安全圆），四角与遮罩裁切区全是背景渐变，不露白不缺角。
ADAPT_FRAC = 54 / 108
# legacy 48dp 整幅显示：钱包长边占 0.72，底色铺满四边四角。
LEGACY_FRAC = 0.66

for name, scale in densities.items():
    s = int(108 * scale)
    os.makedirs(f"res/drawable-{name}", exist_ok=True)
    make_bg(s).convert("RGB").save(f"res/drawable-{name}/ic_launcher_background.png")
    place_wallet(s, ADAPT_FRAC).save(f"res/drawable-{name}/ic_launcher_foreground.png")
    s2 = int(48 * scale)
    os.makedirs(f"res/mipmap-{name}", exist_ok=True)
    legacy = make_bg(s2)
    legacy.alpha_composite(place_wallet(s2, LEGACY_FRAC))
    legacy.convert("RGB").save(f"res/mipmap-{name}/ic_launcher.png")  # 方形全幅不透明
    rd = legacy.copy()
    rd.putalpha(circle_alpha(s2))
    rd.save(f"res/mipmap-{name}/ic_launcher_round.png")
    print(name, "adaptive", s, "legacy", s2)

# ---- 验证：逐密度合成图四角/边缘非近白 + 三种遮罩预览 ----
def composite(size, frac):
    img = make_bg(size)
    img.alpha_composite(place_wallet(size, frac))
    return img

print("\n== corner/edge near-white check (composite, must be blue) ==")
ok = True
for name, scale in densities.items():
    for label, img in [("adaptive", composite(int(108*scale), ADAPT_FRAC)),
                       ("legacy", composite(int(48*scale), LEGACY_FRAC))]:
        arr = np.array(img.convert("RGB")).astype(int)
        h, w, _ = arr.shape
        pts = [arr[0, 0], arr[0, w-1], arr[h-1, 0], arr[h-1, w-1],
               arr[0, w//2], arr[h-1, w//2], arr[h//2, 0], arr[h//2, w-1]]
        near = [tuple(p) for p in pts if p.min() > 232 and p.max() - p.min() < 28]
        print(name, label, "corners", [tuple(arr[0,0]), tuple(arr[0,w-1]),
              tuple(arr[h-1,0]), tuple(arr[h-1,w-1])], "near-white pts:", near)
        if near:
            ok = False
print("ALL CORNERS NON-WHITE" if ok else "FAIL: near-white corner found")

# 预览：白底/深底上三种遮罩（方形/圆角/圆形）+ 48px 实际尺寸
prev = Image.new("RGB", (1180, 640), (255, 255, 255))
dark = Image.new("RGB", (1180, 320), (24, 24, 28))
base = composite(432, ADAPT_FRAC)  # adaptive 合成（108dp 画布）
# 桌面实际显示中央 72/108 区域再套遮罩
vis = base.crop((72, 72, 360, 360)).resize((288, 288), Image.LANCZOS)
masks = []
sq = vis.copy(); masks.append(sq)
rr = vis.copy()
m = Image.new("L", (288, 288), 0)
ImageDraw.Draw(m).rounded_rectangle([0, 0, 287, 287], radius=64, fill=255)
rr.putalpha(m); masks.append(rr)
ci = vis.copy(); ci.putalpha(circle_alpha(288)); masks.append(ci)
for i, img in enumerate(masks):
    prev.paste(img, (30 + i * 320, 20), img)
    dark.paste(img, (30 + i * 320, 16), img)
small = vis.resize((48, 48), Image.LANCZOS)
prev.paste(small, (30, 350), small)
prev.paste(dark, (0, 320))
prev.save("/tmp/icon_preview_v15.png")
print("preview /tmp/icon_preview_v15.png")
wallet.save("/tmp/wallet_cutout.png")
print("cutout /tmp/wallet_cutout.png", wallet.size)
