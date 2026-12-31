# -*- coding: utf-8 -*-
"""第六張桌布「氣球花園」：蹲在鬱金香花園裡往上看，花比人高，氣球一顆一顆飛上去。

前景：兩側很高的鬱金香，順著風往同一邊彎。中景：一條一條不同顏色的花田，小路彎到遠處的小屋。遠景：天空、雲、熱氣球。
中間的天空和花田上緣留白，字放在那裡。
"""
import math

from flow import COOL, DAWN, RAINBOW, Band, ramp
from ink import arc, deeper, mix, spline
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET, flower
import movers
import night
import props as P

SEED = 64
NAME, TITLE = 'wall_balloon_garden', '氣球花園'
W, H = 1080, 2400
HZ = 1470
# 氣球飛的路：從花田右邊起來，往左繞，再從上面飄出畫面（熱氣球停在右上，不會撞在一起）
RISE = Band([(860, 1760, 120), (620, 1640, 150), (330, 1520, 170), (130, 1330, 170), (50, 1060, 150), (44, 760, 140), (92, 500, 150), (232, 318, 170), (430, 214, 180), (590, 84, 180), (690, -110, 170), (740, -330, 160)])
PATH, RANGE = RISE, (0.30, 0.985)
MOVERS = [('balloon_lilac', 0.345, 0.35, 0.72, False), ('balloon_coral', 0.415, -0.10, 0.98, False), ('balloon_mint', 0.495, 0.30, 0.84, False), ('balloon_gold', 0.565, -0.35, 0.80, False),
          ('balloon_pink', 0.635, 0.42, 1.04, False), ('balloon_blue', 0.71, -0.10, 1.10, False), ('balloon_lilac', 0.79, 0.25, 0.80, False)]
# App 裡慢慢往前滑的長線：幾條、橫向從哪到哪、沿線從哪到哪、白線占多少、多粗；顏色跟著沿線的位置變
STRANDS = (11, -0.95, 0.95, 0.32, 0.97, 0.30, 1.9)
TINT = lambda s: ramp(RAINBOW, 1.25 - 1.2 * s)
RINGS = ()
VP = (640, HZ - 40)      # 花田的線都往這裡收


def sky(k):
    k.fill([(-10, -10), (W + 10, -10), (W + 10, H + 10), (-10, H + 10)], '#BFE2F8', smooth=False, ang=-15)
    for i, (y, amp, wv, ph, col) in enumerate(((250, 28, 1.1, 2.4, '#D5ECF9'), (640, 32, 1.0, 0.6, '#E4F3FB'), (1060, 26, 1.2, 3.0, '#F3F8F4'), (1330, 16, 1.3, 1.2, '#FFF6E2'))):
        top = [(-40 + 1160 * j / 14, y + amp * math.sin(ph + wv * 6.283 * j / 14)) for j in range(15)]
        k.fill(spline(top, seg=8) + [(W + 40, H + 10), (-40, H + 10)], col, smooth=False, ang=(-10, -17, -13, -10)[i])
    if k.night:
        r = k.rnd
        for i in range(100):
            k.dot(r.uniform(10, W - 10), 14 + 1350 * r.random() ** 1.4, r.choice((1.4, 1.8, 2.2, 3.0)), r.choice((night.MOON, night.MOON_IN, '#FFFFFF')))
    white = dict(fill=night.CLOUD, under=night.CLOUD_UNDER) if k.night else {}
    P.cloud(k, 500, 84, 0.7, line=VIOLET, **(white or dict(under='#E8E2FB')))
    P.cloud(k, 960, 936, 0.7, flip=True, line=ROSE, **white)
    P.cloud(k, 60, 1210, 0.62, line=BLUE, **(white or dict(under='#D8EFFB')))
    P.bird(k, 640, 300, 1.0)
    P.bird(k, 694, 276, 0.75, col=ROSE)


def field(k):
    """遠處的山丘，和一條一條往遠方收的花田。"""
    r = k.rnd
    far = [(-20, HZ - 20), (120, HZ - 58), (300, HZ - 34), (470, HZ - 70), (640, HZ - 44), (820, HZ - 78), (980, HZ - 40), (1100, HZ - 62)]
    k.fill(spline(far, seg=8) + [(1100, HZ + 60), (-20, HZ + 60)], '#C5E3F6', smooth=False, ang=-8)
    k.line(far, w=1.8, col=[VIOLET, BLUE, TEAL], tin=0.05, tout=0.05, wob=0.3)
    near = [(-20, HZ + 14), (200, HZ - 6), (440, HZ + 10), (700, HZ - 12), (900, HZ + 4), (1100, HZ - 10)]
    k.fill(spline(near, seg=8) + [(1100, H + 10), (-20, H + 10)], '#CDEFD9', smooth=False, ang=-12)
    k.line(near, w=2.0, col=[MINT, TEAL, BLUE], tin=0.05, tout=0.05, wob=0.3)
    # 小屋和樹
    P.house(k, 800, HZ + 12, 0.92, roof='#F28FB1', raft=False)
    for x, s, c in ((720, 0.8, '#A8E0C2'), (880, 0.95, '#BDEBD3'), (922, 0.7, '#A8E0C2'), (160, 0.7, '#BDEBD3'), (110, 0.9, '#A8E0C2')):
        with k.push(x, HZ + 10, s):
            k.line([(0, 4), (0, -24)], w=3.0, col=['#B9793A', '#8A5A2B'], tin=0.05, tout=0.1, wob=0.1)
            S = [(-20, -18), (-24, -44), (-8, -70), (10, -68), (24, -42), (18, -18)]
            k.fill(S, c)
            k.line(S, w=2.0, col=[TEAL, MINT], tin=0.1, tout=0.2, wob=0.2)
    # 花田：每一條是一種花的顏色，越近越寬，邊緣是花
    cols = ('#FFB7C8', '#FFE08A', '#CDEFD9', '#FF9C8A', '#D9CCFA', '#BDEBD3', '#FFC9A8', '#FFE3EA', '#A8E0C2', '#FFD66B', '#F28FB1')
    n = len(cols)
    base = [(-1500 + 4300 * i / n) for i in range(n + 1)]
    path = 6      # 這一條是小路

    def at(i, t):
        """第 i 條分界線，t 從遠（0）到近（1）；帶一點彎，像順著風倒過去。"""
        x1 = base[i]
        q = t ** 1.55
        return (VP[0] + (x1 - VP[0]) * (0.05 + 0.95 * q) + 90 * math.sin(3.0 * t) * (1 - t), HZ + 12 + (H + 40 - HZ) * t)
    ts = [j / 12 for j in range(13)]
    for i, c in enumerate(cols):
        L, R = [at(i, t) for t in ts], [at(i + 1, t) for t in ts]
        k.fill(L + R[::-1], '#FFF0CF' if i == path else c, smooth=False, ang=-62 + 7 * i)
        k.line(L, w=2.0, col=[TEAL, MINT, deeper(c, 0.3)], tin=0.3, tout=0.05, wob=0.4)
    for i, c in enumerate(cols):
        if i == path:
            for j in range(26):      # 小路上的石頭
                t = 0.10 + 0.85 * r.random()
                a, b = at(i, t), at(i + 1, t)
                u = r.uniform(0.15, 0.85)
                x, y = a[0] + (b[0] - a[0]) * u, a[1]
                k.line(arc(x, y, 3 + 13 * t, 2 + 6 * t, 190, 350, 6), w=1.4, col=[GOLD, CORAL], tin=0.2, tout=0.3, wob=0.1)
            continue
        green = c in ('#CDEFD9', '#BDEBD3', '#A8E0C2')
        rows = 15
        for j in range(rows):
            t = 0.03 + 0.94 * (j / rows) ** 1.25
            a, b = at(i, t), at(i + 1, t)
            wide = b[0] - a[0]
            size = 3.0 + 30 * t ** 1.4
            m = max(1, int(wide / (size * (2.6 if green else 1.7))))
            for q in range(m):
                x = a[0] + wide * (q + 0.5 + r.uniform(-0.25, 0.25)) / m
                if x < -30 or x > W + 30:
                    continue
                y = a[1] + r.uniform(-4, 4) * (1 + 3 * t)
                if green:
                    k.line([(x, y), (x + size * 0.3, y - size * 0.8), (x + size * 0.7, y - size * 1.2)], w=1.0 + 1.4 * t, col=[TEAL, MINT], tin=0.1, tout=0.5, wob=0.1)
                    k.line([(x, y), (x - size * 0.2, y - size * 0.7), (x - size * 0.1, y - size * 1.1)], w=0.9 + 1.2 * t, col=[MINT, TEAL], tin=0.1, tout=0.5, wob=0.1)
                else:
                    cup(k, x, y, size, c)


def cup(k, x, y, s, col):
    """遠處的鬱金香：一個小杯子。"""
    line = deeper(col, 0.38)
    if s < 6:
        k.dot(x, y - s * 0.6, s * 0.52, mix(col, line, 0.45))
        return
    k.line([(x, y + s * 0.5), (x + s * 0.05, y - s * 0.1)], w=max(1.0, s * 0.09), col=TEAL, wob=0, tin=0.1, tout=0.1)
    S = [(x, y), (x - s * 0.40, y - s * 0.24), (x - s * 0.36, y - s * 0.90), (x - s * 0.13, y - s * 0.62), (x, y - s * 1.02), (x + s * 0.13, y - s * 0.62), (x + s * 0.36, y - s * 0.90), (x + s * 0.40, y - s * 0.24)]
    k.fill(S, mix(col, '#FFFFFF', 0.25), smooth=False)
    k.line([S[0], S[1], S[2], S[3], S[4]], w=max(1.0, s * 0.075), col=[line, CORAL], smooth=False, tin=0.1, tout=0.15, wob=0.1)
    k.line([S[4], S[5], S[6], S[7], S[0]], w=max(1.0, s * 0.075), col=[ROSE, line], smooth=False, tin=0.1, tout=0.15, wob=0.1)


def giant(k, x, y, top, col, bend, s=1.0):
    """比人還高的鬱金香。x, y 是莖的底部，top 是花的高度位置，bend 是被風吹彎多少。"""
    line = deeper(col, 0.36)
    h = y - top
    S = [(x, y), (x + bend * 0.10, y - h * 0.35), (x + bend * 0.42, y - h * 0.72), (x + bend, top)]
    L = spline(S, seg=12)
    wd = 9 * s
    k.fill([(px - wd, py) for px, py in L] + [(px + wd, py) for px, py in L][::-1], '#A8E0C2', smooth=False, ang=-86)
    k.line([(px - wd, py) for px, py in L][::6] + [(L[-1][0] - wd, L[-1][1])], w=2.4, col=['#2F9E77', TEAL], tin=0.05, tout=0.1, wob=0.3)
    k.line([(px + wd, py) for px, py in L][::6] + [(L[-1][0] + wd, L[-1][1])], w=2.2, col=[TEAL, MINT], tin=0.05, tout=0.1, wob=0.3)
    for sg, t0, ln in ((-1, 0.10, 0.52), (1, 0.18, 0.44)):      # 兩片長葉子
        bx, by = L[int(t0 * (len(L) - 1))]
        lh = h * ln
        B = [(bx, by), (bx + sg * 46 * s, by - lh * 0.30), (bx + sg * 70 * s + bend * 0.16, by - lh * 0.70), (bx + sg * 62 * s + bend * 0.40, by - lh)]
        C = [(bx + sg * 62 * s + bend * 0.40, by - lh), (bx + sg * 26 * s + bend * 0.16, by - lh * 0.62), (bx + sg * 10 * s, by - lh * 0.24), (bx, by)]
        k.fill(spline(B, seg=8) + spline(C, seg=8), '#BDEBD3' if sg > 0 else '#A8E0C2', smooth=False, ang=-78)
        k.line(B, w=2.4, col=['#2F9E77', MINT], tin=0.1, tout=0.3, wob=0.3)
        k.line(C, w=2.0, col=[MINT, '#2F9E77'], tin=0.3, tout=0.1, wob=0.3)
        k.line([(bx, by - 6), (bx + sg * 28 * s, by - lh * 0.4), (bx + sg * 56 * s + bend * 0.32, by - lh * 0.86)], w=1.3, col=TEAL, tin=0.2, tout=0.5, wob=0.2)
    with k.push(x + bend, top, s * 1.55, max(-22, min(22, bend * 0.10))):
        A = [(-3, 8), (-30, -10), (-37, -52), (-24, -92), (-6, -58), (0, -10)]
        B = [(3, 8), (30, -10), (37, -52), (24, -92), (6, -58), (0, -10)]
        M = [(0, 10), (-21, -20), (-18, -72), (0, -108), (18, -72), (21, -20)]
        k.fill([(-16, -70), (-9, -104), (4, -84)], mix(col, line, 0.25))
        for Q, c, q in ((A, mix(col, '#FFFFFF', 0.24), (line, ROSE)), (B, mix(col, '#FFFFFF', 0.24), (line, VIOLET))):
            k.fill(Q, c, ang=-70)
            k.line(Q[:4], w=2.0, col=list(q), tin=0.1, tout=0.3, wob=0.2)
            k.line(Q[3:5], w=1.6, col=line, tin=0.3, tout=0.3, wob=0.1)
        k.fill(M, col, ang=-80)
        k.line([M[0], M[1], M[2], M[3]], w=2.1, col=[line, CORAL], tin=0.1, tout=0.25, wob=0.2)
        k.line([M[0], M[5], M[4], M[3]], w=2.1, col=[line, ROSE], tin=0.1, tout=0.25, wob=0.2)
        for dx in (-11, -4, 4, 11):
            k.line([(dx * 0.4, -2), (dx, -40), (dx * 0.66, -84)], w=0.95, col=line, tin=0.2, tout=0.5, wob=0.1)
        for sg in (-1, 1):
            k.line([(sg * 12, -2), (sg * 28, -34), (sg * 27, -70)], w=0.9, col=line, tin=0.2, tout=0.5, wob=0.1)


def airship(k, x, y, r):
    """熱氣球：一片一片不同的顏色，籃子裡坐著一隻小熊。"""
    cols = ('#FF9C8A', '#FFE08A', '#9FE0D6', '#8CC4F2', '#B9A6F5')
    n = len(cols)
    def rim(u, t):      # u 是第幾片，t 從上到下
        a = math.sqrt(max(0.0, 1 - (1 - 2 * t) ** 2)) if t < 0.5 else 1 - 0.68 * (2 * t - 1) ** 1.9      # 上半是圓頂，下半慢慢收進籃子上方的開口
        return (x + r * (2 * u / n - 1) * a, y - r + 2.02 * r * t)
    ts = [(1 - math.cos(math.pi * i / 14)) / 2 for i in range(15)]      # 頂端取密一點，圓頂才會圓
    for i, c in enumerate(cols):
        k.fill([rim(i, t) for t in ts] + [rim(i + 1, t) for t in ts[::-1]], mix(c, '#8E7BE0', 0.16) if k.night else c, smooth=False, ang=-60 - 10 * i, lit=True, keep=True)
    for i in range(n + 1):
        k.line([rim(i, t) for t in ts], w=2.2, col=[ramp(RAINBOW, i / n), ramp(RAINBOW, min(1, i / n + 0.3))], tin=0.1, tout=0.15, wob=0.2)
    for q, t in enumerate((0.42, 0.52)):
        L = [rim(n * i / 10, t + 0.03 * math.sin(i * 1.6)) for i in range(11)]
        k.line(L, w=2.4, col='#FFFFFF' if q else [ROSE, VIOLET], tin=0.05, tout=0.05, wob=0.1)
    a, b = rim(0, 1), rim(n, 1)      # 開口的邊
    k.line([a, (x, a[1] + r * 0.07), b], w=2.4, col=[CORAL, ROSE, VIOLET], tin=0.05, tout=0.05, wob=0.1)
    k.line(arc(x, y - r + 3, r * 0.10, r * 0.05, 0, 340, 10), w=1.8, col=[CORAL, VIOLET], tin=0.1, tout=0.1, wob=0.1)
    bx, by = x, y + r * 1.42
    for dx in (-0.24, 0.24):
        k.line([(x + r * dx * 0.9, y + r * 1.0), (bx + r * dx * 0.8, by)], w=1.4, col=VIOLET, wob=0, tin=0.05, tout=0.05)
    k.fill(arc(bx, by - r * 0.06, r * 0.12, r * 0.12, 0, 340, 12), '#E9B98A')
    for dx in (-0.1, 0.1):
        k.fill(arc(bx + r * dx, by - r * 0.16, r * 0.045, r * 0.045, 0, 340, 8), '#E9B98A')
    k.dot(bx - r * 0.04, by - r * 0.07, 1.8, INDIGO)
    k.dot(bx + r * 0.04, by - r * 0.07, 1.8, INDIGO)
    k.line(arc(bx, by - r * 0.06, r * 0.12, r * 0.12, 150, 390, 10), w=1.4, col='#B9793A', tin=0.1, tout=0.1, wob=0.1)
    k.fill([(bx - r * 0.22, by), (bx + r * 0.22, by), (bx + r * 0.17, by + r * 0.26), (bx - r * 0.17, by + r * 0.26)], '#F6E3BE', smooth=False)
    k.line([(bx - r * 0.23, by), (bx + r * 0.23, by), (bx + r * 0.17, by + r * 0.26), (bx - r * 0.17, by + r * 0.26), (bx - r * 0.23, by)], w=1.9, col=['#B9793A', CORAL], smooth=False, tin=0.05, tout=0.05, wob=0.1)
    k.line([(bx - r * 0.19, by + r * 0.12), (bx + r * 0.19, by + r * 0.13)], w=1.2, col='#B9793A', tin=0.1, tout=0.1, wob=0.1)


def drifting(k):
    for j in range(13):
        s0 = 0.03 + 0.07 * j
        o = 0.33 * j
        RISE.strand(k, s0, min(1.0, s0 + 0.20), -0.9 + 1.8 * ((j * 0.41) % 1), 1.9, [ramp(RAINBOW, (s0 + o) % 1), ramp(RAINBOW, (s0 + o + 0.22) % 1), ramp(RAINBOW, (s0 + o + 0.44) % 1)], wave=0.16, freq=13, ph=j * 1.9, tin=0.4, tout=0.5)
    for s, v, sc, fl in ((0.36, 0.7, 0.9, True), (0.66, 0.7, 0.7, True)):
        x, y = RISE.at(s, v)
        P.swirl(k, x, y, sc, rot=RISE.tangent(s), col=(ramp(DAWN, s), TEAL), flip=fl, w=1.7)
    airship(k, 868, 176, 84)
    for x, y, r, c, tl in ((1044, 262, 27, '#FFE08A', (-12, 100)), (1056, 1176, 19, '#FFB7C8', (-10, 80)), (980, 1372, 17, '#9AD2F2', (8, 60))):
        P.airballoon(k, x, y, r, c, 0, tl)


def foreground(k):
    giant(k, 196, 2440, 1560, '#FFB7C8', 66, 0.86)
    giant(k, 920, 2440, 1640, '#FFD66B', 58, 0.86)
    giant(k, -6, 2440, 1400, '#FF9C8A', 92, 1.0)
    giant(k, 1062, 2440, 1520, '#D9CCFA', 34, 0.95)
    giant(k, 330, 2460, 1900, '#FFE08A', 52, 0.92)
    giant(k, 760, 2460, 1960, '#FF9C8A', 48, 0.92)
    giant(k, 96, 2460, 1840, '#D9CCFA', 48, 1.06)
    giant(k, 1000, 2460, 1980, '#FFB7C8', 44, 1.1)
    giant(k, 540, 2470, 2140, '#FFB7C8', 40, 0.9)
    for x, y in ((250, 2370), (450, 2380), (660, 2372), (880, 2386), (30, 2376)):
        flower(k, x, y, 19, '#FFFFFF', ROSE if x % 4 else VIOLET, GOLD, rot=k.rnd.uniform(0, 70))


def wallpaper(k, moving=True):
    sky(k)
    field(k)
    drifting(k)
    if moving:
        movers.paint(k, PATH, MOVERS)
    foreground(k)
