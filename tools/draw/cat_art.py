# -*- coding: utf-8 -*-
"""把線條貓的分層資料轉成 App 用的 CatArt.kt，另外輸出每個動作的分層向量圖（SVG）和木筏的圖。

用法：python cat_art.py <App 的 src/main 資料夾> <SVG 輸出資料夾>
輸出：java/…/pet/CatArt.kt（只有中心線的點和筆觸，線由 App 自己畫）、drawable-nodpi 和 drawable-night-nodpi 的 raft.webp、ico_cat.webp、
貓_<動作>.svg（頭、左耳、右耳、眼睛、眨眼、嘴巴、鬍鬚、身體、前腳、尾巴、道具各自一層，可以用任何向量軟體打開）
"""
import math
import pathlib
import sys

import cat
import night
import pet
from cat import CREAM, Hand, path
from ink import Ink, resample
from pet import Brush, Fill, Line
from sketch import Pencil, compose

CHUNK = 40        # 一個物件放幾筆線，太多會編譯不過
PAD = 13          # 尾巴晃、手揮的時候也不能被切到


def num(v):
    s = ('%.2f' % v).rstrip('0').rstrip('.')
    return ('0' if s in ('-0', '') else s) + 'f'


def argb(c):
    return '0xFF%s.toInt()' % c.lstrip('#').upper()


def pts(P):
    return 's(%s)' % ', '.join(num(v) for p in P for v in p)


def hand(seed):
    """手的抖動：幾個波長和起點。和預覽圖用同一組數字，App 畫出來的歪法才會一樣。"""
    h = Hand(seed)
    return 'floatArrayOf(%s)' % ', '.join(num(v) for l, p, _ in h.w + h.p for v in (l, p))


def code(p):
    if isinstance(p, Fill):
        return 'CatFill(%s, %s)' % ('CREAM' if p.col == CREAM else argb(p.col), ', '.join(pts(q) for q in p.segs))
    if isinstance(p, Brush):
        return 'CatBrush(%s, %s, %s, %s)' % (argb(p.col), num(p.w), hand(p.seed), pts(p.P))
    return 'CatLine(%s, %s, %s, %s, %s, %s, %s, %s, %s, %s)' % (
        argb(p.col) if p.col else '0', num(p.w), num(p.wob), num(p.head), num(p.tail), num(p.ease[0]), num(p.ease[1]), ('IN', 'OUT', 'EDGE')[p.where], hand(p.seed), ', '.join(pts(q) for q in p.segs))


def spin(p, g):
    a = math.radians(g.rot)
    x, y = p[0] - g.pivot[0], p[1] - g.pivot[1]
    return g.pivot[0] + g.x + x * math.cos(a) - y * math.sin(a), g.pivot[1] + g.y + x * math.sin(a) + y * math.cos(a)


def extent(pose):
    xs, ys = [], []
    for g in pose.groups:
        for p in g.parts:
            if isinstance(p, Fill):
                continue
            for q in path(p.segs) if isinstance(p, Line) else p.P:
                x, y = spin(q, g)
                xs.append(x), ys.append(y)
    return min(xs) - PAD, min(ys) - PAD, max(xs) + PAD, max(ys) + PAD


NAMES = {'tail': 'TAIL', 'body': 'BODY', 'head': 'HEAD', 'eyes': 'EYES', 'blink': 'BLINK', 'mouth': 'MOUTH', 'whiskers': 'WHISKERS',
         'paw_l': 'PAW_L', 'paw_r': 'PAW_R', 'foot_l': 'FOOT_L', 'foot_r': 'FOOT_R', 'prop': 'PROP', 'marks': 'MARKS'}


def kotlin():
    seg = 16
    starts = [0]
    for q in pet.HEAD:
        starts.append(starts[-1] + ((len(q) - 1) * seg if len(q) > 2 else len(q) - 1))
    ears = [starts[a] + b * seg for e in pet.EARS for a, b in e]
    L = ['package com.example.myapplicationproject.pet', '',
         'import com.example.myapplicationproject.pet.CatLine.Companion.EDGE', 'import com.example.myapplicationproject.pet.CatLine.Companion.IN', 'import com.example.myapplicationproject.pet.CatLine.Companion.OUT', '',
         '/**', ' * 線條貓的分層資料：每一層只有中心線的點，線由 App 自己畫（CatPainter.kt）。',
         ' * 由 tools/draw/cat_art.py 產生，不要手改；要改請改 pet.py 再匯出。要多放一隻貓也是在 pet.py 加。', ' */', 'internal object CatArt {',
         '    /** 身體裡面填的顏色，接近紙張的淡米白；晚上暗一點，才不會太刺眼 */', '    const val CREAM = %s' % argb(CREAM), '    const val CREAM_NIGHT = %s' % argb(pet.CREAM_NIGHT), '    const val BRUSH_NIGHT = %s' % argb(pet.SCRIB_NIGHT),
         '    /** 線由上到下的顏色。晚上：身體外面的線和鬍鬚要亮一點 */',
         '    val INK = intArrayOf(%s)' % ', '.join(argb(c) for c in (cat.TOP, cat.MID, cat.LOW)),
         '    val INK_OUT = intArrayOf(%s)' % ', '.join(argb(c) for c in pet.NIGHT[pet.OUT]),
         '    val INK_EDGE = intArrayOf(%s)' % ', '.join(argb(c) for c in pet.NIGHT[pet.EDGE]),
         '    /** 木筏的圖在哪裡：左、上、右、下，和一個單位幾個像素 */', '    val RAFT = floatArrayOf(%s)' % ', '.join(num(v) for v in (RAFT[0] - 24, RAFT[1] + 86, RAFT[2] - 24, RAFT[3] + 86, RK)),
         '    /** 兩隻耳朵在頭的輪廓上從第幾點到第幾點：外側的底、耳朵尖、內側的底 */', '    val EARS = intArrayOf(%s)' % ', '.join(map(str, ears)), '',
         '    private fun s(vararg v: Float) = v', '    private fun layer(name: CatLayer.Name, x: Float, y: Float, rot: Float, px: Float, py: Float, vararg parts: CatPart) = CatLayer(name, x, y, rot, px, py, parts.toList())', '']
    for kind, title, poses in pet.CATS:
        seen, defs, body = {}, [], []

        def ref(p):
            c = code(p)
            if c not in seen:
                i = len(seen)
                seen[c] = '%s.p%d' % ('ABCDEFGH'[i // CHUNK], i)
                defs.append('            val p%d = %s' % (i, c))
            return seen[c]
        for f in poses:
            p = f()
            l, t, r, b = extent(p)
            body.append('            /* %s */ PetPose.%s to CatDrawing(%s, %s, %s, %s, %s, %s,' % (p.title, p.key.upper(), num(p.top), num(p.low), num(math.floor(l)), num(math.floor(t)), num(math.ceil(r)), num(math.ceil(b))))
            body.append('                river = %s,%s' % (pts(p.river), '' if not p.floor else ' floor = listOf(%s),' % ', '.join(ref(q) for q in p.floor)))
            body.append('                layers = listOf(')
            for g in p.groups:
                body.append('                    layer(CatLayer.Name.%s, %s, %s, %s, %s, %s, %s),' % (NAMES[g.name], num(g.x), num(g.y), num(g.rot), num(g.pivot[0]), num(g.pivot[1]), ', '.join(ref(q) for q in g.parts)))
            body.append('                )),')
        L += ['    /** %s */' % title, '    private object %s {' % kind.capitalize()]
        for i in range(0, len(defs), CHUNK):
            L += ['        private object %s {' % 'ABCDEFGH'[i // CHUNK]] + defs[i:i + CHUNK] + ['        }']
        L += ['        val poses = mapOf('] + body + ['        )', '    }', '']
    L += ['    fun of(kind: PetKind, pose: PetPose): CatDrawing = when (kind) {'] + ['        PetKind.%s -> %s.poses.getValue(pose)' % (k, k.capitalize()) for k, _, _ in pet.CATS] + ['    }', '}', '']
    return '\n'.join(L)


# ---------------------------------------------------------------- 木筏
RAFT = (-276, -44, 284, 82)        # 圖的範圍；(0, 0) 對到貓的 (-24, 86)
RK = 1.7


def raft(dark):
    from props import raft as wood
    l, t, r, b = RAFT
    k = Pencil(int((r - l) * RK), int((b - t) * RK), seed=21, grit=1.5 * RK)
    if dark:
        night.on(k)
    with k.push(-l * RK, -t * RK, RK):
        wood(k, 0, 0, 1.34, ropes=(-112, 118))
    return compose(k, transparent=True)


# ---------------------------------------------------------------- 牠的臉：設定頁那一列的小圖
def face(dark, n=288, thick=1.7):
    """只有頭。縮到很小還要看得清楚，所以線比平常粗。"""
    k = Pencil(n, n, seed=33, grit=2.4)
    p = pet.idle()
    p.groups = [g for g in p.groups if g.name in ('head', 'eyes', 'mouth', 'whiskers')]
    for g in p.groups:
        g.parts = [Line(q.segs, q.seed, q.w * thick, q.wob, q.head, q.tail, q.ease, q.col, q.where) if isinstance(q, Line) else q for q in g.parts]
    with k.push(n / 2 - 53 * 0.98, n / 2 + 44 * 0.98, 0.98):
        pet.draw(k, p, night=dark)
    return compose(k, transparent=True)


# ---------------------------------------------------------------- 分層向量圖
class Flat(Ink):
    """只有向量路徑，沒有鉛筆紋路"""
    def __init__(self, *a, **kw):
        super().__init__(*a, **kw)
        self.kind = []

    def _path(self, pts, fill, op=None, extra=''):
        super()._path(pts, fill, op, extra)
        self.kind.append('L')


def svg(pose):
    l, t, r, b = extent(pose)
    k = Flat(math.ceil(r - l), math.ceil(b - t))
    seg = 16
    out = []
    with k.push(-l, -t):
        for g in pose.groups:
            k.out, k.kind = [], []
            one = pet.Pose(pose.key, pose.title, [g], pose.top, pose.low)
            pet.draw(k, one, skip=())
            body = ''.join(k.out)
            if g.name == 'head':          # 輪廓是一筆畫的，這裡把兩隻耳朵那兩段再各放一層，方便單獨選
                for name, (a, _, c) in zip(('ear_r', 'ear_l'), pet.EARS):
                    P = path(pet.HEAD)
                    st = [0]
                    for q in pet.HEAD:
                        st.append(st[-1] + (len(q) - 1) * seg)
                    k.out, k.kind = [], []
                    part = P[st[a[0]] + a[1] * seg: st[c[0]] + c[1] * seg + 1]
                    px, py = g.pivot
                    with k.push(px + g.x, py + g.y, 1.0, g.rot):
                        with k.push(-px, -py):
                            cat.blank(k, part)
                            cat.pen(k, [part[:1] + part[1:]], w=pet.W, col=k.grad((0, pose.top - g.y), (0, pose.low - g.y), [(0, cat.TOP), (0.5, cat.MID), (1, cat.LOW)]), seed=51, wob=0, head=1, tail=1)
                    body += '<g id="%s">%s</g>' % (name, ''.join(k.out))
            hide = ' display="none"' if g.name == 'blink' else ''
            out.append('<g id="%s"%s>%s</g>' % (g.name, hide, body))
    return ('<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" viewBox="0 0 %d %d"><title>%s</title><defs>%s</defs>%s</svg>'
            % (k.w, k.h, k.w, k.h, pose.title, ''.join(k.defs), '\n'.join(out)))


if __name__ == '__main__':
    main, svgs = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
    out = main / 'java/com/example/myapplicationproject/pet/CatArt.kt'
    out.write_text(kotlin(), encoding='utf-8', newline='\n')
    print(out.name, out.stat().st_size // 1024, 'KB', len(out.read_text(encoding='utf-8').splitlines()), 'lines')
    for dark, folder in ((False, 'drawable-nodpi'), (True, 'drawable-night-nodpi')):
        f = main / 'res' / folder / 'raft.webp'
        raft(dark).save(f, 'WEBP', quality=88, method=6)
        g = main / 'res' / folder / 'ico_cat.webp'
        face(dark).save(g, 'WEBP', quality=88, method=6)
        print(folder, f.stat().st_size // 1024, 'KB', g.stat().st_size // 1024, 'KB')
    svgs.mkdir(parents=True, exist_ok=True)
    for f in pet.POSES:
        p = f()
        (svgs / ('貓_%s.svg' % p.title)).write_text(svg(p), encoding='utf-8')
    print('svg', len(pet.POSES))
