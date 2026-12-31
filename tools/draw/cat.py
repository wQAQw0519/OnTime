# -*- coding: utf-8 -*-
"""極簡線條貓：像隨手用細筆一筆畫出來的，有點呆、有點抽象。

線只描一次（不像別的圖會重複描兩三遍），顏色從上面的紫藍慢慢變成下面的粉紫，會微微歪、粗細略有變化，
有些地方故意沒接起來。身體裡面填接近紙張的淡米白，背景的線才不會穿過去。
每隻貓的尾巴都是一條線，尾端捲一圈以後可以繼續畫下去，接成首頁那條彩色水流。
"""
import math
import random

from ink import mix, normals, resample, spline

TOP, MID, LOW = '#5A5CD6', '#8658CF', '#C061C4'      # 紫藍 → 紫 → 粉紫
CREAM = '#FFFBF1'
FLOW = ['#C061C4', '#7B5BE6', '#2F6FE4', '#14A3B8', '#4FBF7F', '#F2A900', '#F2643A']


def path(parts, seg=16):
    """一筆的中心線。parts 是好幾段平滑的線，段和段相接的地方就是尖角（耳朵尖）。"""
    L = []
    for P in parts:
        S = spline(P, seg=seg) if len(P) > 2 else list(P)
        L += S if not L else S[1:]
    return L


class Hand:
    """手的抖動：慢慢的歪加上很小的抖，照線走了多長來算，所以長線短線歪的程度一樣。"""

    def __init__(self, seed):
        r = random.Random(seed)
        self.w = [(r.uniform(150, 260), r.uniform(0, 6.28), 1.0), (r.uniform(64, 98), r.uniform(0, 6.28), 0.50), (r.uniform(22, 32), r.uniform(0, 6.28), 0.07)]
        self.p = [(r.uniform(110, 190), r.uniform(0, 6.28), 0.13), (r.uniform(34, 52), r.uniform(0, 6.28), 0.09)]

    def off(self, s):
        return sum(a * math.sin(6.283 * s / l + p) for l, p, a in self.w)

    def press(self, s):
        return 1 + sum(a * math.sin(6.283 * s / l + p) for l, p, a in self.p)


def pen(k, parts, w=4.2, col=None, seed=1, wob=1.3, head=0.75, tail=0.5, box=(-210, 190), op=None, ease=(10, 26)):
    """畫一筆。head、tail 是下筆和收筆的粗細（1 就是和中間一樣粗）。"""
    kk = k.k
    L = [k.T(p) for p in path(parts)]
    L, total = resample(L, 1.7)
    if total <= 0:
        return
    h, n = Hand(seed), len(L)
    N = normals(L)
    # 法線先抹平，尖角附近才不會亂跳
    M = []
    for i in range(n):
        a = N[max(0, i - 3):i + 4]
        x, y = sum(q[0] for q in a), sum(q[1] for q in a)
        d = math.hypot(x, y) or 1
        M.append((x / d, y / d))
    s = [total * i / (n - 1) / kk for i in range(n)]
    end = s[-1]
    C = []
    for i in range(n):
        e = min(1.0, s[i] / 14, (end - s[i]) / 14)
        o = h.off(s[i]) * wob * kk * e
        C.append((L[i][0] + M[i][0] * o, L[i][1] + M[i][1] * o))
    N = normals(C)
    wid = []
    for i in range(n):
        a = min(1.0, s[i] / ease[0])
        b = min(1.0, (end - s[i]) / ease[1])
        wid.append(w * kk * h.press(s[i]) * (head + (1 - head) * a) * (tail + (1 - tail) * b))
    left = [(C[i][0] + N[i][0] * wid[i] / 2, C[i][1] + N[i][1] * wid[i] / 2) for i in range(n)]
    right = [(C[i][0] - N[i][0] * wid[i] / 2, C[i][1] - N[i][1] * wid[i] / 2) for i in range(n)]
    k._now = 'L'
    if isinstance(col, (list, tuple)):      # 顏色跟著線走：切成一小段一小段，每段一個顏色
        step = 5
        for i in range(0, n - 1, step):
            j = min(n - 1, i + step + 1)
            k._path(left[i:j + 1] + right[i:j + 1][::-1], along(col, s[i] / end), op)
        for i, c in ((0, col[0]), (n - 1, col[-1])):
            r = wid[i] / 2
            k._path([(C[i][0] + r * math.cos(a), C[i][1] + r * math.sin(a)) for a in (6.283 * t / 10 for t in range(10))], c, op)
        k._now = 'F'
        return C
    if col is None:
        col = k.grad((0, box[0]), (0, box[1]), [(0, TOP), (0.5, MID), (1, LOW)])
    # 一小段一小段疊起來畫，尖角才會是圓的筆尖
    k._path(left + right[::-1], col, op)
    for i in [0, n - 1] + [j for j in range(2, n - 2) if N[j][0] * N[j - 2][0] + N[j][1] * N[j - 2][1] < 0.6]:
        r = wid[i] / 2
        k._path([(C[i][0] + r * math.cos(a), C[i][1] + r * math.sin(a)) for a in (6.283 * t / 10 for t in range(10))], col, op)
    k._now = 'F'
    return C


def along(cols, t):
    x = max(0.0, min(1.0, t)) * (len(cols) - 1)
    i = min(len(cols) - 2, int(x))
    return mix(cols[i], cols[i + 1], x - i)


def flow(k, P, cols, w=3.4, strands=3, gap=7.0, start=(0.0, 0.10, 0.22, 0.30, 0.38), seed=1, spread=0.35, first=0):
    """尾巴接下去的彩色水流：先是一條線，走一段以後旁邊陸續多出幾條，一起往前流。"""
    L, _ = resample(path([P]), 6.0)
    N, n = normals(L), len(L)
    for j in range(first, strands):
        a = int(start[j] * (n - 1))
        side = (0, 1, -1, 2, -2)[j]
        Q = []
        for i in range(a, n):
            t = (i - a) / max(1, n - 1 - a)
            o = side * gap * min(1.0, t / spread) + (0 if j == 0 else 2.2 * math.sin(9 * i / n + j))
            Q.append((L[i][0] + N[i][0] * o, L[i][1] + N[i][1] * o))
        m = max(2, len(Q) // 26)
        Q = Q[::m] + ([Q[-1]] if (len(Q) - 1) % m else [])
        c = [along(cols, (a / (n - 1)) + (1 - a / (n - 1)) * i / 12) for i in range(13)]
        pen(k, [Q], w=w * (1 if j == 0 else 0.72), col=c, seed=seed + j, wob=1.1, head=1.0 if j == 0 else 0.25, tail=0.2, ease=(30, 90))


def halo(k, P, w=16.0, op=0.95, end=1.0):
    """線要經過很花的地方時，先在底下留一道紙的白，線才看得清楚。"""
    n = len(k.out)
    pen(k, [P], w=w, col=CREAM, seed=3, wob=0.4, head=0.8, tail=end, ease=(12, 60), op=op)
    for i in range(n, len(k.out)):
        k.kind[i] = 'F'


def brush(k, P, col, w=9.0, op=0.8, seed=1):
    """淡淡刷過去的色鉛筆：一條來回的粗筆觸，紙的凹凸會讓它缺一點一點。"""
    n = len(k.out)
    pen(k, [P], w=w, col=col, seed=seed, wob=0.8, head=0.5, tail=0.4, ease=(12, 20), op=op)
    for i in range(n, len(k.out)):
        k.kind[i] = 'H'


def blank(k, P, col=CREAM, op=None):
    """身體裡面：平平一塊淡米白。"""
    k._now = 'F'
    k._path([k.T(p) for p in P], col, op)


def oval(cx, cy, rx, ry, rot=0, n=22, a0=0, a1=360):
    c, s = math.cos(math.radians(rot)), math.sin(math.radians(rot))
    out = []
    for i in range(n + 1):
        a = math.radians(a0 + (a1 - a0) * i / n)
        x, y = rx * math.cos(a), ry * math.sin(a)
        out.append((cx + x * c - y * s, cy + x * s + y * c))
    return out


def eye(k, x, y, rx, ry, style, rot=0, seed=1, w=3.6):
    if style == 'solid':
        k._now = 'L'
        r = random.Random(seed)
        P = [(px + r.uniform(-0.35, 0.35), py + r.uniform(-0.35, 0.35)) for px, py in oval(x, y, rx, ry, rot, 14)]
        k._path([k.T(p) for p in spline(P[:-1], closed=True, seg=5)], '#4B47B4')
        k._now = 'F'
    else:
        pen(k, [oval(x, y, rx, ry, rot, 12, -100, 246)], w=w, seed=seed, wob=0.35, head=0.8, tail=0.6, ease=(6, 10))
        if style in ('dot', 'tall'):
            a, b = (0.36, 0.40) if style == 'dot' else (0.42, 0.62)
            k._now = 'L'
            k._path([k.T(p) for p in oval(x + 0.6, y + ry * 0.12, rx * a, ry * b, rot, 14)], '#4B47B4')
            k._now = 'F'


def sleepy(k, x, y, rx, ry, rot=0, seed=1, w=3.4, lid=0.34):
    """直直的橢圓，上面一小截被眼皮蓋住：眼皮是一條稍微斜的短線，眼珠貼在眼皮底下。"""
    a = math.degrees(math.asin(lid))
    P = oval(x, y, rx, ry, rot, 14, -a, 180 + a)
    pen(k, [P], w=w, seed=seed, wob=0.3, head=0.8, tail=0.8, ease=(6, 8))
    top = y - ry * lid
    pen(k, [[(x - rx * 1.25, top + 1.0), (x, top - 0.8), (x + rx * 1.25, top + 0.4)]], w=w * 1.1, seed=seed + 5, wob=0.2, head=0.8, tail=0.7, ease=(5, 8))
    k._now = 'L'
    Q = [p for p in oval(x, y + ry * 0.06, rx * 0.46, ry * 0.46, rot, 20) if p[1] >= top]
    k._path([k.T(p) for p in Q], '#4B47B4')
    k._now = 'F'


def w_mouth(k, x, y, s=1.0, rot=0, seed=1, w=3.6):
    c, sn = math.cos(math.radians(rot)), math.sin(math.radians(rot))
    R = lambda px, py: (x + (px * c - py * sn) * s, y + (px * sn + py * c) * s)
    pen(k, [[R(-13, -3), R(-10.5, 4.5), R(-4.5, 5.2), R(0, -2.5)], [R(0, -2.5), R(3.6, 5.0), R(9.6, 5.2), R(13.5, -2)]], w=w, seed=seed, wob=0.25, head=0.8, tail=0.7, ease=(5, 6))


def whiskers(k, lines, seed=1, w=3.2):
    for i, (a, b) in enumerate(lines):
        m = ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2 - 1.5)
        pen(k, [[a, m, b]], w=w, seed=seed + i, wob=0.3, head=0.9, tail=0.45, ease=(5, 12))


# ---------------------------------------------------------------- 三隻
VIEW = (-210, 190)
RIVER = [LOW, '#7B5BE6', '#2F6FE4', '#14A3B8', '#4FBF7F', '#F2A900', '#F2643A']


def zig(x0, y0, x1, y1, n, dx, dy):
    """來回刷的路線：沿著 (x0,y0) 到 (x1,y1)，每次往 (dx,dy) 方向刷出去再回來。"""
    out = []
    for i in range(n * 2):
        t = i / (n * 2 - 1)
        o = 0.5 if i % 2 else -0.5
        out.append((x0 + (x1 - x0) * t + dx * o, y0 + (y1 - y0) * t + dy * o))
    return out


def bun(k, river=True):
    """1 飯糰：正面坐好。頭是上窄下寬的飯糰，臉長得很低，身體小小一顆。"""
    head = [[(-34, 27), (-96, 21), (-146, -10), (-156, -58), (-134, -108), (-108, -150), (-104, -212)],
            [(-104, -212), (-78, -187), (-48, -166)],
            [(-48, -166), (-8, -171), (34, -167)],
            [(34, -167), (62, -190), (98, -216)],
            [(98, -216), (106, -158), (134, -112), (161, -56), (150, -6), (98, 24), (26, 31)]]
    body = [[(-42, 38), (-60, 74), (-74, 114), (-75, 146), (-56, 165), (-32, 162), (-17, 140), (-2, 127), (13, 140), (28, 163), (54, 166), (75, 148), (76, 114), (66, 74), (50, 37)]]
    if river:
        tail = [(-72, 138), (-116, 150), (-160, 128), (-184, 74), (-196, 12), (-216, -36), (-206, -74), (-178, -72), (-174, -38), (-200, 6), (-232, 44)]
        flow(k, [(-232, 44), (-254, 92), (-242, 150), (-190, 190), (-100, 196), (0, 188), (100, 194), (190, 186), (262, 170)], RIVER, seed=81)
    else:
        tail = [(-72, 138), (-112, 150), (-154, 130), (-178, 84), (-184, 26), (-198, -26), (-226, -50), (-252, -32), (-244, -4), (-220, -6), (-214, -26)]
    blank(k, path(head))
    blank(k, [(-34, 14), (-42, 38)] + path(body) + [(50, 37), (44, 14)])
    brush(k, zig(62, -150, 112, -120, 4, 14, 34), '#E4D8FA', seed=91)
    brush(k, zig(34, 70, 62, 126, 4, 24, -16), '#E4D8FA', seed=92)
    pen(k, [tail], seed=14, wob=1.8, tail=1.0 if river else 0.5)
    pen(k, head, seed=11, wob=1.7)
    pen(k, body, seed=12, wob=1.5)
    eye(k, -74, -44, 8, 14.5, 'solid', rot=4, seed=1)
    eye(k, 76, -50, 8, 14.5, 'solid', rot=-2, seed=2)
    w_mouth(k, 0, -27, 1.2, rot=-2, seed=3)
    whiskers(k, [((-120, -30), (-160, -40)), ((-118, -16), (-158, -10))], seed=21)
    whiskers(k, [((122, -38), (166, -50)), ((122, -24), (166, -22))], seed=25)


def one(k, river=True, own_tail=True, look='dot'):
    """2 一筆畫：從尾巴開始，背、頭、耳朵、胸口、腳，一條線畫到底。own_tail=False：尾巴由外面畫（首頁的尾巴會一路接到時間線）。"""
    if river:
        tail = [(-222, 60), (-188, 20), (-160, -30), (-156, -70), (-180, -88), (-202, -66), (-190, -26), (-172, 28), (-150, 84), (-104, 120)]
        flow(k, [(-222, 60), (-250, 104), (-240, 152), (-190, 182), (-100, 186), (0, 178), (100, 184), (190, 176), (262, 160)], RIVER, seed=84)
    else:
        tail = [(-150, -118), (-164, -110), (-176, -126), (-164, -148), (-136, -148), (-120, -120), (-130, -72), (-154, -18), (-160, 38), (-140, 90), (-104, 120)]
    L = [tail,
         [(-104, 120), (-114, 76), (-94, 24), (-56, -14), (-28, -34)],
         [(-28, -34), (-50, -66), (-54, -112), (-46, -154), (-42, -216)],
         [(-42, -216), (-16, -190), (12, -172)],
         [(12, -172), (50, -177), (86, -178)],
         [(86, -178), (112, -204), (144, -232)],
         [(144, -232), (147, -180), (158, -130), (155, -80), (128, -44), (82, -30), (34, -31)],
         [(34, -31), (52, 6), (60, 56), (57, 108), (72, 133), (42, 139), (28, 122), (25, 90)],
         [(25, 90), (12, 112), (0, 137), (-48, 141), (-92, 134)]]
    P = path(L[1:])
    blank(k, P)
    brush(k, zig(-84, 96, -40, 20, 5, 34, 14), '#F6DDF0', seed=93)
    pen(k, L if own_tail else L[1:], seed=31, wob=1.7)
    eye(k, 12, -100, 11, 17.5, look, rot=5, seed=1)
    eye(k, 96, -106, 11, 17.5, look, rot=0, seed=2)
    w_mouth(k, 56, -71, 1.15, rot=-3, seed=3)
    whiskers(k, [((-20, -90), (-66, -98)), ((-18, -76), (-62, -68))], seed=41)
    whiskers(k, [((130, -96), (178, -108)), ((130, -82), (180, -80))], seed=45)


def loaf(k, river=True, look='sleepy'):
    """3 麵包：整隻趴平，下巴貼地，短短的手伸在前面。"""
    head = [[(34, 50), (-30, 60), (-104, 56), (-152, 26), (-164, -26), (-152, -78), (-150, -134)],
            [(-150, -134), (-124, -116), (-98, -100)],
            [(-98, -100), (-52, -107), (-10, -106)],
            [(-10, -106), (16, -126), (46, -146)],
            [(46, -146), (47, -98), (58, -50), (56, 0), (38, 38)]]
    back = [[(60, -46), (104, -66), (160, -62), (206, -34), (224, 14), (206, 56), (150, 66), (92, 64), (40, 66)]]
    paws = [[[(-126, 50), (-150, 60), (-146, 76), (-114, 78), (-92, 66)]], [[(-52, 64), (-72, 72), (-66, 86), (-34, 86), (-14, 70)]]]
    B = (-200, 100)
    if river:
        tail = [(216, -6), (244, -32), (250, -84), (238, -124), (252, -160), (280, -156), (282, -124), (258, -92), (262, -50), (290, -10)]
        flow(k, [(290, -10), (306, 40), (286, 90), (220, 112), (120, 104), (10, 112), (-100, 106), (-190, 112), (-250, 98)], RIVER, seed=87)
    else:
        tail = [(216, -6), (244, -30), (250, -84), (236, -138), (240, -182), (270, -198), (292, -178), (280, -154), (262, -162)]
    blank(k, path(back) + [(36, 60), (28, 46), (16, 30), (16, -46)])
    blank(k, path(head))
    brush(k, zig(110, 30, 186, 0, 5, 14, 44), '#E4D8FA', seed=95)
    if river is not None:               # None：尾巴由外面畫（首頁的尾巴會一路接到時間線）
        pen(k, [tail], seed=54, wob=1.8, box=B, tail=1.0 if river else 0.5)
    pen(k, back, seed=52, box=B)
    pen(k, head, seed=51, box=B, wob=1.7)
    for i, l in enumerate(paws):
        blank(k, path(l))
        pen(k, l, seed=55 + i, box=B)
    if look == 'sleepy':
        sleepy(k, -106, -18, 11.5, 20, rot=3, seed=1)
        sleepy(k, -4, -25, 11.5, 20, rot=-3, seed=2)
    else:
        eye(k, -104, -20, 7.5, 18, 'solid', rot=3, seed=1)
        eye(k, -4, -27, 7.5, 18, 'solid', rot=-3, seed=2)
    w_mouth(k, -56, 8, 1.15, rot=-3, seed=3)
    whiskers(k, [((-134, 2), (-180, -6)), ((-132, 17), (-176, 26))], seed=61)
    whiskers(k, [((26, -6), (76, -18)), ((26, 9), (74, 12))], seed=65)


CATS = [('1', '飯糰', bun), ('2', '一筆畫', one), ('3', '麵包', loaf)]
