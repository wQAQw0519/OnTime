# -*- coding: utf-8 -*-
"""第一張桌布「時間的水流」。

從上面斜斜看下去的一片海。遠處是清晨的天空，太陽剛從海平線冒出來；
一條水流從太陽底下出發，往左繞過貓，沿著左邊往下，再從畫面下方繞到右邊流出去，
一路帶著小房子、花和小魚。中間留乾淨給文字。

前景：下方兩個角落的鬱金香和水流近處的大木筏。中景：水流和它帶著的東西。遠景：天空、太陽、雲、小島。
"""
import math

from flow import Band
from ink import Ink, arc, deeper, mix, normals, spline
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET, flower
import movers
import night
import props as P

SEED = 21
NAME, TITLE = 'wall_time_stream', '時間的水流'
W, H = 1080, 2400
HZ = 336  # 海平線
SKY = ['#CFE0FA', '#E6DDF5', '#FBDDE2', '#FFE8CB', '#FFF3C6']
SEA = ['#E4F3FB', '#D5ECF9', '#C5E3F6', '#B3D9F2']
ST = ['#4A8FDD', '#6FB4E8', '#9AD2F2']  # 水流的三條色帶：深、中、淺
PET = (290, 640, 1.7)  # 首頁寵物擺的位置和大小，桌布在這裡把水流繞過牠

# 水流中心線（遠到近）：x, y, 寬度
STREAM = [(806, 340, 6), (700, 372, 18), (540, 392, 34), (350, 440, 64), (205, 545, 104), (150, 715, 140), (196, 905, 166),
          (158, 1105, 186), (62, 1350, 208), (38, 1650, 238), (136, 1930, 280), (420, 2092, 318), (760, 2122, 360), (1150, 2020, 420)]
RAMP = [(0, GOLD), (0.07, CORAL), (0.16, ROSE), (0.28, VIOLET), (0.46, BLUE), (0.72, '#1F5FCF'), (1, '#1B3F9E')]
RAMP3 = [(0, GOLD), (0.14, CORAL), (0.30, ROSE), (0.48, VIOLET), (0.66, BLUE), (0.84, TEAL), (1, MINT)]
WARM = [(0, GOLD), (0.3, CORAL), (0.65, ROSE), (1, VIOLET)]
RAMP2 = [(0, CORAL), (0.12, ROSE), (0.26, VIOLET), (0.42, TEAL), (0.66, BLUE), (1, '#243B94')]


CALM = [(0, TEAL), (0.4, '#5FA8E3'), (0.6, BLUE), (1, '#1B3F9E')]


def ramp(R, s):
    for (a, ca), (b, cb) in zip(R, R[1:]):
        if s <= b:
            return mix(ca, cb, (s - a) / (b - a))
    return R[-1][1]


def geo(seg=22):
    xy = spline([(x, y) for x, y, w in STREAM], seg=seg)
    ww = [p[0] for p in spline([(w, 0) for x, y, w in STREAM], seg=seg)]
    return xy, ww, normals(xy)


GEO = geo()
PATH = Band(STREAM)
# 順著水流漂的小房子、花、小魚和紙船
RANGE = (0.06, 0.74)
MOVERS = [('flower_white', 0.13, 0.35, 0.85, False), ('flower_pink', 0.235, -0.45, 0.82, False), ('house_blue', 0.30, -0.12, 0.54, False), ('flower_cream', 0.375, 0.5, 0.86, False),
          ('boat_white', 0.425, -0.35, 0.62, False), ('flower_white', 0.475, 0.35, 0.88, False), ('fish_pink', 0.515, -0.2, 0.72, True), ('fish_gold', 0.548, 0.42, 0.58, True),
          ('flower_pink', 0.585, -0.55, 0.88, False), ('house_pink', 0.635, 0.05, 0.64, False), ('flower_cream', 0.70, -0.4, 0.92, False)]
# App 裡慢慢往前滑的長線：幾條、橫向從哪到哪、沿線從哪到哪、白線占多少、多粗；顏色跟著沿線的位置變
STRANDS = (16, -0.82, 0.82, 0.02, 0.77, 0.45, 2.3)
TINT = lambda s: ramp(RAMP, s)
RINGS = ((930, 470, 56), (1010, 930, 70), (940, 1560, 84), (620, 520, 40))


def at(s, v):
    """水流上的位置：s 是沿著水流走多遠（0 遠、1 近），v 是橫向（-1 內側、+1 外側）。"""
    xy, ww, N = GEO
    i = max(0, min(len(xy) - 1, int(round(s * (len(xy) - 1)))))
    return (xy[i][0] + N[i][0] * v * ww[i] / 2, xy[i][1] + N[i][1] * v * ww[i] / 2)


def tangent(s):
    xy = GEO[0]
    i = max(1, min(len(xy) - 2, int(round(s * (len(xy) - 1)))))
    return math.degrees(math.atan2(xy[i + 1][1] - xy[i - 1][1], xy[i + 1][0] - xy[i - 1][0]))


def wavy(y, amp, waves, ph, x0=-40, x1=W + 40, n=14):
    return [(x0 + (x1 - x0) * i / n, y + amp * math.sin(ph + waves * 6.283 * i / n)) for i in range(n + 1)]


def below(k, top, col, ang=None):
    k.fill(spline(top, seg=8) + [(W + 60, H + 60), (-60, H + 60)], col, smooth=False, ang=ang)


def sky(k):
    k.fill([(-10, -10), (W + 10, -10), (W + 10, HZ + 10), (-10, HZ + 10)], SKY[0], smooth=False, ang=-22)
    for i, (y, amp, wv, ph) in enumerate(((92, 12, 1.3, 0.4), (170, 10, 1.6, 2.0), (238, 9, 1.2, 4.1), (292, 6, 1.5, 1.2))):
        top = wavy(y, amp, wv, ph)
        below(k, top, SKY[i + 1], ang=(-14, -20, -10, -16)[i])
        # 每層雲氣的邊只勾一小段，不整條描
        a = (i * 5 + 2) % 9
        k.line(top[a:a + 5], w=1.3, col=[mix(SKY[i + 1], ROSE, 0.55), mix(SKY[i + 1], GOLD, 0.6)], tin=0.4, tout=0.4, wob=0.2)
    for x, y, r, c in ((92, 64, 11, VIOLET), (430, 46, 8, BLUE), (1010, 52, 9, VIOLET), (300, 120, 6, ROSE)):
        k.star4(x, y, r, mix(c, '#FFFFFF', 0.25), w=1.5)
    # 太陽：平塗的圓加一圈一圈的線，光芒是一筆一筆畫的短線
    sx, sy, sr = 806, HZ + 4, 84
    k.fill(arc(sx, sy, sr, sr, 0, 350, 20), night.MOON if k.night else '#FFD66B', lit=True)
    k.fill(arc(sx - 10, sy - 6, sr * 0.62, sr * 0.62, 0, 350, 16), night.MOON_IN if k.night else '#FFE7A0', lit=True)
    k.line(arc(sx, sy, sr, sr, 176, 366, 14), w=2.6, col=[GOLD, CORAL, ROSE], tin=0.12, tout=0.15, wob=0.3)
    k.line(arc(sx, sy, sr + 16, sr + 16, 200, 300, 8), w=1.4, col=[CORAL, GOLD], tin=0.35, tout=0.35, wob=0.2)
    k.line(arc(sx, sy, sr + 30, sr + 30, 250, 345, 8), w=1.2, col=[GOLD, ROSE], tin=0.35, tout=0.35, wob=0.2)
    for i, a in enumerate(range(188, 356, 12) if not k.night else ()):      # 月亮不畫光芒
        ca, sa = math.cos(math.radians(a)), math.sin(math.radians(a))
        r0, r1 = sr + 42, sr + (74 if i % 2 == 0 else 60)
        k.line([(sx + r0 * ca, sy + r0 * sa), (sx + r1 * ca, sy + r1 * sa)], w=2.0, col=[GOLD, CORAL], tin=0.2, tout=0.6, wob=0)
    if k.night:      # 滿天的星星：大小不一的小點和幾顆手畫的四角星
        r = k.rnd
        for i in range(64):
            x, y = r.uniform(10, W - 10), 14 + 270 * r.random() ** 1.5
            k.dot(x, y, r.choice((1.4, 1.8, 2.2, 3.0)), r.choice((night.MOON, night.MOON_IN, '#FFFFFF')))
        for x, y, rr, c in ((250, 66, 10, GOLD), (560, 84, 8, BLUE), (700, 40, 10, ROSE), (884, 96, 8, GOLD), (150, 168, 7, MINT), (420, 236, 6, GOLD)):
            k.star4(x, y, rr, mix(c, '#FFFFFF', 0.3), w=1.5)
    white = dict(fill=night.CLOUD, under=night.CLOUD_UNDER) if k.night else {}
    P.cloud(k, 196, 250, 0.92, **white)
    P.cloud(k, 960, 150, 0.74, flip=True, line=ROSE, **white)
    P.cloud(k, 560, 196, 0.46, line=GOLD, **(white or dict(under='#FFF0D0')))
    P.bird(k, 640, 118, 1.0)
    P.bird(k, 688, 92, 0.75, col=ROSE)
    P.bird(k, 330, 176, 0.7, col=BLUE)


def far_land(k):
    isl = [(-40, HZ + 4), (-40, 306), (40, 296), (120, 280), (200, 288), (270, 304), (340, 322), (400, HZ + 4)]
    k.fill(isl, '#BCCBF3', smooth=False)
    k.fill([(-40, HZ + 4), (-40, 322), (60, 312), (150, 318), (250, 328), (300, HZ + 4)], '#A5BDEE', smooth=False)
    k.line(isl[1:7], w=1.6, col=[VIOLET, BLUE], tin=0.15, tout=0.3, wob=0.3)
    for x, y, s, c in ((70, 298, 0.26, '#FF9C7A'), (112, 286, 0.30, '#FFD66B'), (160, 290, 0.24, '#F28FB1'), (212, 296, 0.22, '#FF9C7A')):
        P.house(k, x, y, s, roof=c, raft=False, simple=True)
    for x, h in ((40, 16), (250, 12), (282, 9)):
        k.line([(x, 304 + (x > 200) * 6), (x + 1, 304 + (x > 200) * 6 - h)], w=1.4, col=TEAL, tin=0.1, tout=0.5, wob=0)
        k.dot(x + 1, 304 + (x > 200) * 6 - h, 4.5, '#BDEBD3')
    isl2 = [(900, HZ + 4), (952, 314), (1010, 302), (1070, 306), (1130, 318), (1130, HZ + 4)]
    k.fill(isl2, '#BCCBF3', smooth=False)
    k.line(isl2[:5], w=1.6, col=[BLUE, VIOLET], tin=0.2, tout=0.3, wob=0.3)
    # 燈塔
    k.fill([(1022, 302), (1026, 262), (1038, 262), (1042, 302)], '#FFFFFF', smooth=False)
    k.fill([(1023, 290), (1024, 280), (1040, 280), (1041, 290)], '#FF9C7A', smooth=False)
    k.fill([(1024, 262), (1032, 250), (1040, 262)], '#F2643A', smooth=False)
    k.line([(1022, 302), (1026, 262), (1038, 262), (1042, 302)], w=1.3, col=VIOLET, smooth=False, tin=0.1, tout=0.1, wob=0)
    k.line([(1023, 262), (1032, 249), (1041, 262)], w=1.3, col=deeper(CORAL, 0.2), smooth=False, wob=0)
    P.balloon(k, 136, 222, 0.8, '#FFB7C8', string=(-20, 62))
    P.balloon(k, 100, 240, 0.62, '#FFE08A', string=(12, 46))


def sea(k):
    k.fill([(-10, HZ), (W + 10, HZ), (W + 10, H + 10), (-10, H + 10)], SEA[0], smooth=False, ang=-5)
    # 太陽在水上的倒影：一塊平塗的暖色加幾道短線
    k.fill([(690, HZ), (930, HZ), (900, 366), (846, 388), (770, 388), (716, 366)], '#FFF0CF')
    for y, x0, x1 in ((350, 740, 880), (364, 762, 858), (378, 784, 836)):
        k.line([(x0, y), ((x0 + x1) / 2, y - 2), (x1, y)], w=1.5, col=[GOLD, CORAL], tin=0.35, tout=0.35, wob=0.2)
    k.line([(-10, HZ), (300, HZ - 1), (640, HZ + 1)], w=1.5, col=[VIOLET, BLUE, mix(BLUE, '#FFFFFF', 0.4)], tin=0.1, tout=0.5, wob=0.2)
    k.line([(950, HZ + 1), (1090, HZ)], w=1.4, col=[mix(BLUE, '#FFFFFF', 0.3), VIOLET], tin=0.5, tout=0.1, wob=0.2)
    for i, (y, amp, wv, ph) in enumerate(((760, 16, 1.4, 0.7), (1290, 20, 1.2, 2.6), (1820, 22, 1.5, 4.4))):
        top = wavy(y, amp, wv, ph)
        below(k, top, SEA[i + 1], ang=(-8, -4, -10)[i])
        a = (i * 4 + 5) % 9
        k.line(top[a:a + 5], w=1.4, col='#FFFFFF', tin=0.4, tout=0.4, wob=0.2)
        k.line([(x, yy + 9) for x, yy in top[a + 1:a + 5]], w=1.1, col=mix(SEA[i + 1], BLUE, 0.45), tin=0.4, tout=0.4, wob=0.2)
    # 稀疏的水紋，放在邊上，中間不放
    for x, y, rx in RINGS + ((700, 1900, 96),):
        P.ripple(k, x, y, rx, 3, cols=('#FFFFFF', '#7FB9EA'))


def stream(k):
    xy, ww, N = GEO
    n = len(xy)
    r = k.rnd

    def edge(fn):
        return [at(i / (n - 1), fn(i / (n - 1))) for i in range(n)]

    b1 = lambda s: -0.30 + 0.20 * math.sin(s * 31 + 1) + 0.06 * math.sin(s * 83)
    b2 = lambda s: 0.34 + 0.18 * math.sin(s * 37 + 2.2) + 0.06 * math.sin(s * 97 + 1)
    one = lambda s: 1.0
    for fa, col in ((lambda s: -1.0, ST[2]), (b1, ST[1]), (b2, ST[0])):
        k.fill(edge(fa) + edge(one)[::-1], col, smooth=False, ang=-20, hatch=0.7)

    def kf(s):
        return max(0.34, min(1.25, ww[int(s * (n - 1))] / 170.0))

    # 水流裡的長線：一條一條順著流，顏色從遠處的金、橘、粉紫一路變到近處的藍
    for j in range(58):
        s0 = r.uniform(0, 0.88)
        s1 = min(1.0, s0 + r.uniform(0.10, 0.36))
        v0, ph, dv = r.uniform(-0.9, 0.9), r.uniform(0, 6.28), r.uniform(0.04, 0.12)
        m = 11
        pts = [at(s0 + (s1 - s0) * i / m, v0 + dv * math.sin(14 * (s0 + (s1 - s0) * i / m) + ph)) for i in range(m + 1)]
        R = (RAMP, RAMP2, WARM, RAMP3)[j % 4]
        if s0 < 0.62 and s1 > 0.30:      # 寵物附近只用藍色系的線，免得看起來像從牠身上長出來的
            R = CALM
        col = '#FFFFFF' if j % 3 == 0 else [ramp(R, s0), ramp(R, (s0 + s1) / 2), ramp(R, s1)]
        k.line(pts, w=r.uniform(1.2, 2.7) * kf((s0 + s1) / 2) * (0.8 if j % 3 == 0 else 1), col=col, tin=0.3, tout=0.42, wob=0.2, press=0.1)
    # 水流外面跟著飄的彩色長線，像絲帶
    for j in range(12):
        side = 1 if j % 2 else -1
        s0 = r.uniform(0.03, 0.62)
        s1 = min(1.0, s0 + r.uniform(0.22, 0.42))
        if side < 0 and s0 < 0.64 and s1 > 0.20:      # 寵物下面這一側留乾淨
            s0, s1 = 0.64 + 0.03 * (j // 2), 1.0
        ph, base = r.uniform(0, 6.28), 1.08 + 0.07 * (j // 2)
        m = 12
        pts = [at(s0 + (s1 - s0) * i / m, side * (base + 0.16 * math.sin(8 * (s0 + (s1 - s0) * i / m) + ph) ** 2)) for i in range(m + 1)]
        o = (0.0, 0.34, 0.62, 0.18, 0.48)[j % 5]  # 每條線從彩虹的不同位置開始，相鄰的線顏色才會不一樣
        k.line(pts, w=r.uniform(1.5, 2.4) * max(0.6, kf((s0 + s1) / 2)),
               col=[ramp(RAMP3, (s0 + o) % 1), ramp(RAMP3, ((s0 + s1) / 2 + o) % 1), ramp(RAMP3, (s1 + o) % 1)],
               tin=0.35, tout=0.45, wob=0.2, press=0.12)
    # 兩邊的岸線分好幾筆，筆和筆之間稍微重疊
    for v in (-1.0, 1.0):
        for a, b in ((0.0, 0.3), (0.26, 0.6), (0.56, 0.84), (0.8, 1.0)):
            pts = [at(a + (b - a) * i / 12, v) for i in range(13)]
            k.line(pts, w=2.5 * kf((a + b) / 2), col=[ramp(RAMP, a), ramp(RAMP, (a + b) / 2), ramp(RAMP, b)], tin=0.2, tout=0.25, wob=0.25)
    # 內側岸邊的小刻度，像時鐘的刻度
    for j in range(14):
        s = 0.17 + j * 0.061
        a, b = at(s, -1.16), at(s, -1.16 - (0.22 if j % 3 == 0 else 0.12))
        k.line([a, b], w=1.9 * kf(s), col=ramp(RAMP2, s), tin=0.1, tout=0.6, wob=0)
    # 碎浪：白色小色塊和小點
    for j in range(40):
        s, v = r.uniform(0.3, 1.0), r.choice((-1, 1)) * r.uniform(0.72, 1.04)
        x, y = at(s, v)
        k.dot(x, y, r.uniform(1.6, 5.0) * kf(s), '#FFFFFF')
    # 岸邊的碎浪：一片一片白色小弧形，外面勾一道線
    for v in (-1.0, 1.0):
        s0 = 0.22
        while s0 < 0.985:
            ds = r.uniform(0.012, 0.022)
            if r.random() < 0.46:      # 圓圓的小浪，不要尖
                ds *= 1.25
                hgt = r.uniform(0.05, 0.09) * (0.8 + 60 / max(60, ww[int(s0 * (n - 1))]))
                B = [at(s0 + ds * t, v * (0.97 + hgt * math.sin(math.pi * t) ** 0.55)) for t in (0, 0.12, 0.3, 0.5, 0.7, 0.88, 1)]
                k.fill(B + [at(s0 + ds * 0.5, v * 0.95)], '#FFFFFF')
                k.line(B, w=1.7 * kf(s0), col=[ramp(RAMP, s0), ramp(RAMP2, s0)], tin=0.25, tout=0.3, wob=0.1)
            s0 += ds * 1.15
    # 浪捲起來的地方：一條尾端打圈的線
    for s, v, flip, sc in ((0.33, 1.0, False, 0.42), (0.45, -1.0, True, 0.5), (0.565, 1.0, False, 0.55), (0.79, -1.0, True, 0.8),
                           (0.875, -1.0, True, 0.95), (0.95, -1.0, True, 1.0)):
        x, y = at(s, v * 1.2)
        P.swirl(k, x, y, sc, rot=tangent(s) + (180 if flip else 0), col=(ramp(RAMP, s), TEAL), flip=flip, w=1.9)


def passengers(k):
    # 遠處：小到只剩屋頂和牆
    x, y = at(0.075, 0.0)
    P.house(k, x, y + 2, 0.20, roof='#F28FB1', raft=False, simple=True)
    x, y = at(0.135, 0.1)
    P.house(k, x, y + 3, 0.30, roof='#FF9C7A', simple=True)
    x, y = at(0.205, -0.1)
    P.house(k, x, y + 6, 0.46, rot=-4, roof='#FFD66B', door='#F28FB1', smoke=False)
    P.balloon(k, x + 34, y - 78, 0.6, '#B9A6F5', string=(-22, 46))
    P.lilypad(k, 620, 408, 22, notch=300, bud='#FFB7C8')
    P.lilypad(k, 468, 438, 18, notch=120, col='#CDEFD9')
    P.boat(k, 50, 900, 0.9, rot=-6)
    P.lilypad(k, 52, 1040, 44, notch=210, bud='#FF9C8A')
    P.lilypad(k, 30, 1500, 40, notch=60)
    # 近處：大木筏上的房子、跳起來的魚、荷葉
    x, y = at(0.855, 0.05)
    P.house(k, x, y + 30, 1.5, rot=-3, roof='#FF8F73', door='#7FBDF0')
    P.lilypad(k, x - 128, y + 36, 40, notch=330, col='#CDEFD9', bud='#FFD66B')
    x, y = at(0.925, -0.35)
    P.fish(k, x, y - 26, 1.7, rot=-28, fill='#FF9C8A')
    P.ripple(k, x - 34, y + 22, 58, 3, cols=('#FFFFFF', '#2F6FC9'), w=2.2)
    for dx, dy, rr in ((-66, -30, 4), (-50, -52, 3), (-78, -8, 2.6)):
        k.dot(x + dx, y + dy, rr, '#FFFFFF')
    x, y = at(0.975, 0.25)
    P.boat(k, x, y, 1.5, rot=6, fill='#FFF7E6', line=VIOLET)
    P.lilypad(k, 250, 2000, 50, notch=150, bud='#F28FB1')
    for sx, sy, c in ((560, 2010, GOLD), (890, 1990, '#FFFFFF'), (350, 2150, '#FFFFFF')):
        k.star4(sx, sy, 11, c, w=1.8)
    # 順著水流漂的小花
    for s, v, rr, f, l in ((0.76, -0.2, 15, '#FFF1C2', ROSE), (0.82, 0.6, 16, '#FFFFFF', VIOLET),
                           (0.90, 0.5, 17, '#FFE3EA', ROSE), (0.955, -0.1, 18, '#FFFFFF', CORAL)):
        x, y = at(s, v)
        flower(k, x, y, rr, f, l, GOLD, rot=k.rnd.uniform(0, 70))


def foreground(k):
    # 左下角
    P.tulip(k, -8, 2440, 360, col='#FFB7C8', lean=0.25)
    P.tulip(k, 64, 2450, 470, col='#FF9C8A', lean=-0.12)
    P.tulip(k, 150, 2450, 380, col='#FFD66B', lean=0.3)
    # 右下角
    P.tulip(k, 1086, 2450, 400, col='#FF9C8A', lean=-0.3)
    P.tulip(k, 1010, 2460, 500, col='#FFB7C8', lean=0.1)
    P.tulip(k, 930, 2450, 370, col='#FFD66B', lean=-0.34)
    for x, y, rr, f, l in ((306, 1892, 18, '#E4F3FB', BLUE), (338, 1856, 8, '#FFE3EA', ROSE), (806, 1916, 15, '#E4F3FB', BLUE),
                           (782, 1880, 7, '#FFF1C2', GOLD), (1052, 1790, 12, '#E4F3FB', BLUE)):
        k.bubble(x, y, rr, fill=f, line=l, w=1.8)
    # 右邊中段：只放很少的東西，免得干擾文字
    P.swirl(k, 990, 1010, 0.9, rot=10, col=(BLUE, TEAL), flip=True, w=1.4)
    k.star4(1020, 700, 10, mix(BLUE, '#FFFFFF', 0.2), w=1.5)
    k.star4(960, 1740, 9, mix(VIOLET, '#FFFFFF', 0.2), w=1.5)


def wallpaper(k, moving=True):
    sky(k)
    far_land(k)
    sea(k)
    stream(k)
    passengers(k)
    if moving:
        movers.paint(k, PATH, MOVERS)
    foreground(k)


if __name__ == '__main__':
    import sys
    from render import page, shot
    k = Ink(W, H, seed=21)
    wallpaper(k)
    open(sys.argv[1].replace('.png', '.svg'), 'w', encoding='utf-8').write(k.svg())
    shot(page(k.svg(), W, H), sys.argv[1], W, H)
    print('ok', len(k.out))
