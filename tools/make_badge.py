#!/usr/bin/env python3
"""Wrap YOUR OWN logo image (PNG, JPG, SVG or WebP) in an animated neon badge.

    python make_badge.py logo.png "Arduino" --tagline "Microcontroller boards" \
        --accent "#00D4D8" --accent2 "#FFB020" -o arduino-badge.svg

The logo is embedded as a data URI, so the result is one self-contained SVG that animates inside a README.
Standard library only. Use only logos you are allowed to use: official brand logos belong to their owners,
so check the owner's brand guidelines first.
"""
import argparse
import base64
import mimetypes
import random
from html import escape


def _rgb(h):
    h = h.lstrip("#")
    return [int(h[i:i + 2], 16) for i in (0, 2, 4)]


def _mix(a, b, t):
    ca, cb = _rgb(a), _rgb(b)
    return "#%02X%02X%02X" % tuple(int(round(ca[i] + (cb[i] - ca[i]) * t)) for i in range(3))


def _anim(attr, values, dur, begin=0, kt=None):
    s = f'<animate attributeName="{attr}" values="{values}" dur="{dur}s" repeatCount="indefinite"'
    if begin:
        s += f' begin="{begin}s"'
    if kt:
        s += f' keyTimes="{kt}"'
    return s + "/>"


def _rrect(x, y, w, h, r):
    return (f"M{x + r},{y}H{x + w - r}A{r},{r} 0 0 1 {x + w},{y + r}V{y + h - r}A{r},{r} 0 0 1 {x + w - r},{y + h}"
            f"H{x + r}A{r},{r} 0 0 1 {x},{y + h - r}V{y + r}A{r},{r} 0 0 1 {x + r},{y}Z")


def build(logo, name, tagline, a, b, tile):
    mime = mimetypes.guess_type(logo)[0] or "image/png"
    if logo.lower().endswith(".svg"):
        mime = "image/svg+xml"
    data = base64.b64encode(open(logo, "rb").read()).decode()
    uri = f"data:{mime};base64,{data}"
    rng = random.Random(len(name))
    dark = _mix("#05080F", a, .11)
    light = _mix(a, "#FFFFFF", .6)
    fs = 32 if len(name) <= 12 else 25
    path = _rrect(3, 3, 314, 314, 44)
    tilebg = {"light": '<rect x="52" y="44" width="216" height="172" rx="26" fill="#F4F7FB" fill-opacity=".96"/>',
              "dark": '<rect x="52" y="44" width="216" height="172" rx="26" fill="#0B1220" fill-opacity=".9"/>', "none": ""}[tile]
    parts = "".join(
        f'<circle cx="{rng.uniform(20, 300):.1f}" cy="{rng.uniform(60, 300):.1f}" r="{rng.uniform(.8, 1.8):.1f}" fill="{rng.choice([a, b, "#FFFFFF"])}" opacity="0">'
        f'<animateTransform attributeName="transform" type="translate" values="0 0;{rng.uniform(-12, 12):.0f} {-rng.uniform(40, 90):.0f}" dur="{rng.uniform(6, 12):.1f}s" begin="-{rng.uniform(0, 6):.1f}s" repeatCount="indefinite"/>'
        f'{_anim("opacity", "0;.7;.7;0", round(rng.uniform(6, 12), 1), begin=-round(rng.uniform(0, 6), 1), kt="0;.2;.7;1")}</circle>' for _ in range(10))
    return f'''<svg xmlns="http://www.w3.org/2000/svg" xmlns:xlink="http://www.w3.org/1999/xlink" width="320" height="320" viewBox="0 0 320 320" fill="none" role="img" aria-label="{escape(name)} animated badge">
<title>{escape(name)} animated badge</title>
<defs><style>.s{{font-family:'Segoe UI','Helvetica Neue',Roboto,'Noto Sans',Arial,sans-serif}}</style>
<radialGradient id="pl" gradientUnits="userSpaceOnUse" cx="160" cy="90" r="260"><stop offset="0" stop-color="{dark}"/><stop offset="1" stop-color="#04070B"/></radialGradient>
<linearGradient id="tg" gradientUnits="userSpaceOnUse" x1="70" y1="0" x2="250" y2="0"><stop offset="0" stop-color="{a}"/><stop offset="1" stop-color="{light}"/></linearGradient>
<linearGradient id="sh" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="60" y2="30" gradientTransform="translate(-80 0)"><stop offset="0" stop-color="#fff" stop-opacity="0"/><stop offset=".5" stop-color="#fff" stop-opacity=".55"/><stop offset="1" stop-color="#fff" stop-opacity="0"/>
<animateTransform attributeName="gradientTransform" type="translate" values="-80 0;-80 0;300 0;300 0" keyTimes="0;.4;.7;1" dur="5s" repeatCount="indefinite"/></linearGradient>
<clipPath id="lt"><rect x="52" y="44" width="216" height="172" rx="26"/></clipPath>
<pattern id="dt" width="20" height="20" patternUnits="userSpaceOnUse"><circle cx="10" cy="10" r="1" fill="{a}" fill-opacity=".25"/></pattern></defs>
<path d="{path}" fill="url(#pl)"/><path d="{path}" fill="url(#dt)"/><path d="{path}" stroke="{a}" stroke-opacity=".45" stroke-width="2"/>
<path d="{path}" stroke="{a}" stroke-width="7.7" stroke-opacity=".16" stroke-linecap="round" pathLength="1" stroke-dasharray=".12 .88">{_anim("stroke-dashoffset", "0;-1", 7)}</path>
<path d="{path}" stroke="{a}" stroke-width="2.4" stroke-linecap="round" pathLength="1" stroke-dasharray=".12 .88">{_anim("stroke-dashoffset", "0;-1", 7)}</path>
{parts}
<circle cx="160" cy="130" r="118" stroke="{a}" stroke-opacity=".35" stroke-width="1.4" stroke-dasharray="3 8"><animateTransform attributeName="transform" type="rotate" from="0 160 130" to="360 160 130" dur="30s" repeatCount="indefinite"/></circle>
<circle cx="160" cy="130" r="104" stroke="{b}" stroke-width="2" opacity="0">{_anim("r", "104;128", 2.6)}{_anim("opacity", ".5;0", 2.6)}</circle>
{tilebg}
<image x="64" y="54" width="192" height="152" preserveAspectRatio="xMidYMid meet" href="{uri}" xlink:href="{uri}"/>
<g clip-path="url(#lt)"><rect x="52" y="44" width="216" height="172" fill="url(#sh)"/></g>
<text x="160" y="262" class="s" font-size="{fs}" font-weight="800" fill="url(#tg)" text-anchor="middle" letter-spacing="1">{escape(name)}</text>
<text x="160" y="287" class="s" font-size="13.5" fill="#8CA3C0" text-anchor="middle">{escape(tagline)}</text>
<path d="M18,32V18H32M302,32V18H288M18,288V302H32M302,288V302H288" stroke="#fff" stroke-opacity=".28" stroke-width="2" stroke-linecap="round"/>
</svg>
'''


def main():
    ap = argparse.ArgumentParser(description="Wrap your own logo in an animated neon badge.")
    ap.add_argument("logo", help="path to your logo (png, jpg, svg, webp)")
    ap.add_argument("name", help="text shown under the logo")
    ap.add_argument("--tagline", default="", help="small line under the name")
    ap.add_argument("--accent", default="#22D3EE", help="main neon colour (hex)")
    ap.add_argument("--accent2", default="#FFC247", help="second neon colour (hex)")
    ap.add_argument("--tile", choices=("light", "dark", "none"), default="light", help="background tile behind the logo")
    ap.add_argument("-o", "--out", default="badge.svg")
    a = ap.parse_args()
    with open(a.out, "w", encoding="utf-8") as f:
        f.write(build(a.logo, a.name, a.tagline, a.accent, a.accent2, a.tile))
    print("wrote", a.out)


if __name__ == "__main__":
    main()
