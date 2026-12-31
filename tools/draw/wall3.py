# -*- coding: utf-8 -*-
"""第三張桌布「鯨魚小鎮」。

一隻由許多幾何色塊拼成的大鯨魚，尾巴在畫面上方，身體沿著左邊往下繞，頭在右下角。
每一塊的花紋不一樣（直線、圓點、放射線、同心弧、小波浪），背上有一整排小房子。
遠景：淡淡的天空和大朵平塗的雲。中景：鯨魚和小鎮。前景：下方的浪和花。
"""
import math

from flow import COOL, DAWN, RAINBOW, Band, ramp
from ink import arc, deeper, mix, spline
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET, flower
import movers
import night
import props as P

SEED = 21
NAME, TITLE = 'wall_town_whale', '鯨魚小鎮'
W, H = 1080, 2400
# 從尾巴到頭：x, y, 身體的粗細
BODY = Band([(640, 168, 34), (520, 196, 62), (390, 262, 104), (262, 382, 158), (158, 560, 214), (84, 790, 262), (42, 1050, 300), (36, 1320, 350),
             (132, 1590, 440), (372, 1820, 528), (640, 1950, 580), (890, 1956, 548), (1090, 1880, 420), (1180, 1820, 300)])
PATH, RANGE = BODY, (0.05, 0.66)
MOVERS = [('petal', 0.10, -1.9, 0.9, True), ('flower_white', 0.175, -1.55, 0.62, False), ('balloon_gold', 0.25, -1.42, 0.40, False), ('petal', 0.32, -1.26, 0.8, True), ('flower_pink', 0.40, -1.17, 0.60, False),
          ('petal', 0.47, -1.24, 0.75, True), ('balloon_pink', 0.54, -1.36, 0.42, False), ('flower_cream', 0.605, -1.22, 0.56, False)]
# App 裡慢慢往前滑的長線：幾條、橫向從哪到哪、沿線從哪到哪、白線占多少、多粗；顏色跟著沿線的位置變
STRANDS = (9, -1.62, -1.16, 0.02, 0.70, 0.30, 1.9)
TINT = lambda s: ramp(RAINBOW, 0.95 - 0.9 * s)
RINGS = ()
SKY = ['#D5ECF9', '#E4F3FB', '#EEF1FB', '#FBF0EE', '#FFF3E0']
BACK = ('#2F6FC9', '#4A8FDD', '#6FB4E8', '#3F7FD9')
SIDE = ('#6FB4E8', '#9AD2F2', '#4A8FDD', '#A9B6F2', '#9FE0D6')
LOW = ('#9AD2F2', '#CDEBFA', '#BDEBD3', '#D8E2FB', '#B9A6F5')
BELLY = ('#FFF7E6', '#E4F3FB', '#FFFFFF', '#FFF1C2')
POP = ('#FF9C8A', '#FFD66B', '#FFB7C8', '#FFC9A8')


def sky(k):
    k.fill([(-10, -10), (W + 10, -10), (W + 10, H + 10), (-10, H + 10)], SKY[0], smooth=False, ang=-14)
    for i, (y, amp, wv, ph) in enumerate(((300, 24, 1.2, 0.5), (760, 30, 1.0, 2.4), (1220, 26, 1.3, 4.0), (1560, 20, 1.1, 1.2))):
        top = [(-40 + 1160 * j / 14, y + amp * math.sin(ph + wv * 6.283 * j / 14)) for j in range(15)]
        k.fill(spline(top, seg=8) + [(W + 40, H + 10), (-40, H + 10)], SKY[i + 1], smooth=False, ang=(-10, -18, -12, -15)[i])
    if k.night:
        r = k.rnd
        for i in range(90):
            k.dot(r.uniform(10, W - 10), 14 + 1500 * r.random() ** 1.5, r.choice((1.4, 1.8, 2.2, 3.0)), r.choice((night.MOON, night.MOON_IN, '#FFFFFF')))
    white = dict(fill=night.CLOUD, under=night.CLOUD_UNDER) if k.night else {}
    P.cloud(k, 930, 150, 0.86, flip=True, line=ROSE, **white)
    P.cloud(k, 800, 262, 0.5, line=GOLD, **(white or dict(under='#FFF0D0')))
    P.cloud(k, 190, 60, 0.62, line=VIOLET, **(white or dict(under='#E8E2FB')))
    P.cloud(k, 980, 1390, 0.7, flip=True, line=CORAL, **white)
    P.bird(k, 760, 92, 1.0)
    P.bird(k, 812, 70, 0.75, col=ROSE)
    P.balloon(k, 1012, 300, 1.25, '#FFB7C8', string=(-14, 74))
    P.balloon(k, 1046, 250, 0.9, '#FFE08A', string=(-16, 80))


def lanes():
    """橫向的分界，從背（-1）到肚子（+1），稍微起伏，拼起來才不會像磚牆。"""
    def f(base, amp, fr, ph):
        return lambda s: base + amp * math.sin(s * fr + ph)
    return [lambda s: -1.0, f(-0.52, 0.10, 15, 0.4), f(-0.06, 0.12, 12, 2.0), f(0.40, 0.10, 17, 1.1), lambda s: 1.0]


def pattern(k, at, kind, a, b):
    """在一塊裡面畫花紋；at(u, v) 把 0 到 1 的位置換成畫面上的點。只用兩三個顏色。"""
    q = dict(tin=0.25, tout=0.35, wob=0.1)
    if kind == 0:      # 順著身體的直線
        for i in range(1, 5):
            k.line([at(0.08, i / 5), at(0.5, i / 5 + 0.03), at(0.92, i / 5)], w=1.6, col=a if i % 2 else b, **q)
    elif kind == 1:    # 由大到小的圓點
        for i in range(4):
            for j in range(3):
                x, y = at(0.16 + 0.23 * i, 0.22 + 0.28 * j)
                k.dot(x, y, 6.2 - 1.3 * i, a if (i + j) % 2 else b)
    elif kind == 2:    # 同心弧
        for i in range(4):
            r = 0.24 + 0.2 * i
            k.line([at(r * math.cos(t), 1 - r * math.sin(t)) for t in (0.05, 0.4, 0.8, 1.2, 1.52)], w=1.8, col=a if i % 2 else b, **q)
    elif kind == 3:    # 放射線
        for i in range(7):
            t = 0.08 + i * 0.23
            k.line([at(0.12 * math.cos(t), 0.12 * math.sin(t)), at(0.86 * math.cos(t), 0.86 * math.sin(t))], w=1.7, col=a if i % 2 else b, **q)
    elif kind == 4:    # 小波浪
        for j in range(3):
            k.line([at(0.08 + 0.12 * i, 0.26 + 0.25 * j + (0.07 if i % 2 else -0.07)) for i in range(8)], w=1.7, col=a if j % 2 else b, **q)
    elif kind == 5:    # 交錯的緞帶
        for i in range(3):
            k.line([at(0.06, 0.16 + 0.3 * i), at(0.5, 0.42 + 0.22 * i), at(0.94, 0.16 + 0.3 * i)], w=2.6, col=a, **q)
            k.line([at(0.06, 0.38 + 0.26 * i), at(0.5, 0.14 + 0.3 * i), at(0.94, 0.38 + 0.26 * i)], w=1.5, col=b, **q)


def whale(k):
    r = k.rnd
    # 尾鰭
    for sg, tip in ((-1, [(646, 166), (690, 96), (762, 40), (828, 34), (800, 88), (742, 150), (676, 186)]), (1, [(640, 176), (702, 184), (770, 214), (812, 268), (748, 262), (682, 230), (632, 196)])):
        k.fill(tip, '#4A8FDD' if sg < 0 else '#6FB4E8')
        k.line(tip[:4], w=2.4, col=[BLUE, VIOLET, ROSE], tin=0.1, tout=0.3, wob=0.3)
        k.line(tip[3:] + tip[:1], w=2.2, col=[ROSE, VIOLET, BLUE], tin=0.3, tout=0.1, wob=0.3)
        for t in (0.3, 0.5, 0.7):
            a, b = tip[0], (tip[2][0] * t + tip[5][0] * (1 - t), tip[2][1] * t + tip[5][1] * (1 - t))
            k.line([a, ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2 - 5), b], w=1.4, col='#FFFFFF', tin=0.2, tout=0.5, wob=0.1)
    L = lanes()
    head = 0.845
    cuts = [0.0]
    while cuts[-1] < head - 0.02:
        cuts.append(min(head, cuts[-1] + r.uniform(0.040, 0.062) * (1.25 - 0.5 * cuts[-1])))
    cuts[-1] = head      # 最後一塊一定要接到頭
    pals = (BACK, SIDE, LOW, BELLY)
    last = None
    BODY.ribbon(k, -1.0, 1.0, '#9AD2F2', s1=head)      # 先鋪一層底，塊和塊之間才不會透出天空
    # 每條分界在四個橫排裡各錯開一點點，相鄰兩塊用同一條分界，所以接得起來
    shift = [[0.0 if i in (0, len(cuts) - 1) else r.uniform(-0.011, 0.011) for j in range(4)] for i in range(len(cuts))]
    for i, (s0, s1) in enumerate(zip(cuts, cuts[1:])):
        for j in range(4):
            a, b = s0 + shift[i][j], s1 + shift[i + 1][j]
            va, vb = L[j], L[j + 1]

            def at(u, v, a=a, b=b, va=va, vb=vb):
                s = a + (b - a) * u
                return BODY.at(s, va(s) + (vb(s) - va(s)) * v)
            edge = [at(u / 5, 0) for u in range(6)] + [at(1, 0.5)] + [at(1 - u / 5, 1) for u in range(6)] + [at(0, 0.5)]
            pal = pals[j]
            c = r.choice([x for x in pal if x != last])
            pop = r.random() < (0.10, 0.20, 0.22, 0.10)[j]
            if pop:
                c = r.choice(POP)
            last = c
            k.fill(edge, c, smooth=False, ang=r.choice((-60, -35, -78, -20)))
            if r.random() < 0.42:      # 斜切成兩塊三角形
                c2 = r.choice([x for x in pal + (pals[(j + 1) % 4][0],) if x != c])
                T = [at(0, 0), at(1, 0), at(0, 1)] if r.random() < 0.5 else [at(1, 0), at(1, 1), at(0, 1)]
                k.fill(T, c2, smooth=False, ang=r.choice((-50, -10, -75)))
                k.line([T[1], T[2]] if len(T) == 3 and T[0] == at(0, 0) else [T[0], T[2]], w=1.6, col=[ramp(RAINBOW, r.random()), ramp(COOL, r.random())], tin=0.15, tout=0.2, wob=0.2)
            dark = sum(int(c[q:q + 2], 16) for q in (1, 3, 5)) < 560
            pattern(k, at, (i * 3 + j * 2 + (i // 3)) % 6, '#FFFFFF' if dark else ramp(COOL, 0.3 + 0.1 * j), '#FFE9A0' if dark else (ROSE if j == 3 else VIOLET))
    # 塊和塊之間的線，顏色跟著身體變
    for i, s in enumerate(cuts):
        for j in range(4):
            q = s + shift[i][j]
            k.line([BODY.at(q, L[j](q) + (L[j + 1](q) - L[j](q)) * t) for t in (0, 0.5, 1)], w=1.8 + 0.6 * s, col=[ramp(RAINBOW, s), ramp(COOL, s)], tin=0.1, tout=0.15, wob=0.3)
    for f in L[1:4]:
        for a, b in ((0.01, 0.30), (0.27, 0.58), (0.55, head)):
            k.line(BODY.edge(f, a, b, 14), w=2.0, col=[ramp(RAINBOW, a * 1.1), ramp(COOL, b)], tin=0.15, tout=0.2, wob=0.3)
    # 頭
    top, low = BODY.edge(lambda s: -1.0, head, 1.0, 8), BODY.edge(lambda s: 1.0, head, 1.0, 8)
    k.fill(top + low[::-1], '#4A8FDD', smooth=False, ang=-30)
    mouth = [BODY.at(head + (1 - head) * t, 0.16 + 0.24 * math.sin(t * 2.4)) for t in (0, 0.2, 0.4, 0.6, 0.8, 1)]
    k.fill(mouth + low[::-1], '#FFF7E6', smooth=False, ang=-24)
    for i in range(5):      # 下巴的長溝紋
        k.line([BODY.at(head + (1 - head) * t, 0.44 + 0.13 * i + 0.14 * math.sin(t * 2.4)) for t in (0.02, 0.3, 0.6, 0.98)], w=1.8, col=[ROSE, VIOLET, BLUE], tin=0.2, tout=0.3, wob=0.2)
    k.line(mouth, w=3.0, col=[INDIGO, BLUE, VIOLET], tin=0.12, tout=0.3, wob=0.3)
    ex, ey = BODY.at(0.895, -0.10)
    k.fill(arc(ex, ey, 21, 25, 0, 350, 14), '#FFFFFF')
    k.fill(arc(ex + 2, ey + 2, 14, 18, 0, 350, 12), INDIGO)
    k.dot(ex + 7, ey - 6, 5, '#FFFFFF')
    k.line(arc(ex, ey - 4, 30, 30, 200, 320, 8), w=2.2, col=[INDIGO, VIOLET], tin=0.3, tout=0.3, wob=0.1)
    k.fill(arc(ex - 46, ey + 46, 27, 15, 0, 350, 12), '#FFB7C8')
    # 背和肚子的輪廓
    for v, cols in ((-1.0, RAINBOW), (1.0, DAWN)):
        for a, b in ((0.0, 0.26), (0.23, 0.52), (0.49, 0.78), (0.74, 1.0)):
            k.line(BODY.edge(lambda s: v, a, b, 14), w=2.4 + 1.2 * a, col=[ramp(cols, a), ramp(cols, (a + b) / 2), ramp(COOL, b)], tin=0.15, tout=0.2, wob=0.3)
    # 胸鰭
    F = [(470, 1968), (430, 2070), (350, 2180), (268, 2236), (300, 2150), (330, 2050), (372, 1960)]
    k.fill(F, '#2F6FC9')
    k.line(F[:4], w=2.6, col=[BLUE, VIOLET], tin=0.1, tout=0.3, wob=0.3)
    k.line(F[3:], w=2.4, col=[VIOLET, ROSE], tin=0.3, tout=0.1, wob=0.3)
    for i in range(3):
        k.line([(430 - 24 * i, 1990 + 8 * i), (392 - 20 * i, 2080), (318 - 8 * i, 2170 + 6 * i)], w=1.5, col='#9AD2F2', tin=0.2, tout=0.5, wob=0.2)


def town(k):
    """背上的小鎮：房子、樹、路燈，順著背的弧度站好。"""
    r = k.rnd
    roofs = ('#FF9C7A', '#F28FB1', '#FFD66B', '#8CC4F2', '#B9A6F5')
    items = [(0.30, 'h', 0.42), (0.345, 't', 0.5), (0.395, 'h', 0.52), (0.44, 't', 0.6), (0.485, 'h', 0.62), (0.525, 'l', 0.6), (0.56, 'h', 0.78), (0.60, 't', 0.8),
             (0.635, 'h', 0.9), (0.67, 'l', 0.8), (0.70, 'h', 1.05), (0.735, 't', 1.0), (0.77, 'h', 0.95)]
    for i, (s, kind, sc) in enumerate(items):
        x, y = BODY.at(s, -0.985)
        if 1080 < y < 1420:      # 首頁的「準備」和時間在這裡，留乾淨
            continue
        lean = max(-16, min(20, BODY.tangent(s) * 0.12)) if s > 0.5 else 10
        if kind == 'h':
            P.house(k, x, y + 4, sc, rot=lean, roof=roofs[i % 5], door=('#7FBDF0', '#FF9C7A', '#FFD66B')[i % 3], raft=False, smoke=i % 4 == 2, simple=sc < 0.5)
        elif kind == 't':
            with k.push(x, y, sc, lean):
                k.line([(0, 4), (1, -28)], w=3.0, col=['#B9793A', '#8A5A2B'], tin=0.05, tout=0.1, wob=0.1)
                k.fill([(-22, -24), (-26, -46), (-12, -66), (6, -70), (22, -56), (26, -36), (14, -22)], '#BDEBD3' if i % 2 else '#9FE0C0')
                k.line([(-22, -24), (-26, -46), (-12, -66), (6, -70), (22, -56), (26, -36), (14, -22)], w=2.0, col=[TEAL, MINT], tin=0.1, tout=0.2, wob=0.2)
                for dx, dy in ((-10, -44), (6, -54), (12, -36)):
                    k.dot(dx, dy, 2.6, ROSE if i % 2 else GOLD)
        else:
            with k.push(x, y, sc, lean):
                k.line([(0, 4), (0, -52), (10, -60)], w=2.2, col=VIOLET, tin=0.05, tout=0.1, wob=0)
                k.dot(14, -54, 7, '#FFE9A0')
                k.ring(14, -54, 7.5, w=1.4, col=GOLD, wob=0)


def around(k):
    """跟著鯨魚一起飄的長線和小東西。"""
    for j in range(9):
        s0 = 0.04 + 0.095 * j
        o = 0.31 * j
        BODY.strand(k, s0, min(1.0, s0 + 0.24), -1.20 - 0.10 * (j % 3), 2.0, [ramp(RAINBOW, (s0 + o) % 1), ramp(RAINBOW, (s0 + o + 0.25) % 1), ramp(RAINBOW, (s0 + o + 0.5) % 1)],
                    wave=0.06, freq=12, ph=j * 1.9, tin=0.4, tout=0.5)
    P.swirl(k, 1000, 980, 0.8, rot=10, col=(BLUE, TEAL), flip=True, w=1.4)
    for x, y, rr, c in ((1022, 720, 10, BLUE), (930, 1290, 9, VIOLET), (560, 60, 9, GOLD), (300, 1440, 9, ROSE)):
        k.star4(x, y, rr, mix(c, '#FFFFFF', 0.2), w=1.5)


def foreground(k):
    for i, (y, amp, col, ang) in enumerate(((2236, 26, '#9AD2F2', -8), (2306, 22, '#6FB4E8', -5))):
        top = [(-40 + 1160 * j / 16, y + amp * math.sin(i * 2 + 2.6 * 6.283 * j / 16)) for j in range(17)]
        k.fill(spline(top, seg=8) + [(W + 40, H + 10), (-40, H + 10)], col, smooth=False, ang=ang)
        k.line(top, w=2.4, col=[ROSE, VIOLET, BLUE, TEAL], tin=0.05, tout=0.05, wob=0.3)
        k.line([(x, yy + 14) for x, yy in top[3:12]], w=1.6, col='#FFFFFF', tin=0.3, tout=0.4, wob=0.3)
    for x, y, sc in ((120, 2262, 1.0), (560, 2250, 0.8), (960, 2262, 1.1)):
        P.curl(k, x, y, sc * 1.4)
    P.boat(k, 720, 2250, 1.2, rot=-4, fill='#FFF7E6', line=VIOLET)
    P.lilypad(k, 250, 2330, 52, notch=300, bud='#FFB7C8')
    P.lilypad(k, 880, 2340, 44, notch=120, col='#CDEFD9', bud='#FFD66B')
    for x, y, rr, f, l in ((420, 2330, 17, '#FFFFFF', ROSE), (1030, 2300, 15, '#FFE3EA', VIOLET), (60, 2350, 16, '#FFF1C2', CORAL)):
        flower(k, x, y, rr, f, l, GOLD, rot=k.rnd.uniform(0, 70))


def wallpaper(k, moving=True):
    sky(k)
    town(k)
    whale(k)
    around(k)
    if moving:
        movers.paint(k, PATH, MOVERS)
    foreground(k)
