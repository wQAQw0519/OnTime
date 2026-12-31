# -*- coding: utf-8 -*-
"""三隻貓的比較圖：上面是「平常」的線稿，下面是真的縮成 96×96 的樣子。

用法：python cat_sheet.py <輸出.png> [放小圖的資料夾]
"""
import pathlib
import sys

from PIL import Image

import cat
from tints import INDIGO
from sketch import Pencil, compose

W, H, PAPER, WATER = 1860, 1270, '#FFFDF8', '#D5ECF9'
NOTE = {'1': ('飯糰', '正面坐好，臉又寬又低，<br>眼睛是小小的實心橢圓'), '2': ('一筆畫', '從尾巴一條線畫到腳，<br>眼睛直直看前面、在放空'),
        '3': ('麵包', '整隻趴平，手伸在前面，<br>眼皮蓋一半，還沒睡醒')}
CX = (322, 934, 1536)


def small(fn, **kw):
    """畫一張大的透明圖，裁到剛好，再縮成 96×96。"""
    k = Pencil(1300, 1000, seed=5, grit=2.2)
    with k.push(600, 520, 2.0):
        fn(k, False, **kw)
    im = compose(k, transparent=True)
    im = im.crop(im.getbbox())
    side = int(max(im.size) * 1.03)
    q = Image.new('RGBA', (side, side), (0, 0, 0, 0))
    q.paste(im, ((side - im.width) // 2, (side - im.height) // 2))
    return q.resize((96, 96), Image.LANCZOS)


def text():
    T = []

    def t(x, y, w, s, size, font='iansui', color=INDIGO, align='left', extra=''):
        T.append('<div style="position:absolute;left:%dpx;top:%dpx;width:%dpx;font:%dpx/1.36 %s;color:%s;text-align:%s;%s">%s</div>'
                 % (x, y, w, size, font, color, align, extra, s))
    for cx, (n, _, _) in zip(CX, cat.CATS):
        name, note = NOTE[n]
        t(cx - 276, -22, 160, n, 190, 'xinyin')
        t(cx - 146, 66, 300, name, 62)
        if n == '2':
            t(cx - 144, 146, 260, '首頁先放這隻', 38, color='#A34FB4')
        t(cx - 290, 742, 580, note, 40, align='center', color='#4A4F96')
        t(cx - 262, 1186, 200, '96×96', 32, align='center', color='#4A4F96')
        t(cx - 26, 1186, 280, '同一張放大看', 32, align='center', color='#4A4F96')
    return ''.join(T)


def main(out, folder=None):
    k = Pencil(W, H, seed=5, bg=PAPER, grit=1.4)
    for cx, (n, _, fn) in zip(CX, cat.CATS):
        dx, dy = (0, 440) if n != '3' else (-30, 540)
        with k.push(cx + dx, dy, 1.08):
            fn(k, True)
    im = compose(k, extra=text())
    for cx, (n, _, fn) in zip(CX, cat.CATS):
        s = small(fn)
        if folder:
            s.save(pathlib.Path(folder) / ('貓%s_96.png' % n))
        for j, bg in enumerate((PAPER, WATER)):
            tile = Image.new('RGB', (96, 96), bg)
            tile.paste(s, (0, 0), s)
            im.paste(tile, (cx - 262 + j * 104, 1010))
            if j == 0:
                im.paste(tile.resize((288, 288), Image.BICUBIC), (cx - 30, 892))
    im.save(out)


if __name__ == '__main__':
    main(*sys.argv[1:3])
    print('ok')
