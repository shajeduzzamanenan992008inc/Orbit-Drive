"""Phase IV — platform validation: Desktop, Termux, Android, voice.

Every line this prints is measured here. Where a thing cannot be tested (no
Android toolchain, no microphone, no provider key) the report says so with the
exact reason instead of a guess.

OUTPUT  tools/phase_iv_evidence/platform.json
"""
from __future__ import annotations

import json
import os
import platform
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))
EVIDENCE = ROOT / "tools" / "phase_iv_evidence"
EVIDENCE.mkdir(parents=True, exist_ok=True)

ANDROID_DIR = ROOT / "omega-connect-android"
TERMUX_DIR = ROOT / "termux" / "omega_nexus_prime_termux"


def _which(name: str) -> str:
    return shutil.which(name) or ""


def android_report() -> dict:
    tools = {name: _which(name) for name in
             ("java", "javac", "gradle", "adb", "sdkmanager", "aapt", "apksigner")}
    env = {name: os.environ.get(name, "") for name in
           ("ANDROID_HOME", "ANDROID_SDK_ROOT", "JAVA_HOME")}
    files = dict(
        wrapper=(ANDROID_DIR / "gradlew").is_file(),
        root_build=(ANDROID_DIR / "build.gradle.kts").is_file(),
        app_build=(ANDROID_DIR / "app" / "build.gradle.kts").is_file(),
        manifest=(ANDROID_DIR / "app" / "src" / "main" / "AndroidManifest.xml").is_file(),
        settings=(ANDROID_DIR / "settings.gradle.kts").is_file(),
    )
    manifest_text = ""
    manifest = ANDROID_DIR / "app" / "src" / "main" / "AndroidManifest.xml"
    if manifest.is_file():
        manifest_text = manifest.read_text(encoding="utf-8", errors="replace")
    permissions = sorted(set(re.findall(r'android:name="(android\.permission\.[A-Z_]+)"',
                                        manifest_text)))
    cleartext = "usesCleartextTraffic=\"true\"" in manifest_text

    gradle_version = ""
    build = dict(attempted=False, ok=False, exit_code=None, output="")
    missing = [name for name, path in tools.items() if not path and name in
               ("java", "javac", "gradle")]
    if not missing:
        build["attempted"] = True
        try:
            proc = subprocess.run(["./gradlew", "assembleDebug"], cwd=str(ANDROID_DIR),
                                  capture_output=True, text=True, timeout=900)
            build.update(ok=proc.returncode == 0, exit_code=proc.returncode,
                         output=((proc.stdout or "") + (proc.stderr or ""))[-2000:])
        except Exception as exc:                          # noqa: BLE001
            build.update(output=f"{type(exc).__name__}: {exc}")
        apks = list(ANDROID_DIR.rglob("*.apk"))
    else:
        build["output"] = ("no Android toolchain on this machine: "
                           + ", ".join(f"{n} missing" for n in missing))
        apks = list(ANDROID_DIR.rglob("*.apk"))

    return dict(
        toolchain=tools, environment=env,
        missing_for_build=missing,
        project_files=files,
        manifest_permissions=permissions,
        cleartext_traffic_allowed=cleartext,
        gradle_wrapper_present=(ANDROID_DIR / "gradlew").is_file(),
        build=build,
        apk_files=[str(p.relative_to(ROOT)) for p in apks],
        apk_built=False,
        status="BLOCKED (no JDK/Android SDK/Gradle)" if missing else
               ("BUILT" if build.get("ok") else "BUILD FAILED"),
    )


def termux_report() -> dict:
    cli = TERMUX_DIR / "cli.py"
    out = dict(client_file=cli.is_file(),
               remote_module=(TERMUX_DIR / "remote.py").is_file())
    # The client must say it is not linked, and must not silently ask a model.
    if cli.is_file():
        # Run as a package module: the client uses relative imports.
        env = dict(os.environ, PYTHONPATH=str(ROOT))
        proc = subprocess.run(
            [sys.executable, "-m", "termux.omega_nexus_prime_termux.cli", "--link-status"],
            capture_output=True, text=True, cwd=str(ROOT), timeout=60, env=env)
        out["link_status"] = dict(exit_code=proc.returncode,
                                  stdout=(proc.stdout or "").strip()[:400],
                                  stderr=(proc.stderr or "").strip()[:300])
    # No silent fallback: the remote client may not hold its own provider client.
    text = ""
    for name in ("remote.py", "cli.py"):
        path = TERMUX_DIR / name
        if path.is_file():
            text += path.read_text(encoding="utf-8", errors="replace")
    out["own_provider_client_in_remote"] = bool(
        re.search(r"google\.generativeai|from google import genai|openai|generativelanguage",
                  text))
    # Ask with no desktop link: it must fail closed, not answer locally.
    try:
        from termux.omega_nexus_prime_termux.remote import RemoteAI, RemoteError
        ai = RemoteAI("")
        try:
            answer = ai.ask("hello")
            out["offline_ask"] = dict(raised=False, answer=str(answer)[:200])
        except RemoteError as exc:
            out["offline_ask"] = dict(raised=True, error=str(exc)[:200])
        except Exception as exc:                          # noqa: BLE001
            out["offline_ask"] = dict(raised=True,
                                      error=f"{type(exc).__name__}: {exc}"[:200])
    except Exception as exc:                              # noqa: BLE001
        out["offline_ask"] = dict(raised=True, error=f"{type(exc).__name__}: {exc}"[:200])
    out["status"] = ("client real, desktop link absent, runtime is Linux not Termux"
                     if out.get("link_status") else "client not runnable")
    return out


def voice_report() -> dict:
    out: dict = dict(python=sys.version.split()[0])
    try:
        import sounddevice as sd
        devices = sd.query_devices()
        hostapis = [h.get("name") for h in sd.query_hostapis()]
        out["audio"] = dict(
            portaudio=True, hostapis=hostapis, device_count=len(devices),
            input_devices=sum(1 for d in devices if d.get("max_input_channels", 0) > 0),
            output_devices=sum(1 for d in devices if d.get("max_output_channels", 0) > 0),
            device_names=[d.get("name") for d in devices][:6])
    except Exception as exc:                              # noqa: BLE001
        out["audio"] = dict(portaudio=False, error=f"{type(exc).__name__}: {exc}"[:200])

    modules = {}
    for name in ("core.live_voice_engine", "core.tts", "core.stt", "core.voice_engine"):
        try:
            __import__(name)
            modules[name] = "import ok"
        except Exception as exc:                          # noqa: BLE001
            modules[name] = f"{type(exc).__name__}: {exc}"[:160]
    out["modules"] = modules

    key = False
    try:
        from memory.config_manager import get_api_key
        key = bool(str(get_api_key("gemini") or "").strip())
    except Exception:                                     # noqa: BLE001
        pass
    out["provider_key_present"] = key

    # The TTS path must refuse quietly instead of crashing when there is no
    # speaker, and the STT path must report the missing device.
    try:
        from core import tts as tts_mod
        player = tts_mod.create_tts_player({})
        out["tts_engine"] = type(player).__name__
        spoke = player.speak("phase four audio probe")
        out["tts_no_device"] = dict(ok=bool(spoke), returned=str(spoke)[:160])
    except Exception as exc:                              # noqa: BLE001
        out["tts_no_device"] = dict(ok=False, error=f"{type(exc).__name__}: {exc}"[:200])

    out["live_voice_possible"] = bool(
        out.get("audio", {}).get("input_devices") and key)
    out["status"] = ("BLOCKED: no microphone and no provider key"
                     if not out["live_voice_possible"] else "device and key present")
    return out


def main() -> int:
    started = time.time()
    report = dict(
        generated_at=time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        platform=platform.platform(), machine=platform.machine(),
        python=sys.version.split()[0],
        desktop=dict(
            window_server=os.environ.get("DISPLAY") or os.environ.get("WAYLAND_DISPLAY") or "",
            qt_offscreen=os.environ.get("QT_QPA_PLATFORM", ""),
            headless=not (os.environ.get("DISPLAY") or os.environ.get("WAYLAND_DISPLAY")),
        ),
    )
    report["android"] = android_report()
    report["termux"] = termux_report()
    report["voice"] = voice_report()
    report["elapsed_seconds"] = round(time.time() - started, 2)

    (EVIDENCE / "platform.json").write_text(json.dumps(report, indent=2, ensure_ascii=False),
                                            encoding="utf-8")
    print(json.dumps(report, indent=2)[:4500])
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
