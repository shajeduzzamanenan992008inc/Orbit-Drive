"""Phase H pre-flight: environment facts only, no secret values, no writes.

Prints JSON. Keys are reported as present/absent, never by value.
"""
from __future__ import annotations

import importlib.metadata as md
import json
import os
import platform
import shutil
import socket
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

out: dict = {
    "python": sys.version.split()[0],
    "executable": sys.executable,
    "platform": platform.platform(),
    "cwd": os.getcwd(),
    "root": str(ROOT),
}

packages = ["PyQt6", "google-genai", "sounddevice", "numpy", "requests", "psutil",
            "pyautogui", "mss", "Pillow", "pytest", "pywinauto"]
out["packages"] = {}
for name in packages:
    try:
        out["packages"][name] = md.version(name)
    except Exception:
        out["packages"][name] = None

out["dirs"] = {p: (ROOT / p).is_dir() for p in
               ("assets", "config", "memory", "features", "logs", "backups", "outputs")}
out["assets"] = {
    "logo": (ROOT / "assets/omega_nexus_prime_logo.png").is_file(),
    "prompt": (ROOT / "core/prompt.txt").is_file(),
}

try:
    from core import gemini
    pid, first = gemini._provider_settings()
    from core.intelligence import transport
    out["providers"] = {"sidecar": pid or None, "sidecar_first": bool(first),
                        "transport_available": bool(transport.available()),
                        "transport_reason": "" if transport.available() else transport.reason()}
except Exception as e:
    out["providers_error"] = f"{type(e).__name__}: {e}"

# configuration presence, never values
try:
    from memory import config_manager as cm
    cfg = cm.load_api_keys()
    out["config_keys"] = sorted(cfg.keys())
    out["secret_keys_present"] = sorted(
        k for k, v in cfg.items() if v and any(t in k.lower() for t in
        ("key", "token", "secret", "password", "credential")))
    out["gemini_key_present"] = bool(cm.get_gemini_key())
    out["secret_values_printed"] = False
except Exception as e:
    out["config_error"] = f"{type(e).__name__}"

# microphone / speaker presence (read-only)
try:
    import sounddevice as sd
    devices = sd.query_devices()
    out["audio"] = {
        "input": sum(1 for d in devices if d.get("max_input_channels", 0) > 0),
        "output": sum(1 for d in devices if d.get("max_output_channels", 0) > 0),
    }
    out["audio_default"] = {"input": sd.default.device[0], "output": sd.default.device[1]}
except Exception as e:
    out["audio_error"] = f"{type(e).__name__}: {e}"

# display
out["displays"] = os.environ.get("DISPLAY") or ("windows-session" if os.name == "nt" else "")
out["session"] = os.environ.get("SESSIONNAME", "")

# network DNS only (no API calls)
dns = {}
for host in ("generativelanguage.googleapis.com", "api.spotify.com",
             "api.notion.com", "www.googleapis.com", "api.open-meteo.com"):
    try:
        socket.create_connection((host, 443), timeout=5).close()
        dns[host] = "reachable"
    except Exception as e:
        dns[host] = f"{type(e).__name__}"
out["network"] = dns

import sqlite3
out["sqlite"] = sqlite3.sqlite_version
out["git"] = shutil.which("git")
print(json.dumps(out, indent=2))
