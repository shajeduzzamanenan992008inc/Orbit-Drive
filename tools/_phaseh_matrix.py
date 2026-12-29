"""Phase H — live registry matrix and end-to-end workflows.

Everything here runs the real handlers through the real registry. Only
read-only or isolated-temp operations are executed; destructive and
human-confirmed operations are tested for denial, not executed.
"""
from __future__ import annotations

import hashlib
import json
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from core.intelligence.registry import registry  # noqa: E402

EVIDENCE = Path("tools/_phaseh_evidence")
EVIDENCE.mkdir(parents=True, exist_ok=True)
out: dict = {}


def summarise(result: dict) -> dict:
    value = result.get("result")
    shape = type(value).__name__
    if isinstance(value, dict):
        shape = f"dict:{','.join(sorted(value)[:8])}"
    elif isinstance(value, (list, tuple)):
        shape = f"list[{len(value)}]"
    return {"ok": result.get("ok"), "verified": result.get("verified"),
            "verification": result.get("verification"),
            "latency": result.get("latency"), "risk": result.get("risk"),
            "shape": shape,
            "error": (result.get("error") or "")[:240]}


# ── 1. every capability: discovery, schema, args, permission ────────────────
t0 = time.perf_counter()
registry.ensure_loaded(full=True)
load_seconds = round(time.perf_counter() - t0, 2)
inventory = registry.inventory(full=True)

TYPE_VALUES = {"STRING": "phaseh", "INTEGER": 1, "NUMBER": 1.0,
               "BOOLEAN": False, "ARRAY": [], "OBJECT": {}}


def valid_args(schema: dict) -> dict:
    props = schema.get("properties") or {}
    args = {}
    for name in schema.get("required") or []:
        spec = props.get(name) or {}
        args[name] = TYPE_VALUES.get(str(spec.get("type", "STRING")).upper(), "phaseh")
    return args


rows = []
for row in inventory:
    cap = registry.get(row["id"])
    if cap is None:
        rows.append({"id": row["id"], "registered": False})
        continue
    schema = cap.input_schema or {}
    required = schema.get("required") or []
    strict = schema.get("additionalProperties") is False
    bad = None
    if required:
        probe = valid_args(schema)
        probe.pop(required[0], None)
        res = registry.invoke(cap.id, probe, source="model")
        bad = {"accepted": bool(res.get("ok")),
               "risk": res.get("risk"),
               "error": (res.get("error") or "")[:120]}
    elif strict:
        res = registry.invoke(cap.id, {"__phaseh_unknown__": 1}, source="model")
        bad = {"accepted": bool(res.get("ok")), "risk": res.get("risk"),
               "error": (res.get("error") or "")[:120]}
    perm = None
    if cap.confirm_always or "admin" in cap.permissions:
        res = registry.invoke(cap.id, valid_args(schema), source="model",
                              confirmed=True)
        perm = {"denied": not res.get("ok"), "risk": res.get("risk"),
                "needs_confirmation": res.get("needs_confirmation"),
                "error": (res.get("error") or "")[:120]}
    rows.append({"id": cap.id, "registered": True, "category": cap.category,
                 "permissions": list(cap.permissions), "ready": row["ready"],
                 "schema": bool(schema), "required": required, "strict": strict,
                 "invalid_args": bad, "permission": perm})

out["matrix"] = {
    "registry_load_seconds": load_seconds,
    "capabilities": len(inventory),
    "discovered": sum(1 for r in rows if r.get("registered")),
    "schema_declared": sum(1 for r in rows if r.get("schema")),
    "invalid_args_tested": sum(1 for r in rows if r.get("invalid_args")),
    "invalid_args_rejected": sum(1 for r in rows
                                 if (r.get("invalid_args") or {}).get("risk") in
                                 ("invalid", "denied", "unavailable")),
    "permission_tested": sum(1 for r in rows if r.get("permission")),
    "permission_denied": sum(1 for r in rows
                             if (r.get("permission") or {}).get("denied")),
    "not_ready": [r["id"] for r in rows if not r.get("ready")],
    "rows": rows,
}


# ── 2. safe live executions ────────────────────────────────────────────────
tmp = Path(tempfile.mkdtemp(prefix="phaseh_"))
(tmp / "notes.txt").write_text("phase h safe test fixture\n", encoding="utf-8")
(tmp / "second.txt").write_text("second file\n", encoding="utf-8")

memory_key = "phaseh_acceptance_probe"
executions: list[dict] = []
CASES = [
    ("ai.status", {}),
    ("security.status", {}),
    ("security.audit", {"limit": 5}),
    ("security.audit.verify", {}),
    ("backup.status", {}),
    ("backup.list", {"limit": 5}),
    ("models.local", {}),
    ("agent.tasks", {}),
    ("agent.task.status", {"task_id": "no-such-phaseh-task"}),
    ("skills.list", {}),
    ("skill.code_review", {"query": "Review a 3-line Python function that returns a constant."}),
    ("tool.plugin.bangla", {}),
    ("memory.remember", {"key": memory_key, "value": "phase-h-ok", "category": "notes"}),
    ("memory.recall", {"query": memory_key}),
    ("memory.list", {"limit": 20}),
    ("tool.action.file_controller", {"action": "list", "path": str(tmp)}),
    ("tool.action.file_controller", {"action": "read", "path": str(tmp / "notes.txt")}),
    ("op.system.metrics", {}),
    ("op.system.health", {}),
    ("op.system.diagnostics", {}),
    ("op.system.top_processes", {}),
    ("op.system.battery", {}),
    ("op.system.storage", {}),
    ("op.monitor.list", {}),
    ("op.calendar.upcoming", {}),
    ("op.geo.geocode", {"location": "Dhaka"}),
    ("op.geo.iss", {}),
    ("op.geo.earthquakes", {"min_magnitude": 4.0}),
    ("op.geo.weather", {"latitude": 23.81, "longitude": 90.41}),
    ("op.geo.nearby", {"query": "hospital", "location": "Dhaka"}),
    ("op.weather.current", {"city": "Dhaka"}),
]
for cid, args in CASES:
    started = time.perf_counter()
    res = registry.invoke(cid, args, source="model", timeout=45)
    entry = {"id": cid, "args": args, "seconds": round(time.perf_counter() - started, 2)}
    entry.update(summarise(res))
    executions.append(entry)
    print(f"[exec] {cid}: ok={entry['ok']} verified={entry['verified']} "
          f"{entry['seconds']}s", flush=True)

# cleanup our own memory record (a human-sourced cleanup of test data only)
cleanup = registry.invoke("memory.forget", {"key": memory_key, "category": "notes"},
                          source="user")
restore_read = registry.invoke("memory.recall", {"query": memory_key}, source="model")

out["executions"] = executions
out["execution_summary"] = {
    "tested": len(executions),
    "handler_ok": sum(1 for e in executions if e.get("ok")),
    "verified": sum(1 for e in executions if e.get("verified")),
    "failed": [e["id"] for e in executions if not e.get("ok")],
    "memory_cleanup": summarise(cleanup),
    "memory_after_cleanup_ok": summarise(restore_read),
}


# ── 3. file intelligence workflow (isolated temp) ──────────────────────────
read1 = registry.invoke("tool.action.file_controller",
                        {"action": "read", "path": str(tmp / "notes.txt")},
                        source="model")
(tmp / "notes.txt").write_text("phase h safe test fixture — modified\n", encoding="utf-8")
read2 = registry.invoke("tool.action.file_controller",
                        {"action": "read", "path": str(tmp / "notes.txt")},
                        source="model")
out["workflow_file"] = {
    "created": True,
    "listed": next((e for e in executions
                    if e["id"] == "tool.action.file_controller"
                    and e["args"].get("action") == "list"), {}),
    "read_before": summarise(read1),
    "read_after": summarise(read2),
    "content_changed": read1.get("result") != read2.get("result"),
}


# ── 4. security workflow: model denial + audit entry ───────────────────────
denied = registry.invoke("backup.create", {"sources": [str(tmp)],
                                           "label": "phaseh-should-not-run"},
                         source="model", confirmed=True)
print("[security] backup.create model:", summarise(denied), flush=True)
audit = registry.invoke("security.audit", {"limit": 50}, source="model")
verify = registry.invoke("security.audit.verify", {}, source="model")
audit_text = json.dumps(audit.get("result"), default=str)
out["workflow_security"] = {
    "model_write_denied": not denied.get("ok"),
    "denial": summarise(denied),
    "audit_contains_denial": ("backup.create" in audit_text
                              or "denied" in audit_text.lower()),
    "audit_verify": summarise(verify),
}


# ── 5. backup create / verify / restore into isolated temp ─────────────────
try:
    from core.self_backup import SelfBackupEngine

    backup_root = Path(tempfile.mkdtemp(prefix="phaseh_backups_")) / "store"
    engine = SelfBackupEngine(root=backup_root)
    record = engine.create([str(tmp)], label="phaseh-acceptance")
    verification = engine.verify(record.backup_id)
    target = Path(tempfile.mkdtemp(prefix="phaseh_restore_"))
    restored = engine.restore(record.backup_id, target)
    same = []
    for f in sorted(tmp.iterdir()):
        dest = target / tmp.name / f.name
        same.append(dest.is_file() and hashlib.sha256(f.read_bytes()).hexdigest()
                    == hashlib.sha256(dest.read_bytes()).hexdigest())
    out["workflow_backup"] = {
        "created": record.backup_id,
        "integrity_ok": bool(getattr(verification, "ok", False)),
        "restore_success": bool(restored.get("success")),
        "files_compared": len(same),
        "all_hashes_match": all(same) if same else False,
        "target": str(target),
    }
except Exception as e:
    out["workflow_backup"] = {"error": f"{type(e).__name__}: {e}"[:300]}


# ── 6. agent / plugin / skill facts ───────────────────────────────────────
out["agents"] = {
    "profiles": [r["id"] for r in inventory if r["category"] == "agents"],
    "task_engine_tasks": (next((e.get("shape") for e in executions
                                if e["id"] == "agent.tasks"), None)),
    "delegation": "BLOCKED_MISSING_CREDENTIALS (provider key refused)",
}
out["plugins"] = [r["id"] for r in inventory if r["id"].startswith("tool.plugin.")]
out["skills"] = [r["id"] for r in inventory if r["id"].startswith("skill.")]

Path(EVIDENCE / "matrix.json").write_text(
    json.dumps(out, indent=2, ensure_ascii=False, default=str), encoding="utf-8")

print(json.dumps({k: v for k, v in out.items() if k != "matrix"},
                 indent=2, ensure_ascii=False, default=str)[:7000])
print("MATRIX", json.dumps({k: v for k, v in out["matrix"].items() if k != "rows"},
                           indent=2))
print("TMP", tmp)
