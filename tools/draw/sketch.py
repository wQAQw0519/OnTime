# -*- coding: utf-8 -*-
"""素描底稿再上色的畫筆。

和 ink.py 用同一套指令，所以任何一張圖換成這支筆就會整張改成素描畫法：
線是鉛筆重複描出來的（兩三筆疊在一起、頭尾會多畫出去一點），顏色是順著同一個方向一筆一筆塗的，
邊緣留白、偶爾塗出線外，最後整張加上紙紋。沒有模糊和光暈。
"""
import math
import pathlib
import tempfile

import numpy as np
from PIL import Image

from ink import Ink, deeper, hx, mix, normals, resample, spline
from render import page, shot

PAPER = '#FFFDF8'


def quad(a, m, b, t):
    u = 1 - t
    return tuple(u * u * a[i] + 2 * u * t * m[i] + t * t * b[i] for i in (0, 1))


def outside(a, m, b, no, n=12):
    """一筆弧線在橢圓外面最長的一段，回傳起點和終點（0 到 1）。"""
    ok = [((x - no[0]) / no[2]) ** 2 + ((y - no[1]) / no[3]) ** 2 > 1 for x, y in (quad(a, m, b, i / n) for i in range(n + 1))]
    best, start = (0.0, 0.0), None
    for i, v in enumerate(ok + [False]):
        if v and start is None:
            start = i
        elif not v and start is not None:
            if i - 1 - start > (best[1] - best[0]) * n:
                best = (start / n, (i - 1) / n)
            start = None
    return best


class Pencil(Ink):
    sketchy = True

    def __init__(self, w, h, seed=7, bg=None, grit=1.0, loose=1.0):
        super().__init__(w, h, seed=seed, bg=bg)
        self.kind = []      # 和 out 一一對應：F 底色、H 塗上去的筆觸、L 線
        self._now = 'F'
        self.grit = grit    # 圖越大，筆觸要跟著放大
        self.loose = loose  # 描線偏離多少
        self.avoid = None   # (cx, cy, rx, ry)：塗顏色的筆觸要繞開的橢圓，例如臉
        self.paper = PAPER  # 紙的顏色；夜景換成深藍紙

    def _path(self, pts, fill, op=None, extra=''):
        super()._path(pts, fill, op, extra)
        self.kind.append(self._now)

    def _add(self, kind, s):
        self.out.append(s)
        self.kind.append(kind)

    # ---- 上色：先鋪一層淡的底，再順著方向塗 ----
    def _pts(self, P, smooth, seg=10):
        L = spline(P, closed=True, seg=seg) if smooth else list(P)
        pts = [self.T(p) for p in L]
        area = abs(sum(pts[i][0] * pts[i - 1][1] - pts[i - 1][0] * pts[i][1] for i in range(len(pts)))) / 2
        return pts, area

    def fill(self, P, col, smooth=True, seg=10, op=None, wob=0.0, hatch=1.0, ang=None, edge=None, keep=False, lit=False):
        """hatch：筆觸的濃淡，0 就是只鋪底色。edge：只塗靠邊緣這麼寬的範圍，越靠邊越密（中間留白）。
        夜晚版用：keep 是顏色不要再換，lit 是發亮的東西（月亮、白花、窗戶），底下不透出深藍的紙。"""
        pts, area = self._pts(P, smooth, seg)
        self._now = 'F'
        g = self.grit
        if self.wash and not keep:
            col = self.wash(col)
        if area < 200 * g * g or (isinstance(col, str) and col.startswith('url')):
            self._path(pts, col, op)
            return
        if self.night:       # 深色紙上的色鉛筆：底色壓暗，筆觸比底色亮
            small = max(0.0, 1 - area / (15000 * g * g))      # 小東西少透一點紙色，縮小看才不會糊成一團暗
            self._path(pts, mix(col, self.paper, 0.13 if lit else 0.40 - 0.18 * small), op)
            if hatch:
                self._hatch(pts, area, mix(col, '#FFFFFF', 0.05), ang, hatch * 0.9, op, edge)
            return
        lum = sum(hx(col)) / 765
        white = lum > 0.985
        self._path(pts, self.paper if white else mix(col, self.paper, 0.62 if edge else 0.42 if lum > 0.8 else 0.26), op)
        if not white and hatch:
            self._hatch(pts, area, deeper(col, 0.12) if lum > 0.72 else deeper(col, 0.05), ang, hatch, op, edge)

    def shade(self, P, col, ang=None, power=1.0, smooth=True, edge=None):
        """只塗筆觸、不鋪底色：用來加深一側。"""
        pts, area = self._pts(P, smooth)
        self._hatch(pts, area, self.wash(col) if self.wash else col, ang, power, None, edge)

    def _hatch(self, pts, area, col, ang, power, op, edge=None):
        r, g = self.rnd, self.grit
        xs, ys = [p[0] for p in pts], [p[1] for p in pts]
        x0, y0, x1, y1 = max(min(xs), -20), max(min(ys), -20), min(max(xs), self.w + 20), min(max(ys), self.h + 20)
        if x1 <= x0 or y1 <= y0:
            return
        size = math.sqrt(area)
        gap = max(2.6, min(6.4, size / 34)) * g
        long = max(30.0, min(120.0, size * 0.42)) * g
        E = np.array(pts, dtype=np.float32) if edge else None
        ew = (edge or 0) * self.k
        cx, cy = (x0 + x1) / 2, (y0 + y1) / 2
        no = None
        if self.avoid:
            (ox, oy), k = self.T(self.avoid[:2]), self.k
            no = (ox, oy, self.avoid[2] * k, self.avoid[3] * k)
        layers = ([], [], [])
        # 主要方向一層，再用稍微不同的角度淡淡疊一層
        for turn, sparse in ((0, 1.0), (13, 2.4)):
            a = math.radians((-60 if ang is None else ang) + turn + r.uniform(-5, 5))
            dx, dy = math.cos(a), math.sin(a)
            nx, ny = -dy, dx
            half = (abs(nx) * (x1 - x0) + abs(ny) * (y1 - y0)) / 2      # 垂直筆觸方向的一半寬
            run = (abs(dx) * (x1 - x0) + abs(dy) * (y1 - y0)) / 2       # 筆觸方向的一半長
            t = -half
            while t < half:
                q = -run - r.uniform(0, long)
                while q < run:
                    ln = long * r.uniform(0.55, 1.3)
                    j0, j1, bow = r.uniform(-gap, gap) * 0.6, r.uniform(-gap, gap) * 0.9, r.uniform(-gap, gap)
                    ax, ay = cx + nx * (t + j0) + dx * q, cy + ny * (t + j0) + dy * q
                    bx, by = cx + nx * (t + j1) + dx * (q + ln), cy + ny * (t + j1) + dy * (q + ln)
                    mx, my = (ax + bx) / 2 + nx * bow, (ay + by) / 2 + ny * bow
                    keep = r.random() < 0.95
                    if keep and no:                            # 碰到臉的筆觸：只留臉外面比較長的那一段
                        t0, t1 = outside((ax, ay), (mx, my), (bx, by), no)
                        if t1 - t0 < 0.3:
                            keep = False
                        elif t1 - t0 < 1:
                            (ax, ay), (mx, my), (bx, by) = quad((ax, ay), (mx, my), (bx, by), t0), quad((ax, ay), (mx, my), (bx, by), (t0 + t1) / 2), quad((ax, ay), (mx, my), (bx, by), t1)
                    if keep and E is not None:
                        d = float(np.sqrt(((E - (mx, my)) ** 2).sum(1).min()))
                        keep = r.random() < max(0.0, 1.05 - d / ew) ** 1.4
                    if keep:
                        wd = gap * r.uniform(0.34, 0.80)       # 兩頭尖、中間寬的一筆
                        layers[r.randrange(3)].append('M%.1f %.1fQ%.1f %.1f %.1f %.1fQ%.1f %.1f %.1f %.1fZ' % (
                            ax, ay, mx + nx * wd, my + ny * wd, bx, by, mx - nx * wd, my - ny * wd, ax, ay))
                    q += ln * r.uniform(0.62, 0.95)
                t += gap * sparse * r.uniform(0.7, 1.25)
        self.n += 1
        cid = 'h%d' % self.n
        self.defs.append('<clipPath id="%s"><path d="M%sZ"/></clipPath>' % (cid, 'L'.join('%.1f %.1f' % p for p in pts)))
        o = (1.0 if op is None else op) * power * (1.0 if size < 260 * g else max(0.50, 260 * g / size))      # 大面積塗淡一點，文字才看得清楚
        for L, al in zip(layers, (0.80, 0.60, 0.42)):
            if L:
                self._add('H', '<path d="%s" fill="%s" fill-opacity="%.2f" clip-path="url(#%s)"/>' % (''.join(L), col, min(1, al * o), cid))

    # ---- 鉛筆線：長線拆成幾段短線，來回描兩三遍，段和段之間疊在一起 ----
    def line(self, P, w=3.0, col='#2B2F77', tin=0.22, tout=0.32, seg=14, wob=0.5, press=0.12, curve=0.35,
             smooth=True, minw=0.0, p=0.8, op=None):
        r, k, g = self.rnd, self.k, self.grit
        L, total = resample(spline(P, seg=seg) if smooth else list(P), 3.0 / k)
        length, px = total * k, w * k
        o = 1.0 if op is None else op
        self._now = 'L'
        if isinstance(col, (list, tuple)) and length > 60 * g:      # 顏色照位置固定，拆成幾段也不會跳色
            a, b = L[0], L[-1]
            if math.hypot(b[0] - a[0], b[1] - a[1]) < 0.3 * total:
                xs, ys = [q[0] for q in L], [q[1] for q in L]
                a, b = (min(xs), min(ys)), (max(xs), max(ys))
            col = self.grad(a, b, [self.tone(c) for c in col] if self.tone else col)
        if length < 40 * g or (not smooth and len(P) < 14):      # 短線和有尖角的折線：直接描
            for i in range(1 if length < 22 * g or px < 1.6 * g else 2):
                j = i * 0.8 * g / k * self.loose
                super().line([(x + r.uniform(-j, j), y + r.uniform(-j, j)) for x, y in P], w=max(1.2 * g / k, w * (0.80, 0.45)[i]), col=col,
                             tin=tin * 0.6, tout=tout * 0.8, seg=seg, wob=wob, press=press, curve=curve, smooth=smooth, p=0.62, op=o * (0.95, 0.7)[i])
            self._now = 'F'
            return
        n = len(L)
        passes = 2 if px < 2.4 * g else 3
        for i in range(passes):
            part = (150, 210, 260)[i] * g * r.uniform(0.8, 1.2)
            m = max(1, int(round(length / part)))
            off = 0.0 if i == 0 else self.loose * min(3.4, 1.3 + length * 0.006) * g / k
            for q in range(m):
                a, b = q / m, (q + 1) / m
                over = 0.10 / m if m > 1 else 0.0
                i0, i1 = max(0, int((a - over * r.uniform(0.5, 1.6)) * (n - 1))), min(n - 1, int((b + over * r.uniform(0.5, 1.6)) * (n - 1)))
                S = L[i0:i1 + 1:max(1, (i1 - i0) // 9)]
                if S[-1] != L[i1]:
                    S.append(L[i1])
                if len(S) < 3:
                    continue
                ux, uy = r.uniform(-off, off), r.uniform(-off, off)
                N = normals(S)
                lift = r.uniform(-off, off) * 1.3                    # 收筆時偏離輪廓一點
                S = [(x + ux + N[z][0] * lift * (2 * z / (len(S) - 1) - 1) ** 2, y + uy + N[z][1] * lift * (2 * z / (len(S) - 1) - 1) ** 2)
                     for z, (x, y) in enumerate(S)]
                if length > 90 * g and (q == m - 1 or m == 1):       # 最後一筆多畫出去一點
                    (hx0, hy0), (hx1, hy1) = S[-2], S[-1]
                    d = math.hypot(hx1 - hx0, hy1 - hy0) or 1
                    e = r.uniform(0, 7) * g / k * (0.4 if i == 0 else 1) * self.loose
                    S[-1] = (hx1 + (hx1 - hx0) / d * e, hy1 + (hy1 - hy0) / d * e)
                super().line(S, w=max(1.15 * g / k, w * (0.74, 0.46, 0.36)[i]), col=col, tin=0.10 if m > 1 else tin * 0.6, tout=0.16 if m > 1 else tout * 0.8,
                             seg=6, wob=wob * 0.6 + 0.30 * g / k, press=press + 0.14, curve=curve, p=0.6, op=o * (0.95, 0.75, 0.6)[i])
        self._now = 'F'

    # ---- 輸出 ----
    def svg_of(self, kinds):
        out = self.out
        self.out = [s for s, kd in zip(out, self.kind) if kd in kinds]
        s = self.svg()
        self.out = out
        return s


_noise = {}


def grain(w, h, scale=1.0, seed=3):
    """紙的紋路：粗細兩層雜訊，數值大約 -1 到 1。"""
    key = (w, h, scale, seed)
    if key not in _noise:
        rs = np.random.RandomState(seed)

        def layer(px):
            a = rs.randint(0, 256, (max(2, int(h / px) + 2), max(2, int(w / px) + 2)), dtype=np.uint8)
            return np.asarray(Image.fromarray(a).resize((w, h), Image.BICUBIC), dtype=np.float32) / 127.5 - 1
        _noise[key] = 0.62 * layer(1.5 * scale) + 0.38 * layer(3.6 * scale)
    return _noise[key]


def compose(k, transparent=False, extra='', extra_bg='#FFFFFF'):
    """把底色和筆觸分開轉成圖，再讓筆觸沿著紙紋缺一點一點，就有鉛筆的樣子。extra 是最上面的文字（不加紋路）。"""
    d = pathlib.Path(tempfile.mkdtemp(prefix='sk_'))
    ims = []
    for name, kinds in (('base', 'F'), ('mid', 'FH'), ('full', 'FHL')):
        shot(page(k.svg_of(kinds), k.w, k.h, bg='transparent' if transparent else extra_bg), d / (name + '.png'), k.w, k.h, transparent=transparent)
        a = np.asarray(Image.open(d / (name + '.png')).convert('RGBA'), dtype=np.float32) / 255
        ims.append(np.concatenate([a[..., :3] * a[..., 3:], a[..., 3:]], axis=2))
    base, mid, full = ims
    n = grain(k.w, k.h, k.grit)
    g_h = np.clip(0.74 + 0.50 * n, 0.12, 1.0)[..., None]      # 塗色：紙紋凹下去的地方塗不到
    g_l = np.clip(0.90 + 0.26 * n, 0.50, 1.0)[..., None]      # 線：壓得比較重，只缺一點點
    out = base + (mid - base) * g_h + (full - mid) * g_l
    paper = 1 + 0.018 * n[..., None]
    out[..., :3] = np.clip(out[..., :3] * paper, 0, 1)
    al = np.clip(out[..., 3:], 0, 1)
    rgb = np.where(al > 1e-4, out[..., :3] / np.maximum(al, 1e-4), 1.0)
    im = Image.fromarray((np.clip(np.concatenate([rgb, al], axis=2), 0, 1) * 255 + 0.5).astype(np.uint8), 'RGBA')
    if extra:
        shot(page(extra, k.w, k.h), d / 'txt.png', k.w, k.h, transparent=True)
        im.alpha_composite(Image.open(d / 'txt.png').convert('RGBA'))
    return im if transparent else im.convert('RGB')
