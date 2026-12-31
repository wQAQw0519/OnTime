# -*- coding: utf-8 -*-
"""功能圖標：和桌布、貓同一種線。每個圖標兩種線色（一冷一暖），局部填淡色而且故意和線錯開一點，像手帳小圖。

每個圖標畫在以 (0,0) 為中心、上下左右各約 80 的範圍內。
"""
import math

from ink import arc
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET

COOL = [VIOLET, BLUE]
SEA = [BLUE, TEAL]
WARM = [GOLD, CORAL]
PINK = [CORAL, ROSE]
W = 3.0


def F(k, P, col, dx=4, dy=4, smooth=True):
    k.fill([(x + dx, y + dy) for x, y in P], col, smooth=smooth)


def box(k, x0, y0, x1, y1, col, w=W, r=6):
    """手畫方框：四筆，每筆稍微超出一點或留一點空隙。"""
    k.line([(x0 + r, y0), (x1 - r * 0.4, y0 - 1)], w=w, col=col, tin=0.15, tout=0.2)
    k.line([(x1, y0 + r * 0.3), (x1 + 1, y1 - r)], w=w, col=col, tin=0.15, tout=0.2)
    k.line([(x1 - r * 0.3, y1), (x0 + r, y1 + 1)], w=w, col=col, tin=0.15, tout=0.2)
    k.line([(x0, y1 - r * 0.4), (x0 - 1, y0 + r)], w=w, col=col, tin=0.15, tout=0.2)


def megaphone(k):
    with k.push(rot=-16):
        F(k, [(-46, -12), (34, -46), (45, -20), (47, 2), (45, 26), (34, 50), (-46, 14)], '#FFEBAE', smooth=False)
        F(k, arc(34, 2, 11, 46, 0, 340, 10), '#FFD0C2', 3, 3)
        k.line([(-46, -13), (-6, -30), (34, -47)], w=W, col=COOL, tin=0.1, tout=0.2)
        k.line([(-46, 15), (-6, 33), (34, 51)], w=W, col=COOL, tin=0.1, tout=0.2)
        k.line([(-47, -15), (-49, 1), (-47, 17)], w=W, col=VIOLET, tin=0.2, tout=0.2)
        k.ring(34, 2, 11, 48, w=W * 0.9, col=COOL, start=95, sweep=345)
        k.line([(-30, 22), (-24, 48), (-10, 47), (-13, 28)], w=W * 0.9, col=SEA, tin=0.15, tout=0.2)
        k.line([(-49, -6), (-61, -8), (-62, 10), (-49, 9)], w=W * 0.85, col=VIOLET, tin=0.2, tout=0.2)
        for r, a in ((34, 40), (50, 32)):
            k.line(arc(30, 2, r, r * 1.25, -a, a, 8), w=W, col=WARM, tin=0.3, tout=0.3)
    k.star4(-52, -52, 10, GOLD, w=1.8)
    k.dot(-70, 34, 3, ROSE)


def crescent(cx, cy, r, dx, dy, r2, n=22):
    d = math.hypot(dx, dy)
    ph = math.degrees(math.atan2(dy, dx))
    al = math.degrees(math.acos((d * d + r * r - r2 * r2) / (2 * d * r)))
    be = math.degrees(math.acos((d * d + r2 * r2 - r * r) / (2 * d * r2)))
    outer = arc(cx, cy, r, r, ph + al, ph + 360 - al, n)
    inner = arc(cx + dx, cy + dy, r2, r2, ph + 180 + be, ph + 180 - be, n)
    return outer, inner


def moon(k):
    o, i = crescent(-8, 6, 54, 26, -18, 45)
    F(k, o + i, '#FFEBAE', smooth=False)
    k.line(o[::2], w=W, col=[GOLD, CORAL, ROSE], tin=0.25, tout=0.25)
    k.line(i[::2], w=W * 0.8, col=[ROSE, CORAL, GOLD], tin=0.25, tout=0.25)
    for x, y, s, c in ((34, -50, 16, VIOLET), (58, -22, 10, BLUE)):
        k.line([(x, y), (x + s, y - 1), (x + 1, y + s), (x + s + 2, y + s)], w=W * 0.85, col=c, smooth=False, tin=0.12, tout=0.25, wob=0.2)
    k.star4(-60, -44, 9, VIOLET, w=1.7)
    k.dot(52, 40, 3, TEAL)
    k.dot(-26, 2, 2.6, CORAL)
    k.line(arc(-30, 14, 9, 7, 20, 160, 5), w=2.0, col=CORAL, tin=0.3, tout=0.3, wob=0)  # 閉著的眼睛


def clock(k):
    F(k, arc(0, 6, 50, 50, 0, 340, 12), '#DCEBFF')
    k.ring(0, 6, 50, w=W, col=COOL, start=250, sweep=345)
    k.ring(0, 6, 46, w=1.2, col=BLUE, start=40, sweep=200, tin=0.4, tout=0.4)
    for a in range(0, 360, 30):
        r0, r1 = (36, 43) if a % 90 == 0 else (41, 43)
        ca, sa = math.cos(math.radians(a)), math.sin(math.radians(a))
        k.line([(r0 * ca, 6 + r0 * sa), (r1 * ca, 6 + r1 * sa)], w=2.2 if a % 90 == 0 else 1.6, col=BLUE, wob=0, tin=0.2, tout=0.2)
    k.line([(0, 8), (0, -24)], w=W * 1.1, col=PINK, tin=0.05, tout=0.6, wob=0)
    k.line([(0, 6), (22, 18)], w=W * 1.1, col=WARM[::-1], tin=0.05, tout=0.6, wob=0)
    k.dot(0, 6, 4, CORAL)
    k.line([(-34, 50), (-42, 62)], w=W, col=VIOLET, tin=0.1, tout=0.4)
    k.line([(34, 50), (42, 62)], w=W, col=VIOLET, tin=0.1, tout=0.4)
    k.line([(-9, -50), (0, -58), (9, -50)], w=W * 0.9, col=VIOLET, tin=0.2, tout=0.2)
    k.line(arc(0, 6, 66, 66, -72, -8, 8), w=W * 0.9, col=WARM, tin=0.3, tout=0.1)
    k.line([(57, -10), (66, -2), (71, -15)], w=W * 0.9, col=CORAL, smooth=False, tin=0.2, tout=0.2)
    k.dot(-62, -40, 3, GOLD)


def gift(k):
    F(k, [(-44, -6), (44, -6), (44, 56), (-44, 56)], '#FFD9E4', smooth=False)
    F(k, [(-52, -26), (52, -26), (52, -6), (-52, -6)], '#FFC2D4', smooth=False)
    F(k, [(-9, -26), (9, -26), (9, 56), (-9, 56)], '#FFEBAE', 2, 3, smooth=False)
    box(k, -44, -6, 44, 56, [ROSE, VIOLET])
    box(k, -52, -26, 52, -6, [ROSE, VIOLET], r=4)
    k.line([(-9, -24), (-9, 54)], w=W * 0.8, col=WARM, tin=0.1, tout=0.3)
    k.line([(9, -24), (9, 54)], w=W * 0.8, col=WARM, tin=0.1, tout=0.3)
    for s in (-1, 1):
        k.line([(0, -27), (s * 18, -54), (s * 40, -50), (s * 32, -32), (0, -27)], w=W, col=WARM, tin=0.15, tout=0.2, curve=0.5)
        k.line([(0, -27), (s * 14, -14), (s * 24, -4)], w=W * 0.8, col=PINK, tin=0.1, tout=0.5)
    k.dot(0, -28, 4.5, CORAL)
    k.star4(62, -52, 10, GOLD, w=1.8)
    k.star4(-64, -36, 7, VIOLET, w=1.5)
    k.dot(62, -18, 3, TEAL)


def wallpaper(k):
    with k.push(rot=-5):
        F(k, [(-52, -46), (52, -46), (52, 46), (-52, 46)], '#DCEBFF', smooth=False)
        F(k, arc(22, -14, 13, 13, 0, 340, 8), '#FFEBAE', 3, 3)
        box(k, -52, -46, 52, 46, COOL, r=8)
        k.ring(22, -14, 13, w=W * 0.85, col=WARM, start=200)
        for y, c in ((14, SEA), (30, [TEAL, MINT])):
            k.line([(-44, y), (-28, y - 8), (-10, y + 2), (8, y - 8), (26, y + 2), (44, y - 5)], w=W * 0.9, col=c, tin=0.2, tout=0.3)
        k.line([(-40, -8), (-24, -30), (-10, -10)], w=W * 0.8, col=[TEAL, BLUE], tin=0.2, tout=0.3)
    with k.push(52, 52, rot=-45):
        F(k, [(-30, -5), (-10, -8), (-4, 0), (-10, 8), (-30, 5), (-40, 0)], '#E6DBFF', 2, 2)
        k.line([(-40, 0), (-30, -6), (-10, -8), (-3, 0), (-10, 8), (-30, 6), (-40, 0)], w=W * 0.8, col=PINK, tin=0.1, tout=0.1)
        k.line([(-3, -5), (30, -3)], w=W * 0.9, col=WARM, tin=0.1, tout=0.3)
        k.line([(-3, 5), (30, 3)], w=W * 0.9, col=WARM, tin=0.1, tout=0.3)
        k.line([(30, -4), (33, 0), (30, 4)], w=W * 0.8, col=CORAL, tin=0.2, tout=0.2)
    k.star4(-62, -58, 8, GOLD, w=1.6)


def today(k):
    F(k, arc(0, 12, 30, 30, 180, 360, 10) + [(30, 12), (-30, 12)], '#FFEBAE', smooth=False)
    k.line(arc(0, 12, 30, 30, 176, 364, 10), w=W, col=[GOLD, CORAL, ROSE], tin=0.18, tout=0.18)
    for i, a in enumerate(range(195, 350, 25)):
        ca, sa = math.cos(math.radians(a)), math.sin(math.radians(a))
        r1 = 56 if i % 2 == 0 else 50
        k.line([(40 * ca, 12 + 40 * sa), (r1 * ca, 12 + r1 * sa)], w=W * 0.9, col=WARM, tin=0.15, tout=0.5, wob=0)
    for y, c, s in ((22, SEA, 1), (40, [TEAL, MINT], -1)):
        k.line([(-62, y), (-42, y - 9 * s), (-20, y + 3 * s), (0, y - 9 * s), (22, y + 3 * s), (42, y - 9 * s), (62, y)], w=W, col=c,
               tin=0.2, tout=0.3)
    k.line([(-34, 56), (-18, 50), (0, 57), (18, 50), (34, 56)], w=W * 0.8, col=[BLUE, VIOLET], tin=0.25, tout=0.3)
    k.dot(-60, -30, 3, VIOLET)
    k.star4(60, -40, 8, VIOLET, w=1.5)


def face(k, x, y, s=1.0, col=INDIGO):
    k.dot(x - 10 * s, y - 2 * s, 3.2 * s, col)
    k.dot(x + 10 * s, y - 2 * s, 3.2 * s, col)
    k.line(arc(x, y + 5 * s, 6 * s, 5 * s, 20, 160, 5), w=2.0 * s, col=col, tin=0.25, tout=0.25, wob=0)
    k.dot(x - 19 * s, y + 7 * s, 3.4 * s, '#FFB7C8')
    k.dot(x + 19 * s, y + 7 * s, 3.4 * s, '#FFB7C8')


def friends(k):
    F(k, arc(34, 18, 27, 25, 0, 340, 10), '#DCEBFF')
    k.ring(34, 18, 27, 25, w=W, col=COOL, start=200, sweep=340)
    F(k, arc(-20, 2, 36, 33, 0, 340, 12), '#FFEBAE')
    k.ring(-20, 2, 36, 33, w=W, col=PINK, start=285, sweep=345)
    face(k, -22, 4, 1.05)
    face(k, 36, 20, 0.85)
    k.line([(-22, -31), (-26, -46), (-14, -52), (-10, -42)], w=W * 0.85, col=[CORAL, GOLD], tin=0.1, tout=0.5)
    k.star4(46, -22, 8, GOLD, w=1.6)
    k.line([(-56, 50), (-30, 58), (10, 56), (60, 54)], w=W * 0.8, col=SEA, tin=0.3, tout=0.4)
    k.dot(66, -44, 3, ROSE)


def records(k):
    F(k, [(-40, -50), (40, -50), (40, 54), (-40, 54)], '#FFF3C9', smooth=False)
    box(k, -40, -50, 40, 54, COOL, r=8)
    for x in (-24, -8, 8, 24):
        k.line([(x, -58), (x + 1, -42)], w=W * 0.9, col=VIOLET, tin=0.2, tout=0.3, wob=0)
    for i, y in enumerate((-22, 4, 30)):
        if i < 2:
            k.line([(-30, y), (-24, y + 7), (-13, y - 8)], w=W, col=PINK, smooth=False, tin=0.15, tout=0.4)
        else:
            k.star4(-22, y, 8, GOLD, w=1.7)
        k.line([(-2, y), (14, y - 1), (28 - i * 6, y + 1)], w=W * 0.8, col=SEA, tin=0.2, tout=0.4)
    k.dot(58, -40, 3, CORAL)
    k.star4(60, 30, 7, VIOLET, w=1.5)


def settings(k):
    P = [((42 + 7 * math.sin(8 * a)) * math.cos(a), (42 + 7 * math.sin(8 * a)) * math.sin(a)) for a in [i * 6.283 / 64 for i in range(64)]]
    F(k, P, '#D8F3E6', smooth=False)
    k.line(P[:34], w=W, col=[TEAL, BLUE], tin=0.12, tout=0.15, seg=3)
    k.line(P[31:] + P[:2], w=W, col=[BLUE, VIOLET], tin=0.15, tout=0.12, seg=3)
    k.ring(0, 0, 15, w=W, col=PINK, start=120)
    k.dot(0, 0, 4, GOLD)
    k.star4(62, -52, 8, GOLD, w=1.6)
    k.dot(-62, 44, 3, ROSE)


def prepare(k):
    with k.push(rot=-38):
        F(k, [(-62, -7), (20, -7), (20, 7), (-62, 7)], '#DCEBFF', 3, 4, smooth=False)
        F(k, [(20, -8), (58, -8), (58, 8), (20, 8)], '#FFFFFF', 3, 4, smooth=False)
        k.line([(-62, -7), (58, -8)], w=W, col=COOL, tin=0.1, tout=0.15)
        k.line([(-62, 7), (58, 8)], w=W, col=COOL, tin=0.1, tout=0.15)
        k.line([(-62, -7), (-68, 0), (-62, 7)], w=W, col=VIOLET, tin=0.2, tout=0.2)
        k.line([(58, -8), (62, 0), (58, 8)], w=W, col=BLUE, tin=0.2, tout=0.2)
        for x in (24, 33, 42, 51):
            k.line([(x, -9), (x + 1, -24)], w=W * 0.9, col=SEA, tin=0.1, tout=0.4, wob=0)
        F(k, [(20, -26), (30, -36), (44, -32), (56, -38), (60, -27), (40, -24)], '#FFD0C2', 2, 2)
        k.line([(20, -26), (30, -36), (44, -31), (56, -38), (60, -27)], w=W * 0.9, col=PINK, tin=0.15, tout=0.3)
    k.bubble(46, 22, 11, fill='#DCEBFF', line=BLUE, w=1.8)
    k.bubble(62, 44, 6, fill='#FFE3EA', line=ROSE, w=1.5)
    k.star4(-50, -40, 9, GOLD, w=1.7)


def leave(k):
    F(k, [(-34, -56), (16, -44), (16, 60), (-34, 56)], '#FFD0C2', smooth=False)
    k.line([(-36, 58), (-35, -56), (36, -57), (37, 58)], w=W, col=COOL, smooth=False, tin=0.08, tout=0.12)
    k.line([(-34, -55), (16, -44), (17, 60), (-34, 57)], w=W * 0.9, col=PINK, smooth=False, tin=0.1, tout=0.15)
    k.dot(6, 8, 4, GOLD)
    k.line([(-52, 59), (0, 61), (56, 58)], w=W * 0.8, col=SEA, tin=0.25, tout=0.35)
    k.line([(46, 4), (62, 0), (78, 4)], w=W, col=WARM, tin=0.2, tout=0.15)
    k.line([(69, -7), (79, 4), (68, 14)], w=W, col=CORAL, smooth=False, tin=0.2, tout=0.2)
    k.line([(48, -24), (60, -27)], w=W * 0.7, col=GOLD, tin=0.2, tout=0.5)
    k.line([(48, 30), (58, 32)], w=W * 0.7, col=GOLD, tin=0.2, tout=0.5)
    k.star4(-58, -44, 8, VIOLET, w=1.5)


def arrive(k):
    F(k, [(-18, -54), (8, -56), (30, -48), (48, -44), (30, -36), (10, -30), (-18, -26)], '#FFD0C2', 3, 3)
    k.line([(-20, 58), (-19, 0), (-20, -58)], w=W * 1.1, col=COOL, tin=0.08, tout=0.2)
    k.line([(-18, -55), (8, -57), (30, -48), (50, -44)], w=W, col=PINK, tin=0.1, tout=0.25)
    k.line([(50, -44), (30, -36), (10, -30), (-18, -26)], w=W, col=[ROSE, CORAL], tin=0.2, tout=0.15)
    k.line([(-2, -46), (14, -42)], w=W * 0.7, col=CORAL, tin=0.2, tout=0.4)
    F(k, arc(-10, 62, 48, 16, 180, 360, 10), '#D8F3E6', 2, 2, smooth=False)
    k.line(arc(-10, 62, 48, 16, 185, 355, 10), w=W, col=[TEAL, MINT], tin=0.2, tout=0.25)
    for x, h in ((12, 12), (20, 8), (-44, 9)):
        k.line([(x, 50 + (h < 10) * 3), (x + 2, 50 - h)], w=W * 0.7, col=MINT, tin=0.1, tout=0.6, wob=0)
    k.star4(52, 6, 11, GOLD, w=1.8, fill='#FFF3C9')
    k.dot(62, -12, 3, VIOLET)


ICONS = [('megaphone', '叫起床', megaphone), ('moon', '我要睡了', moon), ('clock', '算時間', clock), ('gift', '拆禮物', gift),
         ('wallpaper', '換桌布', wallpaper), ('today', '今天', today), ('friends', '朋友', friends), ('records', '紀錄', records),
         ('settings', '設定', settings), ('prepare', '準備', prepare), ('leave', '出門', leave), ('arrive', '抵達', arrive)]


def sheet(out):
    from ink import Ink, mix
    from render import page, shot
    cols, cell, rowh = 4, 330, 370
    W_, half = cols * cell, 3 * rowh + 110
    k = Ink(W_, half * 2, seed=5)
    k.fill([(0, half), (W_, half), (W_, half * 2), (0, half * 2)], '#171A3D', smooth=False)
    labels = ''
    for mode in (0, 1):
        k.tone = (lambda c: mix(c, "#FFFFFF", 0.30)) if mode else None
        k.rnd.seed(5)
        y0 = mode * half + 90
        labels += '<div style="position:absolute;left:40px;top:%dpx;font:38px xinyin;color:%s">%s</div>' % (
            mode * half + 24, '#FFFFFF' if mode else '#2B2F77', '深色模式：線調亮，淡色塊留著，外框看得見' if mode else '淺色模式')
        for i, (key, name, fn) in enumerate(ICONS):
            cx, cy = (i % cols) * cell + cell / 2, y0 + (i // cols) * rowh + cell / 2 - 10
            with k.push(cx, cy, 1.5):
                fn(k)
            labels += '<div style="position:absolute;left:%dpx;top:%dpx;width:%dpx;text-align:center;font:34px iansui;color:%s">%s</div>' % (
                cx - cell / 2, cy + cell / 2 - 40, cell, '#FFFFFF' if mode else '#2B2F77', name)
    k.tone = None
    shot(page(k.svg() + labels, W_, half * 2, bg='#FFFFFF'), out, W_, half * 2)


if __name__ == '__main__':
    import sys
    sheet(sys.argv[1])
