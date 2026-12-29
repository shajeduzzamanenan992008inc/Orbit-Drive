"""Read-only inspection of the running app window (no input is sent)."""
from __future__ import annotations

import json
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

out: dict = {"windows": [], "error": None}
try:
    from pywinauto import Desktop
    deadline = time.time() + 60
    wins = []
    while time.time() < deadline:
        wins = [w for w in Desktop(backend="uia").windows()
                if w.window_text() and "omega" in w.window_text().lower()]
        if wins:
            break
        time.sleep(2)
    for w in wins:
        info = {
            "title": w.window_text(),
            "visible": bool(w.is_visible()),
            "enabled": bool(w.is_enabled()),
            "rect": [w.rectangle().left, w.rectangle().top, w.rectangle().right, w.rectangle().bottom],
            "pid": w.process_id(),
            "class": w.class_name(),
        }
        try:
            info["controls"] = [
                {"type": c.element_info.control_type, "text": (c.window_text() or "")[:60]}
                for c in w.descendants()[:120]
            ]
        except Exception as e:
            info["controls_error"] = f"{type(e).__name__}: {e}"
        out["windows"].append(info)
except Exception as e:
    out["error"] = f"{type(e).__name__}: {e}"

try:
    import psutil
    procs = []
    for p in psutil.process_iter(["pid", "name", "cmdline", "create_time"]):
        try:
            cmd = " ".join(p.info["cmdline"] or [])
            if "run.py" in cmd:
                procs.append({"pid": p.info["pid"], "name": p.info["name"],
                              "cmd": cmd[:160],
                              "rss_mb": round(p.memory_info().rss / 1048576, 1),
                              "cpu_pct": p.cpu_percent(interval=0.2),
                              "age_s": round(time.time() - p.info["create_time"], 1)})
        except Exception:
            continue
    out["processes"] = procs
except Exception as e:
    out["process_error"] = f"{type(e).__name__}: {e}"

print(json.dumps(out, indent=2, ensure_ascii=False))
