# -*- coding: utf-8 -*-
"""十個動作放同一張圖，檢查是不是同一隻貓。用法：python pet_sheet.py <輸出.png> [night] [只畫哪些動作]"""
import sys

import pet
from tints import INDIGO
from sketch import Pencil, compose

CW, CH, K, COLS = 620, 470, 1.0, 5


def main(out, only=()):
    night = 'night' in only
    only = [a for a in only if a != 'night']
    L = [f() for f in pet.POSES]
    L = [p for p in L if not only or p.key in only]
    cols = min(COLS, len(L))
    rows = (len(L) - 1) // cols + 1
    k = Pencil(cols * CW, rows * CH, seed=5, bg='#1B2158' if night else '#FFFDF8', grit=1.4)
    T = []
    for i, p in enumerate(L):
        x, y = i % cols * CW, i // cols * CH
        with k.push(x + 320, y + 300, K):
            pet.draw(k, p, night=night)
        T.append('<div style="position:absolute;left:%dpx;top:%dpx;width:%dpx;font:34px iansui;color:%s;text-align:center">%s</div>' % (x, y + CH - 58, CW, '#E8ECFF' if night else INDIGO, p.title))
    compose(k, extra=''.join(T)).save(out)


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2:])
    print('ok')
