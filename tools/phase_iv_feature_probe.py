"""Run ONE native feature in its own process and print a JSON record.

WHY A SEPARATE PROCESS
    Some features import Qt and build a widget. On a worker thread that aborts
    the whole interpreter ("QWidget: Must construct a QApplication before a
    QWidget"), which would hide the result of every other feature. One process
    per feature keeps the evidence complete and tells us exactly which feature
    violates the threading rule in AGENTS.md.

USAGE
    python tools/phase_iv_feature_probe.py <feature> '<json args>'
"""
from __future__ import annotations

import json
import sys
import time
import traceback
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))


def main() -> int:
    if len(sys.argv) < 2:
        print(json.dumps(dict(ok=False, error="no feature name")))
        return 2
    name = sys.argv[1]
    try:
        args = json.loads(sys.argv[2]) if len(sys.argv) > 2 else {}
    except json.JSONDecodeError:
        args = {}

    started = time.time()
    record = dict(feature=name, args=args, ok=False, result=None,
                  error="", text="", latency=0.0, qt_widget_created=False)
    try:
        from core.dynamic_registry import DynamicToolRegistry
        DynamicToolRegistry.initialize()
        result = DynamicToolRegistry.execute_sync(name, args)
        record["ok"] = not (isinstance(result, str) and result.startswith("Error:"))
        record["result"] = _plain(result)
        if isinstance(result, str):
            record["text"] = result[:800]
        elif isinstance(result, dict):
            blob = json.dumps(result, default=str)
            record["text"] = blob[:800]
            # Only a real `error` key counts. Most features also return a
            # `message` on success ("ASCII Banner Art:"), and treating that as
            # an error marked correct runs as partial.
            err = result.get("error")
            if isinstance(err, str) and err:
                record["error"] = err[:300]
    except Exception as exc:  # noqa: BLE001
        record["error"] = f"{type(exc).__name__}: {exc}"[:300]
        record["traceback"] = traceback.format_exc(limit=5)
    record["latency"] = round(time.time() - started, 2)
    record["qt_widget_created"] = _qt_used()
    print("PHASE_IV_PROBE " + json.dumps(record, default=str))
    return 0


def _qt_used() -> bool:
    from PyQt6 import QtWidgets
    return QtWidgets.QApplication.instance() is not None


def _plain(value):
    try:
        json.dumps(value, default=str)
        return value
    except Exception:  # noqa: BLE001
        return repr(value)[:800]


if __name__ == "__main__":
    raise SystemExit(main())
