# -*- coding: utf-8 -*-
"""第八張桌布「浪花裙擺」：戴大帽子的女孩站在風裡，裙擺越飄越大，飄成浪，再飄成雲。

女孩很小、只看得到背影；裙子順著左邊一路往下，布料的摺線慢慢變成水的線，裙邊的蕾絲變成浪花。
遠景：淡淡的天空、雲、遠方的島。中景：裙擺。前景：浪花、小魚、紙船和雲。中間是乾淨的天空，字放在那裡。
"""
import math

from flow import COOL, DAWN, RAINBOW, Band, ramp
from ink import arc, deeper, mix, spline
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET, flower
import movers
import night
import props as P

SEED = 83
NAME, TITLE = 'wall_wave_skirt', '浪花裙擺'
W, H = 1080, 2400
# 裙子：從腰開始往左飄，沿著左邊往下越來越寬，最後鋪滿下面
SKIRT = Band([(824, 222, 36), (788, 252, 76), (712, 286, 124), (588, 326, 174), (440, 386, 222), (296, 494, 262), (184, 646, 288), (116, 846, 300), (82, 1080, 312),
              (96, 1330, 350), (184, 1570, 430), (370, 1790, 540), (640, 1950, 640), (930, 2040, 700), (1250, 2090, 740)])
PATH, RANGE = SKIRT, (0.06, 0.74)
MOVERS = [('petal', 0.12, -0.3, 0.66, True), ('flower_white', 0.19, 0.5, 0.56, False), ('fish_gold', 0.265, 0.1, 0.52, True), ('petal', 0.33, 0.95, 0.66, True), ('fish_pink', 0.40, -0.1, 0.56, True),
          ('boat_white', 0.475, 0.30, 0.52, False), ('fish_coral', 0.545, 0.1, 0.60, True), ('flower_cream', 0.61, 0.45, 0.60, False), ('boat_cream', 0.685, 0.05, 0.56, False)]
# App 裡慢慢往前滑的長線：幾條、橫向從哪到哪、沿線從哪到哪、白線占多少、多粗；顏色跟著沿線的位置變
STRANDS = (17, -0.88, 0.80, 0.05, 0.76, 0.45, 2.0)
TINT = lambda s: ramp(RAINBOW, 0.18 + 0.75 * s)
RINGS = ()
SKY = ['#CFE0FA', '#E4F3FB', '#EEF1FB', '#FBF0EE', '#FFF3E0']
# 布料一條一條的顏色：腰是奶油和淡粉，往下變淡紫、天藍、湖水藍、鈷藍
CLOTH = [(0.0, '#FFF1C2'), (0.10, '#FFE3EA'), (0.22, '#E8D9FA'), (0.36, '#C3D8F8'), (0.52, '#9AD2F2'), (0.70, '#6FB4E8'), (1.0, '#4A8FDD')]
DEEP = [(0.0, '#FFC9A8'), (0.10, '#FFB7C8'), (0.22, '#C9B8F5'), (0.36, '#9DB8F0'), (0.52, '#6FB4E8'), (0.70, '#4A8FDD'), (1.0, '#2F6FC9')]


def sky(k):
    k.fill([(-10, -10), (W + 10, -10), (W + 10, H + 10), (-10, H + 10)], SKY[0], smooth=False, ang=-15)
    for i, (y, amp, wv, ph) in enumerate(((210, 24, 1.1, 2.2), (640, 32, 1.0, 0.4), (1040, 26, 1.2, 2.8), (1370, 18, 1.2, 4.4))):
        top = [(-40 + 1160 * j / 14, y + amp * math.sin(ph + wv * 6.283 * j / 14)) for j in range(15)]
        k.fill(spline(top, seg=8) + [(W + 40, H + 10), (-40, H + 10)], SKY[i + 1], smooth=False, ang=(-10, -18, -13, -9)[i])
    if k.night:
        r = k.rnd
        for i in range(100):
            k.dot(r.uniform(10, W - 10), 14 + 1420 * r.random() ** 1.4, r.choice((1.4, 1.8, 2.2, 3.0)), r.choice((night.MOON, night.MOON_IN, '#FFFFFF')))
    white = dict(fill=night.CLOUD, under=night.CLOUD_UNDER) if k.night else {}
    P.cloud(k, 180, 96, 0.92, line=VIOLET, **(white or dict(under='#E8E2FB')))
    P.cloud(k, 560, 60, 0.52, flip=True, line=ROSE, **white)
    P.cloud(k, 1030, 1000, 0.72, flip=True, line=CORAL, **white)
    P.bird(k, 420, 150, 1.0)
    P.bird(k, 470, 128, 0.75, col=ROSE)
    # 遠方的海和島
    far = 1500
    k.fill([(-20, far), (1100, far - 4), (1100, H + 10), (-20, H + 10)], '#D5ECF9', smooth=False, ang=-6)
    for y, amp, ph, col, ang in ((1800, 22, 0.6, '#C5E3F6', -9), (2060, 26, 2.4, '#B3D9F2', -5)):
        top = [(-40 + 1160 * j / 14, y + amp * math.sin(ph + 7.5 * j / 14)) for j in range(15)]
        k.fill(spline(top, seg=8) + [(W + 40, H + 10), (-40, H + 10)], col, smooth=False, ang=ang)
        k.line(top[:7], w=1.8, col=[VIOLET, BLUE, TEAL], tin=0.05, tout=0.3, wob=0.3)
    isle = [(700, far + 2), (760, far - 26), (840, far - 40), (930, far - 28), (1000, far - 44), (1100, far - 34), (1100, far + 2)]
    k.fill(isle, '#BCCBF3', smooth=False, ang=-12)
    k.line(isle[:6], w=1.8, col=[BLUE, VIOLET, ROSE], tin=0.1, tout=0.05, wob=0.3)
    P.house(k, 852, far - 38, 0.40, roof='#FF9C7A', raft=False, simple=True)
    P.house(k, 902, far - 32, 0.34, roof='#FFD66B', raft=False, simple=True)
    k.line([(300, far), (700, far - 1), (1100, far - 4)], w=1.8, col=[TEAL, BLUE, VIOLET], tin=0.1, tout=0.02, wob=0.3)
    for i in range(9):
        x, y = k.rnd.uniform(420, 1040), far + 24 + 22 * i
        k.line([(x - 40, y), (x, y - 3), (x + 46, y)], w=1.4, col='#FFFFFF' if i % 2 else [TEAL, BLUE], tin=0.35, tout=0.45, wob=0.3)


def folds():
    """布料的摺子：每一條的左右邊界都沿著裙子慢慢彎。"""
    def f(base, amp, fr, ph):
        return lambda s: base + (0.35 + s) * amp * math.sin(s * fr + ph)
    return [lambda s: -1.0, f(-0.74, 0.07, 17, 0.4), f(-0.46, 0.08, 14, 2.1), f(-0.16, 0.08, 16, 3.9), f(0.14, 0.08, 13, 1.0), f(0.42, 0.07, 17, 2.7), f(0.70, 0.06, 15, 4.6), lambda s: 0.94]


def skirt(k):
    L = folds()
    seg = 26
    n = len(L) - 1
    cloth, dark = CLOTH, DEEP
    if k.night:      # 夜裡先把每個顏色換好再漸變，中間才不會跳出別的顏色
        cloth = [(0.0, '#8F7FC0'), (0.10, '#8A6FC0'), (0.22, '#6F63C4'), (0.36, '#5570C8'), (0.52, '#4478C8'), (0.70, '#3A6DC4'), (1.0, '#2C55AE')]
        dark = [(0.0, '#B0708F'), (0.10, '#9A5FA8'), (0.22, '#5A50B0'), (0.36, '#4058B4'), (0.52, '#3360B4'), (0.70, '#2A52A8'), (1.0, '#20408F')]
    SKIRT.ribbon(k, -1.0, 0.94, ramp(cloth, 0.36), ang=-34, keep=True)
    # 一條一條的布，顏色沿著裙子變；每兩條一深一淺，像百褶
    for j in range(n):
        for i in range(seg):
            a, b = i / seg, (i + 1) / seg + 0.004
            mid = (a + b) / 2
            c = ramp(cloth if j % 2 == 0 else dark, mid)
            if j in (0, n - 1):
                c = mix(c, '#FFFFFF', 0.10 if k.night else 0.25)
            SKIRT.ribbon(k, L[j], L[j + 1], c, a, min(1.0, b), ang=SKIRT.tangent(mid) + 6, hatch=0.9, keep=True)
    # 摺線：兩端尖，顏色照彩虹走
    for j, f in enumerate(L[1:-1]):
        for a, b in ((0.0, 0.24), (0.21, 0.46), (0.43, 0.70), (0.67, 1.0)):
            k.line(SKIRT.edge(f, a, b, 14), w=2.0 + 0.9 * a, col=[ramp(RAINBOW, 0.12 + 0.8 * a), ramp(RAINBOW, 0.12 + 0.8 * b)], tin=0.12, tout=0.2, wob=0.4)
    for j in range(26):      # 順著布走的細線，越往下越像水
        s0 = 0.03 + 0.034 * j
        v = -0.92 + 1.80 * ((j * 0.383) % 1)
        SKIRT.strand(k, s0, min(1.0, s0 + 0.10 + 0.10 * ((j * 7) % 5) / 5), v, 1.7, '#FFFFFF' if j % 2 else [ramp(RAINBOW, 0.2 + 0.7 * s0), ramp(COOL, s0)], wave=0.03 + 0.05 * s0, freq=20, ph=j * 1.7, tin=0.4, tout=0.5)
    for a, b in ((0.0, 0.22), (0.19, 0.44), (0.41, 0.70), (0.66, 1.0)):
        k.line(SKIRT.edge(lambda s: -1.0, a, b, 14), w=2.6 + a, col=[ramp(DAWN, 0.1 + a), ramp(RAINBOW, 0.3 + 0.6 * b)], tin=0.12, tout=0.18, wob=0.4)
    # 小圖案：點、星、貝殼紋，只在幾條布上，靠近腰的地方小、往下大
    r = k.rnd
    for i in range(40):
        s = 0.07 + 0.55 * i / 40
        j = (1, 3, 5)[i % 3]
        x, y = SKIRT.at(s, (L[j](s) + L[j + 1](s)) / 2)
        q = 2.0 + SKIRT.width(s) / 90
        if i % 4 == 0:
            k.star4(x, y, q * 2.1, '#FFFFFF', w=1.5)
        else:
            k.dot(x, y, q * 0.62, '#FFFFFF' if i % 2 else '#FFE9A0')


def lace(k):
    """裙邊：靠腰的地方是一圈小蕾絲，往下慢慢變成一團一團的碎浪。"""
    r = k.rnd
    total = sum(math.hypot(b[0] - a[0], b[1] - a[1]) for a, b in zip(SKIRT.xy, SKIRT.xy[1:]))
    SKIRT.ribbon(k, 0.86, lambda s: 0.955 + 0.02 * math.sin(60 * s), '#FFFFFF', 0.03, 1.0, ang=-40, hatch=0, lit=True)
    bits, s, i = [], 0.045, 0
    while s < 1.0:
        w = SKIRT.width(s)
        rr = (4.5 + w * 0.046) * (1 + 0.24 * math.sin(i * 1.9) + 0.10 * math.sin(i * 0.7))
        bits.append((s, 0.93 + r.uniform(-0.02, 0.05), rr))
        s += 1.12 * rr / total
        i += 1
    for s, v, rr in bits:
        x, y = SKIRT.at(s, v)
        k.fill(arc(x, y, rr, rr * 0.94, 0, 340, 12), '#FFFFFF', hatch=0, lit=True)
    for q, (s, v, rr) in enumerate(bits):      # 只描外側的弧，裡面連成一片
        x, y = SKIRT.at(s, v)
        a = SKIRT.tangent(s)
        k.line(arc(x, y, rr, rr * 0.94, a + 4, a + 176, 10), w=1.5 + 1.2 * s, col=[ramp(RAINBOW, 0.2 + 0.7 * s), ramp(COOL, s)], tin=0.15, tout=0.25, wob=0.15)
        if s > 0.34 and q % 4 == 0:            # 濺起來的小水珠
            for m in range(2):
                bx, by = SKIRT.at(min(1, s + r.uniform(0, 0.02)), 1.02 + r.uniform(0.08, 0.20))
                k.dot(bx, by, rr * 0.20, '#FFFFFF')
                k.ring(bx, by, rr * 0.22, w=1.2, col=BLUE, wob=0)
    k.line(SKIRT.edge(lambda s: 0.855 + 0.012 * math.sin(70 * s), 0.05, 0.5, 30), w=1.6, col=[ROSE, VIOLET, BLUE], tin=0.1, tout=0.2, wob=0.3)
    k.line(SKIRT.edge(lambda s: 0.855 + 0.012 * math.sin(70 * s), 0.46, 1.0, 30), w=2.0, col=[BLUE, TEAL, BLUE], tin=0.1, tout=0.2, wob=0.3)


def tiers(k):
    """像蛋糕裙一樣一層一層的荷葉邊；靠腰的是小小的蕾絲，越往下越像一道一道推過來的浪。"""
    r = k.rnd
    total = sum(math.hypot(b[0] - a[0], b[1] - a[1]) for a, b in zip(SKIRT.xy, SKIRT.xy[1:]))
    for q, s0 in enumerate((0.115, 0.185, 0.265, 0.36, 0.465, 0.58, 0.695, 0.81, 0.92)):
        w = SKIRT.width(s0)
        n = 9 + q % 3
        deep = (10 + w * 0.030) / total      # 一個弧有多深（換成沿線的長度）
        bend = lambda v, d=deep, q=q: 0.8 * d * math.sin(v * 2.6 + q * 1.3) + 2.0 * d * (1 - v * v)      # 整條邊往前鼓，像被風吹起來
        out, back, tips = [], [], []
        for i in range(n):
            a, b = -0.985 + 1.90 * i / n, -0.985 + 1.90 * (i + 1) / n
            big = r.uniform(0.75, 1.25)
            for t in (0.0, 0.07, 0.2, 0.36, 0.5, 0.64, 0.8, 0.93, 1.0):
                v = a + (b - a) * t
                out.append(SKIRT.at(s0 + bend(v) + deep * big * math.sin(math.pi * t) ** 0.55, v))
            tips.append((a, b, big))
            back.append(SKIRT.at(s0 + bend(a) - deep * (0.70 + 0.30 * math.sin(i * 1.7)), a))
        back.append(SKIRT.at(s0 + bend(0.915) - deep * 0.6, 0.915))
        back = spline(back, seg=6)
        # 荷葉邊底下的陰影，讓它看起來是疊在下一層上面
        shade = [SKIRT.at(s0 + bend(v) + deep * 2.6, v) for v in (0.90, 0.5, 0.0, -0.5, -0.97)]
        k.shade(out + shade, night.wash(ramp(DEEP, min(1, s0 + 0.16))) if k.night else ramp(DEEP, min(1, s0 + 0.16)), smooth=False, ang=SKIRT.tangent(s0) + 4)
        k.fill(out + back[::-1], '#FFFFFF', smooth=False, hatch=0.35, lit=True)
        cols = (ramp(RAINBOW, 0.16 + 0.8 * s0), ramp(COOL, 0.2 + 0.7 * s0))
        for i, (a, b, big) in enumerate(tips):
            k.line(out[i * 9:i * 9 + 9:2], w=1.7 + 1.5 * s0, col=[cols[i % 2], cols[(i + 1) % 2]], tin=0.12, tout=0.18, wob=0.2)
            m = (a + b) / 2      # 每個弧裡面一兩道短摺線
            k.line([SKIRT.at(s0 + bend(a) - deep * 0.2, a), SKIRT.at(s0 + bend(a) + deep * 0.10, a + (b - a) * 0.12)], w=1.3, col=cols[1], tin=0.2, tout=0.5, wob=0.1)
            k.line([SKIRT.at(s0 + bend(m) - deep * 0.25, m), SKIRT.at(s0 + bend(m) + deep * 0.45 * big, m + 0.01)], w=1.2, col=cols[0], tin=0.2, tout=0.5, wob=0.1)
        k.line(back[::4] + [back[-1]], w=1.4 + s0, col=[cols[0], VIOLET, cols[1]], tin=0.1, tout=0.15, wob=0.3)
        if s0 > 0.4:                      # 下半段開始濺起水珠
            for i in range(5):
                v = r.uniform(-0.8, 0.8)
                x, y = SKIRT.at(s0 + bend(v) + deep * r.uniform(1.6, 2.8), v)
                rr = r.uniform(0.010, 0.020) * w
                k.dot(x, y, rr, '#FFFFFF')
                k.ring(x, y, rr, w=1.2, col=BLUE, wob=0)


def girl(k, x, y, s=1.0):
    """背影：大帽子、長頭髮，一隻手扶著帽子。原點在腰。"""
    skin, sl = '#FFE1CC', '#D9764A'
    q0 = dict(keep=True, lit=True) if k.night else {}
    dim = (lambda c: mix(c, '#7C74D8', 0.30)) if k.night else (lambda c: c)
    with k.push(x, y, s):
        # 頭髮：一束一束往左飄，金黃、橘紅、粉、紫
        H0 = [(4, -78), (-16, -84), (-40, -76), (-74, -84), (-112, -72), (-150, -84), (-128, -62), (-160, -52), (-116, -48), (-138, -30), (-92, -36), (-100, -18), (-62, -30), (-34, -34), (-10, -40), (10, -52)]
        k.fill(H0, dim('#FFD98A'), ang=-8, **q0)
        for q, (dy0, dy1, ln, c) in enumerate(((-80, -80, 146, (GOLD, CORAL)), (-74, -68, 120, (CORAL, ROSE)), (-68, -54, 152, (GOLD, ROSE)), (-62, -48, 112, (ROSE, VIOLET)), (-56, -32, 132, (CORAL, VIOLET)), (-50, -36, 88, (VIOLET, BLUE)), (-46, -20, 98, (ROSE, BLUE)), (-42, -30, 60, (GOLD, ROSE)))):
            k.line([(4, dy0), (-ln * 0.32, dy0 + (dy1 - dy0) * 0.2 - 5), (-ln * 0.66, dy1 + 6), (-ln, dy1 - 2)], w=2.6 if q % 2 == 0 else 1.9, col=list(c), tin=0.1, tout=0.45, wob=0.3)
        for a, b in (((-20, -78), '#FFB7C8'), ((-44, -58), '#D9CCFA')):
            k.shade([(a[0], a[1]), (a[0] - 40, a[1] + 2), (a[0] - 86, a[1] + 8), (a[0] - 40, a[1] + 14)], b, ang=-6)
        # 身體
        top = [(-13, -46), (-15, -24), (-13, 4), (14, 4), (15, -24), (13, -46)]
        k.fill(top, dim('#FFF1C2'), smooth=False, **q0)
        k.line([(-13, -46), (-16, -24), (-13, 4)], w=1.9, col=[CORAL, ROSE], tin=0.1, tout=0.15, wob=0.2)
        k.line([(13, -46), (16, -24), (14, 4)], w=1.9, col=[ROSE, VIOLET], tin=0.1, tout=0.15, wob=0.2)
        k.line([(-13, 2), (0, 5), (14, 2)], w=2.6, col=[ROSE, CORAL], tin=0.1, tout=0.15, wob=0.2)
        for q in (-32, -20, -8):
            k.line([(-4, q), (4, q + 6)], w=1.1, col=ROSE, tin=0.1, tout=0.2, wob=0)
            k.line([(4, q), (-4, q + 6)], w=1.1, col=ROSE, tin=0.1, tout=0.2, wob=0)
        # 右手舉起來扶帽子
        arm = [(10, -46), (30, -58), (40, -82), (33, -98), (27, -96), (31, -80), (22, -64), (8, -54)]
        k.fill(arm, dim(skin), **q0)
        k.line(arm[:4], w=1.7, col=[sl, CORAL], tin=0.1, tout=0.2, wob=0.15)
        k.line(arm[4:], w=1.5, col=[CORAL, sl], tin=0.15, tout=0.2, wob=0.15)
        k.fill([(8, -48), (22, -56), (28, -66), (18, -68), (6, -58)], dim('#FFF7E6'), **q0)      # 袖子
        k.line([(9, -48), (22, -55), (29, -66), (19, -69)], w=1.5, col=[ROSE, CORAL], tin=0.1, tout=0.2, wob=0.15)
        # 左手牽著裙子
        arm2 = [(-10, -44), (-26, -30), (-44, -18), (-46, -12), (-24, -20), (-12, -32)]
        k.fill(arm2, dim(skin), **q0)
        k.line(arm2[:3], w=1.6, col=[sl, CORAL], tin=0.1, tout=0.2, wob=0.15)
        k.line(arm2[3:], w=1.4, col=[CORAL, sl], tin=0.15, tout=0.2, wob=0.15)
        k.fill([(-6, -48), (-20, -40), (-28, -30), (-20, -24), (-10, -34)], dim('#FFF7E6'), **q0)
        k.line([(-8, -48), (-21, -40), (-29, -30), (-20, -23)], w=1.5, col=[ROSE, CORAL], tin=0.1, tout=0.2, wob=0.15)
        # 帽子：帽簷像浪一樣捲開
        brim = [(-66, -88), (-52, -104), (-24, -106), (4, -112), (34, -110), (62, -98), (76, -80), (60, -76), (34, -84), (6, -82), (-22, -74), (-48, -72)]
        k.fill(brim, dim('#FFF1C2'), ang=-12, **q0)
        k.fill([(-40, -80), (-10, -90), (24, -96), (52, -90), (34, -84), (6, -82), (-22, -74)], dim('#FFE08A'), ang=-12, **q0)
        crown = [(-24, -100), (-22, -124), (-4, -136), (18, -134), (32, -118), (32, -104), (4, -96)]
        k.fill(crown, dim('#FFF7E6'), ang=-60, **q0)
        k.line([(-24, -100), (-22, -124), (-4, -136), (18, -134), (32, -118), (33, -103)], w=2.2, col=[GOLD, CORAL, ROSE], tin=0.1, tout=0.15, wob=0.2)
        k.fill([(-25, -100), (-24, -110), (4, -106), (33, -114), (33, -104), (6, -96)], dim('#FF9C8A'), **q0)
        k.line([(-24, -110), (4, -106), (33, -114)], w=1.5, col=[CORAL, ROSE], tin=0.1, tout=0.15, wob=0.1)
        k.line(brim[:7], w=2.4, col=[GOLD, CORAL, ROSE], tin=0.12, tout=0.15, wob=0.3)
        k.line(brim[6:] + brim[:1], w=2.2, col=[ROSE, VIOLET, GOLD], tin=0.12, tout=0.15, wob=0.3)
        k.line([(-66, -88), (-78, -86), (-80, -96), (-70, -99), (-66, -92)], w=2.0, col=[GOLD, CORAL], tin=0.15, tout=0.35, wob=0.1, curve=0.5)      # 帽簷捲起來的尾巴
        # 帽子後面飄著的緞帶
        for dy, ln, c in ((0, 150, (CORAL, ROSE, VIOLET)), (8, 118, (ROSE, VIOLET, BLUE))):
            k.line([(-22, -104 + dy), (-60, -116 + dy), (-96, -104 + dy), (-ln, -116 + dy)], w=3.2, col=list(c), tin=0.05, tout=0.35, wob=0.3)
        flower(k, 28, -108, 9, '#FFFFFF', ROSE, GOLD)
        flower(k, 16, -103, 7, '#FFE3EA', VIOLET, GOLD)


def breeze(k):
    """跟裙子一起被風帶著走的長線，和裡面的小東西。"""
    for j in range(10):
        s0 = 0.03 + 0.08 * j
        o = 0.35 * j
        SKIRT.strand(k, s0, min(1.0, s0 + 0.22), 1.16 + 0.16 * (j % 3), 1.8, [ramp(RAINBOW, (s0 + o) % 1), ramp(RAINBOW, (s0 + o + 0.22) % 1), ramp(RAINBOW, (s0 + o + 0.44) % 1)], wave=0.06, freq=12, ph=j * 1.9, tin=0.4, tout=0.5)
    for j in range(5):
        SKIRT.strand(k, 0.05 + 0.10 * j, 0.24 + 0.10 * j, -1.16 - 0.10 * (j % 2), 1.6, [ramp(DAWN, 0.2 * j), ramp(RAINBOW, 0.3 + 0.12 * j)], wave=0.05, freq=11, ph=j * 2.3, tin=0.4, tout=0.5)
    P.swirl(k, 474, 604, 0.9, rot=-30, col=(ROSE, TEAL), w=1.6)
    P.swirl(k, 420, 1500, 1.0, rot=38, col=(VIOLET, BLUE), w=1.6)
    for x, y, rr, c in ((604, 470, 9, GOLD), (1010, 330, 11, ROSE), (330, 700, 8, BLUE), (980, 1300, 9, VIOLET)):
        k.star4(x, y, rr, mix(c, '#FFFFFF', 0.2), w=1.5)


def foreground(k):
    white = dict(fill=night.CLOUD, under=night.CLOUD_UNDER) if k.night else {}
    # 裙子最後變成雲
    for x, y, sc, fl, ln, un in ((40, 2196, 1.2, True, ROSE, '#FFE3E8'), (60, 2280, 1.55, False, VIOLET, '#E8E2FB'), (330, 2330, 1.75, True, BLUE, '#D8EFFB'), (650, 2372, 1.7, False, ROSE, '#FFE3E8'), (960, 2330, 1.9, True, VIOLET, '#E8E2FB'), (160, 2400, 1.5, False, GOLD, '#FFF0D0'), (840, 2420, 1.5, False, BLUE, '#D8EFFB')):
        P.cloud(k, x, y, sc, flip=fl, line=ln, **(white or dict(under=un)))
    P.fish(k, 420, 2196, 1.9, rot=-24, fill='#FFB7C8')
    P.fish(k, 768, 2074, 1.6, rot=18, fill='#FFD66B')
    P.boat(k, 1000, 2010, 1.5, rot=6, fill='#FFF7E6', line=VIOLET)
    for x, y, rr in ((520, 2230, 15), (478, 2160, 9), (846, 2030, 10), (700, 2020, 7), (240, 2180, 12)):
        k.bubble(x, y, rr, '#D6ECF8' if not k.night else '#3A66BC', BLUE)


def wallpaper(k, moving=True):
    sky(k)
    skirt(k)
    tiers(k)
    lace(k)
    girl(k, 834, 228, 1.22)
    breeze(k)
    if moving:
        movers.paint(k, PATH, MOVERS)
    foreground(k)
