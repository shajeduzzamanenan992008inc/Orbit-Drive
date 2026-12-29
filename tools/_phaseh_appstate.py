"""Read-only liveness + resource probe for the running desktop window.

Sends WM_NULL (no input, no state change) to prove the window's message loop
answers; captures only the app window's pixels for evidence.
"""
from __future__ import annotations

import ctypes
import json
import time
from ctypes import wintypes
from pathlib import Path

out: dict = {"found": False}

user32 = ctypes.windll.user32
WM_NULL = 0x0000
SMTO_ABORTIFHUNG = 0x0002
result = ctypes.c_size_t()

try:
    from pywinauto import Desktop
    wins = [w for w in Desktop(backend="uia").windows()
            if (w.window_text() or "").strip().upper() == "OMEGA NEXUS PRIME"]
    if wins:
        w = wins[0]
        r = w.rectangle()
        out.update({
            "found": True,
            "title": w.window_text(),
            "pid": w.process_id(),
            "visible": bool(w.is_visible()),
            "enabled": bool(w.is_enabled()),
            "rect": [r.left, r.top, r.right, r.bottom],
        })
        hwnd = w.handle
        ok = user32.SendMessageTimeoutW(wintypes.HWND(hwnd), WM_NULL, 0, 0,
                                        SMTO_ABORTIFHUNG, 2000,
                                        ctypes.byref(result))
        out["message_loop_responds"] = bool(ok)
except Exception as e:
    out["window_error"] = f"{type(e).__name__}: {e}"

try:
    import psutil
    pid = out.get("pid")
    if pid:
        p = psutil.Process(pid)
        out["process"] = {
            "name": p.name(),
            "rss_mb": round(p.memory_info().rss / 1048576, 1),
            "threads": p.num_threads(),
            "cpu_pct": p.cpu_percent(interval=1.0),
            "children": len(p.children(recursive=True)),
            "status": p.status(),
            "age_s": round(time.time() - p.create_time(), 1),
        }
except Exception as e:
    out["process_error"] = f"{type(e).__name__}: {e}"

# Window-only screenshot: no other part of the desktop is captured.
try:
    if out.get("found"):
        import mss
        import mss.tools
        left, top, right, bottom = out["rect"]
        box = {"left": left, "top": top, "width": right - left, "height": bottom - top}
        target = Path("tools/_phaseh_evidence")
        target.mkdir(parents=True, exist_ok=True)
        with mss.mss() as sct:
            shot = sct.grab(box)
            png = target / "app_window.png"
            mss.tools.to_png(shot.rgb, shot.size, output=str(png))
            out["screenshot"] = str(png)
            out["screenshot_bytes"] = png.stat().st_size
except Exception as e:
    out["screenshot_error"] = f"{type(e).__name__}: {e}"

print(json.dumps(out, indent=2))
