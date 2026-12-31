# -*- coding: utf-8 -*-
"""一條會變寬的帶子：水流、浪、風都用它。

給中心線（x, y, 寬度，從遠到近），就能問「沿著帶子走到 s、橫向偏 v 的地方在哪裡」。
App 裡慢慢流動的線和漂過去的小東西，也是照同一條中心線走，所以匯出時會把它一起寫給 App。
"""
import math

from ink import mix, normals, spline
from tints import BLUE, CORAL, GOLD, MINT, ROSE, TEAL, VIOLET

RAINBOW = [(0, GOLD), (0.14, CORAL), (0.30, ROSE), (0.48, VIOLET), (0.66, BLUE), (0.84, TEAL), (1, MINT)]
COOL = [(0, TEAL), (0.35, '#5FA8E3'), (0.65, BLUE), (1, '#1B3F9E')]
DAWN = [(0, GOLD), (0.3, CORAL), (0.65, ROSE), (1, VIOLET)]


def ramp(R, s):
    s = max(0.0, min(1.0, s))
    for (a, ca), (b, cb) in zip(R, R[1:]):
        if s <= b:
            return mix(ca, cb, (s - a) / (b - a))
    return R[-1][1]


class Band:
    def __init__(self, points, seg=22):
        self.points = points
        self.xy = spline([(x, y) for x, y, w in points], seg=seg)
        self.ww = [p[0] for p in spline([(w, 0) for x, y, w in points], seg=seg)]
        self.N = normals(self.xy)
        self.n = len(self.xy)

    def at(self, s, v=0.0):
        f = max(0.0, min(1.0, s)) * (self.n - 1)
        i = min(self.n - 2, int(f))
        t = f - i
        p = [(self.xy[j][0] + self.N[j][0] * v * self.ww[j] / 2, self.xy[j][1] + self.N[j][1] * v * self.ww[j] / 2) for j in (i, i + 1)]
        return (p[0][0] + (p[1][0] - p[0][0]) * t, p[0][1] + (p[1][1] - p[0][1]) * t)

    def width(self, s):
        return self.ww[int(max(0.0, min(1.0, s)) * (self.n - 1))]

    def tangent(self, s):
        i = max(1, min(self.n - 2, int(round(s * (self.n - 1)))))
        return math.degrees(math.atan2(self.xy[i + 1][1] - self.xy[i - 1][1], self.xy[i + 1][0] - self.xy[i - 1][0]))

    def edge(self, fn, s0=0.0, s1=1.0, m=None):
        """沿著帶子、橫向位置由 fn(s) 決定的一條線。"""
        m = m or max(6, int(self.n * (s1 - s0)))
        return [self.at(s0 + (s1 - s0) * i / m, fn(s0 + (s1 - s0) * i / m)) for i in range(m + 1)]

    def ribbon(self, k, va, vb, col, s0=0.0, s1=1.0, **kw):
        """帶子裡的一條色帶，va、vb 是兩邊的橫向位置（可以是函式）。"""
        fa = va if callable(va) else (lambda s: va)
        fb = vb if callable(vb) else (lambda s: vb)
        k.fill(self.edge(fa, s0, s1) + self.edge(fb, s0, s1)[::-1], col, smooth=False, **kw)

    def strand(self, k, s0, s1, v, w, col, wave=0.06, freq=14, ph=0.0, m=11, **kw):
        """順著帶子的一條長線。"""
        q = dict(tin=0.3, tout=0.42, wob=0.2, press=0.1)
        q.update(kw)
        k.line([self.at(s0 + (s1 - s0) * i / m, (v(s0 + (s1 - s0) * i / m) if callable(v) else v) + wave * math.sin(freq * (s0 + (s1 - s0) * i / m) + ph))
                for i in range(m + 1)], w=w, col=col, **q)
