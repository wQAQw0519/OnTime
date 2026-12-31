# -*- coding: utf-8 -*-
"""第五張桌布「水上小城」：從天上斜斜往下看，木筏一塊接一塊，上面蓋著小房子，用小木橋連起來。

沒有地平線，整張都是水：一圈圈水紋從木筏旁邊散開，荷葉和小魚跟著水道走。
小城沿著上方和左邊繞成一個彎，右下角再聚成一群；中間是乾淨的水面，字放在那裡。
"""
import math

from flow import COOL, DAWN, RAINBOW, Band, ramp
from ink import arc, deeper, mix, spline
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET, flower
import movers
import night
import props as P

SEED = 52
NAME, TITLE = 'wall_water_town', '水上小城'
W, H = 1080, 2400
# 水道：從右上角進來，繞過小城旁邊，沿著左邊往下，再從下面流出去
CANAL = Band([(1170, 160, 110), (960, 236, 130), (740, 286, 150), (500, 346, 170), (310, 460, 185), (214, 660, 200), (196, 920, 210), (214, 1200, 230),
              (290, 1500, 270), (450, 1770, 320), (690, 1960, 360), (960, 2090, 400), (1230, 2210, 440)])
PATH, RANGE = CANAL, (0.02, 0.72)
MOVERS = [('fish_coral', 0.095, 0.15, 0.72, True), ('flower_white', 0.165, -0.3, 0.72, False), ('boat_white', 0.225, 0.1, 0.70, False), ('fish_gold', 0.315, 0.2, 0.66, True), ('flower_pink', 0.385, -0.35, 0.74, False),
          ('fish_pink', 0.45, 0.25, 0.72, True), ('fish_coral', 0.49, -0.35, 0.60, True), ('boat_cream', 0.555, 0.0, 0.76, False), ('flower_cream', 0.61, 0.5, 0.78, False), ('fish_gold', 0.67, -0.2, 0.80, True)]
# App 裡慢慢往前滑的長線：幾條、橫向從哪到哪、沿線從哪到哪、白線占多少、多粗；顏色跟著沿線的位置變
STRANDS = (15, -0.86, 0.86, 0.02, 0.74, 0.50, 2.1)
TINT = lambda s: ramp(COOL, 0.1 + 0.6 * s) if s > 0.5 else ramp(RAINBOW, 0.45 + 0.5 * s)
RINGS = ((700, 560, 56), (900, 760, 44), (620, 1010, 50), (960, 1180, 60), (480, 1330, 46), (760, 1420, 64))
WOOD, WOOD_D, WOOD_L = '#F6E3BE', '#E9CB97', '#B9793A'
FLAT = 0.52      # 從斜上方看，圓變成這麼扁


def water(k):
    k.fill([(-10, -10), (W + 10, -10), (W + 10, H + 10), (-10, H + 10)], '#D5ECF9', smooth=False, ang=-9)
    # 深淺不同的大塊水面，邊緣是長弧線
    for pts, col, ang in (([(-20, -20), (1100, -20), (1100, 210), (860, 250), (620, 290), (400, 380), (250, 560), (196, 900), (230, 1300), (330, 1600), (560, 1840), (840, 1700), (1100, 1560), (1100, 2420), (-20, 2420)], '#C5E3F6', -14),
                          ([(-20, -20), (1100, -20), (1100, 120), (800, 170), (520, 220), (270, 330), (130, 560), (90, 900), (120, 1300), (230, 1680), (470, 1960), (780, 1900), (1100, 1760), (1100, 2420), (-20, 2420)], '#9AD2F2', -20),
                          ([(-20, 700), (30, 1000), (40, 1400), (130, 1800), (340, 2120), (700, 2260), (1100, 2230), (1100, 2420), (-20, 2420)], '#6FB4E8', -12),
                          ([(-20, 1500), (60, 1900), (210, 2200), (520, 2360), (900, 2380), (1100, 2350), (1100, 2420), (-20, 2420)], '#4A8FDD', -8)):
        k.fill(pts, col, ang=ang)
    if k.night:
        r = k.rnd
        for i in range(46):      # 星星映在水面上
            x, y = r.uniform(300, W - 20), r.uniform(330, 1500)
            k.line([(x - 7, y), (x + 7, y)], w=1.6, col=night.MOON, tin=0.4, tout=0.4, wob=0)


def rings(k):
    """一圈圈水紋：以木筏為中心往外散，線越往外越斷。"""
    r = k.rnd
    for cx, cy, r0, n, step in ((250, 290, 190, 5, 42), (760, 190, 190, 4, 42), (70, 1130, 150, 6, 44), (820, 1900, 230, 6, 46), (150, 2060, 170, 4, 44), (1010, 560, 60, 3, 26)):
        for i in range(n):
            rr = r0 + step * i
            for j in range(3 + (i % 2)):
                a = r.uniform(0, 360)
                k.line(arc(cx, cy, rr, rr * FLAT, a, a + r.uniform(34, 92), 9), w=2.2 - 0.2 * i, col='#FFFFFF' if (i + j) % 3 else [ramp(COOL, 0.1 * i), ramp(RAINBOW, r.random())], tin=0.35, tout=0.4, wob=0.3)


def deck(k, x, y, w, d, rot=0, planks=6, col=WOOD):
    """一塊木筏：有厚度的平台，木板一條一條。原點在平台中央。"""
    with k.push(x, y, 1, rot):
        hw, hd, t = w / 2, d / 2, 11
        k.fill([(-hw - 6, hd + 2), (hw + 6, hd + 2), (hw - 4, hd + t + 12), (-hw + 4, hd + t + 12)], '#8CC0EE', smooth=False)     # 水裡的影子
        k.fill([(-hw, -hd), (hw, -hd), (hw, hd), (-hw, hd)], col, smooth=False, ang=-3)
        k.fill([(-hw, hd), (hw, hd), (hw - 3, hd + t), (-hw + 3, hd + t)], WOOD_D, smooth=False, ang=-3)
        for i in range(1, planks):
            q = -hw + w * i / planks
            k.line([(q, -hd + 1), (q + 1, hd)], w=1.2, col=WOOD_L, tin=0.1, tout=0.25, wob=0.2)
        k.line([(-hw, -hd), (hw, -hd)], w=2.0, col=[WOOD_L, CORAL], tin=0.1, tout=0.2, wob=0.3)
        k.line([(hw, -hd), (hw, hd), (hw - 3, hd + t)], w=2.0, col=[CORAL, WOOD_L], smooth=False, tin=0.1, tout=0.2, wob=0.2)
        k.line([(-hw, -hd), (-hw, hd), (-hw + 3, hd + t)], w=2.0, col=WOOD_L, smooth=False, tin=0.1, tout=0.2, wob=0.2)
        k.line([(-hw, hd), (hw, hd)], w=1.8, col=WOOD_L, tin=0.1, tout=0.2, wob=0.3)
        k.line([(-hw + 3, hd + t), (hw - 3, hd + t)], w=2.2, col=[BLUE, VIOLET], tin=0.1, tout=0.2, wob=0.3)
        for sx in (-1, 1):      # 角落的木樁
            for sy in (-1, 1):
                px, py = sx * (hw - 7), sy * (hd - 3)
                k.fill([(px - 4, py - 12), (px + 4, py - 12), (px + 4, py + 2), (px - 4, py + 2)], WOOD_D, smooth=False)
                k.line([(px - 4, py + 2), (px - 4, py - 12), (px + 4, py - 12), (px + 4, py + 2)], w=1.3, col=WOOD_L, smooth=False, tin=0.1, tout=0.1, wob=0.1)


def bridge(k, a, b, w=22):
    """小木橋：微微拱起，一片一片的木板。"""
    mx, my = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2 - 12
    L = spline([a, (mx, my), b], seg=12)
    dx, dy = b[0] - a[0], b[1] - a[1]
    n = math.hypot(dx, dy) or 1
    nx, ny = -dy / n * w / 2, dx / n * w / 2 * 0.8
    up, dn = [(x + nx, y + ny) for x, y in L], [(x - nx, y - ny) for x, y in L]
    k.fill(up + dn[::-1], WOOD, smooth=False)
    k.line(up[::4] + [up[-1]], w=2.0, col=[WOOD_L, CORAL], tin=0.1, tout=0.15, wob=0.2)
    k.line(dn[::4] + [dn[-1]], w=2.0, col=[CORAL, WOOD_L], tin=0.1, tout=0.15, wob=0.2)
    for i in range(1, len(L) - 1, 2):
        k.line([up[i], dn[i]], w=1.0, col=WOOD_L, wob=0.1, tin=0.1, tout=0.2)


def cabin(k, x, y, s=1.0, roof='#FF9C7A', wall='#FFF7E6', door='#8CC4F2', side=1, tall=1.0, smoke=False):
    """從斜上方看的小房子：看得到正面、側面和屋頂。原點在正面底部中央。"""
    rl, wl = deeper(roof, 0.34), deeper(wall, 0.42)
    h = 38 * tall
    with k.push(x, y, s, 0, side < 0):
        dx, dy = 34, -17      # 往後退的方向
        k.fill([(24, 0), (24 + dx, dy), (24 + dx, dy - h), (24, -h)], mix(wall, '#D8E2FB', 0.55), smooth=False)
        k.fill([(-24, 0), (24, 0), (24, -h), (0, -h - 26), (-24, -h)], wall, smooth=False)
        k.fill([(0, -h - 30), (dx, -h - 30 + dy), (32 + dx, -h + dy + 4), (30, -h + 5)], roof, smooth=False, ang=-30)
        k.fill([(0, -h - 30), (dx, -h - 30 + dy), (dx - 22, -h + dy + 0), (-30, -h + 5)], mix(roof, '#FFFFFF', 0.28), smooth=False, ang=-70)
        k.line([(-24, -h), (-24, 0), (24, 0), (24 + dx, dy), (24 + dx, dy - h + 4)], w=1.9, col=[wl, VIOLET], smooth=False, tin=0.1, tout=0.15, wob=0.15)
        k.line([(24, 0), (24, -h)], w=1.5, col=wl, tin=0.1, tout=0.2, wob=0.1)
        k.line([(-31, -h + 6), (0, -h - 31), (31, -h + 6)], w=2.3, col=[rl, deeper(rl, 0.15)], smooth=False, tin=0.08, tout=0.12, wob=0.15)
        k.line([(0, -h - 31), (dx, -h - 31 + dy), (33 + dx, -h + dy + 4), (31, -h + 6)], w=2.1, col=[rl, ROSE], smooth=False, tin=0.1, tout=0.12, wob=0.15)
        for t in (0.25, 0.5, 0.75):      # 屋瓦
            k.line([(0 + 31 * t, -h - 31 + 37 * t), (dx + 33 * t, -h - 31 + dy + 35 * t)], w=1.0, col=rl, tin=0.2, tout=0.3, wob=0.1)
        k.fill([(-9, 0), (-9, -20), (0, -26), (9, -20), (9, 0)], door, smooth=False)
        k.line([(-9, 0), (-9, -20), (0, -26), (9, -20), (9, 0)], w=1.5, col=deeper(door, 0.4), smooth=False, tin=0.1, tout=0.1, wob=0)
        k.fill([(34, -10 - 6), (46, -16 - 6), (46, -29 - 4), (34, -23 - 4)], '#FFE9A0', smooth=False, lit=True)
        k.line([(34, -16), (46, -22), (46, -33), (34, -27), (34, -16)], w=1.2, col=wl, smooth=False, tin=0.1, tout=0.1, wob=0)
        k.fill(arc(0, -h - 5, 6, 6, 0, 340, 10), '#FFE9A0', smooth=False, lit=True)
        k.ring(0, -h - 5, 6, 6, w=1.4, col=wl, wob=0)
        if smoke:
            k.fill([(30, -h - 34), (30, -h - 52), (39, -h - 54), (39, -h - 30)], wall, smooth=False)
            k.line([(30, -h - 36), (30, -h - 52), (39, -h - 54), (39, -h - 32)], w=1.4, col=rl, smooth=False, tin=0.1, tout=0.1, wob=0)
            k.line([(35, -h - 58), (30, -h - 70), (40, -h - 80), (33, -h - 92), (42, -h - 102), (52, -h - 98), (49, -h - 88)], w=1.7, col=[VIOLET, ROSE, CORAL], tin=0.2, tout=0.5, wob=0.2)


def tree(k, x, y, s=1.0, col='#BDEBD3'):
    with k.push(x, y, s):
        k.fill([(-11, 2), (11, 2), (8, -12), (-8, -12)], '#FF9C7A', smooth=False)
        k.line([(-11, -12), (-8, 2), (8, 2), (11, -12), (-11, -12)], w=1.5, col=CORAL, smooth=False, tin=0.1, tout=0.1, wob=0.1)
        S = [(-18, -14), (-24, -30), (-14, -46), (2, -52), (18, -42), (23, -26), (15, -13)]
        k.fill(S, col)
        k.line(S, w=1.9, col=[TEAL, MINT], tin=0.1, tout=0.2, wob=0.2)
        for dx, dy in ((-9, -30), (6, -38), (9, -23)):
            k.dot(dx, dy, 2.8, ROSE if s > 0.9 else GOLD)


def lamps(k, a, b, n=5):
    """兩根木樁中間掛一串小燈。"""
    L = spline([a, ((a[0] + b[0]) / 2, max(a[1], b[1]) + 20), b], seg=20)
    k.line([L[0], L[len(L) // 4], L[len(L) // 2], L[3 * len(L) // 4], L[-1]], w=1.2, col=[VIOLET, ROSE], tin=0.05, tout=0.05, wob=0.1)
    for i in range(n):
        x, y = L[int((i + 0.7) * (len(L) - 1) / n)]
        c = ('#FFE9A0', '#FFB7C8', '#9FE0D6')[i % 3]
        k.fill(arc(x, y + 8, 6, 7.5, 0, 340, 10), c, keep=k.night, lit=True)
        k.line(arc(x, y + 8, 6, 7.5, 0, 340, 9), w=1.2, col=deeper(c, 0.36), tin=0.1, tout=0.2, wob=0)


def town_top(k):
    """上方的小城，沿著水道的外側往左下繞。"""
    bridge(k, (156, 372), (120, 440))
    bridge(k, (74, 560), (52, 668))
    deck(k, 92, 494, 176, 104, rot=5, planks=6)
    cabin(k, 70, 512, 1.08, '#FFD66B', side=1, tall=1.1)
    tree(k, 150, 530, 0.84)
    with k.push(0, 78):
        town_far(k)


def town_far(k):
    bridge(k, (366, 176), (462, 128))
    bridge(k, (652, 106), (760, 78))
    deck(k, 880, 66, 250, 70, rot=-5, planks=9)
    cabin(k, 836, 82, 1.0, '#8CC4F2', side=1)
    cabin(k, 940, 74, 0.82, '#FFD66B', side=1)
    deck(k, 556, 112, 220, 74, rot=4, planks=8)
    cabin(k, 520, 128, 1.05, '#F28FB1', smoke=True)
    tree(k, 616, 138, 0.86)
    deck(k, 236, 226, 270, 96, rot=-9, planks=9)
    cabin(k, 176, 240, 1.16, '#FF9C7A')
    cabin(k, 290, 226, 0.92, '#B9A6F5', tall=1.15)
    tree(k, 346, 232, 0.8, '#D3F0D0')
    lamps(k, (352, 160), (470, 86))


def town_left(k):
    deck(k, 40, 744, 150, 96, rot=-3, planks=5)
    cabin(k, 20, 764, 1.06, '#8CC4F2', side=1)
    bridge(k, (60, 800), (76, 916))
    deck(k, 66, 990, 168, 108, rot=4, planks=6)
    cabin(k, 40, 1010, 1.12, '#F28FB1', side=1, smoke=False)
    tree(k, 124, 1024, 0.9)
    bridge(k, (70, 1052), (54, 1180))
    deck(k, 44, 1254, 170, 112, rot=-4, planks=6)
    cabin(k, 26, 1276, 1.2, '#FF9C7A', side=1, tall=1.1)
    lamps(k, (112, 960), (118, 1218), 6)


def town_low(k):
    """右下角的一群，比較近所以比較大。"""
    bridge(k, (700, 1906), (560, 1960), 28)
    bridge(k, (900, 1980), (900, 2090), 30)
    deck(k, 850, 1850, 330, 128, rot=3, planks=11)
    cabin(k, 770, 1872, 1.6, '#FF9C7A', smoke=True)
    cabin(k, 930, 1866, 1.36, '#8CC4F2', tall=1.12)
    tree(k, 1000, 1900, 1.25)
    deck(k, 446, 1990, 230, 116, rot=-6, planks=8)
    cabin(k, 410, 2010, 1.5, '#B9A6F5')
    tree(k, 520, 2020, 1.2, '#D3F0D0')
    deck(k, 900, 2164, 380, 138, rot=-3, planks=12)
    cabin(k, 820, 2190, 1.8, '#FFD66B', tall=1.08)
    cabin(k, 1000, 2176, 1.5, '#F28FB1')
    lamps(k, (560, 1930), (692, 1846), 6)
    cat(k, 542, 2040, 1.15)


def glow(k):
    """夜裡：窗戶的光一條一條映在水面上。"""
    r = k.rnd
    for x, y, n in ((190, 366, 6), (560, 262, 5), (880, 208, 5), (96, 590, 5), (60, 836, 4), (80, 1086, 5), (60, 1350, 5), (440, 2092, 7), (850, 1958, 7)):
        for i in range(n):
            ln = r.uniform(12, 34) * (1 - 0.08 * i)
            cx = x + r.uniform(-60, 60)
            k.line([(cx - ln, y + 9 * i), (cx + ln, y + 9 * i + r.uniform(-1, 1))], w=2.0, col=[night.MOON, '#FFC98A'], tin=0.35, tout=0.35, wob=0.1)


def cat(k, x, y, s=1.0):
    """坐在木筏邊釣魚的貓：整張圖最小的主角。"""
    with k.push(x, y, s):
        k.fill([(-10, 2), (-13, -12), (-8, -24), (6, -24), (11, -12), (9, 2)], '#FFC98A')
        k.line([(-10, 2), (-13, -12), (-8, -24)], w=1.7, col=['#C9762A', CORAL], tin=0.1, tout=0.2, wob=0.1)
        k.line([(9, 2), (11, -12), (6, -24)], w=1.7, col=['#C9762A', CORAL], tin=0.1, tout=0.2, wob=0.1)
        k.line([(-10, 1), (-22, 0), (-27, -8), (-22, -14)], w=3.0, col=['#C9762A', '#FFC98A'], tin=0.05, tout=0.3, wob=0.1)
        k.fill([(-14, -28), (-14, -44), (-7, -38), (6, -38), (13, -44), (13, -28), (6, -21), (-7, -21)], '#FFC98A')
        k.line([(-14, -28), (-14, -45), (-7, -39), (6, -39), (13, -45), (13, -28)], w=1.7, col=['#C9762A', CORAL], smooth=False, tin=0.1, tout=0.1, wob=0.1)
        k.line([(-14, -28), (-7, -21), (6, -21), (13, -28)], w=1.5, col='#C9762A', tin=0.1, tout=0.1, wob=0.1)
        for dx in (-5, 5):
            k.dot(dx, -30, 1.5, INDIGO)
        k.line([(-2, -27), (0, -25.6), (2, -27)], w=1.0, col=INDIGO, wob=0)
        k.line([(8, -14), (30, -34), (54, -42)], w=1.8, col=[WOOD_L, GOLD], tin=0.05, tout=0.2, wob=0.1)
        k.line([(54, -42), (57, -14), (56, 14)], w=1.0, col=VIOLET, tin=0.1, tout=0.1, wob=0.1)
        k.dot(56, 16, 3.0, CORAL)
        P.ripple(k, 56, 18, 17, 2, cols=('#FFFFFF', '#5FA8E3'), flat=FLAT * 0.9, w=1.4)


def leaves(k):
    for x, y, rr, notch, bud, col in ((610, 330, 34, 300, None, '#BDEBD3'), (672, 304, 24, 60, '#FFB7C8', '#CDEFD9'), (1010, 262, 38, 200, None, '#BDEBD3'), (1052, 226, 24, 20, '#FFD66B', '#CDEFD9'),
                                      (222, 1140, 34, 330, None, '#BDEBD3'), (198, 1330, 44, 100, '#FFB7C8', '#CDEFD9'), (262, 1392, 28, 210, None, '#BDEBD3'),
                                      (120, 1620, 62, 320, '#FF9C8A', '#BDEBD3'), (232, 1700, 46, 60, None, '#CDEFD9'), (70, 1770, 50, 180, None, '#BDEBD3'),
                                      (160, 2010, 80, 30, '#FFB7C8', '#BDEBD3'), (290, 2120, 58, 250, None, '#CDEFD9'), (90, 2180, 66, 140, '#FFD66B', '#BDEBD3'),
                                      (560, 2230, 74, 300, '#FFB7C8', '#BDEBD3'), (430, 2320, 92, 70, None, '#CDEFD9'), (690, 2350, 84, 200, '#FF9C8A', '#BDEBD3'), (210, 2330, 88, 330, None, '#BDEBD3'),
                                      (1030, 1440, 36, 80, None, '#BDEBD3'), (1048, 1690, 40, 260, '#FFD66B', '#CDEFD9')):
        P.ripple(k, x, y + 4, rr * 1.7, 3, cols=('#FFFFFF', '#7FB9EA'), flat=FLAT * 0.9, w=1.8)
        P.lilypad(k, x, y, rr, notch=notch, col=col, flat=FLAT, bud=bud)
    for x, y, rr, f, l in ((318, 1560, 14, '#FFFFFF', ROSE), (150, 1870, 18, '#FFE3EA', VIOLET), (610, 2120, 17, '#FFFFFF', BLUE), (330, 2230, 20, '#FFF1C2', CORAL), (820, 2330, 22, '#FFFFFF', ROSE), (1000, 2330, 18, '#FFE3EA', VIOLET)):
        flower(k, x, y, rr, f, l, GOLD, rot=k.rnd.uniform(0, 70))


def current(k):
    """水道裡的長線。"""
    for j in range(22):
        s0 = 0.045 * j
        o = 0.29 * j
        v = -0.9 + 1.8 * ((j * 0.383) % 1)
        CANAL.strand(k, s0, min(1.0, s0 + 0.17), v, 1.5 + 1.2 * s0, '#FFFFFF' if j % 3 == 0 else [ramp(RAINBOW, (s0 + o) % 1), ramp(COOL, (s0 + o * 0.5) % 1)], wave=0.10, freq=15, ph=j * 1.3, tin=0.35, tout=0.45)


def wallpaper(k, moving=True):
    water(k)
    rings(k)
    current(k)
    if k.night:
        glow(k)
    town_top(k)
    town_left(k)
    leaves(k)
    if moving:
        movers.paint(k, PATH, MOVERS)
    town_low(k)
    for x, y, rx in RINGS:      # 中間只有很淡的水紋
        P.ripple(k, x, y, rx, 2, cols=('#FFFFFF',), flat=FLAT * 0.8, w=1.5)
