"""Run selected real Phase V probes and keep evidence separate from Phase IV."""
from __future__ import annotations

import argparse
import json
import re
import runpy
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "tools" / "phase_v_evidence"
RUNNERS = {
    "capabilities": ROOT / "tools" / "phase_iv_audit.py",
    "end-to-end": ROOT / "tools" / "phase_iv_e2e.py",
    "performance": ROOT / "tools" / "phase_iv_performance.py",
}


def _write_capability_summary() -> None:
    current = json.loads((OUT / "capability_execution.json").read_text(encoding="utf-8"))
    historical = json.loads((ROOT / "tools" / "phase_iv_evidence" /
                             "capability_execution.json").read_text(encoding="utf-8"))
    architecture = json.loads((OUT / "architecture.json").read_text(encoding="utf-8"))
    old_by_id = {row["id"]: row for row in historical.get("capabilities", [])}
    records = []
    for row in current.get("capabilities", []):
        execution = row.get("execution") or {}
        old = old_by_id.get(row["id"], {})
        records.append({
            "id": row["id"],
            "name": row.get("name", ""),
            "source": row.get("source", ""),
            "permissions": row.get("permissions", []),
            "phase_v_status": row.get("status", "BROKEN"),
            "phase_v_status_reason": row.get("status_reason", ""),
            "phase_v_execution": {
                "present": bool(execution),
                "ok": bool(execution.get("ok")),
                "verified": bool(execution.get("verified")),
                "kind": execution.get("kind", ""),
                "latency_seconds": execution.get("latency"),
            },
            "historical_status_2026_12_11": old.get("status"),
            "historical_status_reason": old.get("status_reason", ""),
        })
    summary = current.get("summary", {})
    result = {
        "generated_at": summary.get("generated_at", ""),
        "phase_v_static_audit": {
            "registered": architecture["capabilities_registered"],
            "missing_handlers": len(architecture["capabilities_without_handler"]),
            "invalid_schemas": len(architecture["capabilities_with_bad_schema"]),
            "missing_permission_declarations": len(architecture["capabilities_without_permissions"]),
            "duplicate_features": len(architecture["duplicate_features"]),
        },
        "phase_v_execution_audit": {
            "records_classified": len(current.get("capabilities", [])),
            "probes_attempted": summary.get("executions_attempted", 0),
            "probes_verified": summary.get("executions_verified", 0),
            "status_counts": summary.get("status", {}),
            "all_95_handlers_executed": all((row.get("execution") or {}) for row in
                                              current.get("capabilities", [])),
        },
        "historical_execution_generated_at": historical.get("summary", {}).get("generated_at"),
        "capabilities": records,
        "full_execution_evidence": "tools/phase_v_evidence/capability_execution.json",
    }
    (OUT / "capabilities.json").write_text(
        json.dumps(result, indent=2, ensure_ascii=False), encoding="utf-8")


def _safe_paths(value):
    if isinstance(value, dict):
        return {key: _safe_paths(item) for key, item in value.items()}
    if isinstance(value, list):
        return [_safe_paths(item) for item in value]
    if not isinstance(value, str):
        return value
    for path, label in ((str(ROOT), "<repo>"), (ROOT.as_posix(), "<repo>"),
                        (str(Path.home()), "<user-home>"),
                        (Path.home().as_posix(), "<user-home>")):
        value = value.replace(path, label)
    return re.sub(r"(?im)^In .*__editable__\..*? skipping sys\.path append$",
                  "[optional editable-install path warning omitted]", value)


def _sanitize_outputs(probe: str) -> None:
    names = {
        "capabilities": ("capability_execution.json", "audit_summary.json",
                         "capability_execution.md", "capabilities.json"),
        "end-to-end": ("end_to_end.json",),
        "performance": ("performance.json",),
    }[probe]
    for name in names:
        path = OUT / name
        if not path.is_file():
            continue
        if path.suffix.lower() == ".json":
            data = json.loads(path.read_text(encoding="utf-8"))
            path.write_text(json.dumps(_safe_paths(data), indent=2, ensure_ascii=False),
                            encoding="utf-8")
        else:
            content = path.read_text(encoding="utf-8", errors="replace")
            path.write_text(_safe_paths(content), encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("probe", choices=sorted(RUNNERS))
    args = parser.parse_args()
    OUT.mkdir(parents=True, exist_ok=True)
    namespace = runpy.run_path(str(RUNNERS[args.probe]), run_name="phase_v_embedded")
    runner_main = namespace["main"]
    # runpy returns a namespace mapping, while function globals live in the
    # function's own dictionary. Change that dictionary so Phase IV artifacts
    # are never overwritten by a Phase V run.
    runner_main.__globals__["EVIDENCE"] = OUT
    status = int(runner_main())
    if args.probe == "capabilities" and status == 0:
        _write_capability_summary()
    if status == 0:
        _sanitize_outputs(args.probe)
    return status


if __name__ == "__main__":
    raise SystemExit(main())
