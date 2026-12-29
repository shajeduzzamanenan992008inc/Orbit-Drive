"""Phase III environment inventory and dependency compatibility matrix.

Collects, with commands and results, not guesses:
  * interpreters present, and whether 3.15.2 is really 3.15.2
  * every requirement in requirements.txt resolved against 3.15.2 and 3.12.3
  * what is actually installed in each venv
  * the Qt / PortAudio / ALSA situation, with the exact library set
  * the Android and Termux toolchain, or the reason it is absent

Writes tools/phase_iii_evidence/environment.json and dependency_matrix.json.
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
EVIDENCE = ROOT / "tools" / "phase_iii_evidence"
UV = ROOT / ".bootstrap" / "bin" / "uv"
VENVS = {"3.15.2": ROOT / ".venv315", "3.12.3": ROOT / ".venv"}


def run(cmd: list[str], timeout: int = 120) -> dict:
    try:
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
        return dict(cmd=" ".join(cmd), code=proc.returncode,
                    out=proc.stdout.strip()[-2000:], err=proc.stderr.strip()[-2000:])
    except FileNotFoundError:
        return dict(cmd=" ".join(cmd), code=127, out="", err="command not found")
    except subprocess.TimeoutExpired:
        return dict(cmd=" ".join(cmd), code=124, out="", err="timed out")


def requirements() -> list[str]:
    specs = []
    for line in (ROOT / "requirements.txt").read_text(encoding="utf-8").splitlines():
        line = line.split("#", 1)[0].strip()
        if line:
            specs.append(line)
    return specs


def resolve_matrix() -> list[dict]:
    rows = []
    for name, venv in VENVS.items():
        python = venv / "bin" / "python"
        if not python.exists():
            rows.append(dict(python=name, requirement="ALL", ok=False,
                             detail="venv missing"))
            continue
        for spec in requirements():
            req = run([str(UV), "pip", "install", "--dry-run",
                       "--python", str(python), spec], timeout=180)
            detail = (req["err"] or req["out"]).strip().splitlines()
            rows.append(dict(python=name, requirement=spec, ok=req["code"] == 0,
                             detail=detail[-1][:220] if detail else ""))
    return rows


def installed(python: Path) -> list[dict]:
    req = run([str(UV), "pip", "list", "--python", str(python), "--format", "json"])
    try:
        return json.loads(req["out"] or "[]")
    except json.JSONDecodeError:
        return []


def qt_probe() -> dict:
    script = (
        "import json\n"
        "from PyQt6.QtWidgets import QApplication, QLabel\n"
        "import PyQt6.QtCore as C\n"
        "app = QApplication([])\n"
        "w = QLabel('omega')\n"
        "w.resize(120, 40)\n"
        "w.show()\n"
        "pix = w.grab()\n"
        "out = {'qt': C.QT_VERSION_STR, 'pyqt': C.PYQT_VERSION_STR,\n"
        "       'platform': app.platformName(), 'screens': len(QApplication.screens()),\n"
        "       'rendered': [pix.width(), pix.height()], 'null': pix.isNull()}\n"
        "try:\n"
        "    from PyQt6 import QtWebEngineWidgets\n"
        "    out['webengine'] = 'import ok'\n"
        "except Exception as exc:\n"
        "    out['webengine'] = f'{type(exc).__name__}: {exc}'\n"
        "print(json.dumps(out))\n"
    )
    res = run([str(VENVS['3.15.2'] / 'bin' / 'python'), '-c', script], timeout=120)
    try:
        return json.loads(res["out"].splitlines()[-1])
    except Exception:  # noqa: BLE001
        return dict(error=(res["err"] or res["out"])[-400:])


def audio_probe() -> dict:
    script = (
        "import json\n"
        "import sounddevice as sd\n"
        "from ctypes.util import find_library\n"
        "out = {'sounddevice': sd.__version__, 'lib': find_library('portaudio')}\n"
        "try:\n"
        "    devs = sd.query_devices()\n"
        "    out['devices'] = len(devs)\n"
        "    out['names'] = [d['name'] for d in devs][:4]\n"
        "    out['hostapis'] = [h['name'] for h in sd.query_hostapis()]\n"
        "except Exception as exc:\n"
        "    out['devices'] = f'{type(exc).__name__}: {exc}'\n"
        "print(json.dumps(out))\n"
    )
    res = run([str(VENVS['3.15.2'] / 'bin' / 'python'), '-c', script], timeout=90)
    try:
        return json.loads(res["out"].splitlines()[-1])
    except Exception:  # noqa: BLE001
        return dict(error=(res["err"] or res["out"])[-400:])


def main() -> int:
    EVIDENCE.mkdir(parents=True, exist_ok=True)
    started = time.time()
    python315 = VENVS["3.15.2"] / "bin" / "python"
    python312 = VENVS["3.12.3"] / "bin" / "python"

    env = dict(
        generated_at=time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        os=platform.platform(), machine=platform.machine(),
        uname=run(["uname", "-a"])["out"],
        uid=os.getuid(),
        interpreters={
            "python3.12": run([str(python312), "-VV"])["out"] if python312.exists() else "",
            "python3.15": run([str(python315), "-VV"])["out"] if python315.exists() else "",
            "system_python": run(["python3", "-VV"])["out"],
            "which_python315": shutil.which("python3.15") or "",
            "uv": run([str(UV), "--version"])["out"] if UV.exists() else "",
        },
        sysroot=dict(
            libdir=str(ROOT / ".apt" / "sysroot" / "usr" / "lib" / "x86_64-linux-gnu"),
            debs=sorted(p.name for p in (ROOT / ".apt" / "debs").glob("*.deb")),
            lib_map=json.loads((ROOT / ".apt" / "lib_map.json").read_text())
            if (ROOT / ".apt" / "lib_map.json").exists() else {},
        ),
        qt=qt_probe(),
        audio=audio_probe(),
        android=dict(
            sdk=os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or "",
            java=run(["java", "-version"])["err"] or run(["java", "-version"])["out"],
            gradle=shutil.which("gradle") or "",
            adb=shutil.which("adb") or "",
            sdkmanager=shutil.which("sdkmanager") or "",
            project="omega-connect-android/",
        ),
        termux=dict(
            runtime="Android/Termux is not available in this Linux container",
            package="termux/omega_nexus_prime_termux/",
        ),
        installed=dict(
            py315=installed(python315) if python315.exists() else [],
            py312=installed(python312) if python312.exists() else [],
        ),
        elapsed_seconds=round(time.time() - started, 2),
    )
    (EVIDENCE / "environment.json").write_text(json.dumps(env, indent=2), encoding="utf-8")

    matrix = resolve_matrix()
    failing = [r for r in matrix if not r["ok"]]
    summary = dict(
        generated_at=time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        requirements=len(requirements()),
        rows=len(matrix),
        failures=len(failing),
        by_python={name: dict(
            total=sum(1 for r in matrix if r["python"] == name),
            failed=[r["requirement"] for r in matrix if r["python"] == name and not r["ok"]],
        ) for name in VENVS},
    )
    (EVIDENCE / "dependency_matrix.json").write_text(
        json.dumps(dict(summary=summary, rows=matrix), indent=2), encoding="utf-8")

    print(json.dumps(dict(qt=env["qt"], audio=env["audio"],
                          android={k: (v[:60] if isinstance(v, str) else v)
                                   for k, v in env["android"].items()},
                          dependency_summary=summary), indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
