# -*- coding: utf-8 -*-
"""線條貓「麵包」：分層的資料和十個動作。

一隻貓拆成好幾層：尾巴、身體、頭（輪廓和兩隻耳朵）、眼睛、眨眼、嘴巴、鬍鬚、前腳、道具，每一層都只有中心線的點。
App 用同一份資料自己把線畫出來（cat_art.py 匯出成 CatArt.kt），所以動作、眨眼、抖耳朵都是同一隻貓。

十個動作共用同一顆頭：輪廓、眼睛的位置和大小、鬍鬚都不變，只換眼睛和嘴巴的樣子、頭歪多少。
座標：頭朝右（對話框那一邊），尾巴在左邊，地面在 y = 88。

以後要加第 1、2 隻：在 CATS 多放一隻，給牠自己的十個動作就好，畫的方法和動畫都不用改。
"""
import math

import cat
from cat import CREAM, oval, path, zig
from ink import mix

W, WE, WL, WM, WW = 4.2, 3.4, 3.74, 3.6, 3.2      # 輪廓、眼睛、眼皮、嘴巴、鬍鬚的線粗；每個動作都一樣
PUPIL, SCRIB = '#4B47B4', '#E4D8FA'
CREAM_NIGHT, SCRIB_NIGHT = '#EEE8F7', '#D3CAF0'      # 晚上：身體暗一點，才不會太刺眼
IN, OUT, EDGE = 0, 1, 2      # 線畫在身體裡、身體外（晚上的背景是深色，要換亮一點的線）、還是跨在邊緣（鬍鬚）
# 晚上：身體外面的線、跨在邊緣的線，由上到下的顏色
NIGHT = {IN: ('#5A5CD6', '#8658CF', '#C061C4'), OUT: ('#A9ACFF', '#C6A6FF', '#F0A9F0'), EDGE: ('#8F7FEA', '#9C7BE8', '#C07BDC')}
GROUND = 88


class Line:
    def __init__(self, segs, seed=1, w=W, wob=1.3, head=0.75, tail=0.5, ease=(10, 26), col=None, where=IN):
        self.segs, self.seed, self.w, self.wob, self.head, self.tail, self.ease, self.col, self.where = segs, seed, w, wob, head, tail, ease, col, where


class Fill:
    def __init__(self, segs, col=CREAM):
        self.segs, self.col = segs, col


class Brush:
    def __init__(self, P, seed=1, col=SCRIB, w=9.0, op=0.8):
        self.P, self.seed, self.col, self.w, self.op = P, seed, col, w, op


class Group:
    """一層。x、y 是移動多少，rot 是繞著 pivot 轉幾度。"""
    def __init__(self, name, parts, x=0, y=0, rot=0, pivot=(0, 0)):
        self.name, self.parts, self.x, self.y, self.rot, self.pivot = name, parts, x, y, rot, pivot


class Pose:
    """top、low：線的顏色從哪個高度漸變到哪個高度。river：在首頁時尾巴怎麼走（捲一圈再往下，接成時間線）；floor：在木筏上時改用的身體。"""
    def __init__(self, key, title, groups, top=-200, low=100, river=None, floor=None):
        self.key, self.title, self.top, self.low, self.river, self.floor = key, title, top, low, river or RIVER, floor
        self.groups = [q for g in groups for q in (g if isinstance(g, list) else [g])]


# ---------------------------------------------------------------- 頭：每個動作都用這一顆
NECK = (54, 40)
HEAD = [[(-34, 50), (30, 60), (104, 56), (152, 26), (164, -26), (152, -78), (150, -134)],
        [(150, -134), (124, -116), (98, -100)],
        [(98, -100), (52, -107), (10, -106)],
        [(10, -106), (-16, -126), (-46, -146)],
        [(-46, -146), (-47, -98), (-58, -50), (-56, 0), (-38, 38)]]
# 兩隻耳朵在頭的輪廓上是哪一段：(第幾段, 第幾點) 外側的底、耳朵尖、內側的底
EARS = (((0, 5), (1, 0), (1, 2)), ((3, 0), (4, 0), (4, 1)))
EYES = ((106, -18, -3), (4, -25, 3))
RX, RY, LID = 11.5, 20.0, 0.34


def eyes(style, look=(0, 0)):
    out = []
    for i, (x, y, rot) in enumerate(EYES):
        if style in ('half', 'open'):
            if style == 'half':
                a = math.degrees(math.asin(LID))
                top = y - RY * LID
                out.append(Line([oval(x, y, RX, RY, rot, 14, -a, 180 + a)], 1 + i, WE, 0.3, 0.8, 0.8, (6, 8)))
                out.append(Line([[(x + RX * 1.25, top + 1.0), (x, top - 0.8), (x - RX * 1.25, top + 0.4)]], 6 + i, WL, 0.2, 0.8, 0.7, (5, 8)))
            else:
                top = -999
                out.append(Line([oval(x, y, RX, RY, rot, 16, -100, 246)], 1 + i, WE, 0.3, 0.8, 0.7, (6, 10)))
            P = [p for p in oval(x + look[0], y + RY * 0.06 + look[1], RX * 0.46, RY * 0.46, rot, 20) if p[1] >= top]
            out.append(Fill([P], PUPIL))
        elif style == 'closed':      # 眨眼：眼皮蓋到底
            out.append(Line([[(x + RX * 1.25, y + 4), (x + 2, y + 9.5), (x - RX * 1.25, y + 3.4)]], 6 + i, WL, 0.2, 0.8, 0.7, (5, 8)))
        elif style == 'sleep':
            out.append(Line([[(x - 15, y + 1), (x - 7, y + 9), (x + 6, y + 9.6), (x + 15, y + 1)]], 6 + i, WL, 0.25, 0.8, 0.7, (5, 8)))
        elif style == 'happy':
            out.append(Line([[(x - 15, y + 8), (x - 8, y - 6), (x + 6, y - 7), (x + 15, y + 7)]], 6 + i, WL, 0.25, 0.8, 0.7, (5, 8)))
        elif style == 'yawn':        # 打哈欠：閉緊、往外垂
            s = 1 if i == 0 else -1
            out.append(Line([[(x - 14 * s, y - 3), (x - 5 * s, y + 4), (x + 6 * s, y + 7), (x + 15 * s, y + 6)]], 6 + i, WL, 0.25, 0.8, 0.7, (5, 8)))
    return out


def mouth(style):
    x, y, s, rot = 56, 8, 1.15, math.radians(3)
    c, sn = math.cos(rot), math.sin(rot)
    R = lambda px, py: (x + (px * c - py * sn) * s, y + (px * sn + py * c) * s)
    out = []
    if style == 'yawn':                          # 嘴張到最大：圓圓長長的一個洞
        o = [[R(1, -8), R(12, -2), R(16.5, 12), R(14, 28), R(3, 37), R(-9, 34), R(-16, 21), R(-15.5, 5), R(-8, -6), R(3, -8.4)]]
        return [Fill(o, '#F9C9D8'), Line([[R(-10, 27), R(-4, 21), R(4, 21), R(11, 27)]], 10, WW, 0.2, 0.7, 0.6, (5, 6)), Line(o, 9, WM, 0.3, 0.8, 0.7, (5, 6))]
    if style in ('smile', 'call'):               # 嘴張開一點：上面還是那個 w，下巴往下掉
        h, b = {'smile': (15, 9), 'call': (24, 10)}[style]
        jaw = [R(-b, 1), R(-b * 1.06, h * 0.52), R(-b * 0.5, h * 0.96), R(b * 0.5, h * 0.96), R(b * 1.06, h * 0.52), R(b, 1)]
        out.append(Fill([jaw], '#F9C9D8'))
        out.append(Line([jaw], 9, WM, 0.25, 0.8, 0.7, (5, 6)))
    out.append(Line([[R(13, -3), R(10.5, 4.5), R(4.5, 5.2), R(0, -2.5)], [R(0, -2.5), R(-3.6, 5.0), R(-9.6, 5.2), R(-13.5, -2)]], 3, WM, 0.25, 0.8, 0.7, (5, 6)))
    return out


def whiskers():
    out = []
    for i, (a, b) in enumerate((((134, 2), (180, -6)), ((132, 17), (176, 26)), ((-26, -6), (-76, -18)), ((-26, 9), (-74, 12)))):
        out.append(Line([[a, ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2 - 1.5), b]], (61, 62, 65, 66)[i], WW, 0.3, 0.9, 0.45, (5, 12), where=EDGE))
    return out


def head(eye='half', lip='w', x=0, y=0, rot=0, look=(0, 0)):
    at = (x, y, rot, NECK)
    out = [Group('head', [Fill(HEAD), Line(HEAD, 51, wob=1.7)], *at), Group('eyes', eyes(eye, look), *at)]
    if eye in ('half', 'open'):          # 眼睛睜著的動作才會眨眼
        out.append(Group('blink', eyes('closed'), *at))
    return out + [Group('mouth', mouth(lip), *at), Group('whiskers', whiskers(), *at)]


# ---------------------------------------------------------------- 身體
LOAF = [[(-60, -46), (-104, -66), (-160, -62), (-206, -34), (-224, 14), (-206, 56), (-150, 66), (-92, 64), (-40, 66)]]
UNDER = [[(-40, 66), (14, 68)], [(14, 68), (52, 65)], [(52, 65), (92, 66)], [(92, 66), (128, 52)], [(128, 52), (60, 0)], [(60, 0), (-60, -46)]]      # 下巴底下也填滿，深色背景才不會透出一塊
LOAF_IN = LOAF + UNDER
LOAF_UP = [[(-60, -46), (-104, -66), (-160, -62), (-206, -34), (-224, 14), (-206, 56), (-150, 66), (-92, 64), (-40, 66), (24, 67)]]      # 頭抬起來時，肚子的線要接到前腳
PAW_R = [[(126, 50), (150, 60), (146, 76), (114, 78), (92, 66)]]
PAW_L = [[(52, 64), (72, 72), (66, 86), (34, 86), (14, 70)]]
TAIL = [[(-212, -4), (-244, -30), (-250, -84), (-236, -138), (-240, -182), (-270, -198), (-292, -178), (-280, -154), (-262, -162)]]


# 首頁的尾巴：從屁股往上，捲一圈，再從木筏左邊往下。最後一點以後由 App 接到時間線
LOOP = [(-220, -50), (-230, -90), (-246, -134), (-238, -172), (-210, -172), (-206, -136), (-226, -90), (-247, -38), (-255, 20), (-251, 80), (-237, 142)]
RIVER = [(-198, -14)] + LOOP


def tail(P, seed=54):
    return Group('tail', [Line(P, seed, wob=1.8, where=OUT)])


def loaf(up=False):
    return Group('body', [Fill(LOAF_IN), Brush(zig(-110, 30, -186, 0, 5, -14, 44), 95), Line(LOAF_UP if up else LOAF, 52)])


def paw(name, P, seed):
    return Group(name, [Fill(P), Line(P, seed)])


# ---------------------------------------------------------------- 十個動作
def idle():
    return Pose('idle', '平常', [tail(TAIL), loaf(), head(), paw('paw_r', PAW_R, 55), paw('paw_l', PAW_L, 56)])


def wave():
    arm = [[(112, 58), (150, 70), (186, 56), (206, 18), (220, -22), (218, -48), (198, -60), (178, -46), (176, -14), (164, 18), (148, 32)]]
    toes = [Line([[(193, -57), (194, -51), (193, -45)]], 58, WW, 0.1, 0.8, 0.6, (3, 4)), Line([[(207, -56), (207, -50), (205, -44)]], 59, WW, 0.1, 0.8, 0.6, (3, 4))]
    marks = [Line([[(238, -64), (248, -48), (248, -28)]], 71, WW, 0.3, 0.8, 0.5, (5, 10), where=OUT), Line([[(256, -76), (269, -52), (268, -24)]], 72, WW, 0.3, 0.8, 0.5, (5, 10), where=OUT)]
    return Pose('wave', '揮手打招呼', [tail(TAIL), loaf(), head(), paw('paw_l', PAW_L, 56), Group('paw_r', [Fill(arm), Line(arm, 57)] + toes, pivot=(150, 52)), Group('marks', marks)])


def clock(x, y, r, col='#2F6FE4'):
    P = oval(x, y, r, r, 0, 14, -80, 268)
    parts = [Fill([oval(x, y, r, r, 0, 20)], '#FFFDF8'), Line([P], 74, W, 0.6, 0.8, 0.6, (6, 12), col)]
    parts += [Line([[(x, y + 2), (x + 1, y - r * 0.30), (x - 1, y - r * 0.62)]], 75, WM, 0.2, 0.9, 0.6, (4, 6), col),
              Line([[(x, y + 2), (x + r * 0.22, y + r * 0.10), (x + r * 0.42, y + r * 0.22)]], 76, WM, 0.2, 0.9, 0.6, (4, 6), '#F2643A')]
    for a in (0, 90, 180, 270):
        c, s = math.cos(math.radians(a)), math.sin(math.radians(a))
        parts.append(Line([[(x + c * r * 0.80, y + s * r * 0.80), (x + c * r * 0.88, y + s * r * 0.88), (x + c * r * 0.70, y + s * r * 0.70)]], 77, 2.6, 0.1, 0.9, 0.8, (3, 3), col))
    return parts


def think():
    arm = [[(118, 58), (146, 66), (178, 62), (190, 72), (178, 86), (138, 86), (100, 74)]]
    return Pose('think', '歪頭算時間', [tail(TAIL), loaf(True), Group('prop', clock(226, 40, 44)), head('half', 'w', 0, -10, 11, (4, 3)),
                                  paw('paw_l', PAW_L, 56), paw('paw_r', arm, 55)])


def yawn():
    arm = [[(74, 32), (92, 54), (108, 76), (128, 87), (149, 80), (150, 60), (130, 38), (112, 14), (94, 0), (76, 2), (67, 16), (71, 28)]]      # 舉起來遮嘴巴，手肘撐在地上
    return Pose('yawn', '打哈欠', [tail(TAIL), loaf(True), head('yawn', 'yawn', -4, -8, -9), paw('paw_l', PAW_L, 56), Group('paw_r', [Fill(arm), Line(arm, 57)], pivot=(130, 74))])


def zz(x, y, s, seed, col):
    return Line([[(x, y), (x + 9 * s, y - 1 * s), (x + 17 * s, y)], [(x + 17 * s, y), (x + 9 * s, y + 9 * s), (x, y + 18 * s)], [(x, y + 18 * s), (x + 9 * s, y + 17 * s), (x + 19 * s, y + 18 * s)]], seed, WW, 0.3, 0.9, 0.6, (4, 8), col, OUT)


def sleep():
    ball = [[(-34, -72), (-82, -104), (-142, -100), (-192, -58), (-212, 0), (-196, 54), (-152, 82), (-100, 92)]]
    wrap = [[(-134, 86), (-70, 95), (10, 92), (90, 97), (152, 92), (188, 68), (194, 36), (176, 22), (158, 36), (168, 52)]]
    hip = [[(-146, 74), (-160, 40), (-138, 8), (-96, 4), (-66, 30), (-60, 62)]]
    inside = ball + [[(-100, 92), (-70, 95), (10, 92), (90, 97), (152, 92), (188, 68), (194, 36), (176, 22)], [(176, 22), (150, 10)], [(150, 10), (60, 0)], [(60, 0), (-34, -72)]]
    # 在木筏上時尾巴垂到水裡，不繞到前面：身體的線自己走到下巴後面收起來，底色也跟著收，右邊才不會多出一塊沒有線的白
    front = [(-100, 92), (-20, 94), (80, 93), (138, 87), (164, 66), (160, 36)]
    calm = ball + [front, [(160, 36), (150, 10)], [(150, 10), (60, 0)], [(60, 0), (-34, -72)]]
    z = [zz(150, -196, 1.0, 81, '#8658CF'), zz(186, -236, 1.35, 82, '#7B5BE6')]
    return Pose('sleep', '捲成一團睡覺', [Group('body', [Fill(inside), Brush(zig(-88, -48, -152, -42, 5, -10, 36), 95), Line(ball, 52), Line(hip, 58)]),
                                    head('sleep', 'w', -2, 6, 6), Group('tail', [Line(wrap, 54, wob=1.4)]), Group('marks', z)],
                river=[(-196, 30), (-234, 12), (-256, 40), (-251, 90), (-237, 142)],
                floor=[Fill(calm), Brush(zig(-88, -48, -152, -42, 5, -10, 36), 95), Line([ball[0] + front[1:]], 52), Line(hip, 58)])


# 坐著（從正面看）
SIT = [[(-40, -52), (-70, -14), (-88, 34), (-84, 72), (-58, 88), (-30, 88)], ]
SIT_R = [[(44, -48), (72, -12), (88, 34), (84, 72), (60, 88), (30, 88)]]
SIT_IN = [[(-40, -52), (-70, -14), (-88, 34), (-84, 72), (-58, 88), (-30, 88)], [(-30, 88), (30, 88)], [(30, 88), (60, 88), (84, 72), (88, 34), (72, -12), (44, -48)]]
SIT_TAIL = [[(-80, 60), (-122, 62), (-148, 24), (-142, -32), (-152, -84), (-182, -98), (-204, -78), (-192, -54), (-174, -62)]]
FOOT_L = [[(-40, 52), (-50, 72), (-42, 88), (-16, 88), (-8, 70)]]
FOOT_R = [[(8, 70), (14, 88), (40, 88), (50, 72), (40, 52)]]


def sit(brush=True):
    return Group('body', [Fill(SIT_IN)] + ([Brush(zig(-66, 40, -44, 2, 4, 26, 10), 95)] if brush else []) + [Line(SIT, 52), Line(SIT_R, 53)])


def wake():
    arm = [[(62, -22), (104, -40), (146, -52), (176, -48), (188, -26), (176, -4), (148, -2), (112, 12), (74, 24)]]
    pads = [Fill([oval(168, -22, 7.5, 8.5, 0, 14)], '#F3B5CE'), Fill([oval(158, -40, 3.6, 4.2, 0, 10)], '#F3B5CE'), Fill([oval(172, -40, 3.6, 4.2, 0, 10)], '#F3B5CE'), Fill([oval(181, -29, 3.6, 4.2, 0, 10)], '#F3B5CE')]
    hit = [Line([[(199, -58), (207, -64), (216, -69)]], 71, WW, 0.2, 0.8, 0.5, (4, 8), where=OUT), Line([[(203, -30), (212, -31), (221, -30)]], 72, WW, 0.2, 0.8, 0.5, (4, 8), where=OUT), Line([[(199, -4), (207, 1), (216, 8)]], 73, WW, 0.2, 0.8, 0.5, (4, 8), where=OUT)]
    return Pose('wake', '拍你叫起床', [tail(SIT_TAIL), sit(), paw('foot_l', FOOT_L, 55), paw('foot_r', FOOT_R, 56), head('open', 'w', -54, -104, -4),
                                  Group('paw_r', [Fill(arm)] + pads + [Line(arm, 57)], pivot=(66, 0)), Group('marks', hit)], -250, 100,
                river=[(-80, 58), (-130, 64), (-176, 30), (-200, -30), (-222, -84), (-246, -104), (-262, -78), (-258, -20), (-257, 30), (-251, 84), (-237, 142)])


# 站起來的身體；兩隻前腳各自一層
STAND = [[(-60, -66), (-104, -86), (-160, -82), (-206, -54), (-223, -8), (-217, 40), (-211, 80)],
         [(-211, 80), (-204, 88), (-182, 88), (-175, 80)], [(-175, 80), (-172, 68), (-161, 62), (-150, 67), (-146, 78)], [(-146, 78), (-140, 85), (-120, 85), (-113, 78)],
         [(-113, 78), (-108, 62), (-84, 54), (-44, 53), (-17, 58)]]
LEG_L = [[(-17, 58), (-13, 67), (-11, 80)], [(-11, 80), (-4, 88), (18, 88), (25, 80)], [(25, 80), (28, 68), (39, 62)]]
LEG_R = [[(39, 62), (50, 67), (54, 78)], [(54, 78), (60, 85), (80, 85), (87, 78)], [(87, 78), (91, 62), (95, 38)]]


def happy():
    t = [[(-212, -34), (-238, -66), (-240, -122), (-228, -172), (-236, -214), (-264, -228), (-286, -208), (-274, -184), (-256, -192)]]
    marks = [Line([[(-196, 106), (-160, 111), (-124, 106)]], 71, WW, 0.4, 0.7, 0.5, (6, 14), where=OUT), Line([[(-2, 106), (34, 111), (70, 106)]], 72, WW, 0.4, 0.7, 0.5, (6, 14), where=OUT)]
    return Pose('happy', '開心', [tail(t), Group('body', [Fill(STAND + [[(-17, 58), (95, 38)], [(95, 38), (100, 16)], [(100, 16), (-16, -60)]]), Brush(zig(-110, 4, -186, -26, 5, -14, 44), 95), Line(STAND, 52)]),
                                Group('paw_l', [Fill(LEG_L + [[(39, 62), (39, 36)], [(39, 36), (-17, 36)], [(-17, 36), (-17, 58)]]), Line(LEG_L, 56)], pivot=(10, 50)),
                                Group('paw_r', [Fill(LEG_R + [[(95, 38), (39, 36)], [(39, 36), (39, 62)]]), Line(LEG_R, 57)], pivot=(66, 50)),
                                head('happy', 'smile', 0, -32, -4), Group('marks', marks)], -240, 90, river=[(-206, -34)] + LOOP)


def flower(x, y, r=15, col='#F2643A', seed=84):
    out = [Line([[(x - 6, y + 92), (x - 2, y + 50), (x, y + 8)]], seed, WW, 0.5, 0.8, 0.8, (5, 8), '#4FBF7F'),
           Line([[(x - 2, y + 52), (x + 12, y + 37), (x + 18, y + 42), (x + 9, y + 54), (x - 2, y + 56)]], seed + 1, 2.8, 0.2, 0.8, 0.7, (4, 6), '#4FBF7F')]
    P = []
    for i in range(5):
        a = math.radians(-90 + 72 * i)
        b, c = a - 0.52, a + 0.52
        P.append([(x + 4 * math.cos(b), y + 4 * math.sin(b)), (x + r * 1.05 * math.cos(b), y + r * 1.05 * math.sin(b)), (x + r * 1.45 * math.cos(a), y + r * 1.45 * math.sin(a)), (x + r * 1.05 * math.cos(c), y + r * 1.05 * math.sin(c)), (x + 4 * math.cos(c), y + 4 * math.sin(c))])
    out.append(Fill([oval(x, y, r * 1.2, r * 1.2, 0, 16)], '#FFE3DA'))
    out += [Line([p], seed + 2 + i, WW, 0.2, 0.8, 0.7, (4, 6), col) for i, p in enumerate(P)]
    out.append(Fill([oval(x, y, 4.6, 4.6, 0, 12)], '#F2A900'))
    return out


def comfort():
    arm = [[(112, 58), (140, 66), (170, 56), (190, 56), (196, 72), (178, 84), (134, 86), (96, 74)]]
    return Pose('comfort', '溫柔鼓勵', [tail(TAIL), loaf(True), head('sleep', 'w', 0, -4, 8), paw('paw_l', PAW_L, 56), Group('prop', flower(196, -34)), paw('paw_r', arm, 55)])


def wheel_prop(x, y, r):
    cols = ['#FFE3A1', '#D9CDF9', '#C4E6F8', '#FFD0DC', '#CBEBD6', '#FFDCC4']
    out = [Fill([oval(x, y, r, r, 0, 30)], '#FFFDF8')]
    for i, c in enumerate(cols):
        a0, a1 = -90 + 60 * i, -30 + 60 * i
        out.append(Fill([[(x, y)] + oval(x, y, r * 0.88, r * 0.88, 0, 8, a0, a1)], c) if False else Fill([[(x, y), oval(x, y, r * 0.88, r * 0.88, 0, 1, a0, a1)[0]], oval(x, y, r * 0.88, r * 0.88, 0, 8, a0, a1), [oval(x, y, r * 0.88, r * 0.88, 0, 1, a0, a1)[1], (x, y)]], c))
    for i in range(3):
        a = math.radians(-90 + 60 * i)
        c, s = math.cos(a) * r * 0.87, math.sin(a) * r * 0.87
        out.append(Line([[(x - c, y - s), (x, y), (x + c, y + s)]], 90 + i, 2.6, 0.4, 0.8, 0.7, (4, 6), '#7B5BE6'))
    out += [Line([oval(x, y, r, r, 0, 18, -96, 252)], 94, W, 0.7, 0.8, 0.6, (6, 12), '#2F6FE4'), Line([oval(x, y, r * 0.88, r * 0.88, 0, 16, 20, 366)], 95, 2.8, 0.5, 0.8, 0.6, (6, 12), '#7B5BE6'),
            Fill([oval(x, y, 9, 9, 0, 14)], '#FFFDF8'), Line([oval(x, y, 9, 9, 0, 10, 0, 340)], 96, WW, 0.2, 0.8, 0.7, (4, 6), '#F2643A')]
    return out


LEAN = [[(-78, -86), (-122, -70), (-164, -22), (-180, 36), (-174, 78)], [(-174, 78), (-166, 88), (-136, 88), (-126, 80)], [(-126, 80), (-122, 64), (-104, 60), (-94, 70), (-92, 80)],
        [(-92, 80), (-84, 88), (-54, 88), (-46, 78)], [(-46, 78), (-36, 58), (0, 46), (44, 44)]]


def wheel():
    t = [[(-172, 8), (-206, -8), (-218, -60), (-206, -112), (-214, -158), (-244, -172), (-264, -152), (-252, -128), (-234, -136)]]
    a1 = [[(84, -2), (104, -16), (128, -22), (144, -10), (138, 8), (116, 14), (92, 18)]]
    a2 = [[(58, 24), (88, 30), (118, 24), (140, 32), (138, 50), (114, 57), (76, 56), (42, 44)]]
    push = [Line([[(-232, 40), (-212, 38), (-196, 40)]], 71, WW, 0.3, 0.6, 0.8, (6, 6), where=OUT), Line([[(-240, 66), (-216, 65), (-194, 66)]], 72, WW, 0.3, 0.6, 0.8, (6, 6), where=OUT)]
    return Pose('wheel', '推出轉盤', [tail(t), Group('body', [Fill(LEAN + [[(44, 44), (92, 40)], [(92, 40), (104, -6)], [(104, -6), (30, -60)]]), Brush(zig(-92, 26, -146, -14, 5, -10, 40), 95), Line(LEAN, 52)]), Group('prop', wheel_prop(212, 4, 84)),
                                  paw('paw_l', a2, 56), head('half', 'w', -42, -52, 5, (4, 2)), paw('paw_r', a1, 55), Group('marks', push)], -230, 100)


def gift():
    side = [[(-86, -40), (-116, 4), (-130, 50), (-116, 82), (-84, 88)]]
    other = [[(86, -40), (116, 4), (130, 50), (116, 82), (84, 88)]]
    t = [[(-122, 62), (-160, 62), (-182, 22), (-174, -32), (-184, -84), (-214, -98), (-236, -78), (-224, -54), (-206, -62)]]
    rose, gold = '#D9479B', '#F2A900'
    box = [Fill([[(-76, -14), (-76, 88)], [(-76, 88), (76, 88)], [(76, 88), (76, -14)], [(76, -14), (-76, -14)]], '#FFE1EA'),
           Fill([[(-12, -14), (-12, 88)], [(-12, 88), (12, 88)], [(12, 88), (12, -14)], [(12, -14), (-12, -14)]], '#FFE9A8'),
           Line([[(-76, -12), (-78, 36), (-75, 86)], [(-75, 86), (0, 89), (76, 86)], [(76, 86), (78, 36), (75, -12)]], 101, W, 0.8, 0.8, 0.7, (6, 10), rose),
           Line([[(-12, -10), (-13, 40), (-12, 86)]], 102, 2.8, 0.4, 0.8, 0.7, (4, 8), gold), Line([[(12, -10), (13, 40), (12, 86)]], 103, 2.8, 0.4, 0.8, 0.7, (4, 8), gold),
           Fill([[(-88, -38), (-88, -14)], [(-88, -14), (88, -14)], [(88, -14), (88, -38)], [(88, -38), (-88, -38)]], '#FFD0DE'),
           Line([[(-88, -36), (-89, -25), (-86, -13)], [(-86, -13), (0, -11), (87, -13)], [(87, -13), (89, -25), (87, -36)]], 104, W, 0.6, 0.8, 0.7, (6, 10), rose)]
    pl = [[(-96, 14), (-104, 34), (-88, 50), (-62, 46), (-54, 30), (-68, 16)]]
    pr = [[(96, 14), (104, 34), (88, 50), (62, 46), (54, 30), (68, 16)]]
    return Pose('gift', '抱著禮物', [tail(t), Group('body', [Fill(side + [[(-84, 88), (84, 88)]] + [list(reversed(other[0]))] + [[(86, -40), (60, -70)], [(60, -70), (-60, -70)], [(-60, -70), (-86, -40)]]), Line(side, 52), Line(other, 53)]),
                                Group('prop', box), head('half', 'w', -54, -98, 0, (0, 2)), paw('paw_l', pl, 55), paw('paw_r', pr, 56)], -245, 100)


POSES = [idle, wave, think, yawn, sleep, wake, happy, comfort, wheel, gift]
CATS = [('LOAF', '麵包', POSES)]


# ---------------------------------------------------------------- 用鉛筆畫出來（預覽、文件用）
def draw(k, pose, skip=('blink',), night=False):
    for g in pose.groups:
        if g.name in skip:
            continue
        px, py = g.pivot
        with k.push(px + g.x, py + g.y, 1.0, g.rot):
            with k.push(-px, -py):
                a, b = pose.top - g.y, pose.low - g.y
                for p in g.parts:
                    if isinstance(p, Fill):
                        cat.blank(k, path(p.segs), CREAM_NIGHT if night and p.col == CREAM else p.col)
                    elif isinstance(p, Brush):
                        cat.brush(k, p.P, SCRIB_NIGHT if night else p.col, p.w, p.op, p.seed)
                    else:
                        c = p.col or k.grad((0, a), (0, b), [(i / 2, q) for i, q in enumerate(NIGHT[p.where if night else IN])])
                        if night and p.col and p.where == OUT:
                            c = mix(p.col, '#FFFFFF', 0.34)
                        cat.pen(k, p.segs, w=p.w, col=c, seed=p.seed, wob=p.wob, head=p.head, tail=p.tail, ease=p.ease)
