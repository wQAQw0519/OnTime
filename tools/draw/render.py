# -*- coding: utf-8 -*-
"""把 SVG／HTML 用電腦上的瀏覽器（不開視窗）轉成 PNG。"""
import os
import pathlib
import subprocess
import tempfile

BROWSERS = [r'C:\Program Files\Google\Chrome\Application\chrome.exe',
            r'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe']
FONT_DIR = pathlib.Path(__file__).resolve().parents[2] / 'app' / 'src' / 'main' / 'res' / 'font'


def font_css():
    return ''.join("@font-face{font-family:'%s';src:url('%s');}" % (n, (FONT_DIR / (n + '.ttf')).as_uri())
                   for n in ('iansui', 'xinyin'))


def page(body, w, h, bg='transparent', css=''):
    return ('<!doctype html><html><head><meta charset="utf-8"><style>%s html,body{margin:0;padding:0;width:%dpx;height:%dpx;'
            'overflow:hidden;background:%s}svg{display:block}%s</style></head><body>%s</body></html>') % (font_css(), w, h, bg, css, body)


def shot(html, out, w, h, transparent=False):
    exe = next(b for b in BROWSERS if os.path.exists(b))
    tmp = pathlib.Path(tempfile.mkdtemp(prefix='ink_'))
    f = tmp / 'p.html'
    f.write_text(html, encoding='utf-8')
    out = str(pathlib.Path(out).resolve())
    cmd = [exe, '--headless=new', '--disable-gpu', '--hide-scrollbars', '--force-device-scale-factor=1',
           '--user-data-dir=' + str(tmp / 'u'), '--window-size=%d,%d' % (w, h), '--screenshot=' + out,
           '--virtual-time-budget=3000']
    if transparent:
        cmd.append('--default-background-color=00000000')
    cmd.append(f.as_uri())
    subprocess.run(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=120)
    return out
