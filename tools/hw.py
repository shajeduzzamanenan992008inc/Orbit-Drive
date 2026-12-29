"""Animated maker-board logo badges (original artwork, not official brand logos)."""
import random
from scommon import *

GP, MT, MF = "#E9C46A", "#8EA0B4", "#2A3340"


def _pins(x0, y0, count, pitch, col, dur, vertical=False, w=5, h=8, rev=False):
    base, lit = [], []
    for i in range(count):
        x, y = (x0, y0 + i * pitch) if vertical else (x0 + i * pitch, y0)
        ww, hh = (h, w) if vertical else (w, h)
        base.append(f'<rect x="{n(x)}" y="{n(y)}" width="{ww}" height="{hh}" rx="1" fill="{GP}" fill-opacity=".5"/>')
        ph = (count - 1 - i if rev else i) * dur / count
        lit.append(f'<rect x="{n(x)}" y="{n(y)}" width="{ww}" height="{hh}" rx="1" fill="{col}" opacity="0">{animate("opacity", [0, 1, 0, 0], dur, kt=[0, .07, .2, 1], begin=-(dur - ph))}</rect>')
    return "".join(base), "".join(lit)


def _led(x, y, col, dur=1.6, begin=0, r=3.2, steady=False, rng=None):
    base = f'<circle cx="{n(x)}" cy="{n(y)}" r="{r}" fill="{col}" fill-opacity=".25"/>'
    if steady:
        a = ""
        o = 1
    elif rng:
        vals = [rng.choice([0, 1]) for _ in range(10)]
        a = animate("opacity", vals, dur, calc="discrete", kt=[i / 10 for i in range(10)], begin=begin)
        o = 0
    else:
        a = animate("opacity", [.1, 1, .1], dur, begin=begin)
        o = 0
    return base, f'<circle cx="{n(x)}" cy="{n(y)}" r="{r}" fill="{col}" opacity="{o}">{a}</circle>'


def _trace(path, col, dur, begin=0):
    return (f'<path d="{path}" stroke="{col}" stroke-opacity=".28" stroke-width="1.8" stroke-linejoin="round"/>',
            f'<circle r="2.6" fill="{WHITE}">{motion(path, dur, begin=begin)}</circle>')


def _chip(x, y, w, h, extra=""):
    return (f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="3" fill="#0E1519" stroke="#3A4A55" stroke-width="1.4"/>'
            f'<circle cx="{x + 7}" cy="{y + 7}" r="2" fill="#3A4A55"/>{extra}')


def _wrap(p, base, lit):
    return (f'<g>{"".join(base)}</g><g filter="url(#{p}gl)">{"".join(lit)}</g>',)


def _defs(p):
    return glow_filter(f"{p}gl", 2.6)


def art_arduino(p, A, B):
    rng = random.Random(1)
    base, lit = [], []
    base.append(f'<rect x="-108" y="-84" width="216" height="168" rx="12" fill="#07343A" stroke="{A}" stroke-width="2.6"/>')
    base += [f'<circle cx="{x}" cy="{y}" r="4.2" fill="#021012" stroke="{A}" stroke-opacity=".5"/>' for x, y in ((-92, -68), (92, -68), (-92, 68), (92, 68))]
    base.append('<rect x="-124" y="-52" width="44" height="46" rx="4" fill="#2A3A44" stroke="#8BA0AE" stroke-width="1.6"/><rect x="-118" y="-44" width="30" height="30" rx="2" fill="#10181C"/>')
    base.append('<rect x="-122" y="22" width="40" height="40" rx="4" fill="#13191D" stroke="#6C7F8A" stroke-width="1.6"/><circle cx="-100" cy="42" r="8" fill="#03080A" stroke="#6C7F8A"/>')
    base.append('<rect x="-66" y="-82" width="132" height="16" rx="2" fill="#091316"/><rect x="-66" y="66" width="132" height="16" rx="2" fill="#091316"/>')
    for (x0, y0, cnt, pt, rev) in ((-62, -79, 11, 12, False), (-62, 69, 11, 12, True)):
        b1, l1 = _pins(x0, y0, cnt, pt, A, 2.8, h=10, rev=rev)
        base.append(b1)
        lit.append(l1)
    base.append(_chip(6, -30, 78, 62) + '<rect x="16" y="-8" width="42" height="5" rx="2.5" fill="#4A5A66"/><rect x="16" y="4" width="28" height="5" rx="2.5" fill="#4A5A66"/>')
    lit.append(f'<rect x="6" y="-30" width="78" height="62" rx="3" fill="{A}" opacity="0">{animate("opacity", [0, .22, 0], 2.4)}</rect>')
    base.append('<rect x="-52" y="-24" width="28" height="20" rx="2" fill="#0E1519" stroke="#3A4A55" stroke-width="1.4"/><rect x="-52" y="12" width="26" height="10" rx="5" fill="#2A3340" stroke="#8EA0B4" stroke-width="1.4"/>')
    base.append('<circle cx="-70" cy="-38" r="9" fill="#0E1519" stroke="#8EA0B4" stroke-width="1.6"/><circle cx="-70" cy="-38" r="4" fill="#2A3340"/>')
    lit.append(f'<circle cx="-70" cy="-38" r="9" stroke="{A}" stroke-width="2" opacity="0">{animate("r", [9, 15], 2.2)}{animate("opacity", [.9, 0], 2.2)}</circle>')
    for k, (x, col, kind) in enumerate(((-40, B, "blink"), (-26, A, "flick"), (-12, A, "flick"), (2, "#3DDC84", "steady"))):
        bs, lt = _led(x, -50, col, dur=1.2 + k * .4, steady=(kind == "steady"), rng=(random.Random(k + 3) if kind == "flick" else None))
        base.append(bs)
        lit.append(lt)
    for k, (path, dur) in enumerate((("M20,-30V-56H-8", 2.4), ("M44,-30V-62", 1.8), ("M84,-4H100V40H70V62", 3.0), ("M20,32V52H-20V62", 2.6))):
        bs, lt = _trace(path, A, dur, -k * .6)
        base.append(bs)
        lit.append(lt)
    return _defs(p), _wrap(p, base, lit)[0]


def art_esp32(p, A, B):
    rng = random.Random(5)
    base, lit = [], []
    base.append(f'<rect x="-70" y="-96" width="140" height="192" rx="8" fill="#161B27" stroke="{A}" stroke-width="2.6"/>')
    ant = "M-54,-62H-40V-84H-26V-62H-12V-84H2V-62H16V-84H30V-62H54"
    base.append(f'<path d="{ant}" stroke="{A}" stroke-width="3.2" stroke-linejoin="round" stroke-linecap="round"/>')
    lit.append(f'<path d="{ant}" stroke="{WHITE}" stroke-width="2.4" pathLength="1" stroke-dasharray=".12 .88" stroke-linecap="round" stroke-linejoin="round">{animate("stroke-dashoffset", [0, -1], 2.4)}</path>')
    base.append('<rect x="-60" y="-40" width="120" height="120" rx="6" fill="#2A3340" stroke="#8EA0B4" stroke-width="1.6"/>')
    base += [f'<path d="M-52,{y}H52" stroke="#3A4656" stroke-width="1.4"/>' for y in (-22, 30, 56)]
    for k, x in enumerate((-44, 14)):
        base.append(f'<rect x="{x}" y="-12" width="30" height="30" rx="4" fill="#202734" stroke="#4A5A6E" stroke-width="1.4"/>')
        lit.append(f'<rect x="{x}" y="-12" width="30" height="30" rx="4" fill="{A}" opacity="0">{animate("opacity", [0, .9, 0, 0], 2.4, kt=[0, .25, .5, 1], begin=-k * 1.2)}</rect>')
    for i in range(12):
        y = -58 + i * 11.5
        for x in (-76, 66):
            base.append(f'<rect x="{x}" y="{n(y)}" width="10" height="6" rx="1.4" fill="{GP}" fill-opacity=".5"/>')
            lit.append(f'<rect x="{x}" y="{n(y)}" width="10" height="6" rx="1.4" fill="{B}" opacity="0">{animate("opacity", [0, 1, 0, 0], rng.uniform(1.6, 3.4), kt=[0, .1, .25, 1], begin=-rng.uniform(0, 3))}</rect>')
    for i in range(8):
        x = -42 + i * 12
        base.append(f'<rect x="{x}" y="88" width="6" height="10" rx="1.4" fill="{GP}" fill-opacity=".5"/>')
        lit.append(f'<rect x="{x}" y="88" width="6" height="10" rx="1.4" fill="{A}" opacity="0">{animate("opacity", [0, 1, 0, 0], 2.8, kt=[0, .1, .25, 1], begin=-(2.8 - i * .35))}</rect>')
    for k, r_ in enumerate((26, 44, 62)):
        x1, y1 = pol(0, -104, r_, -140)
        x2, y2 = pol(0, -104, r_, -40)
        lit.append(f'<path d="M{n(x1)},{n(y1)}A{r_},{r_} 0 0 1 {n(x2)},{n(y2)}" stroke="{B}" stroke-width="4.4" stroke-linecap="round" opacity="0">{animate("opacity", [0, 1, 0, 0], 2.4, kt=[0, .2, .5, 1], begin=-(2.4 - k * .3))}</path>')
    orb = "M110,0A110,126 0 1 1 -110,0A110,126 0 1 1 110,0Z"
    lit.append(electron(orb, 9, .3, B, r=4.6, trail=4))
    return _defs(p), _wrap(p, base, lit)[0]


def art_esp8266(p, A, B):
    rng = random.Random(7)
    base, lit = [], []
    base.append(f'<rect x="-112" y="-60" width="224" height="120" rx="8" fill="#2A180A" stroke="{A}" stroke-width="2.6"/>')
    base.append('<rect x="-128" y="-16" width="34" height="32" rx="4" fill="#2A3A44" stroke="#8BA0AE" stroke-width="1.6"/><rect x="-122" y="-9" width="22" height="18" rx="2" fill="#10181C"/>')
    base.append('<rect x="22" y="-54" width="84" height="108" rx="4" fill="#161B27" stroke="#4A5A6E" stroke-width="1.4"/><rect x="30" y="-34" width="58" height="82" rx="4" fill="#2A3340" stroke="#8EA0B4" stroke-width="1.4"/>')
    ant = "M30,-48H46V-40H62V-48H78V-40H94"
    base.append(f'<path d="{ant}" stroke="{A}" stroke-width="3" stroke-linejoin="round" stroke-linecap="round"/>')
    lit.append(f'<path d="{ant}" stroke="{WHITE}" stroke-width="2.2" pathLength="1" stroke-dasharray=".14 .86" stroke-linecap="round">{animate("stroke-dashoffset", [0, -1], 2.2)}</path>')
    base.append(_chip(-74, -14, 32, 28))
    for y in (-40, 40):
        base.append(f'<circle cx="-80" cy="{y}" r="8" fill="#0E1519" stroke="#8EA0B4" stroke-width="1.5"/>')
        lit.append(f'<circle cx="-80" cy="{y}" r="8" stroke="{A}" stroke-width="2" opacity="0">{animate("r", [8, 14], 2.4, begin=-(y > 0) * 1.2)}{animate("opacity", [.9, 0], 2.4, begin=-(y > 0) * 1.2)}</circle>')
    for (y0, rev) in ((-58, False), (49, True)):
        b1, l1 = _pins(-96, y0, 15, 12, A, 3.0, h=9, rev=rev)
        base.append(b1)
        lit.append(l1)
    bs, lt = _led(-12, -36, B, 1.4)
    base.append(bs)
    lit.append(lt)
    bs, lt = _led(0, -36, "#3DDC84", steady=True)
    base.append(bs)
    lit.append(lt)
    for k, r_ in enumerate((20, 36, 52)):
        x1, y1 = pol(112, 0, r_, -50)
        x2, y2 = pol(112, 0, r_, 50)
        lit.append(f'<path d="M{n(x1)},{n(y1)}A{r_},{r_} 0 0 1 {n(x2)},{n(y2)}" stroke="{B}" stroke-width="4.4" stroke-linecap="round" opacity="0">{animate("opacity", [0, 1, 0, 0], 2.4, kt=[0, .2, .5, 1], begin=-(2.4 - k * .3))}</path>')
    for k, (path, dur) in enumerate((("M-42,0H4V30H22", 2.4), ("M-42,-8H-10V-30H22", 2.8))):
        bs, lt = _trace(path, A, dur, -k * .8)
        base.append(bs)
        lit.append(lt)
    return _defs(p), _wrap(p, base, lit)[0]


def art_pi(p, A, B):
    rng = random.Random(9)
    base, lit = [], []
    base.append(f'<rect x="-116" y="-77" width="232" height="154" rx="10" fill="#0B2E22" stroke="{A}" stroke-width="2.6"/>')
    base += [f'<circle cx="{x}" cy="{y}" r="4.6" fill="#021510" stroke="{A}" stroke-opacity=".5"/>' for x, y in ((-104, -65), (104, -65), (-104, 65), (104, 65))]
    base.append('<rect x="-92" y="-76" width="182" height="24" rx="3" fill="#0C1117"/>')
    for (y0, rev) in ((-72, False), (-61, True)):
        b1, l1 = _pins(-88, y0, 20, 9, A, 3.2, w=4.6, h=7, rev=rev)
        base.append(b1)
        lit.append(l1)
    base.append(f'<rect x="-62" y="-38" width="60" height="60" rx="4" fill="#2B3138" stroke="{MT}" stroke-width="1.6"/><rect x="-54" y="-30" width="44" height="44" rx="3" fill="#3A424B"/>')
    lit.append(f'<clipPath id="{p}sc"><rect x="-62" y="-38" width="60" height="60" rx="4"/></clipPath><g clip-path="url(#{p}sc)"><rect x="-90" y="-44" width="22" height="80" fill="{WHITE}" opacity=".35" transform="skewX(-20)">{animate_t("translate", ["0 0", "120 0"], 3.2)}</rect></g>')
    base.append(_chip(12, -36, 38, 28))
    base.append('<rect x="-22" y="34" width="46" height="8" rx="2" fill="#10151B" stroke="#3A4A55"/>')
    for k, (y, h, nm) in enumerate(((-64, 34, "eth"), (-26, 28, "usb"), (6, 28, "usb"))):
        base.append(f'<rect x="92" y="{y}" width="32" height="{h}" rx="3" fill="#2A3340" stroke="{MT}" stroke-width="1.5"/><rect x="98" y="{y + 6}" width="20" height="{h - 12}" rx="2" fill="#0C1117"/>')
    lit.append(f'<rect x="102" y="-58" width="5" height="5" fill="#3DDC84" opacity="0">{animate("opacity", [0, 1, 0, 1, 0], 1.3, calc="discrete", kt=[0, .2, .4, .6, .8])}</rect><rect x="112" y="-58" width="5" height="5" fill="{B}" opacity="0">{animate("opacity", [1, 0, 1, 0, 1], 1.7, calc="discrete", kt=[0, .2, .4, .6, .8])}</rect>')
    base.append('<rect x="-86" y="71" width="28" height="12" rx="2" fill="#2A3340" stroke="#8EA0B4"/><rect x="-50" y="71" width="22" height="12" rx="2" fill="#2A3340" stroke="#8EA0B4"/><rect x="-22" y="71" width="22" height="12" rx="2" fill="#2A3340" stroke="#8EA0B4"/>')
    for (x, y, col, steady) in ((-100, 44, "#3DDC84", False), (-100, 56, "#FF4D5E", True)):
        bs, lt = _led(x, y, col, 1.5, steady=steady, rng=None if steady else rng)
        base.append(bs)
        lit.append(lt)
    for k, (path, dur) in enumerate((("M-2,-8H12", 1.6), ("M-32,-38V-48H-60", 2.4), ("M50,-22H80V-8", 2.2))):
        bs, lt = _trace(path, A, dur, -k * .7)
        base.append(bs)
        lit.append(lt)
    return _defs(p), _wrap(p, base, lit)[0]


def art_pico(p, A, B):
    rng = random.Random(11)
    base, lit = [], []
    base.append(f'<rect x="-120" y="-50" width="240" height="100" rx="8" fill="#0B2A18" stroke="{A}" stroke-width="2.6"/>')
    base.append('<rect x="-136" y="-14" width="30" height="28" rx="4" fill="#2A3A44" stroke="#8BA0AE" stroke-width="1.6"/><rect x="-130" y="-8" width="18" height="16" rx="2" fill="#10181C"/>')
    base.append('<circle cx="-82" cy="0" r="10" fill="#0E1519" stroke="#8EA0B4" stroke-width="1.6"/><circle cx="-82" cy="0" r="4.5" fill="#2A3340"/>')
    lit.append(f'<circle cx="-82" cy="0" r="10" stroke="{A}" stroke-width="2" opacity="0">{animate("r", [10, 17], 2.2)}{animate("opacity", [.9, 0], 2.2)}</circle>')
    base.append(_chip(-20, -20, 40, 40) + '<rect x="-10" y="2" width="22" height="4" rx="2" fill="#4A5A66"/>')
    for k, x in enumerate((-8, 8)):
        lit.append(f'<circle cx="{x}" cy="-6" r="4" fill="{B}" opacity="0">{animate("opacity", [0, 1, 0, 0], 1.6, kt=[0, .25, .5, 1], begin=-k * .8)}</circle>')
    base.append('<rect x="34" y="-12" width="26" height="24" rx="3" fill="#0E1519" stroke="#3A4A55" stroke-width="1.4"/>')
    for (y0, rev) in ((-50, False), (42, True)):
        b1, l1 = _pins(-108, y0, 20, 11, A, 3.0, w=7, h=8, rev=rev)
        base.append(b1)
        lit.append(l1)
    base.append('<rect x="-14" y="30" width="28" height="9" rx="2" fill="#0C1117"/>' + "".join(f'<circle cx="{x}" cy="34.5" r="2" fill="{GP}" fill-opacity=".6"/>' for x in (-8, 0, 8)))
    bs, lt = _led(-60, -32, B, 1.4)
    base.append(bs)
    lit.append(lt)
    for k, (path, dur) in enumerate((("M20,0H34", 1.4), ("M-20,0H-60", 2.0), ("M0,-20V-38", 1.8), ("M0,20V30", 1.6))):
        bs, lt = _trace(path, A, dur, -k * .5)
        base.append(bs)
        lit.append(lt)
    return _defs(p), _wrap(p, base, lit)[0]


def art_stm32(p, A, B):
    base, lit = [], []
    base.append(f'<rect x="-120" y="-52" width="240" height="104" rx="6" fill="#0A1B3B" stroke="{A}" stroke-width="2.6"/>')
    base.append('<rect x="-136" y="-14" width="30" height="28" rx="4" fill="#2A3A44" stroke="#8BA0AE" stroke-width="1.6"/><rect x="-130" y="-8" width="18" height="16" rx="2" fill="#10181C"/>')
    base.append('<rect x="-26" y="-26" width="52" height="52" rx="3" fill="#0E1519" stroke="#3A4A55" stroke-width="1.4"/><circle cx="-18" cy="-18" r="2.4" fill="#3A4A55"/><rect x="-12" y="-4" width="26" height="5" rx="2.5" fill="#4A5A66"/><rect x="-12" y="6" width="18" height="5" rx="2.5" fill="#4A5A66"/>')
    ticks = []
    for i in range(12):
        t = -22 + i * 4
        ticks.append((t, -26, t, -33)), ticks.append((26, t, 33, t)), ticks.append((-t, 26, -t, 33)), ticks.append((-26, -t, -33, -t))
    order = [ticks[4 * i] for i in range(12)] + [ticks[4 * i + 1] for i in range(12)] + [ticks[4 * i + 2] for i in range(12)][::1] + [ticks[4 * i + 3] for i in range(12)]
    for i, (x1, y1, x2, y2) in enumerate(order):
        base.append(f'<path d="M{x1},{y1}L{x2},{y2}" stroke="{GP}" stroke-opacity=".5" stroke-width="1.8"/>')
        lit.append(f'<path d="M{x1},{y1}L{x2},{y2}" stroke="{B}" stroke-width="2.2" opacity="0">{animate("opacity", [0, 1, 0, 0], 2.4, kt=[0, .05, .14, 1], begin=-(2.4 - i * 2.4 / 48))}</path>')
    base.append('<rect x="-76" y="-6" width="24" height="12" rx="6" fill="#2A3340" stroke="#8EA0B4" stroke-width="1.4"/>')
    for (y0, rev) in ((-48, False), (40, True)):
        b1, l1 = _pins(-108, y0, 20, 11, A, 3.0, w=6, h=8, rev=rev)
        base.append(b1)
        lit.append(l1)
    base.append('<rect x="98" y="-18" width="14" height="36" rx="2" fill="#0C1117"/>' + "".join(f'<circle cx="105" cy="{y}" r="2.2" fill="{GP}" fill-opacity=".6"/>' for y in (-11, -4, 3, 10)))
    bs, lt = _led(-86, -30, B, 1.3)
    base.append(bs)
    lit.append(lt)
    base.append('<circle cx="-86" cy="28" r="8" fill="#0E1519" stroke="#8EA0B4" stroke-width="1.5"/>')
    for k, (path, dur) in enumerate((("M33,0H98", 2.2), ("M-33,0H-52", 1.6), ("M0,-33V-42", 1.4))):
        bs, lt = _trace(path, A, dur, -k * .6)
        base.append(bs)
        lit.append(lt)
    return _defs(p), _wrap(p, base, lit)[0]


MB_PAT = ["..X.X.XXXXXXXXXXXX.XXX...X..", "..X...XXX.X.X.X...X...X...X..", ".X.X..X.X.X.....X...X.XXX..", "....X...X.X.X.....X...X..."]


def art_microbit(p, A, B):
    pats = ["01010" "11111" "11111" "01110" "00100", "00100" "01110" "10101" "00100" "00100", "01010" "01010" "00000" "10001" "01110", "00001" "00010" "10100" "01000" "00000"]
    base, lit = [], []
    base.append(f'<rect x="-96" y="-80" width="192" height="160" rx="16" fill="#0D1A22" stroke="{A}" stroke-width="2.6"/>')
    base.append('<rect x="-18" y="-88" width="36" height="14" rx="3" fill="#2A3A44" stroke="#8BA0AE" stroke-width="1.6"/>')
    for j in range(5):
        for i in range(5):
            idx = j * 5 + i
            x, y = -46 + i * 23, -62 + j * 22
            base.append(f'<rect x="{x - 4.5}" y="{y - 8}" width="9" height="16" rx="2.4" fill="#16312E"/>')
            vals = [1 if pt[idx] == "1" else 0 for pt in pats]
            lit.append(f'<rect x="{x - 4.5}" y="{y - 8}" width="9" height="16" rx="2.4" fill="{A}" opacity="0">{animate("opacity", vals, 6.0, kt=[0, .25, .5, .75], calc="discrete")}</rect>')
    for x, lab in ((-70, "A"), (70, "B")):
        base.append(f'<circle cx="{x}" cy="-14" r="12" fill="#0E1519" stroke="#8EA0B4" stroke-width="1.6"/>' + text(x, -9.5, lab, 13, MIST, "sans", 700, anchor="middle"))
        lit.append(f'<circle cx="{x}" cy="-14" r="12" stroke="{B}" stroke-width="2" opacity="0">{animate("r", [12, 19], 2.4, begin=-(x > 0) * 1.2)}{animate("opacity", [.9, 0], 2.4, begin=-(x > 0) * 1.2)}</circle>')
    base.append(_chip(-14, 20, 28, 26))
    for i in range(5):
        x = -66 + i * 33
        base.append(f'<circle cx="{x}" cy="64" r="9.5" fill="#0D1A22" stroke="{GP}" stroke-opacity=".7" stroke-width="3"/>')
        lit.append(f'<circle cx="{x}" cy="64" r="9.5" stroke="{B}" stroke-width="3" opacity="0">{animate("opacity", [0, 1, 0, 0], 2.8, kt=[0, .08, .22, 1], begin=-(2.8 - i * .5))}</circle>')
    return _defs(p), _wrap(p, base, lit)[0]


PLATFORMS = [
    dict(id="arduino", name="Arduino", tag="Microcontroller boards", a="#00D4D8", b="#FFB020", art=art_arduino, sc=.86, ty=124, wsc=.56),
    dict(id="esp32", name="ESP32", tag="Wi-Fi and Bluetooth MCU", a="#FF4D5E", b="#2DE2FF", art=art_esp32, sc=.72, ty=152, wsc=.46),
    dict(id="esp8266", name="ESP8266", tag="Low-cost Wi-Fi MCU", a="#FF8A3D", b="#FFD23D", art=art_esp8266, sc=.88, ty=124, wsc=.58),
    dict(id="raspberry-pi", name="Raspberry Pi", tag="Single-board computer", a="#FF3D7F", b="#3DDC84", art=art_pi, sc=.84, ty=124, wsc=.55),
    dict(id="raspberry-pi-pico", name="Raspberry Pi Pico", tag="RP2040 microcontroller", a="#7CFF6B", b="#FF5FA2", art=art_pico, sc=.84, ty=124, wsc=.56),
    dict(id="stm32", name="STM32", tag="ARM Cortex-M boards", a="#3D8BFF", b="#22E4FF", art=art_stm32, sc=.84, ty=124, wsc=.56),
    dict(id="microbit", name="micro:bit", tag="Learn and prototype", a="#2DF5B0", b="#FF5FA2", art=art_microbit, sc=.9, ty=126, wsc=.6),
]


def _pid(pl):
    return pl["id"].replace("-", "") + "_"


def badge_parts(pl):
    """(defs, body) for a 320x320 badge"""
    p, A, B = _pid(pl), pl["a"], pl["b"]
    rng = random.Random(len(pl["id"]))
    adefs, art = pl["art"](p, A, B)
    dark = grad_color([(0, "#05080F"), (1, A)], .11)
    path = rrect(3, 3, 314, 314, 44)
    nm = pl["name"]
    fs = 32 if len(nm) <= 12 else 25
    d = [adefs, lin(f"{p}g", 0, 0, 320, 0, [(0, A), (1, B)]), lin(f"{p}tg", 70, 0, 250, 0, [(0, A), (1, grad_color([(0, A), (1, "#FFFFFF")], .6))]), rad(f"{p}pl", 160, 90, 260, [(0, dark), (1, "#04070B")]),
         f'<pattern id="{p}dt" width="20" height="20" patternUnits="userSpaceOnUse"><circle cx="10" cy="10" r="1" fill="{A}" fill-opacity=".25"/></pattern>']
    b = [f'<path d="{path}" fill="url(#{p}pl)"/><path d="{path}" fill="url(#{p}dt)"/><path d="{path}" stroke="{A}" stroke-opacity=".45" stroke-width="2"/>',
         comet_border(path, A, 2.4, .12, 7), particles(rng, 10, 320, 320, [A, B, WHITE], dy=(-40, -90), dur=(6, 12), r=(.8, 1.8), op=(.25, .7), y0=.2),
         f'<g transform="translate(160 {pl["ty"]}) scale({pl["sc"]})">{art}</g>',
         text(160, 262, nm, fs, f"url(#{p}tg)", "sans", 800, anchor="middle", ls=1), text(160, 287, pl["tag"], 13.5, MIST, "sans", 400, anchor="middle")]
    for (x, y, sx, sy) in ((18, 18, 1, 1), (302, 18, -1, 1), (18, 302, 1, -1), (302, 302, -1, -1)):
        b.append(f'<path d="M{x},{y + 14 * sy}V{y}H{x + 14 * sx}" stroke="{WHITE}" stroke-opacity=".28" stroke-width="2" stroke-linecap="round"/>')
    return "".join(d), "".join(b)


def build_badge(pl):
    d, b = badge_parts(pl)
    return doc(320, 320, b, d, f'{pl["name"]} animated badge', f'Animated badge for {pl["name"]}: original board artwork with blinking LEDs and signal pulses.')


def build_wide(pl):
    p, A, B = _pid(pl), pl["a"], pl["b"]
    adefs, art = pl["art"](p, A, B)
    path = rrect(10, 10, 180, 180, 32)
    dark = grad_color([(0, "#05080F"), (1, A)], .11)
    d = [adefs, rad(f"{p}pl", 100, 60, 190, [(0, dark), (1, "#04070B")]), lin(f"{p}g", 220, 0, 560, 0, [(0, A), (1, grad_color([(0, A), (1, "#FFFFFF")], .6))]),
         lin(f"{p}r", 220, 0, 880, 0, [(0, A, .9), (1, B, 0)])]
    b = [f'<path d="{path}" fill="url(#{p}pl)" stroke="{A}" stroke-opacity=".45" stroke-width="2"/>', comet_border(path, A, 2.2, .14, 7),
         f'<g transform="translate(100 100) scale({pl["wsc"] * 1.1})">{art}</g>',
         text(220, 100, pl["name"], 54 if len(pl["name"]) <= 12 else 44, f"url(#{p}g)", "sans", 800, ls=.5),
         text(222, 134, pl["tag"], 20, LAV, "sans", 400),
         f'<line x1="222" y1="154" x2="880" y2="154" stroke="url(#{p}r)" stroke-width="2.2" stroke-linecap="round"/>',
         f'<line x1="222" y1="154" x2="880" y2="154" stroke="{WHITE}" stroke-width="2.4" stroke-linecap="round" stroke-dasharray="46 612">{animate("stroke-dashoffset", [0, -658], 3.6)}</line>']
    return doc(900, 200, "".join(b), "".join(d), f'{pl["name"]} animated logo', f'Wide animated logo for {pl["name"]}.')


def build_row():
    d, b = [], []
    for i, pl in enumerate(PLATFORMS):
        dd, bb = badge_parts(pl)
        d.append(dd)
        b.append(f'<g transform="translate({4 + i * 172} 10) scale(.5)">{bb}</g>')
    return doc(1200, 180, "".join(b), "".join(d), "Works with: maker boards", "Animated row of maker-board badges.")


# ------------------------------------------------------------------ section headers
def _h_arduino(c):
    return '<rect x="-13" y="-7" width="26" height="15" rx="2.5"/><path d="M-8,-7V-11M-3,-7V-11M2,-7V-11M7,-7V-11M-8,8V12M-3,8V12M2,8V12M7,8V12"/><rect x="-1" y="-3" width="9" height="7" rx="1.5"/>'


def _h_esp32(c):
    return (f'<path d="M-6,2Q0,-3 6,2"/><path d="M-10,-2Q0,-10 10,-2"/><path d="M-14,-6Q0,-17 14,-6"/><circle cy="9" r="2.2" fill="{c}" stroke="none">{animate("opacity", [1, .3, 1], 1.6)}</circle>')


def _h_esp8266(c):
    return '<rect x="-13" y="-8" width="16" height="16" rx="2.5"/><path d="M7,-5Q11,0 7,5"/><path d="M11,-9Q18,0 11,9"/>'


def _h_pi(c):
    return '<rect x="-13" y="-9" width="26" height="18" rx="2.5"/><path d="M-9,-5H9" stroke-dasharray="1.6 2.4"/><rect x="-4" y="0" width="8" height="6" rx="1.5"/>'


def _h_pico(c):
    return '<rect x="-14" y="-5" width="28" height="10" rx="2.5"/><path d="M-10,-8V-5M-4,-8V-5M2,-8V-5M8,-8V-5M-10,5V8M-4,5V8M2,5V8M8,5V8"/>'


def _h_stm32(c):
    return '<rect x="-6" y="-6" width="12" height="12" rx="1.5"/><path d="M-3,-6V-11M3,-6V-11M-3,6V11M3,6V11M-6,-3H-11M-6,3H-11M6,-3H11M6,3H11"/>'


def _h_microbit(c):
    return "".join(f'<circle cx="{x}" cy="{y}" r="2.4" fill="{c}" stroke="none">{animate("opacity", [.25, 1, .25], 2.4, begin=-(i * .27))}</circle>' for i, (x, y) in enumerate((x, y) for y in (-8, 0, 8) for x in (-8, 0, 8)))


HICON = {"arduino": _h_arduino, "esp32": _h_esp32, "esp8266": _h_esp8266, "raspberry-pi": _h_pi, "raspberry-pi-pico": _h_pico, "stm32": _h_stm32, "microbit": _h_microbit}


def build_header(pl):
    A, B, label = pl["a"], pl["b"], pl["name"]
    W, H = 1200, 84
    tw = len(label) * 21 + 30
    light = grad_color([(0, A), (1, "#FFFFFF")], .6)
    d = [lin("hg", 100, 0, 100 + tw, 0, [(0, A), (1, light)]), lin("hi", 22, 14, 82, 66, [(0, A), (1, B)]),
         lin("hl", 100, 0, 1180, 0, [(0, A, .9), (.5, B, .45), (1, B, 0)]),
         (f'<linearGradient id="hs" gradientUnits="userSpaceOnUse" x1="100" y1="10" x2="300" y2="70" gradientTransform="translate(-300 0)">'
          f'<stop offset="0" stop-color="{WHITE}" stop-opacity="0"/><stop offset=".5" stop-color="{WHITE}" stop-opacity=".95"/><stop offset="1" stop-color="{WHITE}" stop-opacity="0"/>'
          f'<animateTransform attributeName="gradientTransform" type="translate" values="-300 0;-300 0;{tw + 40} 0;{tw + 40} 0" keyTimes="0;.5;.78;1" dur="7s" repeatCount="indefinite"/></linearGradient>'),
         glow_filter("hf", 2.6)]
    hp, _ = hexagon(52, 40, 27)
    b = [f'<circle cx="52" cy="40" r="34" stroke="{A}" stroke-opacity=".6" stroke-width="1.4" stroke-dasharray="3 7">{spin(52, 40, 14)}</circle>',
         f'<path d="{hp}" fill="#06100F" stroke="url(#hi)" stroke-width="2.8" stroke-linejoin="round"/>',
         f'<g transform="translate(52 40)" stroke="{A}" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" fill="none" filter="url(#hf)">{HICON[pl["id"]](A)}</g>',
         text(100, 52, label, 36, "url(#hg)", "sans", 800, ls=.5), text(100, 52, label, 36, "url(#hs)", "sans", 800, ls=.5),
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="url(#hl)" stroke-width="2" stroke-linecap="round"/>',
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="{B}" stroke-opacity=".25" stroke-width="7" stroke-linecap="round" stroke-dasharray="90 990">{animate("stroke-dashoffset", [0, -1080], 4.2)}</line>',
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="{WHITE}" stroke-width="2.2" stroke-linecap="round" stroke-dasharray="46 1034">{animate("stroke-dashoffset", [0, -1080], 4.2)}</line>',
         f'<rect x="1172" y="64" width="8" height="8" rx="1.5" fill="{B}" fill-opacity=".8" transform="rotate(45 1176 68)">{animate("fill-opacity", [.8, .2, .8], 2)}</rect>']
    return doc(W, H, "".join(b), "".join(d), label, f"Animated section header: {label}.")
