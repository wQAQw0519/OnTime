# -*- coding: utf-8 -*-
"""場景裡的小東西：小房子、木筏、小魚、鬱金香、荷葉、雲、浪頭、水紋、紙船、氣球。

全部是細線加平塗；線用旁邊色塊的深一階顏色。
"""
import math

from ink import arc, deeper, mix
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET

WOOD, WOOD_L = '#F3DDB4', '#B9793A'


def ripple(k, x, y, rx, n=3, cols=('#FFFFFF', '#5FA8E3'), flat=0.30, w=2.0):
    """一圈圈水紋：斷開的弧線，從上面斜斜看下去所以是扁的。"""
    for i in range(n):
        r = rx * (0.42 + 0.29 * i)
        c = cols[i % len(cols)]
        a = k.rnd.uniform(-20, 20)
        k.line(arc(x, y, r, r * flat, 195 + a, 338 + a, 8), w=w, col=c, tin=0.3, tout=0.35, wob=0.3)
        k.line(arc(x, y, r, r * flat, 18 + a, 152 + a, 8), w=w * 0.85, col=c, tin=0.35, tout=0.3, wob=0.3)


def curl(k, x, y, s, rot=0, flip=False, line=BLUE, foam='#FFFFFF'):
    """浪頭：從水面拉起來、往前捲的一道線，捲起來的地方是白色碎浪。"""
    with k.push(x, y, s, rot, flip):
        k.fill([(-44, 3), (-24, -9), (-8, -25), (7, -31), (19, -24), (20, -12), (10, -5), (-4, 0), (-22, 6)], foam)
        P = [(-54, 6), (-28, -6), (-9, -25), (7, -32), (19, -25), (21, -13), (13, -6), (5, -9), (4, -16), (10, -19)]
        k.line(P, w=2.3, col=[deeper(line, 0.12), line, TEAL], tin=0.2, tout=0.4, curve=0.5, wob=0.15)
        k.line([(-36, 10), (-14, 5), (4, -2)], w=1.3, col=line, tin=0.3, tout=0.45, wob=0.15)
        k.line([(-22, -4), (-10, -14), (0, -20)], w=1.0, col=TEAL, tin=0.3, tout=0.45, wob=0.1)
        for dx, dy, r in ((29, -30, 3.0), (36, -19, 2.0), (31, -42, 1.8)):
            k.dot(dx, dy, r, foam)
            k.ring(dx, dy, r, w=0.9, col=line, wob=0)


def fish(k, x, y, s=1.0, rot=0, flip=False, fill='#FFC9B8', line=None):
    line = line or deeper(fill, 0.36)
    with k.push(x, y, s, rot, flip):
        body = arc(0, 0, 24, 11, 180, 360, 8) + arc(0, 0, 24, 9, 0, 180, 8)
        k.fill(body, fill, smooth=False)
        k.fill([(-22, 0), (-38, -11), (-33, 0), (-38, 11)], mix(fill, '#FFFFFF', 0.35), smooth=False)
        k.line(arc(0, 0, 24, 11, 178, 362, 8), w=2.0, col=[line, deeper(line, 0.2)], tin=0.15, tout=0.2, wob=0.15)
        k.line(arc(0, 0, 24, 9, 0, 182, 8), w=1.7, col=line, tin=0.2, tout=0.15, wob=0.15)
        k.line([(-22, 0), (-38, -11), (-33, 0), (-38, 11), (-22, 0)], w=1.6, col=line, smooth=False, tin=0.1, tout=0.1, wob=0.1)
        k.dot(13, -2, 2.2, INDIGO)
        for dx in (-2, -10):
            k.line(arc(dx, 0, 6, 7, -70, 70, 5), w=1.1, col=line, tin=0.3, tout=0.3, wob=0)


def house(k, x, y, s=1.0, rot=0, roof='#FF9C7A', wall='#FFF7E6', door='#8CC4F2', raft=True, smoke=True, simple=False):
    """小房子（原點在房子底部中央）。simple 是遠處用的簡化版。"""
    rl, wl = deeper(roof, 0.34), deeper(wall, 0.42)
    with k.push(x, y, s, rot):
        if raft:
            k.fill(arc(0, 6, 62, 15, 0, 350, 14), WOOD)
            k.line(arc(0, 6, 62, 15, -8, 188, 12), w=2.2, col=[WOOD_L, deeper(WOOD_L, 0.2)], tin=0.15, tout=0.2, wob=0.2)
            k.line(arc(0, 6, 62, 15, 196, 346, 10), w=1.5, col=WOOD_L, tin=0.25, tout=0.3, wob=0.2)
            for dx in (-36, -12, 14, 38):
                k.line([(dx - 3, -4), (dx + 3, 17)], w=1.1, col=WOOD_L, tin=0.2, tout=0.4, wob=0)
        k.fill([(-30, 0), (-30, -40), (30, -40), (30, 0)], wall, smooth=False)
        k.fill([(-40, -38), (0, -76), (40, -38)], roof, smooth=False)
        k.line([(-30, 1), (-30, -39)], w=1.9, col=wl, tin=0.1, tout=0.25, wob=0.15)
        k.line([(30, -39), (30, 1)], w=1.9, col=wl, tin=0.1, tout=0.25, wob=0.15)
        k.line([(-31, 0), (31, 1)], w=1.6, col=wl, tin=0.15, tout=0.3, wob=0.15)
        k.line([(-42, -37), (0, -77), (42, -37)], w=2.3, col=[rl, deeper(rl, 0.15)], smooth=False, tin=0.08, tout=0.12, wob=0.15)
        k.line([(-38, -38), (38, -38)], w=1.5, col=rl, tin=0.2, tout=0.3, wob=0.15)
        if not simple:
            for i in range(3):
                yy = -66 + i * 9
                k.line([(-(yy + 78) * 0.8, yy + 3), (0, yy - 2), ((yy + 78) * 0.8, yy + 3)], w=0.9, col=rl, tin=0.3, tout=0.3, wob=0)
            k.fill([(-8, 0), (-8, -22), (0, -27), (8, -22), (8, 0)], door, smooth=False)
            k.line([(-8, 0), (-8, -22), (0, -27), (8, -22), (8, 0)], w=1.5, col=deeper(door, 0.4), smooth=False, tin=0.1, tout=0.1, wob=0)
            k.dot(4, -11, 1.3, GOLD)
            for wx in (-20, 20):
                k.fill([(wx - 6, -30), (wx + 6, -30), (wx + 6, -17), (wx - 6, -17)], '#FFE9A0', smooth=False, lit=True)
                k.line([(wx - 6, -30), (wx + 6, -30), (wx + 6, -17), (wx - 6, -17), (wx - 6, -30)], w=1.2, col=wl, smooth=False, wob=0, tin=0.1, tout=0.1)
                k.line([(wx, -30), (wx, -17)], w=0.9, col=wl, wob=0)
            k.fill([(14, -62), (14, -80), (24, -80), (24, -53)], wall, smooth=False)
            k.line([(14, -63), (14, -80), (24, -80), (24, -54)], w=1.4, col=rl, smooth=False, wob=0, tin=0.1, tout=0.2)
            if smoke:
                k.line([(19, -84), (14, -96), (24, -106), (17, -118), (26, -128), (36, -124), (33, -114)], w=1.7,
                       col=[VIOLET, ROSE, CORAL], tin=0.2, tout=0.5, wob=0.2, curve=0.4)
            # 門口的小花
            k.line([(-22, 0), (-23, -9)], w=1.0, col=MINT, wob=0)
            k.dot(-23, -11, 2.6, ROSE)
        else:
            k.fill([(-5, 0), (-5, -16), (5, -16), (5, 0)], door, smooth=False)


def tulip(k, x, y, h=300, s=1.0, col='#FF9C8A', lean=0.0, leaves=True):
    """鬱金香（原點在莖的底部）：花瓣三片，每片上面有細紋。"""
    line = deeper(col, 0.36)
    g, gl = '#A8E0C2', '#2F9E77'
    with k.push(x, y, s):
        top = (lean * h * 0.35, -h)
        stem = [(0, 0), (lean * h * 0.08, -h * 0.4), (lean * h * 0.25, -h * 0.75), top]
        if leaves:
            for side, lh in ((-1, 0.62), (1, 0.50)):
                tip = (side * h * 0.22 + lean * 20, -h * lh)
                P = [(0, -h * 0.03), (side * h * 0.06, -h * lh * 0.4), (side * h * 0.16, -h * lh * 0.8), tip,
                     (side * h * 0.19, -h * lh * 0.55), (side * h * 0.10, -h * 0.12)]
                k.fill(P, g if side < 0 else mix(g, '#FFFFFF', 0.25))
                k.line(P[:4], w=2.0, col=[gl, MINT], tin=0.1, tout=0.45, wob=0.2)
                k.line([P[3], P[4], P[5], P[0]], w=1.6, col=[MINT, gl], tin=0.4, tout=0.15, wob=0.2)
                k.line([(side * 4, -h * 0.08), (side * h * 0.11, -h * lh * 0.5), (side * h * 0.19, -h * lh * 0.9)], w=1.0, col=gl,
                       tin=0.2, tout=0.5, wob=0.1)
        k.line(stem, w=2.6, col=[gl, MINT], tin=0.05, tout=0.2, wob=0.2)
        k.line([(p[0] + 4, p[1]) for p in stem], w=1.2, col=gl, tin=0.2, tout=0.4, wob=0.2)
        with k.push(top[0], top[1], h / 300.0, lean * 22):
            L = [(-3, 6), (-24, -10), (-29, -50), (-19, -84), (-5, -54), (0, -10)]
            R = [(3, 6), (24, -10), (29, -50), (19, -84), (5, -54), (0, -10)]
            M = [(0, 8), (-16, -20), (-14, -68), (0, -98), (14, -68), (16, -20)]
            k.fill(L, mix(col, '#FFFFFF', 0.22))
            k.fill(R, mix(col, '#FFFFFF', 0.22))
            k.line(L[:4], w=2.0, col=[line, col], tin=0.1, tout=0.35, wob=0.2)
            k.line(R[:4], w=2.0, col=[line, col], tin=0.1, tout=0.35, wob=0.2)
            k.fill(M, col)
            k.line([M[0], M[1], M[2], M[3]], w=2.1, col=[line, deeper(line, 0.15)], tin=0.1, tout=0.3, wob=0.2)
            k.line([M[0], M[5], M[4], M[3]], w=2.1, col=[line, deeper(line, 0.15)], tin=0.1, tout=0.3, wob=0.2)
            for dx in (-9, 0, 9):
                k.line([(dx * 0.4, -4), (dx * 0.8, -36), (dx * 0.55, -76 - (dx == 0) * 10)], w=0.9, col=line, tin=0.2, tout=0.55, wob=0.1)
            for sx in (-1, 1):
                k.line([(sx * 10, -4), (sx * 22, -32), (sx * 22, -64)], w=0.8, col=line, tin=0.25, tout=0.55, wob=0.1)


def lilypad(k, x, y, r, notch=40, col='#BDEBD3', flat=0.42, rot=0, bud=None):
    """荷葉：缺一角的圓，缺口的方向每片不同，像時鐘的指針位置。"""
    line = deeper(col, 0.42)
    with k.push(x, y, 1, rot):
        P = arc(0, 0, r, r * flat, notch + 14, notch + 346, 16)
        k.fill([(0, 0)] + P, col, smooth=False)
        k.line(P, w=2.0, col=[line, TEAL], tin=0.12, tout=0.2, wob=0.25)
        k.line([P[0], (0, 0), P[-1]], w=1.5, col=line, smooth=False, tin=0.2, tout=0.2, wob=0.1)
        for a in range(notch + 60, notch + 330, 55):
            ca, sa = math.cos(math.radians(a)), math.sin(math.radians(a))
            k.line([(r * 0.12 * ca, r * 0.12 * sa * flat), (r * 0.8 * ca, r * 0.8 * sa * flat)], w=0.9, col=line, tin=0.2, tout=0.5, wob=0)
        if bud:
            for a, c in ((-28, mix(bud, '#FFFFFF', 0.3)), (28, mix(bud, '#FFFFFF', 0.3)), (0, bud)):
                with k.push(0, -r * 0.05, r / 60.0, a):
                    B = [(0, 4), (-11, -10), (-7, -30), (0, -40), (7, -30), (11, -10)]
                    k.fill(B, c)
                    k.line(B[:4], w=1.6, col=deeper(bud, 0.36), tin=0.15, tout=0.3, wob=0.1)
                    k.line([B[0], B[5], B[4], B[3]], w=1.6, col=deeper(bud, 0.36), tin=0.15, tout=0.3, wob=0.1)


def cloud(k, x, y, s=1.0, fill='#FFFFFF', under='#FFE3E8', line=CORAL, flip=False):
    with k.push(x, y, s, 0, flip):
        P = [(-92, 12), (-96, -8), (-74, -22), (-58, -18), (-48, -44), (-16, -56), (10, -40), (26, -52), (58, -46), (70, -22),
             (92, -16), (100, 4), (84, 16), (30, 18), (-40, 18)]
        k.fill(P, fill)
        k.fill([(-92, 12), (-70, 2), (-30, 8), (20, 3), (60, 8), (100, 4), (84, 16), (30, 18), (-40, 18)], under)
        k.line(P[1:7], w=1.9, col=[GOLD, line], tin=0.2, tout=0.3, wob=0.25, curve=0.5)
        k.line(P[6:12], w=1.9, col=[line, ROSE], tin=0.3, tout=0.25, wob=0.25, curve=0.5)
        k.line([P[12], P[13], P[14], P[0]], w=1.3, col=ROSE, tin=0.3, tout=0.35, wob=0.25)
        k.line([(-30, -18), (-18, -34), (0, -30), (4, -16), (-8, -10), (-14, -20)], w=1.3, col=line, tin=0.2, tout=0.45, wob=0.1)
        k.line([(36, -22), (50, -30), (60, -20)], w=1.1, col=GOLD, tin=0.3, tout=0.4, wob=0.1)


def bird(k, x, y, s=1.0, col=VIOLET):
    with k.push(x, y, s):
        k.line([(-14, -2), (-7, -9), (0, 0)], w=1.6, col=col, tin=0.3, tout=0.2, wob=0)
        k.line([(0, 0), (8, -10), (16, -4)], w=1.6, col=col, tin=0.2, tout=0.35, wob=0)


def boat(k, x, y, s=1.0, rot=0, fill='#FFFFFF', line=BLUE):
    """紙船。"""
    with k.push(x, y, s, rot):
        k.fill([(-30, -6), (30, -6), (18, 10), (-18, 10)], fill, smooth=False)
        k.fill([(-14, -6), (0, -34), (14, -6)], mix(fill, '#DCEBFF', 0.6), smooth=False)
        k.line([(-31, -6), (31, -7), (18, 10), (-18, 11), (-31, -6)], w=1.8, col=[line, VIOLET], smooth=False, tin=0.08, tout=0.1, wob=0.15)
        k.line([(-14, -6), (0, -35), (14, -6)], w=1.6, col=[VIOLET, ROSE], smooth=False, tin=0.1, tout=0.2, wob=0.15)
        k.line([(0, -34), (0, -6)], w=1.0, col=line, wob=0, tin=0.2, tout=0.3)


def balloon(k, x, y, s=1.0, col='#FFB7C8', string=(8, 90)):
    line = deeper(col, 0.36)
    with k.push(x, y, s):
        k.fill(arc(0, 0, 15, 19, 0, 340, 10), col)
        k.fill([(-9, -8), (-4, -13), (-3, -7), (-8, -2)], '#FFFFFF')
        k.ring(0, 0, 15, 19, w=1.6, col=[line, deeper(line, 0.2)], start=100, sweep=340, wob=0.1)
        k.line([(0, 19), (string[0] * 0.2, string[1] * 0.4), (string[0] * 1.2, string[1] * 0.7), string], w=0.9, col=line, tin=0.1, tout=0.4, wob=0.2)


def swirl(k, x, y, s=1.0, rot=0, col=(VIOLET, BLUE), flip=False, w=1.6):
    """漩渦線：一條長線在尾端捲起來。"""
    with k.push(x, y, s, rot, flip):
        P = [(-90, 14), (-50, 4), (-14, -14), (14, -30), (32, -24), (36, -8), (24, 0), (14, -8), (18, -17)]
        k.line(P, w=w, col=list(col), tin=0.35, tout=0.35, curve=0.5, wob=0.15)


def petal(k, x, y, r, a, fill='#FFFFFF', line=(VIOLET, ROSE)):
    with k.push(x, y, r / 10.0, a):
        S = [(-11, 0), (-3, -6), (8, -5), (11, 0), (7, 5), (-3, 5)]
        k.fill(S, fill)
        k.line(S[:4], w=1.7, col=list(line), tin=0.15, tout=0.25, wob=0.1)
        k.line([S[0], S[5], S[4], S[3]], w=1.5, col=[VIOLET, BLUE], tin=0.15, tout=0.25, wob=0.1)


def butterfly(k, x, y, s=1.0, rot=0, col='#6FB4E8', tip='#4A8FDD', dots='#FFFFFF', left=1.0, right=1.0, line=(BLUE, VIOLET, ROSE)):
    """大蝴蝶：四片翅膀往外張開，翅脈從身體放射出去，邊緣一排小點。left、right 是兩邊看起來多寬（側一點看就窄一點）。"""
    if k.night:      # 夜裡的蝴蝶像提著小燈，顏色留著、只偏一點紫
        col, tip = mix(col, '#8E7BE0', 0.20), mix(tip, '#8E7BE0', 0.20)
    q = dict(keep=True, lit=True)
    with k.push(x, y, s, rot):
        for sg, wide in ((-1, left), (1, right)):
            X = lambda px: sg * px * wide
            up = [(X(3), -8), (X(16), -44), (X(46), -78), (X(82), -84), (X(97), -62), (X(84), -30), (X(56), -6), (X(26), 4), (X(4), 4)]
            lo = [(X(4), 4), (X(30), 8), (X(58), 18), (X(70), 42), (X(58), 66), (X(38), 72), (X(22), 52), (X(8), 24)]
            k.fill(lo, mix(col, '#FFFFFF', 0.10 if k.night else 0.30), **q)
            k.fill([(X(38), 40), (X(56), 34), (X(64), 48), (X(54), 62), (X(38), 64)], tip, **q)
            k.fill(up, col, **q)
            k.fill([(X(58), -82), (X(82), -84), (X(97), -62), (X(84), -30), (X(70), -18), (X(76), -44), (X(74), -66)], tip, **q)
            for a, b in ((X(40), -62), (X(66), -58), (X(70), -36), (X(50), -14)):      # 翅脈
                k.line([(X(5), -5), (a * 0.55, b * 0.52 - 3), (a, b)], w=1.5, col=[line[0], '#FFFFFF'], tin=0.1, tout=0.45, wob=0.1)
            for a, b in ((X(46), 26), (X(50), 46), (X(34), 58)):
                k.line([(X(6), 7), (a * 0.55, b * 0.52 + 2), (a, b)], w=1.4, col=[line[1], '#FFFFFF'], tin=0.1, tout=0.45, wob=0.1)
            for a, b, d in ((78, -74, 3.4), (87, -60, 3.0), (82, -42, 2.6), (58, 44, 2.8), (52, 58, 2.4)):
                k.dot(X(a), b, d, dots)
            k.line(up[:5], w=2.6, col=[line[0], line[1]], tin=0.1, tout=0.2, wob=0.3)
            k.line(up[4:], w=2.4, col=[line[1], line[2]], tin=0.2, tout=0.15, wob=0.3)
            k.line(lo[:5], w=2.3, col=[line[2], line[1]], tin=0.1, tout=0.2, wob=0.3)
            k.line(lo[4:], w=2.1, col=[line[1], line[0]], tin=0.2, tout=0.15, wob=0.3)
        body = [(0, -22), (4, -12), (4, 10), (0, 38), (-4, 10), (-4, -12)]
        k.fill(body, '#FFE08A', **q)
        k.line(body[:4], w=1.9, col=[VIOLET, INDIGO], tin=0.1, tout=0.15, wob=0.1)
        k.line([body[0]] + body[:2:-1], w=1.9, col=[VIOLET, INDIGO], tin=0.1, tout=0.15, wob=0.1)
        for t in (-4, 6, 16):
            k.line([(-3.4, t), (3.4, t + 0.5)], w=1.1, col=CORAL, tin=0.1, tout=0.1, wob=0)
        for sg in (-1, 1):
            k.line([(sg * 1.5, -21), (sg * 9, -40), (sg * 22, -52), (sg * 28, -48)], w=1.5, col=[VIOLET, ROSE], tin=0.05, tout=0.25, wob=0.1)
            k.dot(sg * 28, -48, 2.2, ROSE)


def airballoon(k, x, y, r, col, kind=0, tail=(20, 200), lit=True):
    """一顆氣球：上面有一種小圖案，線在風裡彎彎的。"""
    if k.night:      # 夜裡氣球像一盞一盞小燈籠
        col = mix(col, '#8E7BE0', 0.16)
    line = deeper(col, 0.36)
    k.line([(x, y + r * 1.22), (x + tail[0] * 0.5, y + r * 1.22 + tail[1] * 0.3), (x - tail[0] * 0.3, y + r * 1.22 + tail[1] * 0.65), (x + tail[0], y + r * 1.22 + tail[1])], w=1.5, col=[line, VIOLET, BLUE], tin=0.05, tout=0.4, wob=0.2)
    S = [(x, y - r * 1.12), (x + r * 0.72, y - r * 0.82), (x + r, y - r * 0.08), (x + r * 0.62, y + r * 0.74), (x, y + r * 1.14), (x - r * 0.62, y + r * 0.74), (x - r, y - r * 0.08), (x - r * 0.72, y - r * 0.82)]
    k.fill(S, col, ang=-58, lit=lit, keep=True)
    k.fill([(x - r * 0.12, y + r * 1.24), (x, y + r * 1.10), (x + r * 0.12, y + r * 1.24)], col, smooth=False, lit=lit, keep=True)
    if kind == 1:      # 直紋
        for t in (-0.5, 0, 0.5):
            k.line([(x + r * t * 0.3, y - r * 1.05), (x + r * t * 1.25, y - r * 0.1), (x + r * t * 0.3, y + r * 1.0)], w=max(1.2, r * 0.035), col='#FFFFFF', tin=0.2, tout=0.3, wob=0.1)
    elif kind == 2:    # 圓點
        for a, b in ((-0.4, -0.45), (0.15, -0.65), (0.5, -0.1), (0.0, 0.0), (-0.5, 0.2), (0.25, 0.5), (-0.12, 0.6)):
            k.dot(x + r * a, y + r * b, r * 0.085, '#FFFFFF')
    elif kind == 3:    # 波浪帶
        for t in (-0.25, 0.05, 0.35):
            hw = r * (0.95 - abs(t) * 0.35)
            k.line([(x - hw + 2 * hw * i / 6, y + r * t + (r * 0.09 if i % 2 else -r * 0.09)) for i in range(7)], w=max(1.3, r * 0.045), col=['#FFFFFF', mix(line, '#FFFFFF', 0.4)][int(t > 0) % 2], tin=0.1, tout=0.1, wob=0.1)
    k.line([(x - r * 0.62, y - r * 0.42), (x - r * 0.40, y - r * 0.76), (x - r * 0.10, y - r * 0.92)], w=max(1.6, r * 0.075), col='#FFFFFF', tin=0.2, tout=0.35, wob=0.1)
    O = S + S[:1]
    k.line(O[:4], w=max(1.7, r * 0.045), col=[line, ROSE], tin=0.1, tout=0.2, wob=0.2)
    k.line(O[2:6], w=max(1.7, r * 0.045), col=[ROSE, line, VIOLET], tin=0.2, tout=0.2, wob=0.2)
    k.line(O[4:9], w=max(1.7, r * 0.045), col=[VIOLET, line], tin=0.2, tout=0.1, wob=0.2)


def raft(k, x, y, wide=1.0, ropes=(-104, 104)):
    """小木筏：四根圓木綁在一起，從前面稍微往下看。wide 只拉長木頭，不會變粗。"""
    X = lambda v: v * wide
    with k.push(x, y):
        ripple(k, 0, 26, 196 * wide, 3, cols=('#FFFFFF', '#5FA8E3'), flat=0.17 / wide, w=2.2)
        for x0, yy, x1 in [(-134, -20, 128), (-148, -5, 140), (-140, 11, 150), (-152, 27, 138)]:
            x0, x1, h = X(x0), X(x1), 9.5
            body = [(x0, yy - h), ((x0 + x1) / 2, yy - h - 1), (x1, yy - h), (x1 + 7, yy), (x1, yy + h), ((x0 + x1) / 2, yy + h + 1), (x0, yy + h), (x0 - 7, yy)]
            k.fill(body, WOOD, hatch=0.8, ang=-8)
            k.line([(x0 + 4, yy - h), ((x0 + x1) / 2, yy - h - 1), (x1, yy - h), (x1 + 7, yy), (x1, yy + h)], w=2.0, col=[WOOD_L, deeper(WOOD_L, 0.2)], tin=0.1, tout=0.2, wob=0.4)
            k.line([(x1 - 6, yy + h), ((x0 + x1) / 2, yy + h + 1), (x0, yy + h)], w=2.2, col=[deeper(WOOD_L, 0.2), WOOD_L], tin=0.15, tout=0.1, wob=0.4)
            k.fill(arc(x0, yy, 7, h, 0, 350, 12), mix(WOOD, '#FFFFFF', 0.45), hatch=0)
            k.line(arc(x0, yy, 7, h, -60, 285, 12), w=1.8, col=WOOD_L, tin=0.1, tout=0.2, wob=0.1)
            k.line(arc(x0, yy, 3, 4.4, 20, 300, 8), w=1.1, col=WOOD_L, tin=0.2, tout=0.3, wob=0)
        for rx in ropes:
            for d in (-5, 4):
                k.line([(X(rx) + d, -31), (X(rx) + d + 3, 2), (X(rx) + d - 1, 37)], w=2.2, col=[VIOLET, ROSE], tin=0.15, tout=0.2, wob=0.5)
        for sx, sy, r in ((-176, 34, 4), (-164, 44, 2.8), (168, 36, 3.6), (182, 28, 2.4)):
            k.dot(X(sx), sy, r, '#FFFFFF')
