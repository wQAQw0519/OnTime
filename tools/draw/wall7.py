# -*- coding: utf-8 -*-
"""第七張桌布「藍花小屋」：山坡上一間開滿藍花的小屋，跟房子一樣大的蝴蝶停在屋頂上。

遠景：天空、雲、淡淡的山。中景：小屋和一條從門口流下來的花路，沿著左邊往下，越近花越大。
前景：很大朵的藍花和草葉，一隻大蝴蝶停在花上。中間是乾淨的草坡，字放在那裡。
"""
import math

from flow import COOL, DAWN, RAINBOW, Band, ramp
from ink import arc, deeper, mix, spline
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET, flower
import movers
import night
import props as P

SEED = 71
NAME, TITLE = 'wall_flower_cottage', '藍花小屋'
W, H = 1080, 2400
# 花路：從小屋門口出來，往左繞下山坡，沿著左邊到前面，再往右鋪開
ROAD = Band([(822, 320, 5), (712, 334, 60), (562, 362, 90), (400, 420, 122), (256, 530, 160), (152, 690, 196), (92, 890, 226), (66, 1110, 254),
             (82, 1340, 300), (170, 1570, 372), (350, 1780, 460), (610, 1930, 540), (900, 2020, 600), (1230, 2070, 640)])
PATH, RANGE = ROAD, (0.04, 0.74)
MOVERS = [('butterfly_blue', 0.10, -0.6, 0.80, False), ('petal_blue', 0.165, 0.7, 0.70, True), ('butterfly_pink', 0.235, 0.9, 0.62, False), ('petal_blue', 0.30, -0.5, 0.74, True), ('butterfly_gold', 0.375, 0.5, 0.60, False),
          ('petal_blue', 0.44, 0.95, 0.70, True), ('butterfly_blue', 0.515, 0.2, 0.66, False), ('petal_blue', 0.575, 0.35, 0.66, True), ('butterfly_pink', 0.64, 0.4, 0.62, False), ('petal_blue', 0.70, 0.95, 0.62, True)]
# App 裡慢慢往前滑的長線：幾條、橫向從哪到哪、沿線從哪到哪、白線占多少、多粗；顏色跟著沿線的位置變
STRANDS = (11, 0.55, 1.35, 0.04, 0.74, 0.30, 1.9)
TINT = lambda s: ramp(RAINBOW, 0.95 - 0.7 * s)
RINGS = ()
PETALS = ('#8CC4F2', '#6FB4E8', '#9AD2F2', '#A9B6F2')


def sky(k):
    k.fill([(-10, -10), (W + 10, -10), (W + 10, H + 10), (-10, H + 10)], '#BFE2F8', smooth=False, ang=-14)
    for i, (y, amp, wv, ph, col) in enumerate(((90, 20, 1.1, 1.0, '#D5ECF9'), (190, 18, 1.2, 3.1, '#E4F3FB'), (268, 12, 1.1, 0.4, '#FFF6E2'))):
        top = [(-40 + 1160 * j / 14, y + amp * math.sin(ph + wv * 6.283 * j / 14)) for j in range(15)]
        k.fill(spline(top, seg=8) + [(W + 40, H + 10), (-40, H + 10)], col, smooth=False, ang=(-10, -17, -12)[i])
    if k.night:
        r = k.rnd
        for i in range(46):
            k.dot(r.uniform(10, W - 10), r.uniform(8, 250), r.choice((1.4, 1.8, 2.2, 3.0)), r.choice((night.MOON, night.MOON_IN, '#FFFFFF')))
    white = dict(fill=night.CLOUD, under=night.CLOUD_UNDER) if k.night else {}
    P.cloud(k, 540, 96, 0.80, line=VIOLET, **(white or dict(under='#E8E2FB')))
    P.cloud(k, 130, 214, 0.62, flip=True, line=ROSE, **white)
    P.cloud(k, 1040, 84, 0.52, line=GOLD, **(white or dict(under='#FFF0D0')))
    P.bird(k, 330, 210, 0.9)
    P.bird(k, 376, 190, 0.7, col=ROSE)


def hills(k):
    """遠山，和一層一層的草坡；中間那幾層顏色很淡，字才看得清楚。"""
    r = k.rnd
    far = [(-20, 330), (110, 286), (230, 318), (380, 272), (520, 316), (660, 290), (800, 312), (1100, 292)]
    k.fill(spline(far, seg=8) + [(1100, 460), (-20, 460)], '#C5E3F6', smooth=False, ang=-8)
    k.line(far, w=1.8, col=[VIOLET, BLUE, TEAL], tin=0.05, tout=0.05, wob=0.3)
    for i, (pts, col, ang) in enumerate((
            ([(-20, 420), (180, 392), (400, 356), (600, 316), (780, 288), (930, 286), (1100, 310)], '#CDEFD9', -10),
            ([(-20, 560), (220, 520), (480, 470), (720, 440), (940, 452), (1100, 480)], '#DDF4E4', -13),
            ([(-20, 820), (240, 760), (520, 716), (800, 716), (1100, 760)], '#E9F8EC', -9),
            ([(-20, 1190), (260, 1120), (560, 1090), (840, 1110), (1100, 1160)], '#EFF9EC', -14),
            ([(-20, 1530), (260, 1460), (560, 1440), (840, 1476), (1100, 1450)], '#DDF4E4', -10),
            ([(-20, 1830), (260, 1760), (600, 1720), (860, 1700), (1100, 1640)], '#CDEFD9', -12))):
        k.fill(spline(pts, seg=8) + [(1100, H + 10), (-20, H + 10)], col, smooth=False, ang=ang)
        k.line(pts, w=1.9, col=[[MINT, TEAL, BLUE], [TEAL, MINT, GOLD], [MINT, TEAL, VIOLET]][i % 3], tin=0.05, tout=0.05, wob=0.4)
    # 草坡上的長弧線和一撮一撮的草
    for j in range(24):
        y = 520 + 52 * j
        x0, ln = r.uniform(420, 860), r.uniform(120, 280)
        k.line([(x0 + ln * q, y - 26 * math.sin(q * 2.6 + 0.3)) for q in (0, 0.33, 0.66, 1)], w=1.2, col='#FFFFFF' if j % 3 and not k.night else [MINT, TEAL], tin=0.35, tout=0.45, wob=0.3, op=0.45 if k.night else None)
    for x, y, s in ((980, 700, 0.7), (720, 560, 0.55), (1010, 1010, 0.85), (560, 980, 0.7), (930, 1370, 0.95), (520, 1400, 0.9), (1040, 1560, 1.1)):
        tuft(k, x, y, s)


def tuft(k, x, y, s=1.0):
    for dx, dy, bend in ((-9, -20, -8), (-3, -30, -3), (3, -27, 5), (9, -17, 11)):
        k.line([(x + dx * 0.35 * s, y), (x + dx * 0.7 * s, y + dy * 0.6 * s), (x + (dx + bend) * s, y + dy * s)], w=2.0 * s, col=[TEAL, MINT], tin=0.1, tout=0.5, wob=0.1)


def nemo(k, x, y, r, rot=0.0, flat=0.78, col='#6FB4E8', fine=True):
    """粉蝶花：五片圓圓的藍花瓣，中間一圈白，花心有小點。"""
    line = mix(deeper(col, 0.30), BLUE, 0.35)
    order = sorted(range(5), key=lambda i: math.sin(math.radians(rot + 72 * i)))
    for i in order:
        a = rot + 72 * i + k.rnd.uniform(-4, 4)
        ca, sa = math.cos(math.radians(a)), math.sin(math.radians(a))
        L = r * k.rnd.uniform(0.92, 1.07)

        def at(u, v, ca=ca, sa=sa, L=L):
            return (x + (u * ca - v * sa) * L, y + (u * sa + v * ca) * L * flat)
        S = [at(0.08, 0), at(0.46, -0.40), at(0.80, -0.49), at(1.0, -0.22), at(0.95, 0.0), at(1.0, 0.20), at(0.80, 0.49), at(0.46, 0.40)]
        k.fill(S, mix(col, '#FFFFFF', 0.16 if i in order[:2] else 0.0))
        k.fill([at(0.05, 0), at(0.26, -0.24), at(0.50, -0.25), at(0.60, 0.0), at(0.50, 0.25), at(0.26, 0.24)], '#FFFFFF', hatch=0, lit=True)
        k.line(S[:5], w=max(1.0, r * 0.045), col=[line, VIOLET], tin=0.12, tout=0.2, wob=0.2)
        k.line([S[0]] + S[:3:-1], w=max(1.0, r * 0.040), col=[line, mix(line, TEAL, 0.6)], tin=0.12, tout=0.25, wob=0.2)
        if fine:
            for v in (-0.20, 0.0, 0.20):
                k.line([at(0.40, v * 0.8), at(0.62, v * 1.15), at(0.84, v * 1.4)], w=max(0.8, r * 0.018), col=line, tin=0.2, tout=0.5, wob=0.1)
    k.fill(arc(x, y, r * 0.13, r * 0.13 * flat, 0, 340, 10), '#FFE08A', hatch=0, keep=True, lit=True)
    if fine:
        k.line(arc(x, y, r * 0.13, r * 0.13 * flat, 20, 330, 10), w=max(0.9, r * 0.026), col=[TEAL, GOLD], tin=0.1, tout=0.2, wob=0.1)
        for i in range(10):
            a = i * 0.628 + 0.2
            k.dot(x + r * 0.33 * math.cos(a), y + r * 0.33 * math.sin(a) * flat, max(0.8, r * 0.022), VIOLET)


def small(k, x, y, r, col, rot):
    """遠一點的藍花：五個花瓣點和一個白心。"""
    for i in range(5):
        a = math.radians(rot + 72 * i)
        k.dot(x + math.cos(a) * r * 0.58, y + math.sin(a) * r * 0.46, r * 0.46, col)
    k.dot(x, y, r * 0.34, '#FFFFFF')
    if r > 7:
        k.line(arc(x, y, r * 0.98, r * 0.80, rot, rot + 150, 6), w=1.1, col=[BLUE, VIOLET], tin=0.2, tout=0.4, wob=0.2)
        k.line(arc(x, y, r * 0.98, r * 0.80, rot + 190, rot + 320, 6), w=1.0, col=[VIOLET, BLUE], tin=0.2, tout=0.4, wob=0.2)
        k.dot(x, y, r * 0.13, GOLD)


def road(k):
    """花路：底下是三層藍，上面一朵一朵的花，越近越大。"""
    r = k.rnd
    edge = lambda ph, a: (lambda s: a + 0.05 * math.sin(26 * s + ph))
    ROAD.ribbon(k, edge(0.4, -1.05), edge(2.0, 1.04), '#BDEBD3', ang=-30)
    ROAD.ribbon(k, edge(1.4, -0.95), edge(0.9, 0.92), '#9AD2F2', ang=-38)
    ROAD.ribbon(k, edge(2.2, -0.52), edge(3.0, 0.36), '#6FB4E8', ang=-26)
    for j in range(16):
        s0 = 0.02 + 0.055 * j
        ROAD.strand(k, s0, min(1.0, s0 + 0.20), -0.8 + 1.6 * ((j * 0.38) % 1), 2.0, '#FFFFFF' if j % 3 == 0 else [ramp(COOL, 0.1 * (j % 9)), ramp(RAINBOW, 0.4 + 0.05 * (j % 9))], wave=0.10, freq=13, ph=j * 1.7, tin=0.4, tout=0.5)
    spots = []
    for i in range(5200):
        s = r.random() ** 0.80
        v = r.uniform(-1.06, 1.05)
        spots.append((s, v))
    pts = []
    for s, v in spots:
        x, y = ROAD.at(s, v)
        size = (2.6 + ROAD.width(s) * 0.049) * r.uniform(0.72, 1.28)
        if x < -40 or x > W + 40 or y > H + 40:
            continue
        if any((x - a) ** 2 + ((y - b) * 1.25) ** 2 < (0.90 * (size + c)) ** 2 for a, b, c in pts):      # 花不要疊成一團
            continue
        pts.append((x, y, size))
    for x, y, size in sorted(pts, key=lambda q: q[1]):
        col = r.choice(PETALS)
        if size < 13:
            small(k, x, y, size, r.choice(('#FFFFFF', col, col, mix(col, '#FFFFFF', 0.35))), r.uniform(0, 72))
        else:
            if r.random() < 0.22:
                tuft(k, x + size, y + size * 0.6, size / 34)
            nemo(k, x, y, size, rot=r.uniform(0, 72), col=col, fine=size > 22)
    # 路邊的草
    for j in range(34):
        s = 0.10 + 0.86 * j / 34
        v = 1.05 if j % 2 else -1.06
        x, y = ROAD.at(s, v)
        if -20 < x < W + 20:
            tuft(k, x, y + 4, 0.35 + ROAD.width(s) / 520)


def cottage(k, x, y, s=1.0):
    """開滿藍花的小屋。原點在門口的地面。"""
    r = k.rnd
    wl = '#C98F5A'
    with k.push(x, y, s):
        # 煙囪
        k.fill([(34, -96), (34, -140), (56, -140), (56, -84)], '#FFC9A8', smooth=False)
        k.line([(34, -98), (34, -140), (56, -140), (56, -86)], w=1.9, col=[CORAL, wl], smooth=False, tin=0.1, tout=0.1, wob=0.1)
        for yy in (-128, -114, -101):
            k.line([(35, yy), (55, yy)], w=1.1, col=CORAL, tin=0.1, tout=0.2, wob=0.1)
        # 牆
        wall = [(-70, 2), (-74, -58), (72, -58), (70, 2)]
        k.fill(wall, '#FFF7E6', smooth=False)
        k.line([(-74, -58), (-70, 2), (70, 2), (73, -58)], w=2.0, col=[wl, CORAL, wl], smooth=False, tin=0.1, tout=0.1, wob=0.2)
        for bx, by in ((-58, -14), (-52, -22), (58, -44), (-60, -46), (24, -10)):      # 露出來的幾塊磚
            k.line([(bx - 6, by), (bx + 6, by), (bx + 6, by + 6), (bx - 6, by + 6), (bx - 6, by)], w=1.0, col=wl, smooth=False, tin=0.1, tout=0.1, wob=0.1)
        # 門
        door = [(-15, 2), (-15, -30), (-9, -42), (0, -46), (9, -42), (15, -30), (15, 2)]
        k.fill(door, '#FF9C7A', smooth=False)
        k.line(door, w=2.0, col=[CORAL, ROSE], smooth=False, tin=0.05, tout=0.05, wob=0.1)
        for dx in (-5, 5):
            k.line([(dx, 0), (dx, -40)], w=1.0, col=CORAL, tin=0.1, tout=0.2, wob=0.1)
        k.dot(9, -18, 2.0, GOLD)
        # 窗
        for wx in (-44, 44):
            k.fill([(wx - 13, -14), (wx - 13, -36), (wx, -43), (wx + 13, -36), (wx + 13, -14)], '#FFE9A0', smooth=False, lit=True)
            k.line([(wx - 13, -14), (wx - 13, -36), (wx, -43), (wx + 13, -36), (wx + 13, -14), (wx - 13, -14)], w=1.6, col=[wl, CORAL], smooth=False, tin=0.05, tout=0.05, wob=0.1)
            k.line([(wx, -42), (wx, -15)], w=1.1, col=wl, wob=0, tin=0.1, tout=0.1)
            k.line([(wx - 12, -27), (wx + 12, -27)], w=1.1, col=wl, wob=0, tin=0.1, tout=0.1)
            for q in range(5):      # 窗台的花
                k.dot(wx - 13 + 6.4 * q, -11 + (q % 2) * 2, 4.0, PETALS[q % 4])
                k.dot(wx - 13 + 6.4 * q, -11 + (q % 2) * 2, 1.3, '#FFFFFF')
        # 屋頂：厚厚的，邊緣像裙擺一樣彎下來
        roof = [(-96, -46), (-84, -74), (-52, -106), (-20, -126), (14, -128), (50, -108), (82, -76), (98, -48), (74, -52), (48, -58), (22, -54), (-4, -60), (-30, -54), (-56, -59), (-78, -52)]
        k.fill(roof, '#A9CDF3', ang=-50)
        for q in range(4):
            yy = -112 + 15 * q
            hw = 26 + 17 * q
            k.line([(-hw, yy + 6), (-hw * 0.4, yy - 1), (hw * 0.3, yy - 2), (hw, yy + 5)], w=1.4, col=[BLUE, VIOLET], tin=0.2, tout=0.3, wob=0.3)
        k.line(roof[:8], w=2.6, col=[BLUE, VIOLET, ROSE], tin=0.08, tout=0.1, wob=0.3)
        k.line(roof[7:] + roof[:1], w=2.2, col=[ROSE, VIOLET, BLUE], tin=0.08, tout=0.1, wob=0.3)
        # 從屋頂爬下來的花藤
        for vine in ([(-86, -66), (-82, -40), (-86, -16), (-78, 4)], [(84, -66), (80, -42), (86, -20), (78, 4)], [(-26, -56), (-24, -46), (-22, -36)], [(24, -56), (24, -44), (22, -34)]):
            k.line(vine, w=2.2, col=[TEAL, MINT], tin=0.05, tout=0.2, wob=0.4)
            for t in range(1, 6):
                a = vine[min(len(vine) - 1, t * len(vine) // 6)]
                k.dot(a[0] + r.uniform(-6, 6), a[1] + r.uniform(-6, 6), 3.4, '#9FE0D6')
        spots = []
        for i in range(400):
            a, b = r.uniform(-94, 96), r.uniform(-126, -48)
            top = -128 + 0.0088 * a * a      # 屋脊的弧
            if b < top + 5 or b > -50 + 6 * math.sin(a * 0.12):
                continue
            q = r.uniform(5.5, 9.5)
            if any((a - m) ** 2 + (b - n) ** 2 < (0.92 * (q + o)) ** 2 for m, n, o in spots):
                continue
            if r.random() < 0.80 or b > -76:
                spots.append((a, b, q))
        for vx, vy, sd in ((-84, -40, 1), (-85, -18, 1), (-79, 0, 1), (82, -42, 1), (85, -20, 1), (79, 0, 1), (-24, -42, 0), (23, -40, 0)):
            for i in range(3):
                spots.append((vx + r.uniform(-7, 7), vy + r.uniform(-8, 8), r.uniform(4.5, 7)))
        for a, b, q in sorted(spots, key=lambda z: z[1]):
            small(k, a, b, q, r.choice(('#6FB4E8', '#4A8FDD', '#8CC4F2', '#A9B6F2', '#FFFFFF')), r.uniform(0, 72))
        # 門口的石階和小籬笆
        for i, (hw, yy) in enumerate(((20, 5), (26, 13))):
            k.fill(arc(0, yy, hw, 5, 0, 350, 12), '#FFF0CF')
            k.line(arc(0, yy, hw, 5, -10, 200, 10), w=1.5, col=[GOLD, wl], tin=0.1, tout=0.2, wob=0.1)
        for side in (-1, 1):
            for i in range(5):
                fx = side * (92 + 17 * i)
                fy = 6 + 1.6 * i
                k.fill([(fx - 4, fy), (fx - 4, fy - 22), (fx, fy - 28), (fx + 4, fy - 22), (fx + 4, fy)], '#FFFFFF', smooth=False)
                k.line([(fx - 4, fy), (fx - 4, fy - 22), (fx, fy - 28), (fx + 4, fy - 22), (fx + 4, fy)], w=1.4, col=[VIOLET, ROSE], smooth=False, tin=0.05, tout=0.05, wob=0.1)
            k.line([(side * 86, -8), (side * 168, 0)], w=2.0, col=VIOLET, tin=0.05, tout=0.05, wob=0.2)


def breeze(k):
    for j in range(9):
        s0 = 0.05 + 0.085 * j
        o = 0.33 * j
        ROAD.strand(k, s0, min(1.0, s0 + 0.22), 1.12 + 0.16 * (j % 3), 1.8, [ramp(RAINBOW, (s0 + o) % 1), ramp(RAINBOW, (s0 + o + 0.22) % 1), ramp(RAINBOW, (s0 + o + 0.44) % 1)], wave=0.07, freq=12, ph=j * 1.9, tin=0.4, tout=0.5)
    P.swirl(k, 420, 560, 0.9, rot=-28, col=(ROSE, TEAL), w=1.6)
    P.swirl(k, 330, 1480, 1.0, rot=40, col=(GOLD, BLUE), w=1.6)


def foreground(k):
    r = k.rnd
    for x, y, s in ((60, 2330, 3.0), (300, 2380, 2.6), (560, 2400, 2.8), (820, 2380, 2.6), (1040, 2350, 3.2)):
        for i in range(7):      # 長長的草葉
            a = -90 + (i - 3) * 15 + r.uniform(-5, 5)
            ln = 72 * s * r.uniform(0.75, 1.1)
            tx, ty = x + ln * math.cos(math.radians(a)), y + ln * math.sin(math.radians(a))
            mx, my = x + ln * 0.5 * math.cos(math.radians(a * 0.7 - 27)), y + ln * 0.62 * math.sin(math.radians(a))
            L = spline([(x, y + 20), (mx, my), (tx, ty)], seg=8)
            wd = 5.0 * s
            n = len(L)
            blade = [(px - wd * math.sin(3.14 * min(1, j / n + 0.12)) * 0.5, py) for j, (px, py) in enumerate(L)] + [(px + wd * math.sin(3.14 * min(1, j / n + 0.12)) * 0.5, py) for j, (px, py) in list(enumerate(L))[::-1]]
            k.fill(blade, '#A8E0C2' if i % 2 else '#BDEBD3', smooth=False, ang=-80)
            k.line([(x, y + 20), (mx, my), (tx, ty)], w=2.4, col=['#2F9E77', MINT], tin=0.05, tout=0.4, wob=0.3)
    near = [(76, 2150, 84, 8, '#6FB4E8'), (262, 2262, 92, 40, '#8CC4F2'), (470, 2170, 70, 12, '#9AD2F2'), (640, 2290, 96, 28, '#6FB4E8'), (1010, 2262, 90, 50, '#8CC4F2'), (120, 2370, 78, 30, '#A9B6F2'), (850, 2372, 74, 4, '#A9B6F2'), (460, 2384, 66, 20, '#6FB4E8')]
    for x, y, rr, rot, c in near:
        k.line([(x, H + 30), (x + 6, y + rr * 1.6), (x, y)], w=6.0, col=['#2F9E77', '#7CC9B4'], tin=0.05, tout=0.1, wob=0.3)
    for x, y, rr, rot, c in sorted(near, key=lambda q: q[1]):
        nemo(k, x, y, rr, rot=rot, col=c, flat=0.80)
    P.butterfly(k, 838, 2130, 1.75, rot=16, col='#FFB7C8', tip='#F28FB1', left=0.78, right=1.0, line=(ROSE, VIOLET, BLUE))


def wallpaper(k, moving=True):
    sky(k)
    hills(k)
    cottage(k, 826, 300, 1.42)
    road(k)
    P.butterfly(k, 742, 118, 0.92, rot=-24, col='#FFE08A', tip='#FFB07A', left=1.0, right=0.74, line=(CORAL, ROSE, VIOLET))
    breeze(k)
    if moving:
        movers.paint(k, PATH, MOVERS)
    foreground(k)
