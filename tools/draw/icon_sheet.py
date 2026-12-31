# -*- coding: utf-8 -*-
"""全部圖標的總表，給人檢查用。用法：python icon_sheet.py <輸出.png> [sketch]"""
import sys

from icons import ICONS
from icons_more import MORE
from ink import Ink
from render import page, shot


def draw(k, items, cols, cell, rowh, s):
    words = ''
    for i, (key, name, fn) in enumerate(items):
        cx, cy = (i % cols) * cell + cell / 2, (i // cols) * rowh + cell / 2
        with k.push(cx, cy, s):
            fn(k)
        words += '<div style="position:absolute;left:%dpx;top:%dpx;width:%dpx;text-align:center;font:22px iansui;color:#2B2F77">%s</div>' % (cx - cell / 2, cy + cell * 0.46, cell, name)
    return words


if __name__ == '__main__':
    items = (MORE if 'more' in sys.argv else ICONS + MORE)
    cols, cell, rowh = 8, 220, 250
    w, h = cols * cell, ((len(items) - 1) // cols + 1) * rowh + 10
    if 'sketch' in sys.argv:
        from sketch import Pencil, compose
        k = Pencil(w, h, seed=5)
        words = draw(k, items, cols, cell, rowh, 1.15)
        compose(k, extra=words, extra_bg='#FFFDF8').save(sys.argv[1])
    else:
        k = Ink(w, h, seed=5)
        words = draw(k, items, cols, cell, rowh, 1.15)
        shot(page(k.svg() + words, w, h, bg='#FFFFFF'), sys.argv[1], w, h)
    print('ok', len(items))
