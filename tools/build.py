"""Generate the whole T.A.R.M.S. animated asset pack.

usage:  python3 build.py [out_dir]          (default: ./dist)
PNG fallbacks + favicon.ico need Playwright (Chromium) and Pillow; they are skipped if missing.
"""
import os
import sys
import shutil
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import assets_brand as B
import assets_ui as U
import assets_deco as D

USAGE = r'''# T.A.R.M.S. - README asset pack

Every file in `assets/` is a self-contained animated SVG (no scripts, no external fonts, no remote images),
so the animations play inside a GitHub README. Copy the `assets/` folder into your repo
(for example `docs/assets/`) and paste the snippets below. Adjust the path if you use another folder.

## 1. Top of the README

```html
<p align="center">
  <img src="docs/assets/banner.svg" alt="T.A.R.M.S. - Remote Device Management" width="100%">
</p>

<p align="center">
  <img src="docs/assets/typing.svg" alt="Telegram-Powered Android Management Platform" width="760">
</p>

<p align="center">
  <img src="docs/assets/badges.svg" alt="System online, Telegram-powered, Android management, remote control">
</p>

<p align="center">
  <img src="docs/assets/radar.svg" alt="Device radar" width="420">
</p>

<img src="docs/assets/divider.svg" alt="" width="100%">
```

## 2. Section skeleton

```html
<img src="docs/assets/headers/features.svg" alt="Features" width="100%">
<img src="docs/assets/features.svg" alt="Feature cards" width="100%">

<img src="docs/assets/headers/how-it-works.svg" alt="How it works" width="100%">
<img src="docs/assets/architecture.svg" alt="Architecture flow" width="100%">

<img src="docs/assets/headers/commands.svg" alt="Commands" width="100%">
<p align="center"><img src="docs/assets/telegram-chat.svg" alt="Bot demo" width="640"></p>

<img src="docs/assets/headers/installation.svg" alt="Installation" width="100%">
<img src="docs/assets/headers/security.svg" alt="Security" width="100%">
<img src="docs/assets/headers/roadmap.svg" alt="Roadmap" width="100%">
<img src="docs/assets/headers/contributing.svg" alt="Contributing" width="100%">
<img src="docs/assets/headers/license.svg" alt="License" width="100%">

<img src="docs/assets/divider-pulse.svg" alt="" width="100%">
<img src="docs/assets/footer.svg" alt="T.A.R.M.S." width="100%">
```

## 3. File guide

| File | Use |
|---|---|
| `logo.svg` / `logo.png` | Square animated emblem (512 x 512). Profile picture, docs logo. |
| `logo-wordmark.svg` / `.png` | Horizontal lockup: emblem + T.A.R.M.S. + subtitle. |
| `banner.svg` / `banner.png` | Main README hero (1280 x 400). |
| `social-preview.svg` / `.png` | GitHub social preview (1280 x 640). Upload the PNG in Settings > General > Social preview. |
| `favicon.svg`, `favicon.ico`, `favicon-16/32/48.png`, `icon-192.png`, `icon-512.png`, `apple-touch-icon.png` | Site / docs icons. |
| `radar.svg` | Animated radar that pings devices as the beam passes. |
| `architecture.svg` | Operator -> Telegram Bot API -> core -> Android device, and back. |
| `features.svg` | Six animated feature cards. |
| `telegram-chat.svg` | Animated bot conversation demo. |
| `typing.svg` | Typewriter tagline (three lines). |
| `badges.svg` | Animated status chips. |
| `divider.svg`, `divider-pulse.svg`, `footer.svg` | Section divider, heartbeat divider, wave footer. |
| `headers/*.svg` | Section headers: features, how-it-works, commands, installation, security, roadmap, contributing, license. |

## 4. Notes

- Use `width="100%"` on wide assets (banner, headers, dividers, footer); GitHub scales them to the README width.
- Favicon in a docs site: `<link rel="icon" type="image/svg+xml" href="assets/favicon.svg">` plus `<link rel="icon" href="assets/favicon.ico" sizes="any">`.
- Sample copy is placeholder text: feature cards, the chat commands (/devices, /status, /ring) and the radar device names.
  Edit them to match the real bot. Plain text such as `features.svg` can be edited directly in the SVG;
  the title letters, `typing.svg` lines and banner text come from the generator.
- Regenerate after editing the generator: `cd generator && python3 build.py ../out`
  (PNG and .ico export needs Playwright with Chromium and Pillow; without them only the SVGs are written).
'''

SVGS = {
    "logo.svg": B.build_logo, "logo-wordmark.svg": B.build_wordmark, "banner.svg": B.build_banner,
    "favicon.svg": B.build_favicon, "social-preview.svg": B.build_social,
    "radar.svg": U.build_radar, "architecture.svg": U.build_architecture,
    "features.svg": U.build_features, "telegram-chat.svg": U.build_chat,
    "typing.svg": D.build_typing, "badges.svg": D.build_badges,
    "divider.svg": D.build_divider, "divider-pulse.svg": D.build_divider_pulse, "footer.svg": D.build_footer,
}


def build_svgs(root):
    a = os.path.join(root, "assets")
    os.makedirs(os.path.join(a, "headers"), exist_ok=True)
    for name, fn in SVGS.items():
        with open(os.path.join(a, name), "w", encoding="utf-8") as f:
            f.write(fn())
    for slug, label, icon in D.HEADERS:
        with open(os.path.join(a, "headers", f"{slug}.svg"), "w", encoding="utf-8") as f:
            f.write(D.build_header(label, icon))
    return a


def build_pngs(a):
    try:
        from playwright.sync_api import sync_playwright
        from PIL import Image
    except ImportError:
        print("PNG export skipped (Playwright/Pillow missing)")
        return []
    made = []
    jobs = [("logo.svg", "logo.png", 512, 512, 2, 2.0, True, None),
            ("banner.svg", "banner.png", 1280, 400, 2, 8.0, False, "#050914"),
            ("logo-wordmark.svg", "logo-wordmark.png", 780, 250, 2, 8.0, True, None),
            ("social-preview.svg", "social-preview.png", 1280, 640, 1, 8.0, False, "#050914"),
            ("favicon.svg", "_icon512.png", 64, 64, 8, 0.6, True, None)]
    with sync_playwright() as p:
        br = p.chromium.launch()
        for svg, png, w, h, sc, t, transp, bg in jobs:
            pg = br.new_page(viewport={"width": w, "height": h}, device_scale_factor=sc)
            pg.goto("file://" + os.path.abspath(os.path.join(a, svg)))
            if bg:
                pg.evaluate(f"document.documentElement.style.background='{bg}'")
            pg.evaluate(f"() => {{const s=document.documentElement; s.pauseAnimations(); s.setCurrentTime({t});}}")
            pg.wait_for_timeout(80)
            pg.screenshot(path=os.path.join(a, png), omit_background=transp)
            pg.close()
        br.close()
    big = Image.open(os.path.join(a, "_icon512.png")).convert("RGBA")
    for size, name in [(16, "favicon-16.png"), (32, "favicon-32.png"), (48, "favicon-48.png"),
                       (192, "icon-192.png"), (512, "icon-512.png")]:
        big.resize((size, size), Image.LANCZOS).save(os.path.join(a, name), optimize=True)
    ap = Image.new("RGBA", (180, 180), (5, 10, 22, 255))
    ap.alpha_composite(big.resize((180, 180), Image.LANCZOS))
    ap.convert("RGB").save(os.path.join(a, "apple-touch-icon.png"), optimize=True)
    big.resize((256, 256), Image.LANCZOS).save(os.path.join(a, "favicon.ico"), sizes=[(16, 16), (32, 32), (48, 48), (64, 64)])
    os.remove(os.path.join(a, "_icon512.png"))
    for nm in ("logo.png", "banner.png", "logo-wordmark.png", "social-preview.png"):
        im = Image.open(os.path.join(a, nm))
        im.save(os.path.join(a, nm), optimize=True)
    return made


def build_zip(root, zip_path):
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for base, _, files in os.walk(root):
            for fn in sorted(files):
                full = os.path.join(base, fn)
                z.write(full, os.path.join("tarms-assets", os.path.relpath(full, root)))


if __name__ == "__main__":
    out = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else "dist")
    pack = os.path.join(out, "tarms-assets")
    if os.path.isdir(pack):
        shutil.rmtree(pack)
    os.makedirs(pack)
    a = build_svgs(pack)
    with open(os.path.join(pack, "README-usage.md"), "w", encoding="utf-8") as f:
        f.write(USAGE)
    build_pngs(a)
    gen = os.path.join(pack, "generator")
    os.makedirs(gen)
    for fn in ("common.py", "letters.py", "emblem.py", "assets_brand.py", "assets_ui.py", "assets_deco.py", "build.py"):
        shutil.copy(os.path.join(HERE, fn), os.path.join(gen, fn))
    build_zip(pack, os.path.join(out, "tarms-assets.zip"))
    print("done ->", out)
