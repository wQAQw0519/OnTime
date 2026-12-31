# -*- coding: utf-8 -*-
"""翻牌遊戲的六種水果，和「自己的音樂」用的耳機。畫法和 icons.py 相同；六種的外形和主色都不一樣，剛睡醒也分得出來。"""
from icons import COOL, F, PINK, SEA, W, WARM
from ink import arc
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET

LEAF = [TEAL, MINT]
STALK = [GOLD, CORAL]


def leaf(k, x, y, s=1.0, rot=0.0):
    with k.push(x, y, s, rot=rot):
        P = [(0, 0), (12, -15), (32, -17), (45, -7), (30, 6), (12, 7)]
        F(k, P, '#CDEFD9', 2, 2)
        k.line([(0, 0), (12, -15), (32, -17), (46, -7)], w=W, col=LEAF, tin=0.12, tout=0.12)
        k.line([(0, 0), (13, 8), (31, 6), (46, -7)], w=W, col=LEAF, tin=0.12, tout=0.12)
        k.line([(6, -2), (22, -6), (36, -7)], w=W * 0.6, col=TEAL, tin=0.2, tout=0.4)


def apple(k):
    P = [(0, -24), (20, -36), (44, -30), (57, -6), (52, 26), (32, 54), (12, 58), (0, 53), (-12, 58), (-32, 54), (-52, 26), (-57, -6), (-44, -30), (-20, -36)]
    F(k, P, '#FFC4BF')
    k.line(P[:8], w=W * 1.15, col=[CORAL, ROSE], tin=0.12, tout=0.15)
    k.line([P[0]] + P[:6:-1], w=W * 1.15, col=[CORAL, ROSE], tin=0.12, tout=0.15)
    k.line([(0, -24), (2, -42), (12, -58)], w=W * 1.3, col=STALK, tin=0.05, tout=0.2)
    leaf(k, 6, -40, 0.9, rot=-8)
    k.line([(-40, -8), (-41, 10), (-34, 26)], w=W * 1.1, col='#FFFFFF', tin=0.25, tout=0.35)


def lemon(k):
    with k.push(rot=-24):
        P = [(-64, 2), (-52, -10), (-36, -32), (0, -42), (36, -32), (52, -12), (66, -2), (54, 12), (36, 32), (0, 42), (-36, 32), (-52, 14)]
        F(k, P, '#FFEE9E')
        k.line(P[:7], w=W * 1.15, col=WARM, tin=0.08, tout=0.12)
        k.line([P[0]] + P[:5:-1], w=W * 1.15, col=WARM, tin=0.08, tout=0.12)
        for x, y in ((-18, 8), (6, 18), (18, -2), (-4, -12), (30, 10)):
            k.dot(x, y, 2.4, GOLD)
        k.line([(-34, -12), (-20, -25), (-2, -29)], w=W * 1.1, col='#FFFFFF', tin=0.25, tout=0.35)
    leaf(k, 50, -34, 0.8, rot=-56)


def grape(k):
    k.line([(0, -40), (2, -54), (14, -64)], w=W * 1.3, col=STALK, tin=0.05, tout=0.2)
    leaf(k, 4, -46, 0.95, rot=2)
    r = 17
    for j, (n, y) in enumerate(((4, -22), (3, 6), (2, 32), (1, 56))):
        for i in range(n):
            x = (i - (n - 1) / 2) * 29
            F(k, arc(x, y, r, r, 0, 340, 10), ('#DCCBFF', '#D3D6FF')[(i + j) % 2], 2, 2)
            k.ring(x, y, r, w=W, col=([VIOLET, ROSE], [BLUE, VIOLET])[(i + j) % 2], start=60 + 50 * i, sweep=345)
            k.line(arc(x, y, r * 0.55, r * 0.55, 190, 250, 4), w=W * 0.9, col='#FFFFFF', tin=0.3, tout=0.3, wob=0)


def cherry(k):
    k.line([(-28, 12), (-20, -20), (10, -54)], w=W * 1.1, col=LEAF, tin=0.05, tout=0.1)
    k.line([(30, 20), (28, -16), (10, -54)], w=W * 1.1, col=LEAF, tin=0.05, tout=0.1)
    leaf(k, 10, -54, 1.0, rot=6)
    for x, y in ((-30, 34), (32, 40)):
        F(k, arc(x, y, 25, 23, 0, 340, 12), '#FFB3C6', 2, 3)
        k.ring(x, y, 25, 23, w=W * 1.15, col=[ROSE, CORAL], start=250, sweep=350)
        k.line([(x - 7, y - 19), (x, y - 15), (x + 7, y - 19)], w=W * 0.8, col=ROSE, tin=0.2, tout=0.3)
        k.line(arc(x, y, 14, 13, 160, 225, 5), w=W, col='#FFFFFF', tin=0.3, tout=0.3, wob=0)


def strawberry(k):
    P = [(0, -30), (30, -34), (52, -16), (48, 14), (26, 44), (0, 62), (-26, 44), (-48, 14), (-52, -16), (-30, -34)]
    F(k, P, '#FFC0B0')
    k.line(P[:6], w=W * 1.15, col=[CORAL, ROSE], tin=0.12, tout=0.10)
    k.line([P[0]] + P[:4:-1], w=W * 1.15, col=[CORAL, ROSE], tin=0.12, tout=0.10)
    for x, y in ((-26, -4), (-2, -6), (24, -4), (-14, 14), (12, 14), (0, 34), (-26, 18), (28, 16)):
        k.line([(x, y - 4), (x + 1, y + 4)], w=W * 1.1, col=GOLD, tin=0.3, tout=0.3, wob=0)
    cap = [(0, -30), (-20, -16), (-34, -30), (-46, -30), (-24, -46), (0, -40), (24, -46), (46, -30), (34, -30), (20, -16)]
    F(k, cap, '#CDEFD9', 1, 2)
    k.line(cap + cap[:1], w=W, col=LEAF, tin=0.05, tout=0.05)
    k.line([(0, -40), (2, -54), (12, -62)], w=W * 1.2, col=LEAF, tin=0.05, tout=0.2)


def melon(k):
    """一片西瓜。"""
    with k.push(0, -8, rot=-8):
        rim = arc(0, -14, 64, 64, 4, 176, 14)
        F(k, rim, '#CDEFD9', 2, 3, smooth=False)
        F(k, arc(0, -14, 54, 53, 4, 176, 14), '#FFFFFF', 1, 1, smooth=False)
        F(k, arc(0, -14, 48, 46, 4, 176, 14), '#FFB9BE', 1, 1, smooth=False)
        k.line(rim, w=W * 1.35, col=LEAF, tin=0.08, tout=0.08)
        k.line(arc(0, -14, 50, 48, 6, 174, 12), w=W * 0.8, col=[MINT, TEAL], tin=0.2, tout=0.2)
        k.line([(-66, -14), (0, -17), (66, -14)], w=W * 1.15, col=[CORAL, ROSE], tin=0.08, tout=0.1)
        for x, y in ((-26, -2), (0, 0), (26, -2), (-13, 14), (13, 14)):
            k.line([(x, y - 4.5), (x + 0.5, y + 4.5)], w=W * 1.5, col=INDIGO, tin=0.3, tout=0.2, wob=0)


def song(k):
    """自己的音樂：耳機和一個跑出來的音符。"""
    k.line(arc(-6, 6, 50, 54, 178, 362, 14), w=W * 1.2, col=COOL, tin=0.05, tout=0.05)
    k.line(arc(-6, 6, 41, 44, 186, 354, 12), w=W * 0.8, col=COOL, tin=0.15, tout=0.15)
    for s, fill, col in ((-1, '#FFD9E4', PINK), (1, '#FFEBAE', WARM)):
        x = -6 + s * 48
        P = [(x - 13, 4), (x, -4), (x + 13, 4), (x + 14, 38), (x, 48), (x - 14, 38)]
        F(k, P, fill, 2, 3)
        k.line(P + P[:1], w=W * 1.1, col=col, tin=0.05, tout=0.05)
        k.line([(x, 8), (x + 1, 34)], w=W * 0.8, col=col, tin=0.2, tout=0.3)
    F(k, arc(-10, 34, 9, 7, 0, 340, 8, rot=-18), '#DCEBFF', 1, 2)
    k.ring(-10, 34, 9, 7, w=W, col=SEA, rot=-18)
    k.line([(-1, 32), (-2, 8), (8, 12), (12, 20)], w=W, col=SEA, tin=0.05, tout=0.2)
    k.star4(64, -46, 9, GOLD, w=1.7)
    k.dot(-64, -40, 3, ROSE)


FRUITS = [('fruit_apple', '蘋果', apple), ('fruit_lemon', '檸檬', lemon), ('fruit_grape', '葡萄', grape), ('fruit_cherry', '櫻桃', cherry),
          ('fruit_strawberry', '草莓', strawberry), ('fruit_melon', '西瓜', melon), ('song', '自己的音樂', song)]
