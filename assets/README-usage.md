# Orbit-Drive assets: ব্যবহারের নিয়ম

`assets/` ফোল্ডারটা রেপোর রুটে রাখুন (`Orbit-Drive/assets/...`), তারপর নিচের snippet গুলো `README.md` এ বসান।
সব path relative, তাই GitHub এ সরাসরি দেখাবে। ব্রাউজারে `assets/preview.html` খুললে সবকিছু animation সহ একসাথে দেখা যাবে।

## Animation কোথায় চলে, কোথায় চলে না

- **চলে:** GitHub README (ব্রাউজার আর GitHub মোবাইল অ্যাপ), যেকোনো ব্রাউজার, VS Code preview। `<img src="...svg">` এর ভেতরেও চলে।
- **চলে না:** ফোনের গ্যালারি, WhatsApp বা Telegram এর ছবির preview, কিছু ফাইল ভিউয়ার। ওগুলো SVG animation চালাতে পারে না, শুধু শেষ ছবিটা দেখায়।
- সেসব জায়গার জন্য `previews/banner.webp`, `previews/agent-demo.webp`, `previews/features.webp` আছে। এগুলো সত্যিকারের চলমান ছবি।
- প্রতিটা SVG এর "বিশ্রাম অবস্থা" হলো পুরো সাজানো ছবি, তাই animation না চললেও খালি বা ভাঙা দেখায় না।

## ১. শুরু: banner, badges, agent log

```html
<p align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="assets/banner.png">
    <img src="assets/banner.svg" alt="Orbit-Drive: autonomous AI computer-use agent for Android" width="100%">
  </picture>
</p>

<p align="center"><img src="assets/badges.svg" alt="Android 8.0+, Kotlin, Jetpack Compose, version 4.6.3, Non-Commercial license"></p>
<p align="center"><img src="assets/typing.svg" alt="Agent log: observe, plan, act, verify"></p>

<img src="assets/divider-pulse.svg" width="100%" alt="">
```

যাদের ডিভাইসে "motion কমান" চালু, তারা `<picture>` এর কারণে স্বয়ংক্রিয়ভাবে স্থির `banner.png` দেখবে।

## ২. Section header + visual

```html
<img src="assets/headers/features.svg" width="100%" alt="Features">
<p align="center"><img src="assets/features.svg" width="100%" alt="Orbit-Drive features"></p>
<p align="center"><img src="assets/orbit-map.svg" width="100%" alt="Systems orbiting the agent core"></p>

<img src="assets/divider.svg" width="100%" alt="">

<img src="assets/headers/how-it-works.svg" width="100%" alt="How it works">
<p align="center"><img src="assets/agent-demo.svg" width="100%" alt="An agent turns on Bluetooth step by step"></p>
<p align="center"><img src="assets/architecture.svg" width="100%" alt="Architecture"></p>

<img src="assets/headers/commands.svg" width="100%" alt="Commands">
<img src="assets/headers/installation.svg" width="100%" alt="Installation">
<img src="assets/headers/security.svg" width="100%" alt="Security">
<img src="assets/headers/roadmap.svg" width="100%" alt="Roadmap">
<img src="assets/headers/contributing.svg" width="100%" alt="Contributing">
<img src="assets/headers/license.svg" width="100%" alt="License">
```

## ৩. শেষে footer

```html
<img src="assets/divider.svg" width="100%" alt="">
<img src="assets/footer.svg" width="100%" alt="Orbit-Drive footer">
```

## ৪. GitHub social preview

Repo → **Settings → General → Social preview → Edit → Upload an image** → `assets/social-preview.png` (1280×640, 1 MB এর কম)।
এটা স্থির PNG হতে হবে, GitHub social preview animate করে না।

## ৫. Favicon ও app icon

```html
<link rel="icon" href="assets/favicon.svg" type="image/svg+xml">
<link rel="icon" href="assets/favicon.ico" sizes="any">
<link rel="apple-touch-icon" href="assets/apple-touch-icon.png">
```

`icon-192.png` আর `icon-512.png` web app manifest এর জন্য। `app-icon.svg` তাদের vector উৎস।

## ৬. লেখা বদলাতে চাইলে

```bash
python assets/generator/build_assets.py --version 4.6.4
python assets/generator/build_assets.py --left ORBIT --right DRIVE --tagline "Your new tagline"
python assets/generator/build_assets.py --png      # PNG আর ICO ও নতুন করে (নিচের নোট দেখুন)
```

SVG বানাতে কোনো প্যাকেজ লাগে না। PNG ধাপের জন্য: `pip install playwright pillow` আর `playwright install chromium`।
নাম, tagline, version `generator/hero.py` এর `CFG` এ আছে। Header এর লেখা `generator/parts.py` এর `HEADERS` এ, feature এর লেখা `generator/readme.py` এর `FEATS` এ।
