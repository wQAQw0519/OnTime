# -*- coding: utf-8 -*-
"""其餘圖標：交通工具、出門前要做的事、鈴聲、關鬧鐘的遊戲、設定用的小圖。畫法和 icons.py 相同。"""
import math

from icons import COOL, F, PINK, SEA, W, WARM, box
from ink import arc
from tints import BLUE, CORAL, GOLD, INDIGO, MINT, ROSE, TEAL, VIOLET

SKY, BUTTER, PEACH, PINKY, LILAC, GREEN = '#DCEBFF', '#FFEBAE', '#FFD0C2', '#FFD9E4', '#E6DBFF', '#D8F3E6'
LEAF = [TEAL, MINT]


def ground(k, y=58, x0=-60, x1=62, col=SEA):
    k.line([(x0, y), (-20, y + 3), (20, y - 1), (x1, y + 2)], w=W * 0.8, col=col, tin=0.25, tout=0.35)


def wheel(k, x, y, r, fill=SKY, col=COOL):
    F(k, arc(x, y, r, r, 0, 340, 10), fill, 2, 3)
    k.ring(x, y, r, w=W, col=col, sweep=345)
    k.dot(x, y, r * 0.22, GOLD)


# ---- 交通工具 ----
def walk(k):
    """兩隻一前一後的鞋子，後面跟著腳步線。"""
    for x, y, s, fill, col in ((-30, 26, 0.82, SKY, COOL), (22, -6, 1.0, BUTTER, PINK)):
        with k.push(x, y, s, rot=-8):
            P = [(-34, -26), (-10, -26), (2, -8), (30, 0), (40, 14), (36, 24), (-34, 24), (-38, 2)]
            F(k, P, fill)
            k.line([(-34, -26), (-22, -30), (-10, -26), (0, -10), (18, -4), (36, 4), (41, 17), (34, 24)], w=W, col=col, tin=0.1, tout=0.15)
            k.line([(34, 24), (0, 26), (-33, 24), (-38, 4), (-34, -26)], w=W, col=col[::-1], tin=0.12, tout=0.1)
            k.line([(-36, 14), (0, 16), (38, 14)], w=W * 0.7, col='#FFFFFF' if fill == BUTTER else col, tin=0.2, tout=0.3)
            for i in range(3):
                k.line([(-6 + i * 9, -14 + i * 6), (4 + i * 9, -20 + i * 6)], w=W * 0.7, col=CORAL, tin=0.1, tout=0.3, wob=0)
    for i, x in enumerate((-66, -72, -64)):
        k.line([(x, 14 + i * 14), (x + 14, 12 + i * 14)], w=W * 0.7, col=TEAL, tin=0.4, tout=0.2)
    k.star4(58, -46, 9, GOLD, w=1.7)


def bike(k):
    wheel(k, -36, 24, 27)
    wheel(k, 38, 24, 27, GREEN, SEA)
    k.line([(-36, 24), (-14, -18), (26, -18), (0, 24), (-36, 24)], w=W, col=PINK, smooth=False, tin=0.05, tout=0.05)
    k.line([(-20, -30), (0, 24)], w=W, col=PINK, tin=0.1, tout=0.1)
    k.line([(20, -40), (26, -18), (38, 24)], w=W, col=PINK, smooth=False, tin=0.05, tout=0.1)
    k.line([(-32, -32), (-20, -35), (-8, -31)], w=W * 1.7, col=VIOLET, tin=0.2, tout=0.25)
    k.line([(20, -40), (32, -48), (42, -42)], w=W * 1.1, col=VIOLET, tin=0.1, tout=0.3)
    k.dot(0, 24, 4, CORAL)
    k.line([(0, 24), (8, 34), (15, 34)], w=W * 0.8, col=GOLD, tin=0.1, tout=0.2)
    ground(k)
    k.star4(-52, -44, 8, GOLD, w=1.6)


def scooter(k):
    body = [(-56, 4), (-50, -16), (-20, -18), (-8, 14), (20, 18), (30, -30), (40, -30), (44, 6), (50, 24), (30, 32), (-40, 32), (-58, 24)]
    F(k, body, PEACH)
    wheel(k, -36, 36, 17)
    wheel(k, 42, 36, 17)
    k.line([(-56, 22), (-58, 2), (-46, -16), (-20, -18), (-9, 4), (2, 16), (22, 16)], w=W, col=PINK, tin=0.1, tout=0.1)
    k.line([(22, 16), (28, -10), (27, -44)], w=W, col=PINK, tin=0.1, tout=0.1)
    k.line([(27, -44), (42, -20), (47, 14)], w=W, col=[CORAL, GOLD], tin=0.1, tout=0.15)
    k.line([(14, -52), (28, -46), (42, -54)], w=W * 1.2, col=VIOLET, tin=0.15, tout=0.2)
    k.line([(-54, -22), (-34, -27), (-14, -22)], w=W * 1.9, col=VIOLET, tin=0.2, tout=0.25)
    k.dot(41, -34, 5, GOLD)
    k.line([(-22, 32), (22, 33)], w=W, col=PINK, tin=0.1, tout=0.1)
    k.line([(-72, 8), (-64, 6)], w=W * 0.8, col=TEAL, tin=0.3, tout=0.2)
    k.line([(-78, 20), (-66, 19)], w=W * 0.8, col=TEAL, tin=0.3, tout=0.2)
    k.star4(-44, -50, 8, GOLD, w=1.6)


def car(k):
    P = [(-60, 6), (-44, 0), (-28, -32), (22, -34), (40, -2), (58, 6), (62, 32), (-62, 32)]
    F(k, P, SKY)
    F(k, [(-26, -24), (-6, -25), (-6, -4), (-36, -4)], '#FFFFFF', 2, 2, smooth=False)
    F(k, [(4, -25), (18, -25), (30, -4), (4, -4)], '#FFFFFF', 2, 2, smooth=False)
    k.line([(-62, 32), (-62, 10), (-45, 0), (-36, -20), (-24, -34), (0, -37), (22, -34), (40, -3), (58, 6), (64, 20), (62, 32)], w=W, col=COOL, tin=0.06, tout=0.06)
    k.line([(-24, 33), (24, 33)], w=W, col=COOL, tin=0.1, tout=0.1)
    k.line([(-34, -4), (-22, -25), (-6, -26), (-6, -4), (-34, -4)], w=W * 0.75, col=SEA, smooth=False, tin=0.1, tout=0.1)
    k.line([(4, -4), (4, -26), (18, -26), (30, -4), (4, -4)], w=W * 0.75, col=SEA, smooth=False, tin=0.1, tout=0.1)
    wheel(k, -38, 34, 15, LILAC)
    wheel(k, 38, 34, 15, LILAC)
    k.line([(52, 14), (61, 15)], w=W * 1.4, col=GOLD, tin=0.2, tout=0.2)
    k.line([(-61, 16), (-54, 16)], w=W * 1.4, col=CORAL, tin=0.2, tout=0.2)
    k.star4(50, -44, 9, GOLD, w=1.7)
    k.dot(-52, -38, 3, ROSE)


def bus(k):
    F(k, [(-58, -42), (58, -42), (60, 34), (-60, 34)], BUTTER, smooth=False)
    F(k, [(-46, -28), (-18, -28), (-18, -4), (-46, -4)], '#FFFFFF', 2, 2, smooth=False)
    F(k, [(-10, -28), (18, -28), (18, -4), (-10, -4)], '#FFFFFF', 2, 2, smooth=False)
    F(k, [(28, -28), (50, -28), (50, 28), (28, 28)], SKY, 2, 2, smooth=False)
    box(k, -58, -42, 58, 34, WARM, r=9)
    for x0, x1, y1 in ((-46, -18, -4), (-10, 18, -4), (28, 50, 30)):
        k.line([(x0, y1), (x0, -28), (x1, -28), (x1, y1), (x0, y1)], w=W * 0.75, col=COOL, smooth=False, tin=0.08, tout=0.1)
    k.line([(39, -26), (39, 28)], w=W * 0.6, col=BLUE, tin=0.2, tout=0.3)
    k.line([(-56, 10), (-20, 13), (22, 9)], w=W, col=PINK, tin=0.15, tout=0.3)
    wheel(k, -32, 38, 14, LILAC)
    wheel(k, 26, 38, 14, LILAC)
    k.star4(-66, -54, 8, VIOLET, w=1.6)


def train(k):
    """有煙囪的小火車頭。"""
    F(k, [(-40, -46), (-2, -46), (-2, 24), (-40, 24)], PINKY, smooth=False)
    F(k, [(-2, -14), (44, -14), (56, 6), (52, 24), (-2, 24)], SKY)
    F(k, [(-32, -36), (-10, -36), (-10, -14), (-32, -14)], '#FFFFFF', 2, 2, smooth=False)
    k.line([(-40, 24), (-40, -46), (-2, -47), (-2, 24)], w=W, col=PINK, smooth=False, tin=0.08, tout=0.1)
    k.line([(-46, -48), (-20, -53), (5, -48)], w=W * 1.3, col=ROSE, tin=0.15, tout=0.2)
    k.line([(-32, -14), (-32, -36), (-10, -36), (-10, -14), (-32, -14)], w=W * 0.75, col=PINK, smooth=False, tin=0.1, tout=0.1)
    k.line([(-2, -14), (24, -17), (46, -13), (57, 4), (54, 24)], w=W, col=COOL, tin=0.1, tout=0.12)
    k.line([(24, -16), (22, -36)], w=W, col=COOL, tin=0.05, tout=0.1)
    k.line([(36, -36), (35, -16)], w=W, col=COOL, tin=0.1, tout=0.05)
    k.line([(17, -37), (29, -40), (41, -36)], w=W * 1.2, col=VIOLET, tin=0.15, tout=0.2)
    k.line([(-46, 25), (4, 27), (58, 24)], w=W * 1.1, col=GOLD, tin=0.12, tout=0.2)
    for x, r in ((-26, 13), (6, 11), (34, 11)):
        wheel(k, x, 40, r, BUTTER, WARM)
    k.line([(30, -48), (36, -60), (48, -58), (56, -66), (70, -60)], w=W * 0.9, col=SEA, tin=0.2, tout=0.5)
    ground(k, 60)
    k.star4(-60, -34, 7, GOLD, w=1.5)


def metro(k):
    """正面看的捷運車廂。"""
    P = [(-40, -30), (-30, -50), (0, -56), (30, -50), (40, -30), (42, 30), (28, 40), (-28, 40), (-42, 30)]
    F(k, P, SKY)
    F(k, [(-28, -34), (28, -34), (30, -4), (-30, -4)], '#FFFFFF', 2, 2, smooth=False)
    k.line([(-42, 28), (-42, -26), (-32, -50), (0, -57), (32, -50), (42, -26), (42, 28)], w=W, col=COOL, tin=0.06, tout=0.06)
    k.line([(42, 28), (28, 41), (-28, 41), (-42, 28)], w=W, col=COOL[::-1], tin=0.1, tout=0.1)
    k.line([(-30, -4), (-28, -34), (28, -34), (30, -4), (-30, -4)], w=W * 0.8, col=SEA, smooth=False, tin=0.08, tout=0.1)
    k.line([(0, -33), (0, -5)], w=W * 0.6, col=TEAL, tin=0.2, tout=0.3)
    k.line([(-40, 10), (0, 13), (40, 10)], w=W * 0.9, col=PINK, tin=0.15, tout=0.2)
    for x in (-24, 24):
        F(k, arc(x, 25, 6, 6, 0, 330, 8), BUTTER, 1, 2)
        k.ring(x, 25, 6.5, w=W * 0.8, col=WARM)
    k.line([(-22, 42), (-38, 62)], w=W, col=VIOLET, tin=0.05, tout=0.3)
    k.line([(22, 42), (38, 62)], w=W, col=VIOLET, tin=0.05, tout=0.3)
    k.line([(-28, 52), (28, 53)], w=W * 0.8, col=GOLD, tin=0.15, tout=0.25)
    k.star4(58, -46, 8, GOLD, w=1.6)
    k.dot(-58, -30, 3, ROSE)


# ---- 出門前要做的事 ----
def shower(k):
    k.line([(-46, 58), (-47, 0), (-44, -44), (-20, -58), (10, -52), (18, -34)], w=W * 1.1, col=COOL, tin=0.08, tout=0.08)
    F(k, arc(18, -18, 34, 18, 180, 360, 10) + [(52, -16), (-16, -16)], SKY, smooth=False)
    k.line(arc(18, -16, 35, 20, 178, 362, 10), w=W, col=SEA, tin=0.12, tout=0.12)
    k.line([(-18, -15), (18, -12), (54, -15)], w=W, col=SEA, tin=0.12, tout=0.15)
    for i, (x, y) in enumerate(((-6, 2), (10, 4), (26, 4), (42, 2), (-10, 24), (8, 26), (28, 26), (46, 24), (0, 46), (20, 48), (40, 46))):
        k.line([(x, y), (x - 2 + i % 2, y + 12)], w=W * 0.95, col=TEAL if i % 2 else BLUE, tin=0.4, tout=0.2, wob=0)
    k.bubble(-26, 44, 9, fill='#FFE3EA', line=ROSE, w=1.6)
    k.bubble(-64, -30, 6, fill=SKY, line=BLUE, w=1.4)
    k.star4(66, -50, 9, GOLD, w=1.7)


def makeup(k):
    """口紅和小鏡子。"""
    with k.push(-28, 6, rot=-10):
        F(k, [(-14, -8), (14, -8), (14, 50), (-14, 50)], LILAC, smooth=False)
        F(k, [(-10, -34), (10, -34), (10, -8), (-10, -8)], BUTTER, 2, 3, smooth=False)
        F(k, [(-9, -34), (-9, -52), (8, -62), (9, -34)], '#FFB3C4', 1, 2, smooth=False)
        box(k, -14, -8, 14, 50, COOL, r=3)
        k.line([(-10, -9), (-10, -34), (10, -34), (10, -9)], w=W * 0.85, col=WARM, smooth=False, tin=0.1, tout=0.1)
        k.line([(-9, -35), (-9, -52), (8, -62), (9, -35)], w=W * 0.95, col=[ROSE, CORAL], smooth=False, tin=0.1, tout=0.1)
        k.line([(-13, 8), (13, 9)], w=W * 0.7, col=VIOLET, tin=0.2, tout=0.3)
    with k.push(34, 0, rot=14):
        F(k, arc(0, -20, 27, 30, 0, 340, 12), '#FFFFFF')
        F(k, arc(0, -20, 20, 23, 0, 340, 12), SKY, 2, 2)
        k.ring(0, -20, 27, 30, w=W, col=PINK, start=100, sweep=345)
        k.line(arc(-2, -22, 14, 17, 190, 260, 5), w=W * 0.8, col='#FFFFFF', tin=0.3, tout=0.3, wob=0)
        k.line([(-5, 12), (-5, 48), (0, 54), (5, 48), (5, 12)], w=W * 0.9, col=PINK, tin=0.08, tout=0.08)
    k.star4(-60, -46, 8, GOLD, w=1.6)
    k.dot(64, 44, 3, TEAL)


def breakfast(k):
    """荷包蛋吐司和一杯熱牛奶。"""
    P = [(-60, -14), (-54, -34), (-30, -36), (-20, -32), (-6, -36), (14, -32), (18, -14), (12, 0), (12, 46), (-56, 46), (-56, 0)]
    F(k, P, BUTTER)
    F(k, [(-46, -4), (-34, -18), (-14, -16), (0, -4), (-4, 16), (-10, 30), (-34, 32), (-46, 16)], '#FFFFFF', 1, 2)
    F(k, arc(-22, 6, 11, 10, 0, 330, 8), '#FFD66B', 1, 1)
    k.line([(-56, 46), (-56, 2), (-62, -14), (-54, -34), (-34, -38), (-21, -32), (-8, -38), (14, -33), (20, -14), (13, 2), (12, 46), (-56, 46)], w=W, col=WARM, tin=0.05, tout=0.06)
    k.ring(-22, 6, 11, 10, w=W * 0.8, col=WARM)
    k.line([(-46, -4), (-34, -18), (-14, -17), (0, -4), (-4, 16), (-10, 31), (-34, 33), (-47, 16), (-46, -4)], w=W * 0.7, col=[CORAL, GOLD], tin=0.1, tout=0.1)
    F(k, [(28, 6), (60, 6), (56, 48), (32, 48)], SKY, 2, 3, smooth=False)
    k.line([(28, 6), (32, 48), (56, 48), (60, 6)], w=W, col=COOL, smooth=False, tin=0.08, tout=0.08)
    k.line(arc(44, 6, 16, 4, 0, 350, 10), w=W * 0.8, col=COOL, tin=0.1, tout=0.1)
    k.line([(60, 16), (72, 18), (70, 32), (58, 34)], w=W * 0.9, col=BLUE, tin=0.1, tout=0.1)
    for x in (38, 50):
        k.line([(x, -6), (x + 5, -16), (x - 2, -26), (x + 4, -38)], w=W * 0.8, col=PINK, tin=0.3, tout=0.5)
    ground(k, 56, col=LEAF)


def clothes(k):
    P = [(-24, -46), (-10, -36), (10, -36), (24, -46), (58, -22), (44, 0), (30, -8), (32, 50), (-32, 50), (-30, -8), (-44, 0), (-58, -22)]
    F(k, P, LILAC, smooth=False)
    for y in (12, 28):
        k.line([(-29, y), (0, y + 2), (30, y)], w=W * 1.5, col=PINK, tin=0.06, tout=0.06)
    k.line([(-24, -46), (-58, -22), (-44, 1), (-30, -8), (-32, 50)], w=W, col=COOL, smooth=False, tin=0.05, tout=0.08)
    k.line([(-32, 50), (0, 52), (32, 50)], w=W, col=COOL, tin=0.08, tout=0.08)
    k.line([(32, 50), (30, -8), (44, 1), (58, -22), (24, -46)], w=W, col=COOL[::-1], smooth=False, tin=0.08, tout=0.05)
    k.line([(-24, -46), (-12, -34), (0, -31), (12, -34), (24, -46)], w=W, col=PINK, tin=0.1, tout=0.1)
    k.star4(-54, 34, 8, GOLD, w=1.6)
    k.dot(56, 20, 3, TEAL)


def bag(k):
    P = [(-36, -26), (-20, -40), (20, -40), (36, -26), (42, 44), (30, 54), (-30, 54), (-42, 44)]
    F(k, P, GREEN)
    F(k, [(-24, 12), (24, 12), (26, 44), (-26, 44)], BUTTER, 2, 2)
    k.line([(-42, 42), (-40, 0), (-35, -28), (-18, -41), (18, -41), (35, -28), (40, 0), (42, 42)], w=W, col=LEAF, tin=0.06, tout=0.06)
    k.line([(42, 42), (30, 55), (-30, 55), (-42, 42)], w=W, col=[MINT, BLUE], tin=0.08, tout=0.08)
    k.line([(-14, -42), (-13, -58), (0, -64), (13, -58), (14, -42)], w=W * 1.1, col=COOL, tin=0.08, tout=0.08)
    k.line([(-26, 44), (-25, 14), (0, 11), (25, 14), (26, 44)], w=W * 0.9, col=WARM, tin=0.08, tout=0.08)
    k.line([(-24, 22), (0, 25), (24, 22)], w=W * 0.8, col=WARM, tin=0.15, tout=0.2)
    k.line([(6, 24), (8, 34)], w=W, col=CORAL, tin=0.1, tout=0.2)
    k.line([(-30, -14), (0, -10), (30, -14)], w=W * 0.8, col=SEA, tin=0.2, tout=0.3)
    k.star4(58, -40, 8, GOLD, w=1.6)
    k.dot(-58, -18, 3, ROSE)


def pet(k):
    """圓臉小狗和飯碗。"""
    F(k, [(-34, -10), (-28, -36), (0, -44), (28, -36), (34, -10), (24, 14), (0, 20), (-24, 14)], '#FFFFFF')
    F(k, [(-30, -38), (-48, -32), (-50, -4), (-38, 0), (-30, -20)], PEACH, 2, 3)
    F(k, [(30, -38), (48, -32), (50, -4), (38, 0), (30, -20)], PEACH, 2, 3)
    k.line([(-26, -38), (0, -46), (26, -38)], w=W, col=PINK, tin=0.1, tout=0.1)
    k.line([(-26, -38), (-46, -36), (-52, -6), (-40, 0), (-31, -18)], w=W, col=PINK, tin=0.1, tout=0.2)
    k.line([(26, -38), (46, -36), (52, -6), (40, 0), (31, -18)], w=W, col=PINK, tin=0.1, tout=0.2)
    k.line([(-34, -4), (-24, 16), (0, 22), (24, 16), (34, -4)], w=W, col=PINK, tin=0.15, tout=0.15)
    k.dot(-13, -14, 3.4, INDIGO)
    k.dot(13, -14, 3.4, INDIGO)
    k.dot(0, -4, 4.2, CORAL)
    k.line([(-8, 4), (-3, 8), (0, 2), (3, 8), (8, 4)], w=2.0, col=CORAL, tin=0.2, tout=0.2, wob=0)
    F(k, [(-38, 34), (38, 34), (46, 58), (-46, 58)], SKY, 2, 2, smooth=False)
    k.line([(-38, 34), (-47, 58), (0, 60), (47, 58), (38, 34)], w=W, col=COOL, smooth=False, tin=0.06, tout=0.06)
    k.line([(-38, 34), (-20, 27), (0, 31), (18, 26), (38, 34)], w=W, col=WARM, tin=0.1, tout=0.1)
    k.star4(64, -46, 8, GOLD, w=1.6)


def plus(k):
    """自己加：一顆泡泡裡的加號。"""
    F(k, arc(0, 0, 48, 48, 0, 340, 14), LILAC)
    k.ring(0, 0, 49, w=W, col=COOL, start=230, sweep=345)
    k.line([(-22, 1), (0, -1), (23, 0)], w=W * 1.7, col=PINK, tin=0.12, tout=0.2)
    k.line([(1, -22), (-1, 0), (0, 23)], w=W * 1.7, col=WARM, tin=0.12, tout=0.2)
    k.line(arc(0, 0, 38, 38, 195, 250, 6), w=W, col='#FFFFFF', tin=0.3, tout=0.3, wob=0)
    k.star4(58, -48, 9, GOLD, w=1.7)
    k.dot(-58, 40, 3, TEAL)


# ---- 鈴聲 ----
def note(k):
    for x, y in ((-34, 38), (26, 26)):
        F(k, arc(x, y, 17, 13, 0, 340, 10, rot=-18), PINKY, 2, 3)
        k.ring(x, y, 17, 13, w=W, col=PINK, rot=-18)
    k.line([(-18, 34), (-19, -10), (-18, -40)], w=W * 1.1, col=COOL, tin=0.05, tout=0.08)
    k.line([(42, 22), (41, -20), (42, -54)], w=W * 1.1, col=COOL, tin=0.05, tout=0.08)
    F(k, [(-18, -40), (42, -54), (42, -36), (-18, -22)], BUTTER, 2, 2, smooth=False)
    k.line([(-19, -40), (12, -50), (43, -55)], w=W * 1.5, col=WARM, tin=0.08, tout=0.12)
    k.line([(-18, -22), (12, -31), (42, -36)], w=W, col=WARM, tin=0.08, tout=0.12)
    k.star4(-54, -30, 10, GOLD, w=1.8)
    k.star4(64, 4, 7, VIOLET, w=1.5)
    k.dot(4, 6, 3, TEAL)


def duck(k):
    F(k, [(-44, 10), (-30, -2), (0, 2), (20, -4), (44, 12), (40, 34), (10, 46), (-30, 42), (-48, 28)], BUTTER)
    F(k, arc(16, -26, 24, 22, 0, 340, 12), BUTTER)
    F(k, [(38, -30), (62, -26), (60, -16), (38, -16)], PEACH, 2, 2)
    k.line([(-4, -12), (-8, -30), (4, -48), (24, -50), (40, -34), (38, -14), (26, -2), (42, 12), (42, 32), (12, 47), (-28, 43), (-49, 28), (-52, 6), (-34, 4), (-14, 6), (0, -4)],
           w=W, col=[GOLD, CORAL, ROSE], tin=0.06, tout=0.08)
    k.line([(38, -31), (54, -32), (65, -25), (54, -19), (39, -16)], w=W, col=[CORAL, ROSE], tin=0.1, tout=0.15)
    k.line([(41, -24), (58, -25)], w=W * 0.7, col=CORAL, tin=0.1, tout=0.3)
    k.dot(22, -32, 3.6, INDIGO)
    k.line([(-22, 16), (-4, 24), (16, 14)], w=W * 0.9, col=CORAL, tin=0.2, tout=0.3)
    k.line([(-60, 50), (-40, 44), (-18, 53), (6, 46), (30, 54), (58, 47)], w=W, col=SEA, tin=0.2, tout=0.3)
    for a in (-48, -22, 4):
        ca, sa = math.cos(math.radians(a)), math.sin(math.radians(a))
        k.line([(50 + 22 * ca, -34 + 22 * sa), (50 + 32 * ca, -34 + 32 * sa)], w=W * 0.9, col=VIOLET, tin=0.1, tout=0.4, wob=0)


def slide(k):
    """滑哨：一根管子和一路往下滑的音符線。"""
    with k.push(-16, -14, rot=28):
        F(k, [(-46, -11), (40, -11), (40, 11), (-46, 11)], SKY, 3, 3, smooth=False)
        k.line([(-46, -11), (40, -12)], w=W, col=COOL, tin=0.06, tout=0.1)
        k.line([(-46, 11), (40, 12)], w=W, col=COOL, tin=0.06, tout=0.1)
        k.line(arc(40, 0, 5, 12, 0, 350, 8), w=W * 0.9, col=BLUE, tin=0.1, tout=0.1)
        k.line([(-47, -11), (-50, 0), (-47, 11)], w=W, col=VIOLET, tin=0.1, tout=0.1)
        k.line([(-30, -12), (-20, -12)], w=W * 1.6, col=CORAL, tin=0.2, tout=0.2)
        k.line([(40, 0), (62, 0)], w=W, col=WARM, tin=0.05, tout=0.1)
        k.line([(62, -8), (62, 8)], w=W * 1.3, col=CORAL, tin=0.15, tout=0.15)
    k.line([(-56, 6), (-40, 26), (-22, 26), (-14, 42), (6, 42), (14, 58), (40, 60)], w=W, col=[ROSE, VIOLET, BLUE], tin=0.25, tout=0.1)
    k.line([(31, 51), (42, 60), (30, 68)], w=W, col=BLUE, smooth=False, tin=0.15, tout=0.2)
    k.star4(56, -34, 9, GOLD, w=1.7)
    k.dot(-58, -44, 3, TEAL)


def frog(k):
    P = [(-50, 14), (-46, -14), (-28, -26), (0, -20), (28, -26), (46, -14), (50, 14), (34, 40), (0, 48), (-34, 40)]
    F(k, P, '#CDEFD6')
    for s in (-1, 1):
        F(k, arc(s * 26, -30, 15, 15, 0, 340, 10), '#FFFFFF', 1, 2)
        k.ring(s * 26, -30, 15, w=W, col=LEAF, start=60, sweep=345)
        k.dot(s * 26, -29, 5, INDIGO)
    k.line([(-41, -20), (-50, 4), (-46, 28), (-24, 46), (0, 49)], w=W, col=LEAF, tin=0.1, tout=0.1)
    k.line([(41, -20), (50, 4), (46, 28), (24, 46), (0, 49)], w=W, col=LEAF, tin=0.1, tout=0.1)
    k.line([(-12, -24), (0, -21), (12, -24)], w=W, col=LEAF, tin=0.15, tout=0.15)
    F(k, [(-28, 8), (0, 12), (28, 8), (16, 28), (0, 32), (-16, 28)], PINKY, 0, 2)
    k.line([(-30, 7), (0, 12), (30, 7)], w=W, col=PINK, tin=0.1, tout=0.1)
    k.line([(-29, 8), (-16, 28), (0, 33), (16, 28), (29, 8)], w=W, col=PINK, tin=0.1, tout=0.1)
    k.dot(-38, 10, 4.5, '#FFB7C8')
    k.dot(38, 10, 4.5, '#FFB7C8')
    k.line([(60, -8), (68, -22), (64, -40)], w=W * 0.9, col=COOL, tin=0.3, tout=0.2)
    k.line([(-60, -8), (-68, -22), (-64, -40)], w=W * 0.9, col=COOL, tin=0.3, tout=0.2)


def ufo(k):
    F(k, arc(0, -16, 26, 28, 180, 360, 12), SKY, 2, 3, smooth=False)
    F(k, arc(0, -8, 56, 17, 0, 340, 14), LILAC)
    k.line(arc(0, -16, 27, 29, 178, 362, 10), w=W, col=SEA, tin=0.1, tout=0.1)
    k.ring(0, -8, 57, 17, w=W, col=COOL, start=200, sweep=345)
    k.line(arc(0, -20, 30, 8, 10, 170, 8), w=W * 0.7, col=BLUE, tin=0.2, tout=0.2)
    for x, c in ((-34, GOLD), (-12, CORAL), (12, ROSE), (34, GOLD)):
        k.dot(x, -1 + abs(x) * -0.05, 4, c)
    F(k, [(-20, 10), (20, 10), (40, 58), (-40, 58)], '#FFF3C9', 0, 0, smooth=False)
    k.line([(-22, 11), (-32, 34), (-42, 58)], w=W * 0.9, col=WARM, tin=0.1, tout=0.4)
    k.line([(22, 11), (32, 34), (42, 58)], w=W * 0.9, col=WARM, tin=0.1, tout=0.4)
    k.star4(-2, 38, 9, CORAL, w=1.7)
    k.star4(60, -46, 8, GOLD, w=1.6)
    k.star4(-56, -44, 7, VIOLET, w=1.5)


def bolt(k):
    P = [(10, -58), (-34, 8), (-6, 8), (-14, 58), (36, -12), (6, -12), (24, -58)]
    F(k, P, BUTTER, smooth=False)
    k.line([(10, -58), (-34, 8), (-6, 9), (-14, 58)], w=W * 1.1, col=WARM, smooth=False, tin=0.05, tout=0.08)
    k.line([(-14, 58), (36, -12), (7, -13), (25, -58), (10, -58)], w=W * 1.1, col=[ROSE, CORAL, GOLD], smooth=False, tin=0.08, tout=0.05)
    for a in (200, 226, -20, 8, 34):
        ca, sa = math.cos(math.radians(a)), math.sin(math.radians(a))
        k.line([(48 * ca, 48 * sa), (62 * ca, 62 * sa)], w=W * 0.9, col=SEA, tin=0.1, tout=0.4, wob=0)
    k.dot(-52, 34, 3, VIOLET)


def alarm(k):
    """兩顆鈴鐺的老鬧鐘。"""
    for s in (-1, 1):
        with k.push(s * 32, -42, rot=s * 32):
            F(k, arc(0, 6, 19, 17, 180, 360, 10), BUTTER, 1, 2, smooth=False)
            k.line(arc(0, 6, 20, 18, 176, 364, 10), w=W, col=WARM, tin=0.1, tout=0.1)
            k.line([(-21, 7), (21, 7)], w=W, col=CORAL, tin=0.1, tout=0.1)
    F(k, arc(0, 12, 42, 42, 0, 340, 14), PINKY)
    F(k, arc(0, 12, 32, 32, 0, 340, 14), '#FFFFFF', 1, 1)
    k.ring(0, 12, 43, w=W, col=PINK, start=250, sweep=346)
    k.line([(0, 14), (0, -10)], w=W * 1.1, col=COOL, tin=0.05, tout=0.5, wob=0)
    k.line([(0, 12), (17, 20)], w=W * 1.1, col=COOL, tin=0.05, tout=0.5, wob=0)
    k.dot(0, 12, 4, GOLD)
    k.line([(-30, 46), (-40, 60)], w=W * 1.1, col=VIOLET, tin=0.05, tout=0.3)
    k.line([(30, 46), (40, 60)], w=W * 1.1, col=VIOLET, tin=0.05, tout=0.3)
    k.line([(0, -34), (0, -46)], w=W, col=VIOLET, tin=0.1, tout=0.2)
    for s in (-1, 1):
        k.line(arc(s * 20, -8, 52, 46, 200 if s < 0 else -52, 232 if s < 0 else -20, 6), w=W * 0.9, col=SEA, tin=0.3, tout=0.3)


def cloud(k):
    P = [(-52, 20), (-56, 0), (-38, -14), (-26, -34), (2, -38), (20, -22), (42, -18), (56, 2), (48, 20)]
    F(k, P, SKY)
    k.line([(-50, 21), (-60, 6), (-52, -10), (-38, -13), (-34, -32), (-10, -44), (12, -36), (22, -20), (42, -21), (58, -4), (50, 20)], w=W, col=COOL, tin=0.08, tout=0.08)
    k.line([(-50, 21), (0, 24), (50, 20)], w=W, col=COOL[::-1], tin=0.15, tout=0.2)
    k.line(arc(-14, -4, 9, 7, 20, 160, 5), w=2.2, col=VIOLET, tin=0.3, tout=0.3, wob=0)
    k.line(arc(16, -4, 9, 7, 20, 160, 5), w=2.2, col=VIOLET, tin=0.3, tout=0.3, wob=0)
    k.dot(-27, 9, 4, '#FFB7C8')
    k.dot(29, 9, 4, '#FFB7C8')
    k.line([(-44, 40), (-24, 34), (-4, 42), (16, 35), (36, 42)], w=W * 0.9, col=PINK, tin=0.3, tout=0.4)
    k.line([(-20, 56), (0, 50), (20, 57), (44, 51)], w=W * 0.8, col=WARM, tin=0.3, tout=0.4)
    k.star4(60, -40, 8, GOLD, w=1.6)


def spark(k):
    """逗趣音效：彩帶炸開的派對筒。"""
    F(k, [(-56, 58), (-22, -8), (14, 28)], BUTTER, 2, 0, smooth=False)
    k.line([(-22, -9), (-40, 24), (-57, 59)], w=W, col=WARM, tin=0.08, tout=0.05)
    k.line([(-57, 59), (-20, 46), (15, 29)], w=W, col=WARM, tin=0.05, tout=0.08)
    k.line(arc(-4, 10, 26, 9, 0, 350, 12, rot=46), w=W, col=PINK, tin=0.08, tout=0.08)
    k.line([(-40, 26), (-28, 36), (-18, 45)], w=W * 1.2, col=CORAL, tin=0.15, tout=0.2)
    k.line([(0, -6), (4, -28), (-10, -36), (0, -56)], w=W * 1.1, col=COOL, tin=0.1, tout=0.3)
    k.line([(12, 4), (30, -8), (28, -28), (50, -36), (54, -56)], w=W * 1.1, col=PINK, tin=0.1, tout=0.3)
    k.line([(20, 18), (40, 12), (48, 26), (68, 18)], w=W * 1.1, col=LEAF, tin=0.1, tout=0.3)
    k.star4(24, -48, 9, GOLD, w=1.7)
    k.star4(62, -12, 8, VIOLET, w=1.6)
    for x, y, c in ((-26, -34, CORAL), (44, 46, BLUE), (-44, -12, TEAL)):
        k.dot(x, y, 3.6, c)


def wave(k):
    """電子節奏：高高低低的音量條，上面一條彩色波線。"""
    for i, (h, fill, col) in enumerate(((26, SKY, COOL), (52, LILAC, COOL), (36, PINKY, PINK), (66, BUTTER, WARM), (44, PEACH, WARM), (22, GREEN, LEAF))):
        x = -60 + i * 21
        F(k, [(x, 52), (x, 52 - h), (x + 14, 52 - h), (x + 14, 52)], fill, 2, 2, smooth=False)
        k.line([(x, 53), (x, 52 - h), (x + 14, 51 - h), (x + 14, 53)], w=W * 0.9, col=col, smooth=False, tin=0.06, tout=0.08)
    k.line([(-66, 56), (0, 58), (68, 55)], w=W, col=SEA, tin=0.15, tout=0.3)
    k.line([(-66, -18), (-50, -40), (-34, -10), (-16, -46), (2, -14), (20, -52), (38, -24), (52, -46), (68, -34)], w=W * 1.1, col=[VIOLET, BLUE, TEAL, GOLD, CORAL, ROSE], tin=0.12, tout=0.2)


def bell(k):
    P = [(-42, 30), (-34, 12), (-32, -14), (-20, -38), (0, -46), (20, -38), (32, -14), (34, 12), (42, 30)]
    F(k, P, BUTTER)
    k.line([(-44, 31), (-34, 14), (-33, -12), (-21, -38), (0, -47), (21, -38), (33, -12), (34, 14), (44, 31)], w=W, col=[GOLD, CORAL, ROSE], tin=0.06, tout=0.06)
    k.line([(-47, 32), (0, 36), (47, 31)], w=W * 1.2, col=WARM, tin=0.12, tout=0.18)
    k.line(arc(0, 38, 12, 14, 10, 170, 8), w=W, col=PINK, tin=0.1, tout=0.1)
    k.line([(-6, -48), (0, -58), (6, -48)], w=W, col=VIOLET, tin=0.1, tout=0.1)
    k.line([(-18, -24), (-22, -4)], w=W, col='#FFFFFF', tin=0.3, tout=0.4)
    k.line(arc(-6, -10, 62, 50, 196, 226, 6), w=W * 0.9, col=COOL, tin=0.3, tout=0.3)
    k.line(arc(6, -10, 62, 50, -46, -16, 6), w=W * 0.9, col=COOL, tin=0.3, tout=0.3)
    k.star4(58, 26, 7, GOLD, w=1.5)


# ---- 關鬧鐘的遊戲 ----
def math_(k):
    F(k, [(-46, -50), (46, -50), (46, 52), (-46, 52)], SKY, smooth=False)
    box(k, -46, -50, 46, 52, COOL, r=9)
    k.line([(-46, 1), (0, 2), (46, 0)], w=W * 0.7, col=BLUE, tin=0.15, tout=0.2)
    k.line([(0, -48), (1, 0), (0, 50)], w=W * 0.7, col=BLUE, tin=0.15, tout=0.2)
    k.line([(-34, -24), (-12, -25)], w=W * 1.5, col=PINK, tin=0.12, tout=0.2)
    k.line([(-23, -36), (-23, -13)], w=W * 1.5, col=PINK, tin=0.12, tout=0.2)
    k.line([(13, -24), (35, -25)], w=W * 1.5, col=WARM, tin=0.12, tout=0.2)
    k.line([(-32, 16), (-14, 36)], w=W * 1.5, col=[TEAL, MINT], tin=0.12, tout=0.2)
    k.line([(-14, 16), (-32, 36)], w=W * 1.5, col=[TEAL, MINT], tin=0.12, tout=0.2)
    k.line([(13, 21), (35, 20)], w=W * 1.5, col=COOL, tin=0.12, tout=0.2)
    k.line([(13, 33), (35, 32)], w=W * 1.5, col=COOL, tin=0.12, tout=0.2)
    k.star4(62, -54, 8, GOLD, w=1.6)


def cards(k):
    with k.push(-20, 2, rot=-14):
        F(k, [(-26, -42), (26, -42), (26, 42), (-26, 42)], LILAC, smooth=False)
        box(k, -26, -42, 26, 42, COOL, r=7)
        for i in range(3):
            for j in range(4):
                k.dot(-15 + i * 14, -28 + j * 18, 2.6, VIOLET)
    with k.push(20, 0, rot=10):
        F(k, [(-27, -43), (27, -43), (27, 43), (-27, 43)], '#FFFFFF', smooth=False)
        box(k, -27, -43, 27, 43, PINK, r=7)
        F(k, [(0, 22), (-18, 0), (-14, -14), (-4, -14), (0, -6), (4, -14), (14, -14), (18, 0)], '#FFB3C4', 1, 1)
        k.line([(0, -6), (-6, -15), (-16, -12), (-17, 2), (0, 22)], w=W, col=PINK, tin=0.1, tout=0.1)
        k.line([(0, -6), (6, -15), (16, -12), (17, 2), (0, 22)], w=W, col=PINK, tin=0.1, tout=0.1)
    k.star4(62, -44, 8, GOLD, w=1.6)
    k.dot(-60, -44, 3, TEAL)


def colors(k):
    """顏色辨識：調色盤。"""
    P = [(-52, 6), (-44, -30), (-8, -48), (34, -38), (54, -8), (44, 14), (20, 14), (14, 30), (6, 48), (-24, 46), (-46, 30)]
    F(k, P, '#FFF3C9')
    k.line([(-53, 8), (-46, -30), (-10, -49), (32, -40), (55, -10), (46, 14), (22, 14), (14, 28), (10, 46)], w=W, col=COOL, tin=0.06, tout=0.1)
    k.line([(10, 46), (-12, 52), (-40, 38), (-53, 8)], w=W, col=COOL[::-1], tin=0.1, tout=0.06)
    for x, y, f, c in ((-30, -12, '#FF9FB0', ROSE), (-6, -30, '#FFD66B', GOLD), (24, -24, '#9FDFB6', MINT), (36, -4, '#9CC4FF', BLUE), (-30, 18, '#C9B3FF', VIOLET)):
        F(k, arc(x, y, 8.5, 8, 0, 330, 8), f, 1, 1)
        k.ring(x, y, 8.5, 8, w=W * 0.7, col=c)
    F(k, arc(-6, 26, 7, 6, 0, 330, 8), '#FFFFFF', 0, 0)
    k.ring(-6, 26, 7, 6, w=W * 0.7, col=VIOLET)
    k.line([(62, 58), (38, 28)], w=W * 1.4, col=WARM, tin=0.1, tout=0.1)
    k.line([(38, 28), (30, 16)], w=W * 1.9, col=PINK, tin=0.1, tout=0.7)


def dice(k):
    top = [(0, -52), (46, -30), (0, -6), (-46, -30)]
    F(k, top, '#FFFFFF', 1, 2, smooth=False)
    F(k, [(-46, -30), (0, -6), (0, 50), (-46, 24)], PINKY, 1, 2, smooth=False)
    F(k, [(46, -30), (0, -6), (0, 50), (46, 24)], BUTTER, 1, 2, smooth=False)
    k.line([(0, -53), (-46, -30), (-46, 24), (0, 51)], w=W, col=[ROSE, VIOLET], smooth=False, tin=0.05, tout=0.05)
    k.line([(0, -53), (46, -30), (46, 24), (0, 51)], w=W, col=[CORAL, GOLD], smooth=False, tin=0.05, tout=0.05)
    k.line([(-46, -30), (0, -6), (46, -30)], w=W, col=PINK, smooth=False, tin=0.06, tout=0.08)
    k.line([(0, -6), (0, 50)], w=W, col=PINK, tin=0.05, tout=0.1)
    k.dot(0, -30, 5, VIOLET)
    for x, y in ((-34, -8), (-12, 24)):
        k.dot(x, y, 4.6, ROSE)
    for x, y in ((12, 6), (23, 8), (34, -8), (12, 30), (34, 18)):
        k.dot(x, y, 4.0, CORAL)
    k.star4(-58, -48, 8, GOLD, w=1.6)
    k.line(arc(0, 0, 66, 58, -40, -8, 6), w=W * 0.9, col=SEA, tin=0.3, tout=0.2)


def pencil(k):
    F(k, [(-50, -46), (30, -46), (30, 50), (-50, 50)], '#FFFFFF', smooth=False)
    box(k, -50, -46, 30, 50, COOL, r=8)
    for y, x1 in ((-24, 14), (-6, 4), (12, 10)):
        k.line([(-38, y), (-14, y - 1), (x1, y + 1)], w=W * 0.8, col=SEA, tin=0.15, tout=0.3)
    with k.push(28, 8, rot=-52):
        F(k, [(-36, -9), (34, -9), (34, 9), (-36, 9)], BUTTER, 1, 2, smooth=False)
        F(k, [(-36, -9), (-56, 0), (-36, 9)], PEACH, 0, 1, smooth=False)
        k.line([(34, -9), (-36, -10), (-57, 0), (-36, 10), (34, 9)], w=W, col=WARM, smooth=False, tin=0.06, tout=0.06)
        k.line([(-36, -9), (-33, 0), (-36, 9)], w=W * 0.8, col=CORAL, tin=0.1, tout=0.1)
        k.line([(34, -9), (42, -8), (43, 8), (34, 9)], w=W, col=PINK, smooth=False, tin=0.08, tout=0.08)
        k.line([(-56, 0), (-49, 0)], w=W * 1.5, col=INDIGO, tin=0.1, tout=0.3, wob=0)
    k.star4(60, -48, 8, GOLD, w=1.6)


# ---- 設定、朋友、紀錄用的小圖 ----
def bed(k):
    """叫自己：蓋著被子的小床。"""
    F(k, [(-56, 4), (56, 4), (56, 34), (-56, 34)], LILAC, smooth=False)
    F(k, [(-52, -12), (-22, -14), (-20, 6), (-52, 6)], '#FFFFFF', 1, 2)
    F(k, arc(-12, -6, 14, 13, 0, 340, 10), PEACH, 1, 1)
    F(k, [(-4, 2), (10, -14), (44, -12), (56, 6), (56, 24), (-6, 24)], SKY, 1, 2)
    k.line([(-62, -40), (-62, 56)], w=W * 1.2, col=WARM, tin=0.08, tout=0.1)
    k.line([(62, -12), (62, 56)], w=W * 1.2, col=WARM, tin=0.08, tout=0.1)
    k.line([(-62, 36), (0, 38), (62, 35)], w=W * 1.2, col=WARM, tin=0.08, tout=0.1)
    k.line([(-54, 6), (-54, -10), (-36, -17), (-24, -12)], w=W * 0.9, col=COOL, tin=0.1, tout=0.2)
    k.line(arc(-12, -6, 15, 14, 150, 330, 8), w=W, col=PINK, tin=0.1, tout=0.1)
    k.line([(-10, 24), (-6, 2), (12, -15), (44, -13), (58, 8), (58, 24)], w=W, col=COOL, tin=0.08, tout=0.1)
    k.line([(4, 6), (28, 0), (56, 10)], w=W * 0.8, col=BLUE, tin=0.2, tout=0.3)
    k.line(arc(-14, -5, 5, 4, 20, 160, 5), w=2.0, col=CORAL, tin=0.3, tout=0.3, wob=0)
    for x, y, s, c in ((14, -44, 13, VIOLET), (36, -62, 9, BLUE)):
        k.line([(x, y), (x + s, y - 1), (x + 1, y + s), (x + s + 2, y + s)], w=W * 0.85, col=c, smooth=False, tin=0.12, tout=0.25, wob=0.2)


def stats(k):
    for i, (h, fill, col) in enumerate(((34, SKY, COOL), (58, PINKY, PINK), (82, BUTTER, WARM))):
        x = -46 + i * 32
        F(k, [(x, 48), (x, 48 - h), (x + 22, 48 - h), (x + 22, 48)], fill, 2, 2, smooth=False)
        k.line([(x, 49), (x, 48 - h), (x + 22, 47 - h), (x + 22, 49)], w=W, col=col, smooth=False, tin=0.05, tout=0.06)
    k.line([(-58, 52), (0, 54), (60, 50)], w=W, col=SEA, tin=0.12, tout=0.3)
    k.line([(-52, -4), (-30, -28), (-6, -22), (22, -54)], w=W, col=LEAF, tin=0.2, tout=0.1)
    k.line([(10, -56), (24, -56), (24, -42)], w=W, col=TEAL, smooth=False, tin=0.15, tout=0.2)
    k.star4(58, -34, 9, GOLD, w=1.7)


def volume(k):
    F(k, [(-52, -16), (-30, -16), (0, -42), (0, 42), (-30, 16), (-52, 16)], LILAC, smooth=False)
    k.line([(-30, -16), (0, -43), (0, 43), (-30, 17)], w=W, col=COOL, smooth=False, tin=0.05, tout=0.05)
    k.line([(-30, -16), (-53, -16), (-53, 17), (-30, 17)], w=W, col=COOL, smooth=False, tin=0.05, tout=0.05)
    for r, c in ((22, PINK), (38, WARM), (54, LEAF)):
        k.line(arc(8, 0, r, r * 1.1, -44, 44, 8), w=W, col=c, tin=0.25, tout=0.25)
    k.dot(-44, -42, 3, TEAL)


def shield(k):
    P = [(0, -56), (24, -42), (48, -40), (46, 6), (28, 38), (0, 58), (-28, 38), (-46, 6), (-48, -40), (-24, -42)]
    F(k, P, GREEN)
    k.line([(0, -57), (-22, -43), (-49, -40), (-47, 6), (-28, 39), (0, 59)], w=W, col=LEAF, tin=0.05, tout=0.05)
    k.line([(0, -57), (22, -43), (49, -40), (47, 6), (28, 39), (0, 59)], w=W, col=[TEAL, BLUE], tin=0.05, tout=0.05)
    k.line([(-22, 0), (-6, 18), (24, -18)], w=W * 1.7, col=PINK, smooth=False, tin=0.1, tout=0.15)
    k.star4(62, -46, 8, GOLD, w=1.6)


def pin(k):
    P = [(0, 48), (-30, 2), (-36, -20), (-22, -46), (0, -54), (22, -46), (36, -20), (30, 2)]
    F(k, P, PINKY)
    k.line([(0, 49), (-28, 6), (-37, -18), (-24, -46), (0, -55), (24, -46), (37, -18), (28, 6), (0, 49)], w=W, col=[ROSE, CORAL], tin=0.05, tout=0.05)
    F(k, arc(0, -20, 13, 13, 0, 340, 10), '#FFFFFF', 1, 1)
    k.ring(0, -20, 13, w=W, col=WARM)
    k.line(arc(0, 52, 42, 11, 200, 340, 8)[::-1], w=W * 0.9, col=SEA, tin=0.2, tout=0.3)
    k.line(arc(0, 52, 42, 11, 20, 160, 8), w=W * 0.9, col=LEAF, tin=0.2, tout=0.3)
    k.star4(56, -40, 8, GOLD, w=1.6)


def drawer(k):
    """我的資料：小抽屜。"""
    F(k, [(-50, -40), (50, -40), (50, 46), (-50, 46)], BUTTER, smooth=False)
    box(k, -50, -40, 50, 46, WARM, r=7)
    k.line([(-49, 2), (0, 4), (49, 1)], w=W, col=WARM, tin=0.08, tout=0.1)
    for y in (-18, 25):
        k.line([(-12, y), (0, y + 7), (12, y)], w=W * 1.1, col=PINK, tin=0.1, tout=0.1)
    k.line([(-34, 47), (-36, 58)], w=W, col=CORAL, tin=0.05, tout=0.2)
    k.line([(34, 47), (36, 58)], w=W, col=CORAL, tin=0.05, tout=0.2)
    F(k, [(-26, -60), (8, -62), (10, -42), (-24, -42)], '#FFFFFF', 0, 0, smooth=False)
    k.line([(-26, -42), (-27, -60), (8, -62), (10, -42)], w=W * 0.8, col=COOL, smooth=False, tin=0.06, tout=0.06)
    k.star4(64, -30, 8, VIOLET, w=1.6)


def ticket(k):
    """配對碼：兩張接在一起的票券。"""
    F(k, [(-58, -28), (58, -28), (58, 28), (-58, 28)], PINKY, smooth=False)
    k.line([(-58, -8), (-58, -28), (58, -29), (58, -9)], w=W, col=PINK, smooth=False, tin=0.05, tout=0.05)
    k.line([(58, 9), (58, 28), (-58, 29), (-58, 9)], w=W, col=PINK[::-1], smooth=False, tin=0.05, tout=0.05)
    k.line(arc(-58, 0, 9, 9, -88, 88, 8), w=W, col=ROSE, tin=0.1, tout=0.1)
    k.line(arc(58, 0, 9, 9, 92, 268, 8), w=W, col=CORAL, tin=0.1, tout=0.1)
    for y in (-20, -7, 6, 19):
        k.line([(8, y), (8, y + 7)], w=W, col=VIOLET, tin=0.1, tout=0.2, wob=0)
    F(k, [(-26, 16), (-42, -2), (-38, -13), (-30, -13), (-26, -7), (-22, -13), (-14, -13), (-10, -2)], '#FF9FB0', 1, 1)
    k.line([(-26, -6), (-32, -14), (-41, -8), (-38, 4), (-26, 17), (-14, 4), (-11, -8), (-20, -14), (-26, -6)], w=W * 0.9, col=PINK, tin=0.08, tout=0.08)
    k.line([(22, -10), (48, -11)], w=W, col=COOL, tin=0.1, tout=0.2)
    k.line([(22, 6), (42, 5)], w=W, col=COOL, tin=0.1, tout=0.2)
    k.star4(-50, -50, 8, GOLD, w=1.6)


def mail(k):
    F(k, [(-54, -32), (54, -32), (54, 40), (-54, 40)], '#FFF3C9', smooth=False)
    box(k, -54, -32, 54, 40, WARM, r=8)
    k.line([(-52, -30), (-24, -4), (0, 12), (24, -4), (52, -30)], w=W, col=PINK, tin=0.06, tout=0.08)
    k.line([(-50, 38), (-18, 8)], w=W * 0.8, col=GOLD, tin=0.1, tout=0.3)
    k.line([(50, 38), (18, 8)], w=W * 0.8, col=GOLD, tin=0.1, tout=0.3)
    F(k, arc(0, 14, 9, 9, 0, 340, 8), '#FF9FB0', 0, 1)
    k.ring(0, 14, 9.5, w=W * 0.9, col=PINK)
    k.star4(56, -52, 9, GOLD, w=1.7)
    k.dot(-58, -46, 3, TEAL)


def mic(k):
    F(k, [(-19, -40), (-10, -54), (10, -54), (19, -40), (19, 0), (10, 13), (-10, 13), (-19, 0)], SKY)
    k.line([(-20, -2), (-20, -38), (-10, -54), (10, -54), (20, -38), (20, -2), (10, 14), (-10, 14), (-20, -2)], w=W, col=COOL, tin=0.05, tout=0.05)
    for y in (-34, -20, -6):
        k.line([(-13, y), (13, y - 1)], w=W * 0.8, col=TEAL, tin=0.15, tout=0.25)
    k.line([(-34, -10), (-32, 14), (-14, 30), (0, 32), (14, 30), (32, 14), (34, -10)], w=W, col=PINK, tin=0.08, tout=0.08)
    k.line([(0, 33), (0, 56)], w=W * 1.1, col=PINK, tin=0.05, tout=0.1)
    k.line([(-22, 58), (0, 56), (22, 58)], w=W * 1.1, col=WARM, tin=0.15, tout=0.2)
    k.star4(54, -42, 8, GOLD, w=1.6)
    k.dot(-52, -36, 3, ROSE)


def photo(k):
    F(k, [(-56, -28), (-24, -28), (-16, -42), (16, -42), (24, -28), (56, -28), (56, 44), (-56, 44)], LILAC, smooth=False)
    k.line([(-56, 44), (-57, -28), (-24, -29), (-16, -43), (16, -43), (24, -29), (57, -28), (56, 44), (-56, 44)], w=W, col=COOL, smooth=False, tin=0.04, tout=0.04)
    F(k, arc(0, 8, 23, 23, 0, 340, 12), '#FFFFFF', 1, 1)
    k.ring(0, 8, 23, w=W, col=PINK, start=220)
    k.ring(0, 8, 13, w=W * 0.8, col=WARM, start=40)
    k.line(arc(0, 8, 17, 17, 196, 250, 5), w=W * 0.8, col=TEAL, tin=0.3, tout=0.3, wob=0)
    k.dot(43, -15, 4, GOLD)
    k.star4(62, -46, 8, GOLD, w=1.6)


def phone(k):
    """鬧鐘整個畫面跳出來：亮著的手機，螢幕上是太陽。"""
    with k.push(0, 0, rot=9):
        F(k, [(-32, -52), (32, -52), (34, 0), (32, 54), (-32, 54), (-34, 0)], SKY, 4, 4, smooth=False)
        k.line([(-24, -58), (22, -59), (33, -50), (34, 48), (25, 58), (-24, 59), (-34, 50), (-34, -48), (-24, -58)], w=W * 1.1, col=COOL, tin=0.05, tout=0.05)
        F(k, [(-25, -42), (25, -42), (25, 40), (-25, 40)], '#FFFFFF', 0, 0, smooth=False)
        F(k, arc(0, 12, 15, 15, 180, 360, 9), BUTTER, 1, 1, smooth=False)
        k.line(arc(0, 12, 16, 16, 178, 362, 9), w=W, col=WARM, tin=0.1, tout=0.1)
        k.line([(-24, 13), (-6, 15), (10, 12), (24, 14)], w=W * 0.9, col=SEA, tin=0.15, tout=0.2)
        k.line([(-18, 25), (0, 27), (18, 24)], w=W * 0.8, col=SEA, tin=0.2, tout=0.3)
        for a in (-150, -118, -90, -62, -30):
            c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
            k.line([(c * 21, 12 + s * 21), (c * 28, 12 + s * 28)], w=W * 0.8, col=WARM, tin=0.1, tout=0.3, wob=0)
        k.line([(-8, 49), (8, 49)], w=W, col=PINK, tin=0.15, tout=0.15)
    k.line(arc(-8, -4, 60, 56, 196, 226, 6), w=W * 0.9, col=PINK, tin=0.3, tout=0.3)
    k.line(arc(8, 4, 60, 56, 16, 46, 6), w=W * 0.9, col=PINK, tin=0.3, tout=0.3)
    k.star4(56, -48, 8, GOLD, w=1.6)


def key(k):
    """要帶的東西：鑰匙和小吊飾。"""
    with k.push(-6, -4, rot=-42):
        F(k, arc(-30, 0, 24, 22, 0, 340, 12), BUTTER, 2, 2)
        k.ring(-30, 0, 24, 22, w=W, col=WARM, start=20, sweep=345)
        k.ring(-34, 0, 8, w=W * 0.9, col=CORAL)
        k.line([(-6, -5), (56, -5), (60, 0), (56, 5), (-6, 5)], w=W, col=WARM, smooth=False, tin=0.05, tout=0.05)
        k.line([(34, 5), (34, 18), (42, 18), (42, 6)], w=W, col=CORAL, smooth=False, tin=0.06, tout=0.06)
        k.line([(48, 5), (48, 14), (55, 14), (55, 5)], w=W, col=CORAL, smooth=False, tin=0.06, tout=0.06)
    k.line([(-36, 28), (-46, 40), (-40, 54)], w=W * 0.9, col=COOL, tin=0.1, tout=0.1)
    k.star4(-36, 60, 10, ROSE, w=1.9, fill='#FFD9E4')
    k.star4(-54, -40, 8, GOLD, w=1.6)
    k.dot(46, 30, 3, TEAL)


MORE = [('walk', '走路', walk), ('bike', '腳踏車', bike), ('scooter', '機車', scooter), ('car', '汽車', car), ('bus', '公車', bus), ('train', '火車', train),
        ('metro', '捷運', metro), ('shower', '洗澡', shower), ('makeup', '化妝', makeup), ('breakfast', '早餐', breakfast), ('clothes', '換衣服', clothes),
        ('bag', '整理包包', bag), ('pet', '餵寵物', pet), ('plus', '自己加', plus), ('note', '晨光音樂盒', note), ('duck', '鴨子抗議', duck), ('slide', '滑哨墜落', slide),
        ('frog', '青蛙合唱', frog), ('ufo', '外星人降落', ufo), ('bolt', '活力起床', bolt), ('alarm', '經典鬧鐘', alarm), ('cloud', '輕柔喚醒', cloud),
        ('spark', '逗趣音效', spark), ('wave', '電子節奏', wave), ('bell', '系統鬧鐘', bell), ('math', '數學暖身', math_), ('cards', '記憶翻牌', cards),
        ('colors', '顏色辨識', colors), ('dice', '隨機挑戰', dice), ('pencil', '自己出題', pencil), ('bed', '叫自己', bed), ('stats', '起床統計', stats),
        ('volume', '音量', volume), ('shield', '權限', shield), ('pin', '地點', pin), ('drawer', '我的資料', drawer),
        ('mail', '留言', mail), ('mic', '錄音', mic), ('photo', '相簿', photo), ('phone', '鎖定畫面全螢幕', phone)]
