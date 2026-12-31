# -*- coding: utf-8 -*-
"""把圖標、桌布和鉛筆紋路轉成 App 用的圖檔（WebP），另附一張總覽圖給人看。貓在 cat_art.py，App 圖標在 launcher.py。

用法：python export.py <輸出資料夾> [clean] [只輸出哪些：icons tiles wall movers scenes，不寫就是全部]
預設是「素描底稿再上色」；加 clean 就改輸出「彩色線條」。
輸出：drawable-nodpi/ico_<名稱>、tile_*、wall_*、mv_*；drawable-night-nodpi/ico_<名稱>、wall_*、mv_*；總覽.png；
WallpaperScenes.kt（每張桌布的中心線和會漂的東西，給 App 做動畫用，放到 utils/）
"""
import math
import pathlib
import random
import re
import sys
import tempfile

import numpy as np
from PIL import Image

import movers
import night
import wall1
import wall2
import wall3
import wall4
import wall5
import wall6
import wall7
import wall8
from icons import ICONS
from icons_fruit import FRUITS
from icons_more import MORE
from ink import Ink, mix
from render import page, shot
from sketch import Pencil, compose

ICON = 288          # 圖標邊長；最大用到約 90dp
COLS = 8
CLEAN = False


def draw(fn, w, h, seed, grit, transparent=True, dark=False, icon_tone=None):
    """畫一張圖。彩色線條版用兩倍大小畫再縮小，細線才平順。"""
    if not CLEAN:
        k = Pencil(w, h, seed=seed, grit=grit)
        if dark:
            night.on(k)
        k.tone = icon_tone or k.tone
        fn(k)
        return compose(k, transparent=transparent)
    k = Ink(w * 2, h * 2, seed=seed)
    if dark:
        night.on(k)
    k.tone = icon_tone or k.tone
    with k.push(k=2):
        fn(k)
    tmp = pathlib.Path(tempfile.mkdtemp(prefix='exp_')) / 'a.png'
    shot(page(k.svg(), w * 2, h * 2, bg='transparent' if transparent else '#FFFFFF'), tmp, w * 2, h * 2, transparent=transparent)
    return Image.open(tmp).convert('RGBA' if transparent else 'RGB').resize((w, h), Image.LANCZOS)


def edge(im):
    """最外圈有沒有畫到：有就表示被切掉了"""
    a = im.getchannel('A')
    w, h = im.size
    return max(max(a.crop(b).getdata()) for b in ((0, 0, w, 1), (0, h - 1, w, h), (0, 0, 1, h), (w - 1, 0, w, h)))


class Out:
    def __init__(self, root):
        self.day, self.night = root / 'drawable-nodpi', root / 'drawable-night-nodpi'
        for d in (self.day, self.night):
            d.mkdir(parents=True, exist_ok=True)
        self.cut, self.total, self.count = [], 0, 0

    def save(self, im, path, quality=88, check=True, **kw):
        im.save(path, 'WEBP', quality=quality, method=6, **kw)
        self.total += path.stat().st_size
        self.count += 1
        if check and im.mode == 'RGBA' and edge(im) > 10:
            self.cut.append('%s(%d)' % (path.name, edge(im)))


def icons(o):
    """全部圖標畫在一張大圖上再裁開，瀏覽器只要開幾次。"""
    items = ICONS + MORE + FRUITS
    big = ICON * 3 // 2
    rows = (len(items) - 1) // COLS + 1
    sheets = []
    for dark, folder in ((0, o.day), (1, o.night)):
        def fn(k):
            for i, (key, name, f) in enumerate(items):
                with k.push((i % COLS + 0.5) * big, (i // COLS + 0.5) * big, 3.1 * big / 576):
                    f(k)
        sheet = draw(fn, COLS * big, rows * big, seed=5, grit=2.9, icon_tone=(lambda c: mix(c, '#FFFFFF', 0.34)) if dark else None)
        sheets.append(sheet)
        for i, (key, name, f) in enumerate(items):
            x, y = (i % COLS) * big, (i // COLS) * big
            o.save(sheet.crop((x, y, x + big, y + big)).resize((ICON, ICON), Image.LANCZOS), folder / ('ico_%s.webp' % key), quality=86)
    return sheets


def noise(n, px, seed):
    """四邊接得起來的紙紋（用頻率做，天生就是循環的）。數值大約 -1 到 1。"""
    a = np.random.RandomState(seed).randn(n, n)
    f = np.fft.fftfreq(n)
    r2 = f[:, None] ** 2 + f[None, :] ** 2
    b = np.real(np.fft.ifft2(np.fft.fft2(a) * np.exp(-2 * (math.pi * px / 2.6) ** 2 * r2)))
    return b / (b.std() * 2.2)


def tiles(o):
    """鉛筆塗色的筆觸，四邊接得起來。白色筆觸存在透明度裡，App 再染成需要的顏色。"""
    n, g = 512, 1.5
    r = random.Random(8)
    long, gap = 118 * g / 1.5, 9.4 * g / 1.5
    layers = ([], [], [])
    for turn, sparse in ((0, 1.0), (13, 2.4)):
        a = math.radians(-60 + turn)
        dx, dy = math.cos(a), math.sin(a)
        pts = []
        for _ in range(int(n * n / (gap * long * 0.74) / sparse)):      # 盡量平均撒開，不擠在一起也不留大洞
            best, bd = None, -1
            for _ in range(24):
                c = (r.uniform(0, n), r.uniform(0, n))
                m = 9e9
                for p in pts:
                    ux, uy = (c[0] - p[0] + n / 2) % n - n / 2, (c[1] - p[1] + n / 2) % n - n / 2
                    m = min(m, ((ux * dx + uy * dy) / long) ** 2 + ((-ux * dy + uy * dx) / gap) ** 2)
                if m > bd:
                    best, bd = c, m
            pts.append(best)
        for x, y in pts:
            ln, wd = long * r.uniform(0.6, 1.3) / 2, gap * r.uniform(0.34, 0.80)
            t = math.radians(r.uniform(-4, 4))
            ex, ey = dx * math.cos(t) - dy * math.sin(t), dx * math.sin(t) + dy * math.cos(t)
            nx, ny, bow = -ey, ex, r.uniform(-gap, gap)
            L = layers[r.randrange(3)]
            for ox in (-n, 0, n):
                for oy in (-n, 0, n):
                    ax, ay, bx, by = x + ox - ex * ln, y + oy - ey * ln, x + ox + ex * ln, y + oy + ey * ln
                    if max(ax, bx) < -20 or min(ax, bx) > n + 20 or max(ay, by) < -20 or min(ay, by) > n + 20:
                        continue
                    mx, my = x + ox + nx * bow, y + oy + ny * bow
                    L.append('M%.1f %.1fQ%.1f %.1f %.1f %.1fQ%.1f %.1f %.1f %.1fZ' % (
                        ax, ay, mx + nx * wd, my + ny * wd, bx, by, mx - nx * wd, my - ny * wd, ax, ay))
    body = ''.join('<path d="%s" fill="#FFFFFF" fill-opacity="%.2f"/>' % (''.join(L), al) for L, al in zip(layers, (0.80, 0.60, 0.42)))
    tmp = pathlib.Path(tempfile.mkdtemp(prefix='til_')) / 'a.png'
    shot(page('<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d">%s</svg>' % (n, n, body), n, n), tmp, n, n, transparent=True)
    al = np.asarray(Image.open(tmp).convert('RGBA'), dtype=np.float32)[..., 3] / 255
    grain = 0.62 * noise(n, 1.5 * g, 3) + 0.38 * noise(n, 3.6 * g, 4)
    al = al * np.clip(0.74 + 0.50 * grain, 0.12, 1.0)
    a = np.full((n, n, 4), 255, np.uint8)
    a[..., 3] = (np.clip(al, 0, 1) * 255).astype(np.uint8)
    im = Image.fromarray(a)
    o.save(im, o.day / 'tile_hatch.webp', quality=60, check=False, exact=True, alpha_quality=82)
    b = np.full((n, n, 4), 255, np.uint8)
    b[..., 3] = (np.clip(0.88 + 0.30 * grain, 0.42, 1.0) * 255).astype(np.uint8)
    o.save(Image.fromarray(b), o.day / 'tile_grain.webp', quality=60, check=False, exact=True, alpha_quality=70)
    return im


WALLS = [wall1, wall2, wall3, wall4, wall5, wall6, wall7, wall8]      # 順序就是「換桌布」裡的順序；只能往後加，不然使用者選好的那張會跑掉


def walls(o):
    ims = []
    for m in WALLS:
        for dark, folder in ((False, o.day), (True, o.night)):
            im = draw(lambda k: m.wallpaper(k, moving=False), wall1.W, wall1.H, seed=m.SEED, grit=1.5, transparent=False, dark=dark)
            o.save(im, folder / (m.NAME + '.webp'), quality=82, check=False)
            ims.append(im)
    return ims


def drifters(o):
    """會漂的小東西，一樣畫在一張大圖上再裁開。"""
    used = {q[0] for m in WALLS for q in m.MOVERS}
    items = [q for q in movers.KINDS.items() if q[0] in used]
    u, cw, ch, cols = movers.UNIT, 330, 430, 6
    rows = (len(items) - 1) // cols + 1
    sheets = []
    for dark, folder in ((False, o.day), (True, o.night)):
        def fn(k):
            for i, (name, (f, l, t, r, b)) in enumerate(items):
                with k.push(i % cols * cw + l * u, i // cols * ch + t * u, u):
                    f(k)
        sheet = draw(fn, cols * cw, rows * ch, seed=9, grit=2.6, dark=dark)
        sheets.append(sheet)
        for i, (name, (f, l, t, r, b)) in enumerate(items):
            x, y = i % cols * cw, i // cols * ch
            o.save(sheet.crop((x, y, x + int((l + r) * u), y + int((t + b) * u))), folder / ('mv_%s.webp' % name), quality=86)
    return sheets


def scenes(o):
    """把每張桌布的中心線、小東西的位置寫成 Kotlin，App 和這裡用的才會是同一份。"""
    num = lambda v: ('%.4f' % v).rstrip('0').rstrip('.') + 'f'
    argb = lambda c: '0xFF%s.toInt()' % c.lstrip('#').upper()
    L = ['package com.example.myapplicationproject.utils', '', 'import com.example.myapplicationproject.R', 'import com.example.myapplicationproject.utils.WallpaperScene.Mover', '',
         '/** 每張內建桌布會動的部分。由 tools/draw/export.py 產生，不要手改；要改請改 wall1.py 到 wall%d.py 再匯出。 */' % len(WALLS), 'internal object WallpaperScenes {']
    for m in WALLS:
        band = m.PATH
        ys = [y for x, y in band.xy]
        top, low = min(ys), max(ys)
        tint = []
        for i in range(9):      # 由上到下每一段高度，用中心線走到那裡時的顏色
            y = top + (low - top) * i / 8
            j = min(range(band.n), key=lambda q: abs(ys[q] - y))
            tint.append(m.TINT(j / (band.n - 1)))
        n, v0, v1, s0, s1, white, w = m.STRANDS
        L += ['    /** %s */' % m.TITLE, '    val %s = WallpaperScene(' % re.sub(r'_(\w)', lambda q: q.group(1).upper(), m.NAME[5:]),
              '        floatArrayOf(%s),' % ', '.join(num(v) for p in band.points for v in p),
              '        %s, %s,' % (num(m.RANGE[0]), num(m.RANGE[1])),
              '        listOf(']
        for kind, s, v, size, turn in m.MOVERS:
            f, l, t, r, b = movers.KINDS[kind]
            assert l == r and m.RANGE[0] <= s <= m.RANGE[1], (m.NAME, kind)
            L.append('            Mover(R.drawable.mv_%s, %s, %s, %s, %s, %s),' % (kind, num(s), num(v), num(size / movers.UNIT), num(t / (t + b)), 'true' if turn else 'false'))
        L += ['        ),', '        WallpaperScene.Strands(%d, %s, %s, %s, %s, %s, %s),' % (n, num(v0), num(v1), num(s0), num(s1), num(white), num(w)),
              '        intArrayOf(%s),' % ', '.join(argb(c) for c in tint),
              '        floatArrayOf(%s))' % ', '.join(num(v) for q in m.RINGS for v in q), '']
    L[-1] = '}'
    (o.day.parent / 'WallpaperScenes.kt').write_text('\n'.join(L) + '\n', encoding='utf-8', newline='\n')
    return []


def main(root, want):
    o = Out(root)
    made = {}
    for name, fn in (('icons', icons), ('tiles', tiles), ('wall', walls), ('movers', drifters), ('scenes', scenes)):
        if not want or name in want:
            made[name] = fn(o)
            print(name, 'ok', flush=True)
    print('files', o.count, 'KB', o.total // 1024, 'cut off:', o.cut or 'none')
    for name, im in made.items():
        L = im if isinstance(im, list) else [im]
        if not L:
            continue
        w = sum(i.width for i in L)
        s = Image.new('RGB', (w, max(i.height for i in L)), '#FFFFFF')
        x = 0
        for j, i in enumerate(L):
            if name in ('icons', 'movers') and j == 1:
                s.paste('#232864', (x, 0, x + i.width, s.height))
            if name == 'tiles':
                s.paste('#7B5BE6', (0, 0, s.width, s.height))
            s.paste(i, (x, 0), i if i.mode == 'RGBA' else None)
            x += i.width
        s.thumbnail((2000, 2000), Image.LANCZOS)
        s.save(root / ('總覽_%s.png' % name))


if __name__ == '__main__':
    CLEAN = 'clean' in sys.argv[2:]
    main(pathlib.Path(sys.argv[1]), [a for a in sys.argv[2:] if a != 'clean'])
