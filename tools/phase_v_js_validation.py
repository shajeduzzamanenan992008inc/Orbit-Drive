"""Check JavaScript in the four local HUD/background pages with Node.js."""
from __future__ import annotations

import json
import re
import shutil
import subprocess
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "tools" / "phase_v_evidence" / "javascript_syntax.json"
PAGES = (
    "assets/web_background/index.html",
    "assets/globe/index.html",
    "assets/radar/index.html",
    "assets/space_cleaner/index.html",
)
SCRIPT = re.compile(r"<script\b([^>]*)>(.*?)</script\b[^>]*>", re.IGNORECASE | re.DOTALL)


def _check(node: str, path: Path) -> dict:
    proc = subprocess.run([node, "--check", str(path)], capture_output=True, text=True,
                          check=False)
    return {"ok": proc.returncode == 0,
            "exit_code": proc.returncode,
            "error": (proc.stderr or proc.stdout or "").strip()[-400:]}


def main() -> int:
    node = shutil.which("node")
    report = {"generated_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
              "node_available": bool(node), "inline_scripts": [], "local_scripts": [],
              "errors": []}
    if not node:
        report["errors"].append("Node.js was not found; JavaScript syntax was not checked")
    else:
        for page_name in PAGES:
            page = ROOT / page_name
            html = page.read_text(encoding="utf-8", errors="replace")
            for index, match in enumerate(SCRIPT.finditer(html)):
                if match.group(1).lower().find("src=") >= 0:
                    continue
                code = match.group(2).strip()
                if not code:
                    continue
                temp_path = None
                try:
                    with tempfile.NamedTemporaryFile(mode="w", suffix=".js", encoding="utf-8",
                                                     delete=False) as stream:
                        stream.write(code)
                        temp_path = Path(stream.name)
                    result = _check(node, temp_path)
                    row = {"page": page_name, "index": index, "ok": result["ok"],
                           "exit_code": result["exit_code"], "error": result["error"]}
                    report["inline_scripts"].append(row)
                    if not result["ok"]:
                        report["errors"].append({"page": page_name, "index": index,
                                                 "error": result["error"]})
                finally:
                    if temp_path is not None:
                        temp_path.unlink(missing_ok=True)
            for script_path in sorted(page.parent.glob("*.js")):
                result = _check(node, script_path)
                rel = script_path.relative_to(ROOT).as_posix()
                report["local_scripts"].append({"path": rel, **result})
                if not result["ok"]:
                    report["errors"].append({"path": rel, "error": result["error"]})

    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({"node_available": report["node_available"],
                      "inline_scripts_checked": len(report["inline_scripts"]),
                      "local_scripts_checked": len(report["local_scripts"]),
                      "failed": len(report["errors"])}, indent=2))
    return 1 if report["errors"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
