# -*- coding: utf-8 -*-
"""第四張桌布「月亮花海」：很大的彎月抱著天空，底下是一整片白色的花，風從花海吹上來，帶著花瓣繞到月亮旁邊。

遠景：天空、彎月、淡淡的山丘。中景：一層一層的花田和小風車。前景：很大朵的白花。
中間的天空留得很乾淨，字放在那裡。
"""
import math

from flow import COOL, DAWN, RAINBOW, Band, ramp
from ink import arc, deeper, mix, spline
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET, flower
import movers
import night
import props as P

SEED = 33
NAME, TITLE = 'wall_moon_field', '月亮花海'
W, H = 1080, 2400
# 風：從右下角貼著花田往左，再沿著左邊往上，繞過月亮的背
WIND = Band([(1180, 2160, 420), (900, 2076, 380), (600, 1960, 330), (330, 1800, 280), (150, 1590, 230), (66, 1360, 190), (44, 1130, 160), (60, 900, 130),
             (70, 660, 110), (150, 400, 92), (330, 190, 76), (600, 84, 60), (860, 100, 44), (1090, 190, 30)])
PATH, RANGE = WIND, (0.16, 0.985)
MOVERS = [('petal', 0.20, -0.5, 0.72, True), ('petal', 0.255, 0.5, 0.60, True), ('flower_white', 0.31, -0.1, 0.62, False), ('petal', 0.36, 0.6, 0.66, True), ('petal', 0.42, -0.4, 0.70, True),
          ('flower_pink', 0.48, 0.3, 0.60, False), ('petal', 0.54, -0.5, 0.72, True), ('petal', 0.60, 0.7, 0.66, True), ('petal', 0.67, -0.2, 0.72, True), ('petal', 0.74, 0.8, 0.70, True),
          ('petal', 0.83, -0.3, 0.76, True), ('petal', 0.91, 1.2, 0.84, True)]
# App 裡慢慢往前滑的長線：幾條、橫向從哪到哪、沿線從哪到哪、白線占多少、多粗；顏色跟著沿線的位置變
STRANDS = (13, -0.9, 0.9, 0.12, 0.70, 0.35, 2.0)
TINT = lambda s: ramp(RAINBOW, 0.95 - 0.9 * s)
RINGS = ()
MC, R1, R2, D, AX = (540, 640), 570, 616, 216, 48.0      # 彎月：外圓、內圓，和兩個圓心錯開的方向


def crescent(grow=0.0, n=44):
    """彎月的外緣和內緣（從右上的尖端走到左下的尖端）。grow 是 0 到 1，畫月亮裡面的同心線用。"""
    a = (D * D + R1 * R1 - R2 * R2) / (2 * D)
    fo, fi = math.degrees(math.acos(a / R1)), math.degrees(math.acos((a - D) / R2))
    ox, oy = math.cos(math.radians(AX)), math.sin(math.radians(AX))
    out = [(MC[0] + R1 * math.cos(math.radians(AX - fo - (360 - 2 * fo) * i / n)), MC[1] + R1 * math.sin(math.radians(AX - fo - (360 - 2 * fo) * i / n))) for i in range(n + 1)]
    inn = [(MC[0] + D * ox + R2 * math.cos(math.radians(AX - fi - (360 - 2 * fi) * i / n)), MC[1] + D * oy + R2 * math.sin(math.radians(AX - fi - (360 - 2 * fi) * i / n))) for i in range(n + 1)]
    if grow:
        return [(p[0] + (q[0] - p[0]) * grow, p[1] + (q[1] - p[1]) * grow) for p, q in zip(out, inn)]
    return out, inn


def sky(k):
    k.fill([(-10, -10), (W + 10, -10), (W + 10, H + 10), (-10, H + 10)], '#CFE0FA', smooth=False, ang=-16)
    for i, (y, amp, wv, ph, col) in enumerate(((330, 30, 1.1, 0.4, '#E4F3FB'), (720, 34, 1.0, 2.0, '#EEF1FB'), (1080, 26, 1.2, 3.6, '#F3F0FB'), (1236, 14, 1.4, 1.0, '#FBF0EE'))):
        top = [(-40 + 1160 * j / 14, y + amp * math.sin(ph + wv * 6.283 * j / 14)) for j in range(15)]
        k.fill(spline(top, seg=8) + [(W + 40, H + 10), (-40, H + 10)], col, smooth=False, ang=(-12, -18, -14, -10)[i])
    if k.night:
        r = k.rnd
        for i in range(110):
            k.dot(r.uniform(10, W - 10), 14 + 1240 * r.random() ** 1.3, r.choice((1.4, 1.8, 2.2, 3.0)), r.choice((night.MOON, night.MOON_IN, '#FFFFFF')))


def moon(k):
    out, inn = crescent()
    body, deep = ('#FFF3CC', '#FFE08A') if not k.night else (night.MOON, '#FFDC8C')
    k.fill(out + inn[::-1], body, smooth=False, ang=-38, hatch=0.8, keep=True, lit=True)
    half = crescent(0.62)
    k.fill(half + inn[::-1], deep, smooth=False, ang=-58, hatch=0.8, keep=True, lit=True)
    # 月海：幾個大小不一的圓坑，和由大到小的點
    for g, i, rr in ((0.36, 27, 21), (0.62, 24, 13), (0.30, 21, 12), (0.52, 18, 18), (0.40, 31, 11), (0.70, 30, 9), (0.34, 13, 9)):
        x, y = crescent(g)[i]
        k.fill(arc(x, y, rr, rr * 0.86, 0, 350, 12), mix(deep, '#FFB07A', 0.34), keep=True, lit=True)
        k.line(arc(x, y, rr, rr * 0.86, 170, 330, 8), w=1.8, col=[GOLD, CORAL], tin=0.2, tout=0.35, wob=0.2)
    for g, w, cols in ((0.20, 1.5, DAWN), (0.80, 1.5, RAINBOW)):
        L = crescent(g)
        for a, b in ((4, 17), (15, 30), (28, 41)):
            k.line(L[a:b:2], w=w, col=[ramp(cols, a / 44), ramp(cols, b / 44)], tin=0.3, tout=0.35, wob=0.2)
    for L, cols, w in ((out, RAINBOW, 3.4), (inn, DAWN, 2.8)):
        for a, b in ((0, 13), (11, 26), (24, 37), (35, 45)):
            k.line(L[a:b:2] + ([L[-1]] if b == 45 else []), w=w, col=[ramp(cols, a / 44), ramp(cols, (a + b) / 88), ramp(cols, min(1, b / 44))], tin=0.16, tout=0.2, wob=0.3)
    # 掛在月亮下面的小星星
    for i, dy, rr, c in ((9, 96, 17, '#FFD66B'), (6, 58, 13, '#FFB7C8'), (12, 62, 12, '#9AD2F2')):
        x, y = inn[i]
        k.line([(x, y), (x + 3, y + dy * 0.5), (x, y + dy)], w=1.2, col=[VIOLET, ROSE], tin=0.1, tout=0.1, wob=0.2)
        star(k, x, y + dy + rr * 0.8, rr, c, rot=i * 7)


def star(k, x, y, r, col, rot=0):
    S = [(x + (r if i % 2 == 0 else r * 0.52) * math.cos(math.radians(-90 + rot + i * 36)), y + (r if i % 2 == 0 else r * 0.52) * math.sin(math.radians(-90 + rot + i * 36))) for i in range(10)]
    k.fill(S, col)
    k.line(spline(S, closed=True, seg=5), w=1.8, col=[deeper(col, 0.36), CORAL], smooth=False, tin=0.05, tout=0.08, wob=0.15)


def bloom(k, x, y, r, n=8, rot=0.0, flat=0.66, fill='#FFFFFF', line=VIOLET, core='#FFD66B', fine=True):
    """一朵白花：花瓣一片一片畫，遠的那幾片先畫；每片有兩三條細紋。"""
    order = sorted(range(n), key=lambda i: math.sin(math.radians(rot + 360 * i / n)))
    for i in order:
        a = rot + 360 * i / n + k.rnd.uniform(-5, 5)
        ca, sa = math.cos(math.radians(a)), math.sin(math.radians(a))
        L = r * k.rnd.uniform(0.90, 1.08)

        def at(u, v, ca=ca, sa=sa):
            return (x + u * ca - v * sa, y + (u * sa + v * ca) * flat)
        hw = L * 2.35 / n
        S = [at(L * 0.12, 0), at(L * 0.45, -hw * 0.75), at(L * 0.82, -hw), at(L * 0.99, -hw * 0.42), at(L * 0.94, 0), at(L, hw * 0.40), at(L * 0.82, hw), at(L * 0.45, hw * 0.75)]
        back = i in order[:n // 2]
        if k.night:      # 夜裡的白花：月光下的淡藍、淡紫
            c = mix(('#E3E8FF', '#EBDDF6', '#D9E6FF')[i % 3], '#8E9BE0', 0.42 if back else 0.10)
        else:
            c = mix(fill, ('#D8E2FB', '#FFE3EA', '#E4F3FB')[i % 3], 0.55 if back else 0.18)
        k.fill(S, c, keep=True, lit=True)
        k.line(S[:5], w=max(1.0, r * 0.034), col=[line, mix(line, ROSE, 0.6)], tin=0.15, tout=0.25, wob=0.2)
        k.line([S[0]] + S[:3:-1], w=max(1.0, r * 0.030), col=[line, mix(line, BLUE, 0.6)], tin=0.15, tout=0.3, wob=0.2)
        if fine:
            for v in (-0.35, 0.05, 0.4):
                k.line([at(L * 0.24, hw * v * 0.4), at(L * 0.55, hw * v * 0.9), at(L * 0.80, hw * v)], w=max(0.8, r * 0.014), col=mix(line, '#FFFFFF', 0.25), tin=0.2, tout=0.5, wob=0.1)
    cr = r * 0.23
    k.fill(arc(x, y, cr, cr * flat, 0, 345, 12), core, keep=True, lit=True)
    k.line(arc(x, y, cr, cr * flat, 20, 340, 12), w=max(1.0, r * 0.034), col=[CORAL, GOLD], tin=0.12, tout=0.2, wob=0.15)
    if fine:
        for i in range(7):
            t = i * 0.9
            k.dot(x + cr * 0.55 * math.cos(t), y + cr * 0.55 * math.sin(t) * flat, max(0.9, r * 0.022), CORAL)


def stem(k, x, y, h, lean=0.0, w=4.0):
    g, gl = '#7CC9B4', '#2F8F8A'
    S = [(x, y), (x + lean * h * 0.2, y + h * 0.35), (x + lean * h * 0.3, y + h * 0.7), (x + lean * h * 0.25, y + h)]
    k.line(S, w=w, col=[g, gl], tin=0.05, tout=0.1, wob=0.3)
    for t, sg in ((0.30, 1), (0.48, -1), (0.62, 1)):
        px, py = x + lean * h * (0.2 + 0.1 * t), y + h * t
        for q, ln in ((0.0, 0.30), (0.5, 0.22), (-0.5, 0.20)):      # 細細的羽狀葉
            a = math.radians(-58 + q * 44)
            k.line([(px, py), (px + sg * h * ln * 0.5 * math.cos(a), py + h * ln * 0.5 * math.sin(a) + 4), (px + sg * h * ln * math.cos(a), py + h * ln * math.sin(a))], w=w * 0.42, col=[gl, MINT], tin=0.1, tout=0.5, wob=0.2)


HILLS = ((1392, 12, 1.2, 0.3, '#D8E2FB', -8), (1436, 16, 1.0, 2.2, '#C3D8F8', -10), (1494, 22, 1.3, 4.0, '#A9CDF3', -7), (1560, 28, 1.0, 0.9, '#8CC0EE', -11),
         (1720, 34, 1.2, 2.8, '#74B0E8', -8), (1930, 38, 1.1, 5.0, '#5FA0E0', -10), (2160, 40, 1.0, 1.2, '#4A8FDD', -6))


def ridge(i, x):
    y, amp, wv, ph = HILLS[i][:4]
    return y + amp * math.sin(ph + wv * 6.283 * x / 1100)


def windmill(k, x, y, s):
    """山丘上的小風車。"""
    with k.push(x, y, s):
        k.fill([(-17, 0), (-11, -62), (11, -62), (17, 0)], '#FFF7E6', smooth=False)
        k.fill([(-14, -60), (0, -82), (14, -60)], '#FF9C7A', smooth=False)
        k.line([(-17, 1), (-11, -61)], w=2.0, col=VIOLET, tin=0.1, tout=0.2, wob=0.1)
        k.line([(11, -61), (17, 1)], w=2.0, col=VIOLET, tin=0.1, tout=0.2, wob=0.1)
        k.line([(-15, -60), (0, -83), (15, -60), (-15, -60)], w=2.0, col=CORAL, smooth=False, tin=0.1, tout=0.1, wob=0.1)
        k.fill([(-5, 0), (-5, -16), (5, -16), (5, 0)], '#7FBDF0', smooth=False)
        k.fill([(-4, -42), (4, -42), (4, -32), (-4, -32)], '#FFE9A0', smooth=False)
        k.line([(-4, -42), (4, -42), (4, -32), (-4, -32), (-4, -42)], w=1.1, col=VIOLET, smooth=False, wob=0, tin=0.1, tout=0.1)
        for a, c in ((24, '#FFB7C8'), (114, '#FFD66B'), (204, '#9AD2F2'), (294, '#BDEBD3')):
            with k.push(0, -64, 1, a):
                k.fill([(4, -2), (50, -4), (52, 11), (6, 6)], c, smooth=False)
                k.line([(0, 0), (52, -4), (53, 11), (6, 6)], w=1.7, col=[deeper(c, 0.36), VIOLET], smooth=False, tin=0.05, tout=0.1, wob=0.1)
                for t in (18, 31, 43):
                    k.line([(t, -3), (t + 1, 8)], w=0.9, col=deeper(c, 0.36), wob=0)
        k.dot(0, -64, 3.6, GOLD)


def field(k):
    r = k.rnd
    for i, (y, amp, wv, ph, col, ang) in enumerate(HILLS):
        top = [(-40 + 1160 * j / 16, ridge(i, -40 + 1160 * j / 16)) for j in range(17)]
        k.fill(spline(top, seg=8) + [(W + 40, H + 10), (-40, H + 10)], col, smooth=False, ang=ang)
        k.line(top, w=1.4 + 0.25 * i, col=[ramp(DAWN, 0.2 + 0.1 * i), VIOLET, BLUE, TEAL], tin=0.05, tout=0.05, wob=0.3)
        if i == 0:
            windmill(k, 936, ridge(0, 936) + 3, 0.80)
            P.house(k, 1006, ridge(0, 1006) + 4, 0.42, roof='#F28FB1', raft=False, simple=True)
            P.house(k, 864, ridge(0, 864) + 4, 0.34, roof='#FFD66B', raft=False, simple=True)
        # 順著山丘的風：長弧線
        low = HILLS[i + 1][0] if i + 1 < len(HILLS) else H
        for j in range(5 + i):
            x0, ln, t = r.uniform(-60, 860), r.uniform(180, 420), r.uniform(0.1, 0.9)
            k.line([(x0 + ln * q, ridge(i, x0 + ln * q) + (low - y) * t + 8 * math.sin(q * 5 + j)) for q in (0, 0.25, 0.5, 0.75, 1)], w=1.0 + 0.2 * i,
                   col='#FFFFFF' if j % 3 else [ramp(RAINBOW, r.random()), BLUE], tin=0.35, tout=0.45, wob=0.3)
        # 花：越近越大
        if i == 0:
            continue
        size = (0, 2.6, 4.6, 8.5, 15, 25, 0)[i]
        n = (0, 230, 210, 150, 88, 40, 0)[i]
        spots = sorted(((r.uniform(-10, W + 10), r.random()) for _ in range(n)), key=lambda q: q[1])
        for x, t in spots:
            yy = ridge(i, x) + (low - y + 12) * (0.06 + 0.94 * t)
            q = size * (0.75 + 0.6 * t) * r.uniform(0.8, 1.2)
            if i == 1:
                k.dot(x, yy, q, r.choice(('#FFFFFF', '#FFFFFF', '#FFFFFF', '#FFE3EA', '#FFF1C2')))
            elif i <= 3:
                flower(k, x, yy, q, r.choice(('#FFFFFF', '#FFFFFF', '#FFFFFF', '#FFE3EA')), r.choice((VIOLET, BLUE, ROSE)), GOLD, rot=r.uniform(0, 70))
            else:
                bloom(k, x, yy, q, n=r.choice((6, 7, 8)), rot=r.uniform(0, 50), line=r.choice((VIOLET, BLUE, VIOLET)), fine=q > 20, fill=r.choice(('#FFFFFF', '#FFFFFF', '#FFFFFF', '#FFE3EA')))


def foreground(k):
    r = k.rnd
    near = [(60, 2130, 88, 10), (232, 2236, 74, 26), (420, 2150, 62, 0), (586, 2262, 82, 18), (770, 2166, 66, 40), (948, 2250, 92, 8), (1060, 2104, 62, 30), (330, 2350, 60, 12), (740, 2360, 58, 33), (120, 2372, 58, 5)]
    for x, y, rr, rot in near:
        stem(k, x, y + 6, H + 40 - y, lean=(x - 540) / 2600, w=5.0)
    for x, y, rr, rot in sorted(near, key=lambda q: q[1]):
        bloom(k, x, y, rr, n=8, rot=rot, flat=0.72, line=VIOLET if x % 3 else BLUE)
    for x, y in ((506, 2110), (860, 2080), (160, 2060), (672, 2100)):
        k.line([(x, y + 90), (x + 4, y + 40), (x, y + 8)], w=3.2, col=['#2F8F8A', '#7CC9B4'], tin=0.1, tout=0.1, wob=0.2)
        S = [(x, y + 12), (x - 13, y - 2), (x - 9, y - 26), (x, y - 38), (x + 9, y - 26), (x + 13, y - 2)]      # 花苞
        k.fill(S, '#FFE3EA')
        k.line(S[:4], w=2.0, col=[TEAL, ROSE], tin=0.1, tout=0.3, wob=0.1)
        k.line([S[0], S[5], S[4], S[3]], w=2.0, col=[TEAL, VIOLET], tin=0.1, tout=0.3, wob=0.1)


def wind(k, back):
    """跟著風走的長線。back 是月亮後面的那一段，先畫，月亮才乾淨。"""
    for j in range(15):
        s0 = 0.02 + 0.062 * j
        o = 0.37 * j
        if back != (s0 > 0.50):
            continue
        WIND.strand(k, s0, min(1.0, s0 + 0.22), -0.8 + 1.6 * ((j * 0.37) % 1), 2.2 - 0.9 * s0, [ramp(RAINBOW, (s0 + o) % 1), ramp(RAINBOW, (s0 + o + 0.2) % 1), ramp(RAINBOW, (s0 + o + 0.4) % 1)],
                    wave=0.16, freq=13, ph=j * 1.7, tin=0.4, tout=0.5)
    for s, v, sc, fl in ((0.94, 0.4, 0.6, False),) if back else ((0.30, 0.5, 1.2, False), (0.48, -0.6, 0.9, True)):
        x, y = WIND.at(s, v)
        P.swirl(k, x, y, sc, rot=WIND.tangent(s), col=(ramp(DAWN, s), TEAL), flip=fl, w=1.8)


def wallpaper(k, moving=True):
    sky(k)
    wind(k, True)
    moon(k)
    white = dict(fill=night.CLOUD, under=night.CLOUD_UNDER) if k.night else {}
    P.cloud(k, 26, 1010, 1.0, line=VIOLET, **(white or dict(under='#E8E2FB')))
    P.cloud(k, 984, 936, 0.66, flip=True, line=ROSE, **white)
    P.cloud(k, 990, 70, 0.62, line=GOLD, **(white or dict(under='#FFF0D0')))
    field(k)
    wind(k, False)
    if moving:
        movers.paint(k, PATH, MOVERS)
    foreground(k)
