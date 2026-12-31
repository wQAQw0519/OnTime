"""產生 OnTime 原創搞怪鈴聲（純合成，不使用任何取樣或網路音訊）。用法：python tools/make_sounds.py"""
import math, os, random, struct, wave

RATE = 16000
OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res", "raw")

def tone(seconds, freq, shape="sine", vol=0.8):
    out, phase, n = [], 0.0, int(seconds * RATE)
    for i in range(n):
        t = i / n
        phase += freq(t) / RATE
        p = phase % 1.0
        v = {"sine": math.sin(2 * math.pi * p), "saw": 2 * p - 1, "square": 0.6 if p < 0.5 else -0.6}[shape]
        env = min(1, i / 200, (n - i) / 400)
        out.append(v * env * vol)
    return out

def rest(seconds):
    return [0.0] * int(seconds * RATE)

def duck():   # 鴨子抗議：鼻音鋸齒波下滑
    q = lambda d: tone(d, lambda t: 420 - 170 * t + 25 * math.sin(60 * t), "saw", 0.7)
    return q(.22) + rest(.08) + q(.22) + rest(.08) + q(.55) + rest(.9)

def slide():  # 滑哨：咻上去再掉下來
    return tone(.8, lambda t: 300 + 1500 * t * t) + tone(.6, lambda t: 1800 - 1500 * t) + tone(.15, lambda t: 120, "square") + rest(.7)

def frog():   # 青蛙合唱
    out = []
    for f in (130, 130, 175, 110, 150):
        croak = tone(.18, lambda t, f=f: f, "square", .8)
        out += [v * (0.5 + 0.5 * math.sin(2 * math.pi * 32 * i / RATE)) for i, v in enumerate(croak)] + rest(.14)
    return out + rest(.7)

def ufo():    # 外星人降落
    return tone(2.0, lambda t: 700 + 350 * math.sin(2 * math.pi * 9 * t) + 300 * t, "sine", .75) + rest(.4)

def long(make, seconds=22, seed=1):
    """把短句變成不重複的長鈴聲：每一句換音高、速度與停頓。"""
    rng, out = random.Random(seed), []
    while len(out) < seconds * RATE:
        phrase, pitch, speed = make(), rng.choice((0.8, 0.9, 1.0, 1.12, 1.26, 1.5)), rng.choice((0.85, 1.0, 1.0, 1.2))
        step = pitch * speed  # 重新取樣：同時改變音高與速度
        n = int(len(phrase) / step)
        out += [phrase[min(len(phrase) - 1, int(i * step))] for i in range(n)]
        out += rest(rng.choice((0.15, 0.3, 0.6)))
    return out

def morning():  # 晨光音樂盒：原創五聲音階旋律，約 30 秒
    rng = random.Random(7)
    scale = [523.25, 587.33, 659.25, 783.99, 880.0, 1046.5, 1174.66, 1318.5]
    out, pos = [], 2
    def note(f, d):
        n = int(d * RATE)
        return [(math.sin(2 * math.pi * f * i / RATE) + 0.35 * math.sin(4 * math.pi * f * i / RATE))
                * math.exp(-3.2 * i / n) * 0.6 for i in range(n)]
    for bar in range(24):
        for d in rng.choice(((.3, .3, .6), (.3, .15, .15, .6), (.6, .6), (.15, .15, .3, .6))):
            pos = max(0, min(len(scale) - 1, pos + rng.choice((-2, -1, -1, 1, 1, 2))))
            out += note(scale[pos], d)
        if bar % 4 == 3:
            pos = 2
            out += note(scale[0], .6)
    return out + rest(.8)

SOUNDS = {"duck": lambda: long(duck, seed=1), "slide": lambda: long(slide, seed=2),
          "frog": lambda: long(frog, seed=3), "ufo": lambda: long(ufo, seed=4), "morning": morning}
for name, make in SOUNDS.items():
    with wave.open(os.path.join(OUT, f"wake_{name}.wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, v)) * 30000)) for v in make()))
    print(name)

# 1.0 版的五個短音效（約 2.4 秒）：用同樣方式變奏成約 20 秒，已加長的不再處理
for i, name in enumerate(("energy", "classic", "gentle", "funny", "electronic")):
    path = os.path.join(OUT, f"wake_{name}.wav")
    with wave.open(path) as w:
        rate, frames = w.getframerate(), w.readframes(w.getnframes())
    if len(frames) / 2 / rate > 5:
        continue
    short = [v / 32768 for (v,) in struct.iter_unpack("<h", frames)]
    RATE = rate
    data = long(lambda: short, seconds=20, seed=10 + i)
    with wave.open(path, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(rate)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, v)) * 32000)) for v in data))
    print(name)
