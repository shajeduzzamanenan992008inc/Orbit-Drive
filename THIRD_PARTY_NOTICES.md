# Third-Party Notices & License Inventory

This document inventories the repository's primary license, third-party dependencies, bundled assets, native libraries, and open legal/licensing questions requiring maintainer review before public distribution.

> **Disclaimer:** This inventory is an engineering compliance audit, **not legal advice**. No repository license has been altered. Where ownership or license compatibility is uncertain, the question is documented explicitly for maintainer/legal review.

---

## 1. Repository Primary License

- **File:** `LICENSE`
- **Title:** Orbit-Drive Attribution–Non-Commercial–ShareAlike License, Version 1.0
- **Type:** Custom proprietary **Non-Commercial** license (**not** an OSI-approved Open Source license)
- **Licensor / Copyright:** Copyright © 2026 Shajeduzzaman Enan
- **Key terms:**
  - Personal, hobby, educational, and non-commercial research use, copying, modification, building, testing, forking, and redistribution are permitted with attribution and Share-Alike.
  - **Commercial use** (selling, paid apps/downloads, monetized products/ads/subscriptions, paid hosted services/SaaS/MCP/API, commercial business operations) is **prohibited** without a separate prior written commercial license.
  - **AI/ML training & dataset restrictions** apply to Licensor-owned materials, subject to GitHub Terms of Service and applicable law.
  - **Third-party materials** (Section 9) explicitly remain governed by their own licenses and are **not** relicensed by `LICENSE`.
  - **Governing law:** Laws of Bangladesh (including the Copyright Act, 2023), subject to mandatory exceptions.

### Open Legal / Licensing Questions (Action Required by Maintainer)

1. **`linux/stage/` (`pyproject.toml` & desktop modules) License & Author Conflict:**
   - **Classification:** **C — Separately attributed optional desktop component** (invoked by `Start-OrbitDrive-Linux.sh` and `linux/build_linux.py`; **never** bundled into the Android APK).
   - `linux/stage/pyproject.toml` declares `authors = [{ name = "Vikash Kumar", email = "support@codeninjavik.in" }]`, classifier `"License :: OSI Approved :: MIT License"`, `"Backend API" = "https://api.codeninjavik.in"`, and `"Support" = "https://t.me/codeninjavik1"`.
   - `linux/stage/requirements.txt` starts with `# TITAN Project Dependencies` and lists GPL/AGPL desktop packages (`PyQt5`, `PyQtWebEngine`, `PyMuPDF`).
   - `linux/stage/orbit_drive_pages.py` references `NOVA_Assistant`, `Vikash "Codeninjavik"`, `Krishna "Nextdeveloper"`, and `codeninjavik` social links.
   - Root `LICENSE` declares the custom non-commercial Orbit-Drive license © 2026 Shajeduzzaman Enan.
   - **Maintainer decision required:** Confirm provenance/license rights for `linux/stage/`, preserve any upstream MIT copyright/license notice if derived from MIT-licensed code, and clarify whether `linux/` is distributed separately from `app/`. No upstream attribution has been removed and root `LICENSE` has **not** been modified.
2. **Non-Commercial Restriction vs. Google Play Distribution:**
   - Root `LICENSE` restricts commercial use (including monetization via ads, subscriptions, or paid access). Publishing a free, non-monetized build is separate from monetized distribution; if any monetization is planned, the Licensor controls commercial rights and should clarify terms explicitly (and confirm no third-party contributor code lacks a commercial grant).
3. **Share-Alike vs. Custom Proprietary License:**
   - Confirm all third-party libraries (Apache-2.0, MIT, BSD, Google Play Services Terms, SIL OFL 1.1) are clearly kept separate as third-party components under Section 9 of `LICENSE`. Note that SIL OFL 1.1 forbids bundling fonts under a *different* license (fonts themselves remain SIL OFL 1.1, not Orbit-Drive Non-Commercial).
4. **Custom Visual & Media Assets Provenance (`NEEDS RIGHTS CONFIRMATION`):**
   - Bundled assets listed in Section 5 below have no bundled attribution/license text files. Repository cannot be claimed fully license-cleared until the maintainer confirms ownership or redistribution rights for every flagged file.

---

## 2. Android Runtime Dependencies (`app/build.gradle.kts`)

| Dependency | Version | Typical Upstream License | Notes |
| --- | --- | --- | --- |
| `androidx.compose:compose-bom` (`ui`, `ui-graphics`, `ui-tooling-preview`, `material3`, `material-icons-extended`) | `2025.01.01` | Apache-2.0 | Jetpack Compose UI & Material icons |
| `androidx.core:core-ktx` | `1.15.0` | Apache-2.0 | AndroidX Core Kotlin extensions |
| `androidx.lifecycle:lifecycle-runtime-ktx` / `lifecycle-runtime-compose` | `2.8.7` | Apache-2.0 | AndroidX Lifecycle |
| `androidx.activity:activity-compose` | `1.10.0` | Apache-2.0 | AndroidX Activity Compose |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | `1.10.2` | Apache-2.0 | Kotlin Coroutines |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | `1.7.3` | Apache-2.0 | JSON serialization |
| `com.google.ai.edge.litertlm:litertlm-android` | `0.19.0` | Apache-2.0 (verify AAR notices) | Ships `liblitertlm_jni.so` for `arm64-v8a` and `x86_64` only (no 32-bit binaries). Any separately downloaded model weights (e.g., Gemma / Qwen) carry their **own** model licenses (e.g., Gemma Terms of Use / Apache-2.0) |
| `com.google.android.gms:play-services-mlkit-subject-segmentation` | `16.0.0-beta1` | Google Play Services Terms / ML Kit Terms (proprietary binary SDK) | Not open source; subject to Google APIs Terms of Service |
| `com.google.android.gms:play-services-mlkit-text-recognition` | `19.0.2` | Google Play Services Terms / ML Kit Terms (proprietary binary SDK) | Latin OCR |
| `com.google.android.gms:play-services-mlkit-text-recognition-devanagari` | `16.0.2` | Google Play Services Terms / ML Kit Terms (proprietary binary SDK) | Devanagari OCR |

## 3. Android Test & Build-Only Dependencies

| Dependency | Version | Typical Upstream License | Scope |
| --- | --- | --- | --- |
| `junit:junit` | `4.13.2` | EPL-1.0 | `testImplementation` |
| `org.robolectric:robolectric` | `4.18.1` | MIT | `testImplementation` |
| `androidx.test:core` | `1.6.1` | Apache-2.0 | `testImplementation` |
| `com.google.guava:guava` | `33.8.0-jre` | Apache-2.0 | Test / buildscript pin |
| `org.bouncycastle:bcprov-jdk18on` / `bcpkix-jdk18on` / `bcutil-jdk18on` | `1.87` | Bouncy Castle License (MIT-style) | Test / buildscript pin |
| `io.netty:netty-*` | `4.1.137.Final` | Apache-2.0 | Buildscript / resolution force |
| `com.google.protobuf:protobuf-*` | `3.25.5` | BSD-3-Clause | Buildscript / resolution force |
| `commons-io:commons-io` | `2.22.0` | Apache-2.0 | Buildscript / resolution force |
| `org.apache.commons:commons-compress` | `1.28.0` | Apache-2.0 | Buildscript pin |
| `org.bitbucket.b_c:jose4j` | `0.9.7` | Apache-2.0 | Buildscript pin |
| `org.jdom:jdom2` | `2.0.6.1` | JDOM License (Apache-like) | Buildscript pin |
| `androidx.compose.ui:ui-tooling` | BOM `2025.01.01` | Apache-2.0 | `debugImplementation` |

*Note: Licenses listed above reflect standard upstream project licensing; verify exact license texts inside each resolved Maven artifact's POM/META-INF when publishing a final binary distribution.*

---

## 4. Bundled Fonts & License Files

### Web Fonts (`app/src/main/assets/`)

| Asset | License File Present in Repo | License | Copyright Holder |
| --- | --- | --- | --- |
| `manrope.woff2` | `app/src/main/assets/manrope-license.txt` | SIL Open Font License 1.1 | The Manrope Project Authors (2018) |
| `space.woff2` | `app/src/main/assets/spacegrotesk-license.txt` | SIL Open Font License 1.1 | The Space Grotesk Project Authors (2020) |
| `tomorrow.woff2` | `app/src/main/assets/tomorrow-license.txt` | SIL Open Font License 1.1 | The Tomorrow Project Authors (2019) |

### Compose Font Resources (`app/src/main/res/font/`)

Metadata below was inspected directly from each `.ttf` file's OpenType `name` table.

| Asset | Embedded Copyright / Author Notice | License / Status |
| --- | --- | --- |
| `manrope_bold.ttf`, `manrope_semibold.ttf` | `Copyright 2019 The Manrope Project Authors (https://github.com/googlefonts/manrope)` | SIL OFL 1.1 (`openfontlicense.org`); note `assets/manrope-license.txt` carries 2018 text — verify matching OFL text included |
| `montserrat_bold.ttf` | `Copyright 2011 The Montserrat Project Authors (https://github.com/JulietaUla/Montserrat)` | SIL OFL 1.1 (`openfontlicense.org`); **add full OFL text file** before distribution |
| `noto_sans_devanagari_bold.ttf` | `Copyright 2022 The Noto Project Authors (https://github.com/notofonts/devanagari)` | SIL OFL 1.1 (`openfontlicense.org`); **add full OFL text file** before distribution |
| `noto_sans_devanagari_vf.ttf` | `Copyright 2015 Google Inc. All Rights Reserved.` (Monotype Imaging Inc. / Jelle Bosma) | SIL OFL 1.1 (`scripts.sil.org/OFL`) embedded in font |
| `noto_serif_regular.ttf` | `Copyright 2012 Google Inc. All Rights Reserved.` (Monotype Imaging Inc. / Jelle Bosma) | SIL OFL 1.1 (`scripts.sil.org/OFL`) embedded in font |
| `playfair_display_bold.ttf` | `Copyright 2017 The Playfair Display Project Authors (https://github.com/clauseggers/Playfair-Display), with Reserved Font Name "Playfair Display".` | SIL OFL 1.1 (`scripts.sil.org/OFL`); **add full OFL text file** before distribution |
| `space_mono_bold.ttf` | `Copyright 2016 The Space Mono Project Authors (https://github.com/googlefonts/spacemono)` (Colophon Foundry + Benjamin Critton) | SIL OFL 1.1 (`openfontlicense.org`) embedded in font |

---

## 5. Bundled Visual & Audio-Visual Assets

| Path | Count / Details | Provenance / License Status | Maintainer Decision Needed |
| --- | --- | --- | --- |
| `app/src/main/assets/{aero,aura,lumi,nova,pulse,winged_visor}/*.webp` | 60 WebP persona frames | **NEEDS RIGHTS CONFIRMATION** | Confirm original authorship, AI-generation terms, or commercial redistribution license |
| `app/src/main/res/drawable-nodpi/jarvis_bot_body.png`, `jarvis_lumi_body.png`, `jarvis_nova_body.png`, `jarvis_pulse_body.png` | 4 PNG body sprites | **NEEDS RIGHTS CONFIRMATION** | Confirm original authorship / redistribution license |
| `app/src/main/res/drawable-nodpi/creator_whatsapp.jpg`, `creator_youtube.jpg` | 2 JPEG thumbnails | **NEEDS RIGHTS CONFIRMATION** | Confirm photo/artwork copyright and trademark usage (WhatsApp / YouTube references) |
| `app/src/main/res/raw/orbitdrive_intro.mp4` | 1 intro video (`3,145,776` bytes) | **NEEDS RIGHTS CONFIRMATION** | Confirm video and audio track ownership / redistribution license |

---

## 6. Python Companion & Optional Desktop Dependencies

- **Android bridge test deps (`requirements-dev.txt`):**
  - `pytest==9.2.0` (MIT License)
  - Note: `Pillow` is intentionally **not** pinned in `requirements-dev.txt` due to `GHSA-rr9w-vmjp-9cg9` (`Pillow <= 13.0.0`).
- **Optional Linux desktop app (`linux/stage/requirements.txt`):**
  - Includes packages with **copyleft / dual licenses** if redistributed in binary form (notably `PyQt5` / `PyQtWebEngine` — GPL v3 / commercial Riverbank license; `PyMuPDF` — AGPL v3 / commercial Artifex license). Those are **not** bundled into the Android APK. If distributing packaged Linux binaries, review GPL/AGPL compliance separately.
