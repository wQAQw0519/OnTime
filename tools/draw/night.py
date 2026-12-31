# -*- coding: utf-8 -*-
"""同一張場景的夜晚版：天空、海、水流換成夜裡的顏色，太陽變成剛升起的月亮，窗戶亮著燈，線條調亮。

不是在白天的圖上蓋一層黑，所以深色模式也看得到完整的畫。
"""
import colorsys

from ink import hx, mix, xh

PAPER = '#0F1438'      # 深藍色的紙
MOON, MOON_IN = '#FFEFC4', '#FFF9E6'
CLOUD, CLOUD_UNDER = '#5A61AC', '#454B96'

TABLE = {
    # 天空：上面深、靠近海平線帶一點紫
    '#CFE0FA': '#171C4A', '#E6DDF5': '#20255E', '#FBDDE2': '#2C2D71', '#FFE8CB': '#3B3886', '#FFF3C6': '#51489A',
    # 海
    '#E4F3FB': '#28408A', '#D5ECF9': '#21367A', '#C5E3F6': '#1B2D6B', '#B3D9F2': '#16255C',
    # 水流的三條色帶
    '#4A8FDD': '#2C55AE', '#6FB4E8': '#3A6DC4', '#9AD2F2': '#4C86D4',
    # 遠處的小島、月光在水上的倒影
    '#BCCBF3': '#40479A', '#A5BDEE': '#333A86', '#FFF0CF': '#5B6BB8',
    # 其他桌布的天空（中間要放字，夜裡一定要夠深）
    '#EEF1FB': '#232C72', '#FBF0EE': '#2A2E78', '#FFF3E0': '#34347F', '#FBE9E6': '#30317C', '#F3F0FB': '#262B70',
    # 浪、鯨魚身上的淺色塊
    '#CDEBFA': '#3A66BC', '#D8EFFB': '#4470C6', '#F4FBFF': '#7E9BE2', '#EAF6FD': '#5F84D6', '#D8E2FB': '#4A5FB6',
    '#2F6FC9': '#20408F', '#3F7FD9': '#264A9E', '#A9B6F2': '#4B55AE', '#9FE0D6': '#33848F', '#BDEBD3': '#3A8A8C', '#B9A6F5': '#5E50B4',
    '#FFF1C2': '#8E86C8',
    # 花田：一層一層的藍
    '#C3D8F8': '#3A4B9C', '#A9CDF3': '#335099', '#8CC0EE': '#2C4C97', '#74B0E8': '#264590', '#5FA0E0': '#213E88',
    # 木筏、木橋
    '#F6E3BE': '#6A68B4', '#E9CB97': '#4F4E9A', '#F3DDB4': '#6A68B4',
    # 花園的天空和草地
    '#BFE2F8': '#161B48', '#F3F8F4': '#242C70', '#FFF6E2': '#30307A', '#CDEFD9': '#256070', '#A8E0C2': '#1F5A6C',
    # 草坡中間淡淡的幾層（上面要放字，夜裡要夠深）
    '#DDF4E4': '#1D4560', '#E9F8EC': '#1A3658', '#EFF9EC': '#192E55',
    # 碎浪、白牆、亮著的窗戶
    '#FFFFFF': '#C3D0FA', '#FFF7E6': '#B9B4DE', '#FFE9A0': '#FFE08A',
    MOON: MOON, MOON_IN: MOON_IN, CLOUD: CLOUD, CLOUD_UNDER: CLOUD_UNDER,
}
TABLE = {k.upper(): v for k, v in TABLE.items()}


def wash(c):
    """填色換成夜裡的顏色；表裡沒有的就照月光下的樣子壓暗、偏藍。"""
    if not isinstance(c, str) or not c.startswith('#'):
        return c
    if c.upper() in TABLE:
        return TABLE[c.upper()]
    h, l, s = colorsys.rgb_to_hls(*(v / 255 for v in hx(c)))
    deg = h * 360
    if s > 0.25 and 28 <= deg <= 72:         # 黃色壓暗會變成髒髒的咖啡色，改往蜜桃色靠
        deg = 16 + (deg - 28) * 0.22
    r, g, b = (v * 255 for v in colorsys.hls_to_rgb(deg / 360, l, s))
    k = (0.40, 0.76, 0.80) if s > 0.2 and 80 <= deg <= 185 else (0.84, 0.66, 0.92)     # 葉子變深青，其他偏紫藍
    return mix(xh(r * k[0], g * k[1], b * k[2]), '#1B2158', 0.14)


def tone(c):
    """線條調亮；本來就是白色的線改成淡藍，才不會太刺眼。"""
    return '#BFD0FF' if c.upper() == '#FFFFFF' else mix(c, '#FFFFFF', 0.34)


def on(k):
    """把這支筆切換成夜晚。"""
    k.night, k.paper, k.wash, k.tone = True, PAPER, wash, tone
    return k
