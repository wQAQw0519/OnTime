# -*- coding: utf-8 -*-
"""桌布上會慢慢漂的小東西：花、小魚、紙船、小房子、花瓣、氣球。

底圖匯出時不畫它們，App 再把一張張小圖沿著桌布的中心線放上去、慢慢往前移；沒有動畫時就停在這裡寫的位置。
每張桌布自己的清單寫在 wall1.py 到 wall8.py 的 MOVERS：(哪一種, 沿線位置 s, 橫向 v, 大小, 要不要跟著線轉)。
遠近的大小用帶子的寬度算：寬度 100 的地方剛好是原本大小，越窄越小。
"""
import math

from ink import mix
from tints import BLUE, CORAL, GOLD, ROSE, VIOLET, flower
import props as P

UNIT = 2.0      # 小圖用兩倍大小匯出，放大一點也不會糊


def _flower(f, l):
    return lambda k: flower(k, 0, 0, 12, f, l, GOLD, rot=12)


def _fish(c):
    return lambda k: P.fish(k, 6, 0, 1.0, fill=c)


def _house(roof, door):
    return lambda k: P.house(k, 0, 34, 1.0, roof=roof, door=door, smoke=False)


def _balloon(c, kind):
    return lambda k: P.airballoon(k, 0, 0, 30, c, kind, (12, 104))


def _butterfly(c, tip, line, rot):
    return lambda k: P.butterfly(k, 0, 0, 0.42, rot, c, tip, left=0.9, right=1.0, line=line)


# 名稱：(畫法, 左, 上, 右, 下)，原點是小東西的中心
KINDS = {
    'petal': (lambda k: P.petal(k, 0, 0, 10, 0), 18, 13, 18, 13),
    'flower_white': (_flower('#FFFFFF', ROSE), 20, 20, 20, 20),
    'flower_pink': (_flower('#FFE3EA', VIOLET), 20, 20, 20, 20),
    'flower_cream': (_flower('#FFF1C2', CORAL), 20, 20, 20, 20),
    'fish_coral': (_fish('#FF9C8A'), 42, 19, 42, 19),
    'fish_gold': (_fish('#FFD66B'), 42, 19, 42, 19),
    'fish_pink': (_fish('#FFB7C8'), 42, 19, 42, 19),
    'boat_white': (lambda k: P.boat(k, 0, 12, 1.0, line=BLUE), 40, 32, 40, 32),
    'boat_cream': (lambda k: P.boat(k, 0, 12, 1.0, fill='#FFF7E6', line=VIOLET), 40, 32, 40, 32),
    'house_blue': (_house('#8CC4F2', '#FF9C7A'), 72, 56, 72, 66),
    'house_pink': (_house('#F28FB1', '#FFD66B'), 72, 56, 72, 66),
    'balloon_pink': (_balloon('#FFB7C8', 1), 42, 44, 42, 154),
    'balloon_blue': (_balloon('#9AD2F2', 2), 42, 44, 42, 154),
    'balloon_gold': (_balloon('#FFE08A', 0), 42, 44, 42, 154),
    'balloon_coral': (_balloon('#FF9C8A', 3), 42, 44, 42, 154),
    'balloon_mint': (_balloon('#9FE0D6', 2), 42, 44, 42, 154),
    'balloon_lilac': (_balloon('#D9CCFA', 1), 42, 44, 42, 154),
    'butterfly_blue': (_butterfly('#8CC4F2', '#4A8FDD', (BLUE, VIOLET, ROSE), -14), 48, 50, 48, 42),
    'butterfly_pink': (_butterfly('#FFB7C8', '#F28FB1', (ROSE, VIOLET, BLUE), 12), 50, 48, 50, 42),
    'butterfly_gold': (_butterfly('#FFE08A', '#FFB07A', (CORAL, GOLD, ROSE), -8), 48, 48, 48, 42),
    'petal_blue': (lambda k: P.petal(k, 0, 0, 10, 0, fill='#9AD2F2', line=(BLUE, VIOLET)), 18, 13, 18, 13),
}


def near(band, s):
    return math.sqrt(max(1.0, band.width(s)) / 100.0)


def paint(k, band, movers):
    """把整份清單照停著的位置畫出來（給樣張用，和 App 裡停著的樣子一樣）。"""
    for kind, s, v, size, follow in movers:
        x, y = band.at(s, v)
        with k.push(x, y, size * near(band, s), band.tangent(s) if follow else 0):
            KINDS[kind][0](k)
