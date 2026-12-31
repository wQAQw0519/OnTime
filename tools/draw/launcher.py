# -*- coding: utf-8 -*-
"""App 圖標：線條貓「麵包」把兩隻手搭在一條會變色的水流上，探出頭看你。和 App 裡是同一顆頭，線畫粗一點，縮到很小也看得清楚。

用法：python launcher.py <res 資料夾> <預覽.png>
輸出：drawable-nodpi/ic_launcher_{fg,bg}.webp（新手機用，可以套各種外形）、drawable/ic_launcher_mono.xml（單色版）、
mipmap-*/ic_launcher{,_round}.webp（Android 7 用）
"""
import math
import pathlib
import sys

from PIL import Image, ImageDraw

import pet
from cat import oval, path
from export import edge
from ink import mix
from tints import BLUE, CORAL, GOLD, MINT, ROSE, TEAL, VIOLET
from pet import WW, Fill, Group, Line
from sketch import Pencil, compose

N = 432                 # 108dp 的四倍
DP = N / 108
# 貓的一個單位是幾 dp、貓的 (53, -32) 放在圖的正中間：耳朵尖和手都在中間 66dp 的圓裡，套哪種外形都不會被切到
S, MX, MY = 0.205, 53, -32
THICK = 2.1
PAWS = (9, 97)


def paw(x, seed):
    """從上面看，搭在水流上的手"""
    edge_ = [[(x - 21, 46), (x - 25, 64), (x - 15, 80), (x + 15, 80), (x + 25, 64), (x + 21, 46)]]
    toes = [Line([[(x + d, 66), (x + d * 1.05, 78)]], seed + 1 + i, WW * 1.7, 0.1, 0.8, 0.8, (3, 4)) for i, d in enumerate((-8, 8))]
    return Group('paw', [Fill(edge_), Line(edge_, seed, pet.W * THICK)] + toes)


def fore():
    k = Pencil(N, N, seed=33, grit=1.5)
    p = pet.idle()
    p.groups = [g for g in p.groups if g.name in ('head', 'eyes', 'mouth', 'whiskers')]
    for g in p.groups:
        g.parts = [Line(q.segs, q.seed, q.w * THICK * (0.8 if g.name == 'whiskers' else 1), q.wob, q.head, q.tail, q.ease, q.col, q.where) if isinstance(q, Line) else q for q in g.parts]
    p.groups += [paw(PAWS[0], 55), paw(PAWS[1], 58)]
    with k.push(54 * DP - MX * S * DP, 54 * DP - MY * S * DP, S * DP):
        pet.draw(k, p)
    return compose(k, transparent=True)


def mono():
    """單色版：同樣的線，眼睛塗滿，下面一條水流"""
    at = lambda P: 'M' + 'L'.join('%.1f,%.1f' % (54 + (x - MX) * S, 54 + (y - MY) * S) for x, y in P)
    line = lambda d, w: '    <path android:strokeColor="#FF000000" android:strokeWidth="%s" android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000" android:pathData="%s"/>' % (w, d)
    out = [line(at(path(pet.HEAD)[::4]) + 'Z', 2.7)]
    for x, y, r in pet.EYES:            # 半閉的眼睛：只塗眼皮下面那一塊
        P = [q for q in oval(x, y, 13, 21, r, 40) if q[1] > y - 7]
        out.append('    <path android:fillColor="#FF000000" android:pathData="%sZ"/>' % at(sorted(P, key=lambda q: math.atan2(q[1] - y - 4, q[0] - x))))
    out += [line(at(path(q.segs)[::3]), 1.9) for q in pet.mouth('w') if isinstance(q, Line)]
    out += [line(at(path(q.segs)[::4]), 1.6) for q in pet.whiskers()]
    out += [line(at(path([[(x - 21, 60), (x - 25, 70), (x - 15, 84), (x + 15, 84), (x + 25, 70), (x + 21, 60)]])[::4]), 2.4) for x in PAWS]
    out.append(line('M26,77C33,74.5 38,84.5 46,83.6C54,82.6 56,82.5 62,83.4C70,84.4 75,76 82,77', 2.4))
    return '''<?xml version="1.0" encoding="utf-8"?>
<!-- 單色版 App 圖標（Android 13 的主題圖標會自己上色）：同一隻貓。由 tools/draw/launcher.py 產生 -->
<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
%s
</vector>
''' % '\n'.join(out)


def back():
    k = Pencil(N, N, seed=4, grit=1.5)
    with k.push(k=DP):
        k.fill([(-4, -4), (112, -4), (112, 112), (-4, 112)], '#CFE8FB', smooth=False)
        k.fill([(-6, 30), (24, 22), (58, 30), (92, 20), (114, 26), (114, 114), (-6, 114)], '#B5DBF7')
        k.fill([(-6, 78), (18, 67), (40, 75), (64, 77), (88, 67), (114, 75), (114, 114), (-6, 114)], '#8FC4F2')
        k.fill([(-6, 98), (26, 90), (60, 99), (90, 91), (114, 98), (114, 114), (-6, 114)], '#6FAEEB')
        # 一條會變色的水流
        for i, c in enumerate(([GOLD, CORAL, ROSE], [CORAL, ROSE, VIOLET], [ROSE, VIOLET, BLUE], [VIOLET, BLUE, TEAL], [BLUE, TEAL, MINT])):
            y = 72 + i * 2.7
            k.line([(-6, y + 5), (18, y - 5), (40, y + 3), (64, y + 5), (88, y - 5), (114, y + 3)], w=1.6, col=[mix(x, '#FFFFFF', 0.18) for x in c], tin=0.05, tout=0.05, wob=0.3)
        for y, x0, x1 in ((93, 30, 48), (95, 60, 80), (30, 78, 92), (36, 16, 28)):
            k.line([(x0, y), ((x0 + x1) / 2, y - 3), (x1, y)], w=1.3, col='#FFFFFF', tin=0.3, tout=0.4)
    return compose(k)


def legacy(bg, fg, size, round_):
    """Android 7 以前：自己把前景和背景合起來裁成圓角方塊或圓形"""
    im = bg.convert('RGBA')
    im.alpha_composite(fg)
    a = int(18 * DP)
    im = im.crop((a, a, N - a, N - a))
    big = 4 * im.width
    m = Image.new('L', (big, big), 0)
    d = ImageDraw.Draw(m)
    pad = big // 24
    d.ellipse((pad, pad, big - pad, big - pad), fill=255) if round_ else d.rounded_rectangle((pad, pad, big - pad, big - pad), radius=big * 0.2, fill=255)
    im.putalpha(m.resize(im.size, Image.LANCZOS))
    return im.resize((size, size), Image.LANCZOS)


if __name__ == '__main__':
    res = pathlib.Path(sys.argv[1])
    fg, bg = fore(), back()
    (res / 'drawable/ic_launcher_mono.xml').write_text(mono(), encoding='utf-8', newline='\n')
    fg.save(res / 'drawable-nodpi/ic_launcher_fg.webp', 'WEBP', quality=92, method=6)
    bg.convert('RGB').save(res / 'drawable-nodpi/ic_launcher_bg.webp', 'WEBP', quality=88, method=6)
    for name, size in (('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)):
        for tail, r in (('', False), ('_round', True)):
            legacy(bg, fg, size, r).save(res / ('mipmap-%s/ic_launcher%s.webp' % (name, tail)), 'WEBP', quality=92, method=6)
    s = Image.new('RGB', (900, 470), '#FFFFFF')
    a, b = legacy(bg, fg, 432, False), legacy(bg, fg, 432, True)
    s.paste(a, (10, 10), a)
    x = 460
    for size in (192, 144, 72, 48):
        i = legacy(bg, fg, size, True)
        s.paste(i, (x, 20), i)
        j = legacy(bg, fg, size, False)
        s.paste(j, (x, 240), j)
        x += size + 12 if size > 100 else size + 8
    s.save(sys.argv[2])
    print('cut', edge(fg))
