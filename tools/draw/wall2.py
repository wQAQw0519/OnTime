# -*- coding: utf-8 -*-
"""第二張桌布「浪的窗口」：站在大浪捲起來的洞裡，往外看清晨的海。

浪從右上角捲過頭頂、沿著左邊往下、再從畫面下方掃回右邊，一層一層的藍，每層的花紋不一樣。
窗口裡是乾淨的天空，遠處有太陽、小島和燈塔；一艘很小的紙船正要滑下來。
前景：下方兩個角落的珊瑚和海草。中景：浪。遠景：窗口外的海和天空。
"""
import math

from flow import COOL, DAWN, RAINBOW, Band, ramp
from ink import Ink, arc, deeper, mix, spline
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET, flower
import movers
import night
import props as P

SEED = 21
NAME, TITLE = 'wall_wave_window', '浪的窗口'
W, H = 1080, 2400
HZ = 1404
# 從浪尖（右上，往下勾）捲過頭頂，沿著左邊往下，再從畫面下方掃出去
WAVE = Band([(884, 372, 8), (968, 330, 44), (1000, 236, 96), (930, 128, 158), (770, 66, 208), (560, 70, 246), (340, 142, 282), (160, 300, 306), (52, 540, 312), (10, 830, 318),
             (12, 1150, 338), (56, 1470, 392), (176, 1770, 470), (430, 2020, 560), (790, 2136, 640), (1240, 2110, 760)])
PATH, RANGE = WAVE, (0.14, 0.82)
MOVERS = [('flower_white', 0.20, -0.30, 0.62, False), ('fish_gold', 0.30, -0.10, 0.50, True), ('flower_pink', 0.385, -0.45, 0.62, False), ('boat_white', 0.46, -0.30, 0.52, False),
          ('fish_pink', 0.545, -0.12, 0.56, True), ('flower_cream', 0.61, -0.52, 0.66, False), ('fish_coral', 0.685, 0.05, 0.56, True), ('boat_cream', 0.765, -0.42, 0.74, False)]
# App 裡慢慢往前滑的長線：幾條、橫向從哪到哪、沿線從哪到哪、白線占多少、多粗；顏色跟著沿線的位置變
STRANDS = (16, -0.42, 0.86, 0.08, 0.84, 0.50, 2.3)
TINT = lambda s: ramp(RAINBOW, 0.35 + 0.55 * s)
RINGS = ((900, 1476, 44), (760, 1600, 60), (1010, 1650, 66))
LIP, PALE, SKYB, LAKE, COBALT, DEEP = '#F4FBFF', '#CDEBFA', '#9AD2F2', '#6FB4E8', '#4A8FDD', '#2F6FC9'


def view(k):
    """窗口外面：天空、海平線、小島。"""
    k.fill([(-10, -10), (W + 10, -10), (W + 10, HZ + 10), (-10, HZ + 10)], '#D5ECF9', smooth=False, ang=-14)
    for y, amp, wv, ph, col, ang in ((430, 26, 1.1, 0.6, '#E4F3FB', -10), (840, 30, 1.0, 2.2, '#EEF1FB', -16), (1286, 14, 1.3, 1.0, '#FBE9E6', -12), (1344, 9, 1.5, 3.0, '#FFE8CB', -14)):
        top = [(-40 + 1160 * i / 14, y + amp * math.sin(ph + wv * 6.283 * i / 14)) for i in range(15)]
        k.fill(spline(top, seg=8) + [(W + 40, HZ + 8), (-40, HZ + 8)], col, smooth=False, ang=ang)
    sx, sy, sr = 890, HZ + 2, 56      # 放右邊：首頁的行程名稱在中間，底下只留天空
    k.fill(arc(sx, sy, sr, sr, 180, 360, 18), night.MOON if k.night else '#FFD66B', smooth=False, lit=True)
    k.line(arc(sx, sy, sr, sr, 178, 364, 14), w=2.4, col=[GOLD, CORAL, ROSE], tin=0.12, tout=0.15, wob=0.2)
    if not k.night:
        for i, a in enumerate(range(192, 354, 16)):
            ca, sa = math.cos(math.radians(a)), math.sin(math.radians(a))
            k.line([(sx + (sr + 14) * ca, sy + (sr + 14) * sa), (sx + (sr + (34 if i % 2 else 26)) * ca, sy + (sr + (34 if i % 2 else 26)) * sa)], w=1.8, col=[GOLD, CORAL], tin=0.2, tout=0.6, wob=0)
    isl = [(286, HZ + 4), (318, 1384), (372, 1366), (436, 1358), (506, 1368), (580, 1384), (650, HZ + 4)]
    k.fill(isl, '#BCCBF3', smooth=False)
    k.fill([(360, HZ + 4), (410, 1388), (490, 1384), (620, HZ + 4)], '#A5BDEE', smooth=False)
    k.line(isl[1:7], w=1.6, col=[VIOLET, BLUE], tin=0.15, tout=0.3, wob=0.3)
    for x, y, s, c in ((398, 1368, 0.24, '#FF9C7A'), (438, 1362, 0.27, '#FFD66B'), (478, 1366, 0.22, '#F28FB1')):
        P.house(k, x, y, s, roof=c, raft=False, simple=True)
    k.fill([(338, 1378), (342, 1332), (354, 1332), (358, 1378)], '#FFFFFF', smooth=False)
    k.fill([(339, 1364), (340, 1352), (356, 1352), (357, 1364)], '#FF9C7A', smooth=False)
    k.fill([(340, 1332), (348, 1318), (356, 1332)], '#F2643A', smooth=False)
    k.line([(338, 1378), (342, 1332), (354, 1332), (358, 1378)], w=1.3, col=VIOLET, smooth=False, tin=0.1, tout=0.1, wob=0)
    # 海
    k.fill([(-10, HZ), (W + 10, HZ), (W + 10, H + 10), (-10, H + 10)], '#D5ECF9', smooth=False, ang=-5)
    k.fill([(810, HZ), (974, HZ), (954, HZ + 34), (904, HZ + 48), (864, HZ + 40), (824, HZ + 28)], '#FFF0CF')
    for y, x0, x1 in ((HZ + 12, 836, 948), (HZ + 25, 852, 930), (HZ + 38, 872, 916)):
        k.line([(x0, y), ((x0 + x1) / 2, y - 2), (x1, y)], w=1.5, col=[GOLD, CORAL], tin=0.35, tout=0.35, wob=0.2)
    k.line([(60, HZ), (820, HZ + 1)], w=1.4, col=[mix(BLUE, '#FFFFFF', 0.4), VIOLET], tin=0.3, tout=0.2, wob=0.2)
    k.line([(960, HZ + 1), (1090, HZ)], w=1.4, col=[VIOLET, BLUE], tin=0.2, tout=0.1, wob=0.2)
    for y, amp, col in ((1520, 12, '#C5E3F6'), (1690, 16, '#B3D9F2')):
        top = [(-40 + 1160 * i / 14, y + amp * math.sin(y + 1.4 * 6.283 * i / 14)) for i in range(15)]
        k.fill(spline(top, seg=8) + [(W + 40, H + 10), (-40, H + 10)], col, smooth=False, ang=-7)
        k.line(top[6:12], w=1.4, col='#FFFFFF', tin=0.4, tout=0.4, wob=0.2)
    for x, y, rx in RINGS:
        P.ripple(k, x, y, rx, 3, cols=('#FFFFFF', '#7FB9EA'))
    if k.night:
        r = k.rnd
        for i in range(60):
            x, y = r.uniform(180, W - 10), 250 + 1000 * r.random() ** 1.3
            k.dot(x, y, r.choice((1.4, 1.8, 2.2)), r.choice((night.MOON, night.MOON_IN, '#FFFFFF')))
    P.bird(k, 930, 286, 1.0)
    P.bird(k, 984, 262, 0.75, col=ROSE)


def stripes():
    """每條色帶的邊界：浪尖那裡全部收在一起，越往浪底分得越開、深色越寬；頭頂留淺色，日期才看得清楚。"""
    def b(top, low, amp, f, ph):
        def fn(s):
            t = max(0.0, min(1.0, (s - 0.34) / 0.5))
            t = t * t * (3 - 2 * t)
            return top + (low - top) * t + amp * math.sin(s * f + ph)
        return fn
    return [b(-0.62, -0.78, 0.05, 17, 0.0), b(-0.20, -0.52, 0.07, 14, 1.3), b(0.16, -0.24, 0.06, 19, 2.2), b(0.52, 0.02, 0.07, 13, 0.7),
            b(0.86, 0.30, 0.05, 16, 3.0), b(1.20, 0.56, 0.06, 12, 1.1), b(1.45, 0.84, 0.05, 15, 2.0)]


BLUES = ('#CDEBFA', '#9AD2F2', '#D8EFFB', '#6FB4E8', '#9AD2F2', '#4A8FDD', '#2F6FC9')


def foam(k, s0, s1, side, size, gap):
    """浪緣的碎浪：一團一團像雲的圓弧，大小不一，中間留一段光滑的邊，才不會像牙齒。"""
    r = k.rnd
    s = s0
    total = sum(math.dist(WAVE.xy[i], WAVE.xy[i + 1]) for i in range(WAVE.n - 1))
    while s < s1:
        n = r.choice((3, 4, 5, 6))
        big = size * r.uniform(0.75, 1.3) * (0.7 + 0.5 * s)
        P, q = [], s
        for i in range(n):
            wd = big * r.uniform(0.8, 1.5) * (1.25 - abs(i - (n - 1) / 2) / n)
            ds = wd / total * 1.5
            hgt = wd * r.uniform(0.34, 0.52)
            for t in (0.06, 0.28, 0.5, 0.72, 0.94):
                w = WAVE.width(q + ds * t) / 2
                P.append(WAVE.at(q + ds * t, side * (1 + (hgt * math.sin(math.pi * t) ** 0.55 - 3) / w)))
            q += ds
        back = [WAVE.at(s + (q - s) * t, side * (1 - (big * (0.42 + 0.16 * math.sin(t * 9))) / (WAVE.width(s) / 2))) for t in (1, 0.8, 0.6, 0.4, 0.2, 0)]
        k.fill(P + back, '#FFFFFF')
        k.line(P, w=2.0, col=[ramp(RAINBOW, s * 0.9 + 0.1), ramp(COOL, s)], tin=0.10, tout=0.14, wob=0.15, curve=0.5)
        for i in range(2):      # 碎浪裡面的小弧線
            c = WAVE.at(s + (q - s) * r.uniform(0.2, 0.8), side * (1 + 2 / (WAVE.width(s) / 2)))
            k.line(arc(c[0], c[1], big * 0.28, big * 0.24, r.uniform(150, 220), r.uniform(330, 400), 6), w=1.2, col=ramp(COOL, s), tin=0.3, tout=0.45, wob=0.1)
        if r.random() < 0.8:
            for i in range(r.choice((1, 2, 3))):
                x, y = WAVE.at(r.uniform(s, q), side * (1 + r.uniform(0.9, 2.0) * big / (WAVE.width(s) / 2)))
                rr = r.uniform(3, 8)
                k.dot(x, y, rr, '#FFFFFF')
                k.ring(x, y, rr, w=1.2, col=ramp(COOL, s), wob=0)
        s = q + r.uniform(*gap)


def cells(k, va, vb, s0, s1, col, n):
    """像細胞的不規則圓塊，貼著色帶排。"""
    r = k.rnd
    for i in range(n):
        s = s0 + (s1 - s0) * (i + r.uniform(0.1, 0.9)) / n
        a, b = va(s), vb(s)
        v = a + (b - a) * r.uniform(0.25, 0.75)
        x, y = WAVE.at(s, v)
        rr = min(26.0, abs(b - a) * WAVE.width(s) / 4) * r.uniform(0.45, 0.95)
        with k.push(x, y, 1, WAVE.tangent(s)):
            C = [(rr * 1.45 * r.uniform(0.8, 1.15) * math.cos(t * 1.0472), rr * r.uniform(0.8, 1.15) * math.sin(t * 1.0472)) for t in range(6)]
            k.fill(C, col[i % len(col)])
            k.line(spline(C + C[:1], seg=8), w=1.5, col='#FFFFFF' if i % 2 else ramp(COOL, s), smooth=False, tin=0.1, tout=0.15, wob=0.1)


def wave(k):
    r = k.rnd
    B = stripes()
    out = lambda s: 1.28
    clip = lambda f: (lambda s: max(-1.0, min(1.28, f(s))))
    WAVE.ribbon(k, -1.0, out, LIP, ang=-24, s0=0.0)
    for f, col in zip(B, BLUES):
        WAVE.ribbon(k, clip(f), out, col, ang=-20, hatch=0.75)
    # 花紋：細胞塊、圓點、長線，各在不同的色帶裡（點線面）
    cells(k, B[1], B[2], 0.50, 0.97, ('#EAF6FD', '#FFE3EA', '#D8EFFB', '#FFF1C2'), 24)
    for j in range(54):
        s = 0.42 + 0.55 * j / 54
        x, y = WAVE.at(s, (B[3](s) + B[4](s)) / 2 + 0.03 * math.sin(j * 1.9))
        k.dot(x, y, 2.6 + 4.2 * (0.5 + 0.5 * math.sin(j * 0.42)), ('#FFFFFF', '#FFE08A', PALE, '#FFC9B8')[j % 4])
    for j in range(66):
        s0 = r.uniform(0.0, 0.84)
        s1 = min(1.0, s0 + r.uniform(0.10, 0.30))
        i = j % 6
        lane = lambda s, i=i, t=r.uniform(0.15, 0.85): max(-0.96, min(1.2, B[i](s) + (B[i + 1](s) - B[i](s)) * t))
        if i in (1, 3) and s1 > 0.45:
            continue
        kf = max(0.5, WAVE.width((s0 + s1) / 2) / 330)
        col = '#FFFFFF' if j % 3 == 0 else [ramp((COOL, RAINBOW, DAWN)[j % 5 % 3], s0), ramp(COOL, (s0 + s1) / 2), ramp(COOL, s1)]
        WAVE.strand(k, s0, s1, lane, r.uniform(1.3, 2.6) * kf, col, wave=0.012, ph=r.uniform(0, 6.28))
    # 色帶的交界各描一筆，顏色從金、粉紫一路變到藍
    for i, f in enumerate(B[:6]):
        for a, b in ((0.0, 0.30), (0.26, 0.56), (0.52, 0.80), (0.76, 1.0)):
            if f((a + b) / 2) < 1.15:
                WAVE.strand(k, a, b, f, 2.4, [ramp(RAINBOW, a + i * 0.12), ramp(RAINBOW, (a + b) / 2 + i * 0.1), ramp(COOL, b)], wave=0, m=16, tin=0.2, tout=0.25)
    # 浪尖那一小段的外緣
    WAVE.strand(k, 0.0, 0.24, 1.0, 2.6, [CORAL, ROSE, VIOLET], wave=0, m=14, tin=0.1, tout=0.4)
    foam(k, 0.02, 0.985, -1, 46, (0.012, 0.045))
    foam(k, 0.03, 0.15, 1, 26, (0.02, 0.03))
    for s, v, sc, fl in ((0.27, -1.34, 0.8, True), (0.44, -1.30, 0.8, True), (0.66, -1.26, 0.9, True), (0.83, -1.18, 1.1, True)):
        x, y = WAVE.at(s, v)
        P.swirl(k, x, y, sc, rot=WAVE.tangent(s) + 180, col=(ramp(DAWN, s), TEAL), flip=fl, w=1.9)
    # 跟著浪飄的彩色長線
    for j in range(8):
        s0 = 0.08 + 0.105 * j
        WAVE.strand(k, s0, min(1.0, s0 + 0.24), -1.16 - 0.06 * (j % 3), 2.0, [ramp(RAINBOW, (s0 + 0.3 * j) % 1), ramp(RAINBOW, (s0 + 0.3 * j + 0.25) % 1), ramp(RAINBOW, (s0 + 0.3 * j + 0.5) % 1)],
                    wave=0.05, freq=11, ph=j * 1.7, tin=0.4, tout=0.5)


def riders(k):
    """浪底停著不動的小東西。"""
    for s, v, sc, c in ((0.90, -0.10, 1.6, '#FF9C8A'),):
        x, y = WAVE.at(s, v)
        P.fish(k, x, y, sc, rot=-14, fill=c)
        P.ripple(k, x - 10, y + 44, 56, 3, cols=('#FFFFFF', '#9AD2F2'), w=2.0)
    for sx, sy, c in ((300, 1990, GOLD), (640, 2060, '#FFFFFF'), (70, 1420, '#FFFFFF'), (52, 560, GOLD)):
        k.star4(sx, sy, 11, c, w=1.8)


def coral(k, x, y, h, col, lean=0.0):
    """一叢珊瑚：會分岔的圓頭枝條。"""
    line = deeper(col, 0.34)

    def twig(px, py, a, ln, w, deep):
        ex, ey = px + ln * math.cos(a), py + ln * math.sin(a)
        mx, my = (px + ex) / 2 + k.rnd.uniform(-6, 6), (py + ey) / 2
        nx, ny = -math.sin(a), math.cos(a)
        k.fill([(px - nx * w, py - ny * w), (mx - nx * w * 0.8, my - ny * w * 0.8), (ex - nx * w * 0.7, ey - ny * w * 0.7),
                (ex + math.cos(a) * w, ey + math.sin(a) * w), (ex + nx * w * 0.7, ey + ny * w * 0.7), (mx + nx * w * 0.8, my + ny * w * 0.8), (px + nx * w, py + ny * w)], col)
        for sg in (-1, 1):
            k.line([(px + sg * nx * w, py + sg * ny * w), (mx + sg * nx * w * 0.8, my + sg * ny * w * 0.8), (ex + sg * nx * w * 0.6, ey + sg * ny * w * 0.6), (ex + math.cos(a) * w, ey + math.sin(a) * w)],
                   w=1.9, col=[line, mix(line, col, 0.4)], tin=0.1, tout=0.3, wob=0.2)
        for t in (0.35, 0.62):
            k.dot(px + (ex - px) * t, py + (ey - py) * t, w * 0.16, '#FFFFFF')
        if deep:
            for da in (-0.55, 0.50):
                twig(px + (ex - px) * 0.82, py + (ey - py) * 0.82, a + da + k.rnd.uniform(-0.12, 0.12), ln * 0.66, w * 0.72, deep - 1)
    twig(x, y, -math.pi / 2 + lean, h * 0.42, h * 0.055, 2)


def weed(k, x, y, h, col, lean=0.2):
    """海草：一片彎彎的長葉子。"""
    line = deeper(col, 0.40)
    L = [(x + lean * h * t + 16 * math.sin(t * 6), y - h * t) for t in (0, 0.2, 0.4, 0.6, 0.8, 1)]
    wd = [9, 13, 13, 11, 7, 0]
    k.fill([(p[0] - w, p[1]) for p, w in zip(L, wd)] + [(p[0] + w, p[1]) for p, w in zip(L, wd)][::-1], col)
    k.line([(p[0] - w, p[1]) for p, w in zip(L, wd)], w=1.9, col=[line, MINT], tin=0.1, tout=0.3, wob=0.2)
    k.line([(p[0] + w, p[1]) for p, w in zip(L, wd)], w=1.6, col=[line, TEAL], tin=0.1, tout=0.3, wob=0.2)
    k.line(L, w=1.0, col=line, tin=0.2, tout=0.5, wob=0.1)


def foreground(k):
    # 浪底下是沙地
    k.fill([(-20, 2120), (70, 2190), (220, 2290), (470, 2360), (760, 2372), (1100, 2330), (1100, 2420), (-20, 2420)], '#FFF0CF', ang=-8)
    k.line([(-20, 2122), (70, 2190), (220, 2290), (470, 2360), (760, 2372), (1100, 2330)], w=2.0, col=[GOLD, CORAL, ROSE], tin=0.1, tout=0.2, wob=0.4)
    weed(k, 40, 2420, 430, '#A8E0C2', 0.10)
    weed(k, 128, 2430, 300, '#BDEBD3', 0.28)
    coral(k, 92, 2436, 420, '#FFB7C8', -0.10)
    coral(k, 214, 2446, 270, '#FFD66B', 0.18)
    weed(k, 1046, 2420, 460, '#A8E0C2', -0.12)
    weed(k, 930, 2430, 280, '#BDEBD3', -0.20)
    coral(k, 1000, 2440, 440, '#FF9C8A', 0.10)
    coral(k, 860, 2450, 250, '#B9A6F5', -0.16)
    for x, y, rr, f, l in ((268, 2196, 15, '#E4F3FB', BLUE), (296, 2150, 8, '#FFE3EA', ROSE), (812, 2196, 13, '#E4F3FB', BLUE), (786, 2150, 7, '#FFF1C2', GOLD)):
        k.bubble(x, y, rr, fill=f, line=l, w=1.8)
    # 沙地上的海星
    for x, y, rr, c in ((520, 2352, 40, '#FFC9A8'), (650, 2374, 24, '#FFB7C8')):
        S = []
        for i in range(10):
            a = math.radians(-90 + i * 36 + 8)
            q = rr if i % 2 == 0 else rr * 0.46
            S.append((x + q * math.cos(a), y + q * math.sin(a) * 0.8))
        k.fill(S, c)
        k.line(spline(S, closed=True, seg=6), w=2.0, col=[deeper(c, 0.36), CORAL], smooth=False, tin=0.05, tout=0.08, wob=0.2)
        for i in range(5):
            a = math.radians(-90 + i * 72 + 8)
            k.dot(x + rr * 0.5 * math.cos(a), y + rr * 0.4 * math.sin(a), 2.0, '#FFFFFF')


def wallpaper(k, moving=True):
    view(k)
    wave(k)
    riders(k)
    if moving:
        movers.paint(k, PATH, MOVERS)
    foreground(k)
