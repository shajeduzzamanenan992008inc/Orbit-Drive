"""Generate the NEX-ORA SMS Reader animated asset pack.

usage:  python build_assets.py [out_dir]      (default: ./dist)
  out_dir/assets/        animated SVGs (+ PNG fallbacks and favicon.ico)
  out_dir/android/       launcher icon set (res/ folders, Play Store icon, adaptive layers)

The SVGs need only the Python standard library (tested with Python 3.12).
PNG/ICO/Android export additionally needs Playwright (with Chromium) and Pillow; it is skipped if they are missing.
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import sbrand as B
import svisual as V
import sdeco as D
import sandroid as A

SVGS = {
    "logo.svg": B.build_logo, "logo-wordmark.svg": B.build_wordmark, "banner.svg": B.build_banner,
    "favicon.svg": B.build_favicon, "social-preview.svg": B.build_social,
    "sms-stream.svg": V.build_stream, "app-preview.svg": V.build_app_preview,
    "architecture.svg": V.build_architecture, "features.svg": V.build_features,
    "typing.svg": D.build_typing, "badges.svg": D.build_badges, "divider.svg": D.build_divider,
    "divider-pulse.svg": D.build_divider_pulse, "footer.svg": D.build_footer,
}

LAUNCHER = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
LAYER = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
ADAPTIVE = ('<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@mipmap/ic_launcher_background"/>\n    <foreground android:drawable="@mipmap/ic_launcher_foreground"/>\n{mono}</adaptive-icon>\n')


def build_svgs(a):
    os.makedirs(os.path.join(a, "headers"), exist_ok=True)
    for name, fn in SVGS.items():
        with open(os.path.join(a, name), "w", encoding="utf-8") as f:
            f.write(fn())
    for slug, label, icon in D.HEADERS:
        with open(os.path.join(a, "headers", f"{slug}.svg"), "w", encoding="utf-8") as f:
            f.write(D.build_header(label, icon))


def _shot(br, svg, png, w, h, sc, t, transp, bg=None):
    pg = br.new_page(viewport={"width": w, "height": h}, device_scale_factor=sc)
    pg.goto("file://" + os.path.abspath(svg))
    if bg:
        pg.evaluate(f"document.documentElement.style.background='{bg}'")
    pg.evaluate(f"() => {{const s=document.documentElement; s.pauseAnimations(); s.setCurrentTime({t});}}")
    pg.wait_for_timeout(80)
    pg.screenshot(path=png, omit_background=transp)
    pg.close()


def _mask(size, kind):
    from PIL import Image, ImageDraw
    k = 4
    m = Image.new("L", (size * k, size * k), 0)
    dr = ImageDraw.Draw(m)
    if kind == "circle":
        dr.ellipse((0, 0, size * k - 1, size * k - 1), fill=255)
    else:
        dr.rounded_rectangle((0, 0, size * k - 1, size * k - 1), int(size * k * 0.22), fill=255)
    return m.resize((size, size), Image.LANCZOS)


def build_pngs_and_android(a, android):
    try:
        from playwright.sync_api import sync_playwright
        from PIL import Image
    except ImportError:
        print("PNG/ICO/Android export skipped (Playwright and Pillow are not installed)")
        return
    tmp = os.path.join(android, "source")
    os.makedirs(tmp, exist_ok=True)
    for kind in ("foreground", "background", "monochrome"):
        with open(os.path.join(tmp, f"icon-{kind}.svg"), "w", encoding="utf-8") as f:
            f.write(A.layer_svg(kind))
    with sync_playwright() as p:
        br = p.chromium.launch()
        for svg, png, w, h, sc, t, tr, bg in [("logo.svg", "logo.png", 512, 512, 2, 3.4, True, None), ("banner.svg", "banner.png", 1280, 400, 2, 8.0, False, "#030B0E"),
                                              ("logo-wordmark.svg", "logo-wordmark.png", 820, 250, 2, 8.0, True, None), ("social-preview.svg", "social-preview.png", 1280, 640, 1, 8.0, False, "#030B0E"),
                                              ("favicon.svg", "_icon512.png", 64, 64, 8, 0.6, True, None)]:
            _shot(br, os.path.join(a, svg), os.path.join(a, png), w, h, sc, t, tr, bg)
        for kind, tr in (("foreground", True), ("background", False), ("monochrome", True)):
            _shot(br, os.path.join(tmp, f"icon-{kind}.svg"), os.path.join(tmp, f"{kind}.png"), 432, 432, 1, 0, tr)
        br.close()
    big = Image.open(os.path.join(a, "_icon512.png")).convert("RGBA")
    for size, name in [(16, "favicon-16.png"), (32, "favicon-32.png"), (48, "favicon-48.png"), (192, "icon-192.png"), (512, "icon-512.png")]:
        big.resize((size, size), Image.LANCZOS).save(os.path.join(a, name), optimize=True)
    ap = Image.new("RGBA", (180, 180), (3, 10, 13, 255))
    ap.alpha_composite(big.resize((180, 180), Image.LANCZOS))
    ap.convert("RGB").save(os.path.join(a, "apple-touch-icon.png"), optimize=True)
    big.resize((256, 256), Image.LANCZOS).save(os.path.join(a, "favicon.ico"), sizes=[(16, 16), (32, 32), (48, 48), (64, 64)])
    os.remove(os.path.join(a, "_icon512.png"))
    for nm in ("logo.png", "banner.png", "logo-wordmark.png", "social-preview.png"):
        Image.open(os.path.join(a, nm)).save(os.path.join(a, nm), optimize=True)
    # ---- Android launcher set
    fg = Image.open(os.path.join(tmp, "foreground.png")).convert("RGBA")
    bg = Image.open(os.path.join(tmp, "background.png")).convert("RGBA")
    mo = Image.open(os.path.join(tmp, "monochrome.png")).convert("RGBA")
    comp = Image.alpha_composite(bg, fg).crop((72, 72, 360, 360))      # the 72dp window a launcher shows
    res = os.path.join(android, "res")
    opt = os.path.join(android, "optional-themed-icon", "res")
    for dens in LAUNCHER:
        d1 = os.path.join(res, f"mipmap-{dens}")
        d2 = os.path.join(opt, f"mipmap-{dens}")
        os.makedirs(d1, exist_ok=True)
        os.makedirs(d2, exist_ok=True)
        s = LAUNCHER[dens]
        base = comp.resize((s, s), Image.LANCZOS)
        for nm, kind in (("ic_launcher.png", "round-square"), ("ic_launcher_round.png", "circle")):
            im = base.copy()
            im.putalpha(_mask(s, kind))
            im.save(os.path.join(d1, nm), optimize=True)
        L = LAYER[dens]
        fg.resize((L, L), Image.LANCZOS).save(os.path.join(d1, "ic_launcher_foreground.png"), optimize=True)
        bg.convert("RGB").resize((L, L), Image.LANCZOS).save(os.path.join(d1, "ic_launcher_background.png"), optimize=True)
        mo.resize((L, L), Image.LANCZOS).save(os.path.join(d2, "ic_launcher_monochrome.png"), optimize=True)
    for sub, mono, root in (("mipmap-anydpi-v26", "", res), ("mipmap-anydpi-v33", '    <monochrome android:drawable="@mipmap/ic_launcher_monochrome"/>\n', opt)):
        os.makedirs(os.path.join(root, sub), exist_ok=True)
        for nm in ("ic_launcher.xml", "ic_launcher_round.xml"):
            with open(os.path.join(root, sub, nm), "w", encoding="utf-8") as f:
                f.write(ADAPTIVE.format(mono=mono))
    comp.resize((512, 512), Image.LANCZOS).save(os.path.join(android, "ic_launcher-playstore.png"), optimize=True)
    for nm in ("foreground.png", "background.png", "monochrome.png"):
        os.remove(os.path.join(tmp, nm))


if __name__ == "__main__":
    out = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else "dist")
    a, android = os.path.join(out, "assets"), os.path.join(out, "android")
    build_svgs(a)
    build_pngs_and_android(a, android)
    print("done ->", out)
