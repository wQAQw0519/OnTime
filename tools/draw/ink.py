# -*- coding: utf-8 -*-
"""彩色線條插畫的小畫具。

畫出來的線有三個特徵：兩頭尖、粗細會變（轉彎處稍粗）、顏色會沿著線或照位置變。
填色一律平塗，沒有模糊和光暈。輸出 SVG，再用瀏覽器轉成圖片。
"""
import colorsys
import math
import random


def hx(c):
    c = c.lstrip('#')
    return tuple(int(c[i:i + 2], 16) for i in (0, 2, 4))


def xh(r, g, b):
    return '#%02X%02X%02X' % tuple(max(0, min(255, int(round(v)))) for v in (r, g, b))


def mix(a, b, t):
    A, B = hx(a), hx(b)
    return xh(*(A[i] + (B[i] - A[i]) * t for i in range(3)))


def deeper(c, k=0.30):
    """旁邊色塊的「深一階」：變深、變飽和，色相不變。線用這個顏色才不會像黑框。"""
    r, g, b = [v / 255 for v in hx(c)]
    h, l, s = colorsys.rgb_to_hls(r, g, b)
    l2 = max(0.12, l - k * (0.55 + 0.45 * l))
    s2 = min(1.0, s + 0.30 * (1 - s)) if s > 0.06 else s
    r, g, b = colorsys.hls_to_rgb(h, l2, s2)
    return xh(r * 255, g * 255, b * 255)


def spline(P, closed=False, seg=14):
    n = len(P)
    if n < 3 and not closed:
        return list(P)
    out = []

    def pt(i):
        if closed:
            return P[i % n]
        if i < 0:
            return (2 * P[0][0] - P[1][0], 2 * P[0][1] - P[1][1])
        if i >= n:
            return (2 * P[-1][0] - P[-2][0], 2 * P[-1][1] - P[-2][1])
        return P[i]

    for i in (range(n) if closed else range(n - 1)):
        p0, p1, p2, p3 = pt(i - 1), pt(i), pt(i + 1), pt(i + 2)
        for k in range(seg):
            t = k / seg
            t2, t3 = t * t, t * t * t
            out.append(tuple(
                0.5 * (2 * p1[j] + (-p0[j] + p2[j]) * t + (2 * p0[j] - 5 * p1[j] + 4 * p2[j] - p3[j]) * t2
                       + (-p0[j] + 3 * p1[j] - 3 * p2[j] + p3[j]) * t3) for j in (0, 1)))
    if not closed:
        out.append(tuple(P[-1]))
    return out


def resample(L, step):
    d = [0.0]
    for i in range(1, len(L)):
        d.append(d[-1] + math.hypot(L[i][0] - L[i - 1][0], L[i][1] - L[i - 1][1]))
    total = d[-1]
    if total <= 1e-6:
        return [L[0], L[-1]], 0.0
    m = max(2, int(total / step) + 1)
    out, j = [], 0
    for k in range(m + 1):
        s = total * k / m
        while j < len(d) - 2 and d[j + 1] < s:
            j += 1
        seg = d[j + 1] - d[j] or 1
        t = (s - d[j]) / seg
        out.append((L[j][0] + (L[j + 1][0] - L[j][0]) * t, L[j][1] + (L[j + 1][1] - L[j][1]) * t))
    return out, total


def normals(L):
    n = len(L)
    N = []
    for i in range(n):
        a, b = L[max(0, i - 1)], L[min(n - 1, i + 1)]
        dx, dy = b[0] - a[0], b[1] - a[1]
        m = math.hypot(dx, dy) or 1
        N.append((-dy / m, dx / m))
    return N


def arc(cx, cy, rx, ry, a0, a1, n=24, rot=0):
    """橢圓弧上的點，角度用度，0 度朝右、順時針（螢幕座標）。"""
    out = []
    cr, sr = math.cos(math.radians(rot)), math.sin(math.radians(rot))
    for i in range(n + 1):
        a = math.radians(a0 + (a1 - a0) * i / n)
        x, y = rx * math.cos(a), ry * math.sin(a)
        out.append((cx + x * cr - y * sr, cy + x * sr + y * cr))
    return out


class Ink:
    sketchy = False  # sketch.Pencil 會改成 True

    def __init__(self, w, h, seed=7, bg=None):
        self.w, self.h = w, h
        self.rnd = random.Random(seed)
        self.defs, self.out = [], []
        self.n = 0
        self.st = [(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)]
        self.bg = bg
        self.tone = None  # 深色模式用：把線的顏色調亮
        self.wash = None  # 夜景用：把填色換成夜裡的顏色
        self.night = False

    # ---- 位置、大小、旋轉 ----
    def push(self, x=0, y=0, k=1.0, rot=0.0, flip=False):
        a, b, c, d, e, f = self.st[-1]
        r = math.radians(rot)
        co, si = math.cos(r) * k, math.sin(r) * k
        fx = -1 if flip else 1
        m = (co * fx, si * fx, -si, co, x, y)
        self.st.append((a * m[0] + c * m[1], b * m[0] + d * m[1], a * m[2] + c * m[3], b * m[2] + d * m[3],
                        a * m[4] + c * m[5] + e, b * m[4] + d * m[5] + f))
        return self

    def pop(self):
        self.st.pop()

    def __enter__(self):
        return self

    def __exit__(self, *a):
        self.pop()

    def T(self, p):
        a, b, c, d, e, f = self.st[-1]
        return (a * p[0] + c * p[1] + e, b * p[0] + d * p[1] + f)

    @property
    def k(self):
        a, b, c, d, e, f = self.st[-1]
        return math.sqrt(abs(a * d - b * c))

    # ---- 顏色 ----
    def _grad(self, p0, p1, cols):
        self.n += 1
        gid = 'g%d' % self.n
        stops = []
        for i, c in enumerate(cols):
            o, col = c if isinstance(c, tuple) else (i / max(1, len(cols) - 1), c)
            stops.append('<stop offset="%.3f" stop-color="%s"/>' % (o, col))
        self.defs.append('<linearGradient id="%s" gradientUnits="userSpaceOnUse" x1="%.1f" y1="%.1f" x2="%.1f" y2="%.1f">%s</linearGradient>'
                         % (gid, p0[0], p0[1], p1[0], p1[1], ''.join(stops)))
        return 'url(#%s)' % gid

    def grad(self, p0, p1, cols):
        """照位置變色：線畫到哪裡就是那裡的顏色。p0、p1 是這個漸變的頭尾位置。"""
        if self.tone:
            cols = [(c[0], self.tone(c[1])) if isinstance(c, tuple) else self.tone(c) for c in cols]
        return self._grad(self.T(p0), self.T(p1), cols)

    def _path(self, pts, fill, op=None, extra=''):
        d = 'M' + 'L'.join('%.1f %.1f' % p for p in pts) + 'Z'
        o = '' if op is None else ' fill-opacity="%.2f"' % op
        self.out.append('<path d="%s" fill="%s"%s%s/>' % (d, fill, o, extra))

    # ---- 平塗色塊 ----
    def fill(self, P, col, smooth=True, seg=10, op=None, wob=0.0, keep=False, **_):
        """後面多給的 hatch、ang、edge、lit 是給素描筆看的，這支筆一律平塗。keep：夜晚版也用原本的顏色。"""
        L = spline(P, closed=True, seg=seg) if smooth else list(P)
        if wob:
            L = [(x + self.rnd.uniform(-wob, wob), y + self.rnd.uniform(-wob, wob)) for x, y in L]
        self._path([self.T(p) for p in L], self.wash(col) if self.wash and not keep else col, op)

    def shade(self, P, col, smooth=True, **_):
        """加深一側：這支筆是平塗一塊；素描筆會改成一道一道塗。"""
        self.fill(P, col, smooth=smooth)

    # ---- 一筆線 ----
    def line(self, P, w=3.0, col='#2B2F77', tin=0.22, tout=0.32, seg=14, wob=0.5, press=0.12, curve=0.35,
             smooth=True, minw=0.0, p=0.8, op=None):
        if self.tone and not (isinstance(col, str) and col.startswith('url')):
            col = [self.tone(c) for c in col] if isinstance(col, (list, tuple)) else self.tone(col)
        L = spline(P, seg=seg) if smooth else list(P)
        L = [self.T(q) for q in L]
        L, total = resample(L, 2.2)
        if total <= 0:
            return
        n, k, r = len(L), self.k, self.rnd
        N = normals(L)
        f = max(1.0, total / 120.0)
        ph1, ph2, ph3 = r.uniform(0, 6.28), r.uniform(0, 6.28), r.uniform(0, 6.28)
        A = wob * k
        if A:
            for i in range(n):
                t = i / (n - 1)
                edge = min(1.0, t * 6, (1 - t) * 6)
                o = A * edge * (math.sin(6.283 * f * t + ph1) + 0.5 * math.sin(6.283 * 2.3 * f * t + ph2))
                L[i] = (L[i][0] + N[i][0] * o, L[i][1] + N[i][1] * o)
            N = normals(L)
        # 轉彎的地方稍粗
        ang = [0.0] * n
        for i in range(3, n - 3):
            a, b, c = L[i - 3], L[i], L[i + 3]
            v1 = (b[0] - a[0], b[1] - a[1])
            v2 = (c[0] - b[0], c[1] - b[1])
            d1, d2 = math.hypot(*v1) or 1, math.hypot(*v2) or 1
            cs = max(-1, min(1, (v1[0] * v2[0] + v1[1] * v2[1]) / (d1 * d2)))
            ang[i] = math.acos(cs) / ((d1 + d2) / 2)
        W = w * k
        wid = []
        for i in range(n):
            t = i / (n - 1)
            a = 1.0 if tin <= 0 else min(1.0, t / tin)
            b = 1.0 if tout <= 0 else min(1.0, (1 - t) / tout)
            pr = 1 + press * math.sin(6.283 * 0.8 * f * t + ph3)
            cv = 1 + curve * min(1.0, ang[i] * 38 * k)
            wid.append(max(minw * k, W * (a ** p) * (b ** p) * pr * cv))
        left = [(L[i][0] + N[i][0] * wid[i] / 2, L[i][1] + N[i][1] * wid[i] / 2) for i in range(n)]
        right = [(L[i][0] - N[i][0] * wid[i] / 2, L[i][1] - N[i][1] * wid[i] / 2) for i in range(n)]
        if isinstance(col, (list, tuple)):
            p0, p1 = L[0], L[-1]
            if math.hypot(p1[0] - p0[0], p1[1] - p0[1]) < 0.3 * total:
                xs, ys = [q[0] for q in L], [q[1] for q in L]
                p0, p1 = (min(xs), min(ys)), (max(xs), max(ys))
            col = self._grad(p0, p1, col)
        self._path(left + right[::-1], col, op)

    def lines(self, P, n=2, gap=1.6, **kw):
        """同一筆多描一兩次，像手畫時重複拉線。"""
        for i in range(n):
            j = gap if i else 0
            Q = [(x + self.rnd.uniform(-j, j), y + self.rnd.uniform(-j, j)) for x, y in P]
            kw2 = dict(kw)
            if i:
                kw2['w'] = kw.get('w', 3.0) * 0.6
            self.line(Q, **kw2)

    # ---- 小東西 ----
    def dot(self, x, y, r, col, op=None):
        j = r * 0.12
        P = [(x + (r + self.rnd.uniform(-j, j)) * math.cos(a), y + (r + self.rnd.uniform(-j, j)) * math.sin(a))
             for a in [i * 6.283 / 7 for i in range(7)]]
        self.fill(P, col, op=op)

    def ring(self, cx, cy, rx, ry=None, w=2.4, col='#2B2F77', start=None, sweep=335, rot=0, **kw):
        """手畫的圈：一筆畫過去，頭尾不完全接上。"""
        ry = rx if ry is None else ry
        a0 = self.rnd.uniform(0, 360) if start is None else start
        j = rx * 0.03
        P = [(x + self.rnd.uniform(-j, j), y + self.rnd.uniform(-j, j)) for x, y in arc(cx, cy, rx, ry, a0, a0 + sweep, 10, rot)]
        self.line(P, w=w, col=col, **kw)

    def star4(self, x, y, r, col, w=1.8, fill=None):
        """四角星：四條往內彎的線，是畫出來的線，不是發光。"""
        tips = [(x, y - r), (x + r * 0.78, y), (x, y + r), (x - r * 0.78, y)]
        if fill:
            P = []
            for i in range(4):
                a, b = tips[i], tips[(i + 1) % 4]
                P += [a, (x + (a[0] + b[0] - 2 * x) * 0.16, y + (a[1] + b[1] - 2 * y) * 0.16)]
            self.fill(P, fill, smooth=False)
        for i in range(4):
            a, b = tips[i], tips[(i + 1) % 4]
            m = (x + (a[0] + b[0] - 2 * x) * 0.16, y + (a[1] + b[1] - 2 * y) * 0.16)
            self.line([a, m, b], w=w, col=col, tin=0.3, tout=0.3, wob=0, curve=0, seg=8)

    def bubble(self, x, y, r, fill='#D6ECF8', line='#3F7FD9', w=2.0):
        """泡泡：手畫圓圈，裡面一道白邊加一小塊反光，全部平塗。"""
        self.dot(x, y, r, fill)
        self.line(arc(x, y, r * 0.70, r * 0.70, 195, 285, 6), w=max(1.6, r * 0.16), col='#FFFFFF', tin=0.35, tout=0.35, wob=0)
        self.dot(x + r * 0.36, y + r * 0.34, max(1.0, r * 0.10), '#FFFFFF')
        self.ring(x, y, r, w=w, col=line, sweep=330, tin=0.2, tout=0.3, wob=0.3)

    def raw(self, s):
        self.out.append(s)

    def svg(self, inner_only=False):
        body = '<defs>%s</defs>%s%s' % (''.join(self.defs),
                                         ('<rect width="100%%" height="100%%" fill="%s"/>' % self.bg) if self.bg else '',
                                         ''.join(self.out))
        if inner_only:
            return body
        return '<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" viewBox="0 0 %d %d">%s</svg>' % (
            self.w, self.h, self.w, self.h, body)
