"""Capture a read-only Phase V platform preflight into phase_v_evidence."""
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
OUT = ROOT / "tools" / "phase_v_evidence"


def _command(args: list[str], timeout: int = 120) -> dict:
    try:
        proc = subprocess.run(args, cwd=ROOT, capture_output=True, text=True,
                              timeout=timeout, check=False)
        def sanitize(value: str) -> str:
            value = value.replace(str(ROOT), ".")
            value = re.sub(r"In .*__editable__\..*? skipping sys\.path append",
                           "[optional editable-install path warning omitted]", value)
            return re.sub(r"(?im)^.*api key.*$", "[provider credential status omitted]", value)

        stdout = sanitize(proc.stdout or "")
        stderr = sanitize(proc.stderr or "")
        return {"exit_code": proc.returncode,
                "stdout_tail": stdout.strip()[-1200:],
                "stderr_tail": stderr.strip()[-1200:]}
    except Exception as exc:  # noqa: BLE001
        return {"exit_code": None, "error": f"{type(exc).__name__}: {exc}"[:300]}


def _voice_inventory() -> dict:
    try:
        import sounddevice as sd
        devices = list(sd.query_devices())
        return {
            "portaudio": True,
            "device_count": len(devices),
            "input_device_count": sum(int(d.get("max_input_channels", 0)) > 0 for d in devices),
            "output_device_count": sum(int(d.get("max_output_channels", 0)) > 0 for d in devices),
            "playback_or_capture_tested": False,
        }
    except Exception as exc:  # noqa: BLE001
        return {"portaudio": False, "playback_or_capture_tested": False,
                "error": f"{type(exc).__name__}: {exc}"[:300]}


def main() -> int:
    android = ROOT / "omega-connect-android"
    java = shutil.which("java")
    javac = shutil.which("javac")
    sdk_vars = {key: bool(os.environ.get(key, "")) for key in ("ANDROID_HOME", "ANDROID_SDK_ROOT")}
    tools = {name: bool(shutil.which(name)) for name in
             ("adb", "sdkmanager", "aapt", "apksigner", "gradle")}
    jdk_version = _command([java, "-version"], timeout=15) if java else {"exit_code": None}
    sdk_available = any(sdk_vars.values()) or tools["sdkmanager"] or tools["adb"]

    report = {
        "generated_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "host": {"system": platform.system(), "release": platform.release(),
                 "machine": platform.machine()},
        "python": {"current": platform.python_version(), "executable_path_omitted": True},
        "desktop": {
            "environment_preflight": _command([sys.executable, "main.py", "--check"], 180),
            "launcher_preflight": _command([sys.executable, "run.py", "--check"], 180),
            "live_gui_started": False,
            "live_display_visual_check": False,
        },
        "android": {
            "project_present": (android / "app" / "build.gradle.kts").is_file(),
            "gradle_wrapper_present": (android / "gradlew.bat").is_file(),
            "jdk_java_available": bool(java),
            "jdk_javac_available": bool(javac),
            "jdk_version_command": jdk_version,
            "sdk_environment_set": sdk_vars,
            "android_tools_available": tools,
            "sdk_available": sdk_available,
            "build_attempted": False,
            "build_status": "blocked: Android SDK tools are unavailable" if not sdk_available
                            else "not attempted",
            "physical_device_tested": False,
        },
        "termux": {
            "host_is_termux": bool(platform.system() == "Linux" and os.environ.get("TERMUX_VERSION")),
            "physical_termux_runtime_tested": False,
            "client_source_present": (ROOT / "termux" / "omega_nexus_prime_termux" / "cli.py").is_file(),
        },
        "voice": _voice_inventory(),
        "limitations": [
            "Preflight commands import and inspect application startup requirements; they do not create a live GUI window.",
            "No Android APK build or device workflow was performed.",
            "Audio device enumeration is read-only; capture, transcription, streaming, and playback were not exercised.",
        ],
    }
    OUT.mkdir(parents=True, exist_ok=True)
    target = OUT / "platform.json"
    target.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({
        "system": report["host"]["system"],
        "main_check_exit": report["desktop"]["environment_preflight"].get("exit_code"),
        "launcher_check_exit": report["desktop"]["launcher_preflight"].get("exit_code"),
        "android_sdk_available": sdk_available,
        "termux_host": report["termux"]["host_is_termux"],
        "voice_inventory": report["voice"],
        "evidence": str(target.relative_to(ROOT)),
    }, indent=2, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
