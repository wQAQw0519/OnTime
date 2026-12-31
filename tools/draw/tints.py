# -*- coding: utf-8 -*-
"""每張圖共用的線條顏色，和到處都會出現的五瓣小花。"""
import math

from ink import arc

# 線的顏色：金黃、橘紅、粉紫、紫、藍、青、草綠；深藍是寫字和最深的線
GOLD, CORAL, ROSE, VIOLET, BLUE, TEAL, MINT = '#F2A900', '#F2643A', '#D9479B', '#7B5BE6', '#2F6FE4', '#14A3B8', '#4FBF7F'
INDIGO = '#2B2F77'


def flower(k, x, y, r, fill, line, core, n=5, rot=-18):
    """五瓣小花：每片花瓣一筆，花心一個點。"""
    for i in range(n):
        a = math.radians(rot + i * 360 / n)
        cx, cy = x + math.cos(a) * r * 0.62, y + math.sin(a) * r * 0.62
        P = arc(cx, cy, r * 0.52, r * 0.40, 0, 320, 8, rot=math.degrees(a))
        k.fill(P, fill)
        k.line(arc(cx, cy, r * 0.52, r * 0.40, -150, 150, 8, rot=math.degrees(a)), w=1.3, col=line, tin=0.25, tout=0.25, wob=0)
    k.dot(x, y, r * 0.26, core)
