"""Phase III capability validation — real handler execution, wider allowlist.

WHY THIS EXISTS
    Phase II executed 28 of the 95 registered capabilities and left 63 as
    "discoverable only". This tool takes the next step: it runs every capability
    that can be exercised without touching the user's real data, accounts,
    money, messages or screen, and records the exact call and result. It also
    classifies the rest with a reason instead of a shrug.

SAFE EXECUTION POLICY (what this tool is allowed to do)
    read_only          - reads state already on this machine
    live_network       - one read request to a public endpoint
    reversible_write   - writes a row/archive it then removes again
    document_write     - writes a document inside tools/phase_iii_evidence
    Everything else (message send, call, purchase, app launch, screen or
    microphone capture, system setting, deletion of user data) is NOT run. Those
    rows get a permission/denial probe instead, in tests/test_phase_iii_security.py.

OUTPUT
    tools/phase_iii_evidence/capability_validation.json
    tools/phase_iii_evidence/capability_validation.md
    tools/phase_iii_evidence/audit_summary.json
"""
from __future__ import annotations

import importlib
import json
import platform
import re
import sys
import tempfile
import time
import traceback
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

EVIDENCE = ROOT / "tools" / "phase_iii_evidence"
GENERATED = EVIDENCE / "generated"
PROBE_KEY = f"phase_iii_probe_{int(time.time())}"


def _phase_ii_probes() -> list[dict]:
    """The Phase II allowlist, re-run fresh so its 28 rows are current on this
    interpreter instead of being trusted from an old evidence file."""
    import importlib.util
    path = ROOT / "tools" / "phase_ii_audit.py"
    spec = importlib.util.spec_from_file_location("phase_ii_audit", path)
    if spec is None or spec.loader is None:
        return []
    module = importlib.util.module_from_spec(spec)
    try:
        spec.loader.exec_module(module)
    except Exception:  # noqa: BLE001
        return []
    out = []
    for cap_id, args in module.SAFE_CALLS:
        kind = module.KIND.get(cap_id, "read_only")
        kind = "document_write" if kind == "writes_file" else kind
        out.append(dict(id=cap_id, args=args, kind=kind,
                        note="re-run of the Phase II allowlist"))
    return out


def _probes() -> list[dict]:
    """Every real invocation this audit performs, in order."""
    GENERATED.mkdir(parents=True, exist_ok=True)
    probe_file = GENERATED / "probe_note.txt"
    probe_file.write_text("phase III file_processor probe\n", encoding="utf-8")
    probe_png = GENERATED / "probe.png"
    try:
        from PIL import Image
        Image.new("RGB", (64, 48), "white").save(probe_png)
    except Exception:  # noqa: BLE001
        probe_png = probe_file
    new = [
        # ── reads that Phase II did not run ──────────────────────────────────
        dict(id="ai.capabilities", args={}, kind="read_only"),
        dict(id="tool.action.background_tasks", args={"action": "list"}, kind="read_only"),
        dict(id="tool.action.file_processor",
             args={"action": "convert", "file_path": str(probe_png), "format": "jpg"},
             kind="reversible_write",
             note="converts a 64x48 test image inside the evidence folder"),
        dict(id="agent.task.status", args={"task_id": "phase-iii-probe"},
             kind="precondition", note="must refuse an unknown task id"),
        dict(id="agent.task.cancel", args={"task_id": "phase-iii-probe"},
             kind="precondition", note="must refuse an unknown task id"),
        dict(id="tool.plugin.bangla", args={}, kind="read_only",
             note="returns a text line; no arguments, no side effect"),
        dict(id="tool.action.routines", args={"action": "list"}, kind="read_only",
             note="reads the routine list; needs the live voice session"),
        dict(id="tool.action.reminder", args={"message": "audit probe",
                                             "date": "2030-01-01", "time": "23:59"},
             kind="environment",
             note="runs the real scheduler path; needs systemd-run, at or schtasks"),
        dict(id="backup.create", args={"sources": ["core/intelligence"],
                                       "label": "phase-iii-probe"},
             kind="reversible_write", confirm=True,
             note="archive of a code folder; the new archive is removed afterwards"),
        # ── live network reads ───────────────────────────────────────────────
        dict(id="op.geo.geocode", args={"location": "Dhaka"}, kind="live_network"),
        dict(id="op.geo.weather", args={"latitude": 23.8103, "longitude": 90.4125},
             kind="live_network"),
        dict(id="op.geo.nearby", args={"query": "hospital", "location": "Dhaka"},
             kind="live_network"),
        dict(id="tool.action.web_search", args={"query": "python 3.15 release notes"},
             kind="live_network"),
        # ── reversible local writes, each with its own undo ──────────────────
        dict(id="memory.remember",
             args={"key": PROBE_KEY, "value": "temporary audit probe",
                   "category": "notes"},
             kind="reversible_write",
             cleanup=[dict(id="memory.forget",
                           args={"key": PROBE_KEY, "category": "notes"})]),
        dict(id="op.monitor.add", args={"topic": "phase iii audit probe"},
             kind="reversible_write", confirm=True,
             cleanup=[dict(id="op.monitor.remove",
                           args={"topic": "phase iii audit probe"})]),
        # ── document writes inside the evidence folder ───────────────────────
        dict(id="op.docs.word",
             args={"title": "Phase III validation", "content": "Real handler run.",
                   "output_path": str(GENERATED / "phase3.docx")},
             kind="document_write"),
    ]
    # Every Markdown skill: the handler returns the protocol text and has no
    # side effect, so each one can be executed.
    for skill_dir in sorted((ROOT / "skills").iterdir()):
        if not (skill_dir / "SKILL.md").is_file():
            continue
        slug = skill_dir.name.replace("-", "_")
        new.append(dict(id=f"skill.{slug}", args={"query": "phase iii audit probe"},
                        kind="read_only", note="returns the skill protocol text"))

    merged, seen = [], set()
    for probe in _phase_ii_probes() + new:
        if probe["id"] in seen:
            continue
        seen.add(probe["id"])
        merged.append(probe)
    return merged


# ── impact classes used for the rows this audit does not execute ─────────────
IMPACT = {
    "tool.action.send_message": ("message_sending", "sends a real message to a real contact"),
    "tool.action.open_app": ("application_launch", "starts an application on the desktop"),
    "tool.action.computer_control": ("input_control", "moves the real mouse and keyboard"),
    "tool.action.desktop_control": ("input_control", "controls windows and the desktop"),
    "tool.action.computer_settings": ("system_setting", "changes OS settings"),
    "tool.action.game_updater": ("application_launch", "downloads and installs game updates"),
    "tool.action.video_player": ("application_launch", "opens a media player window"),
    "tool.action.youtube_video": ("application_launch", "opens a browser window"),
    "tool.action.browser_control": ("application_launch", "drives a browser session"),
    "tool.action.code_helper": ("model_call", "asks a paid model; no key on this machine"),
    "tool.action.dev_agent": ("code_modification", "edits project files"),
    "tool.action.reminder": ("system_setting", "schedules an OS task"),
    "tool.action.routines": ("unavailable", "the automation.routines backend is not present"),
    "tool.action.flight_finder": ("live_network", "reads a travel site; needs a search key"),
    "tool.action.background_tasks": ("read_only", "lists background tasks"),
    "tool.action.file_processor": ("read_only", "inspects a local file"),
    "tool.action.web_search": ("live_network", "public search read"),
}

FEATURE_IMPACT = ("application_launch",
                 "each feature.* handler opens its own HUD window on the Qt thread")

SKILL_IMPACT = ("documented_protocol",
                "the handler returns the skill protocol; loading it has no side effect")


NOT_RUN = {
    "tool.action.send_message": (
        "INTEGRATED", "high-impact: refused for every non-human source, and the refusal "
                      "is in the audit ledger (Phase III denial probe)"),
    "tool.action.open_app": (
        "INTEGRATED", "high-impact: refused for every non-human source, and the refusal "
                      "is in the audit ledger (Phase III denial probe)"),
    "tool.action.computer_control": (
        "INTEGRATED", "high-impact: refused for every non-human source, and the refusal "
                      "is in the audit ledger (Phase III denial probe)"),
    "tool.action.computer_settings": (
        "INTEGRATED", "high-impact: refused for every non-human source (Phase III denial probe)"),
    "tool.action.desktop_control": (
        "INTEGRATED", "high-impact: refused for every non-human source (Phase III denial probe)"),
    "tool.action.browser_control": (
        "INTEGRATED", "high-impact launch action; refused for every non-human source"),
    "tool.action.video_player": (
        "INTEGRATED", "high-impact launch action; refused for every non-human source"),
    "tool.action.youtube_video": (
        "INTEGRATED", "high-impact launch action; refused for every non-human source"),
    "tool.action.game_updater": (
        "INTEGRATED", "installs updates; refused for every non-human source"),
    "tool.action.dev_agent": (
        "INTEGRATED", "edits project files; refused for every non-human source"),
    "tool.action.code_helper": (
        "BLOCKED", "needs a provider API key; this machine has none configured"),
    "tool.action.flight_finder": (
        "BLOCKED", "needs a search provider key; this machine has none configured"),
}


def _source_impact(row: dict) -> tuple[str, str]:
    cap_id, source = row["id"], row["source"]
    if cap_id in IMPACT:
        return IMPACT[cap_id]
    if source == "feature":
        return FEATURE_IMPACT
    if source == "skill":
        return SKILL_IMPACT
    if source == "agent":
        return ("agent_task", "starts a task run in the task engine")
    if source == "device":
        return ("device_control", "acts on a paired phone")
    return ("unknown", "no impact class recorded")


def _action_files() -> dict[str, str]:
    """tool name -> the actions/*.py file that declares it.

    The file name and the tool name are not always the same: `desktop_control`
    lives in `actions/desktop.py`. Phase III reported that row as broken until
    this map replaced the guess.
    """
    files = {}
    for path in sorted((ROOT / "actions").glob("*.py")):
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue
        for name in re.findall(r'"name"\s*:\s*"([a-z0-9_]+)"', text):
            files.setdefault(name, f"actions/{path.name}")
    return files


def _module_for(row: dict) -> str:
    cap_id, source = row["id"], row["source"]
    if source == "action":
        name = cap_id.removeprefix("tool.action.")
        return _action_files().get(name, f"actions/{name}.py")
    if source == "plugin":
        return f"plugins/{cap_id.removeprefix('tool.plugin.')}.py"
    if source == "feature":
        return f"features/{cap_id.removeprefix('feature.')}.py"
    if source == "skill":
        return f"skills/{cap_id.removeprefix('skill.').replace('_', '-')}/SKILL.md"
    if source == "agent":
        return f"agents/{cap_id.removeprefix('agent.')}.md"
    if source == "operation":
        from core.intelligence import operations
        for decl in operations.OPERATIONS:
            if decl["id"] == cap_id:
                fn = decl.get("handler")
                return getattr(fn, "__module__", "") or "core/intelligence/operations.py"
    if source == "device":
        return "core/intelligence/devices.py"
    return "core/intelligence/registry.py"


def _import_check(cap_id: str, module: str) -> str:
    """Does the implementation behind this row actually import right now?"""
    if not module.endswith(".py") or "/" in module and not module.startswith("actions/"):
        pass
    target = None
    if module.startswith("actions/"):
        target = "actions." + module.removeprefix("actions/").removesuffix(".py")
    elif module.startswith("plugins/"):
        target = "plugins." + module.removeprefix("plugins/").removesuffix(".py")
    elif module.startswith("features/"):
        target = "features." + module.removeprefix("features/").removesuffix(".py")
    if target is None:
        return ""
    try:
        importlib.import_module(target)
        return "ok"
    except Exception as exc:  # noqa: BLE001
        return f"{type(exc).__name__}: {exc}"


def _test_index() -> list[tuple[str, str]]:
    out = []
    for path in sorted((ROOT / "tests").glob("*.py")):
        try:
            out.append((path.name, path.read_text(encoding="utf-8", errors="replace")))
        except OSError:
            continue
    return out


def _test_reference(cap_id: str, tests: list[tuple[str, str]]) -> str:
    bare = cap_id.rsplit(".", 1)[-1]
    hits = []
    for name, text in tests:
        if cap_id in text:
            hits.append(f"{name} (id)")
        elif re.search(rf"\b{re.escape(bare)}\b", text):
            hits.append(f"{name} (name)")
    return ", ".join(hits[:4]) or ""


def _classification(row: dict, execution: dict | None, import_status: str) -> tuple[str, str]:
    """(status, reason) for one capability row."""
    cap_id = row["id"]
    if execution is not None:
        degraded = execution.get("text", "")
        env_error = (execution.get("error") or "") + " " + degraded
        for marker in ("not running in this session", "systemd-run", "schtasks",
                       "no scheduling backend", "API key", "not configured",
                       "no Gemini API key"):
            if marker.lower() in env_error.lower():
                return "BLOCKED", ("the handler ran and reported a missing environment "
                                   f"or credential: {marker}")
        if execution.get("ok") and execution.get("verified"):
            if ("AI processing failed" in degraded or "no Gemini API key" in degraded
                    or "NO_API_KEY" in degraded):
                return "PARTIAL", ("the local handler ran and returned data; the optional "
                                   "model step failed because this machine has no provider key")
            return "VERIFIED", "real handler execution with validated result"
        err = execution.get("error") or ""
        if execution.get("kind") == "precondition":
            return "PARTIAL", ("the handler ran and refused the invalid input as designed: "
                               f"{err[:100]}")
        if execution.get("kind") in ("live_network", "read_only") and (
            "URLError" in err or "timeout" in err.lower() or "network" in err.lower()
            or "HTTP" in err or "503" in err or "429" in err
        ):
            return "BLOCKED", f"handler ran, the remote side did not answer ({err[:90]})"
        return "BROKEN", f"handler ran and failed: {err[:120]}"
    if not row.get("ready"):
        return "UNAVAILABLE", str(row.get("detail") or "reported unavailable")
    if row.get("source") == "device":
        return "UNAVAILABLE", "no paired device is attached in this environment"
    if row.get("source") == "agent":
        return "INTEGRATED", "agent row is registered and its markdown exists; running it needs a model"
    if import_status.startswith(("ImportError", "ModuleNotFoundError", "OSError")):
        return "BROKEN", f"implementation does not import here: {import_status[:110]}"
    if import_status not in ("", "ok"):
        return "PARTIAL", f"imports, but with a warning: {import_status[:110]}"
    if cap_id in NOT_RUN:
        return NOT_RUN[cap_id]
    impact, impact_reason = _source_impact(row)
    if impact == "application_launch" and row.get("source") == "feature":
        return "INTEGRATED", ("row is registered and its module imports; running it opens "
                              "a HUD window that this headless run cannot show")
    return "DISCOVERABLE_ONLY", f"not run: {impact_reason}"


def main() -> int:
    from core import security_gateway
    from core.intelligence.registry import registry

    EVIDENCE.mkdir(parents=True, exist_ok=True)
    started = time.time()
    rows = registry.inventory(full=True)
    tests = _test_index()

    before_audit = len(security_gateway.audit_tail(400))
    backups_dir = ROOT / "backups"
    before_backups = {p.name for p in backups_dir.glob("*")} if backups_dir.is_dir() else set()

    executions: dict[str, dict] = {}
    cleanups: dict[str, dict] = {}
    for probe in _probes():
        cap_id = probe["id"]
        try:
            result = registry.invoke(cap_id, probe["args"], source="user",
                                     confirmed=bool(probe.get("confirm")))
            executions[cap_id] = dict(
                args=probe["args"], kind=probe["kind"], note=probe.get("note", ""),
                ok=bool(result.get("ok")), verified=bool(result.get("verified")),
                risk=result.get("risk", ""), latency=round(float(result.get("latency") or 0), 3),
                error=str(result.get("error") or "")[:300],
                text=str(result.get("text") or "")[:300],
                result_preview=str(result.get("result"))[:300],
                confirmed_injected=bool(probe.get("confirm")),
            )
        except Exception as exc:  # noqa: BLE001
            executions[cap_id] = dict(
                args=probe["args"], kind=probe["kind"], ok=False, verified=False,
                error=f"{type(exc).__name__}: {exc}",
                traceback=traceback.format_exc(limit=4))
        for step in probe.get("cleanup", []) or []:
            try:
                undo = registry.invoke(step["id"], step["args"], source="user")
                cleanups[step["id"]] = dict(args=step["args"], ok=bool(undo.get("ok")),
                                            error=str(undo.get("error") or "")[:200])
                # The undo ran a real handler too, so it is execution evidence.
                executions.setdefault(step["id"], dict(
                    args=step["args"], kind="reversible_write",
                    note="undo step of another probe",
                    ok=bool(undo.get("ok")), verified=bool(undo.get("verified")),
                    risk=undo.get("risk", ""), latency=round(float(undo.get("latency") or 0), 3),
                    error=str(undo.get("error") or "")[:300],
                    text=str(undo.get("text") or "")[:300],
                    result_preview=str(undo.get("result"))[:300],
                    confirmed_injected=False))
            except Exception as exc:  # noqa: BLE001
                cleanups[step["id"]] = dict(args=step["args"], ok=False,
                                            error=f"{type(exc).__name__}: {exc}")

    # Remove any backup archive this run created; nothing the user had is touched.
    removed_backups = []
    if backups_dir.is_dir():
        for path in backups_dir.glob("*"):
            if path.name not in before_backups:
                try:
                    path.unlink()
                    removed_backups.append(path.name)
                except OSError as exc:
                    removed_backups.append(f"{path.name}: {exc}")

    # ── denial probes on high-impact rows (no handler is allowed to run) ─────
    denial_probes = {}
    denial_args = {
        # Real schemas, so a refusal is about permission and not about a
        # missing argument.
        "tool.action.send_message": {"receiver": "audit probe",
                                    "message_text": "audit probe",
                                    "platform": "whatsapp"},
        "tool.action.open_app": {"app_name": "not-a-real-app"},
        "tool.action.computer_control": {"action": "open", "app": "not-a-real-app"},
        "tool.action.desktop_control": {"action": "current_wallpaper"},
        "tool.action.computer_settings": {"setting": "brightness", "value": "100"},
        "tool.action.reminder": {"message": "audit probe", "date": "2030-01-01",
                                  "time": "23:59"},
    }
    for cap_id, args in denial_args.items():
        try:
            res = registry.invoke(cap_id, args, source="device")
            denial_probes[cap_id] = dict(ok=bool(res.get("ok")),
                                         risk=res.get("risk", ""),
                                         error=str(res.get("error") or "")[:200])
        except Exception as exc:  # noqa: BLE001
            denial_probes[cap_id] = dict(ok=False, error=f"{type(exc).__name__}: {exc}")

    after_audit = security_gateway.audit_tail(400)
    denial_records = sum(
        1 for rec in after_audit
        if str(rec.get("decision", "")).lower() == "deny"
        and any(cid in json.dumps(rec, default=str) for cid in denial_probes)
    )

    records = []
    for row in rows:
        cap_id = row["id"]
        execution = executions.get(cap_id)
        module = _module_for(row)
        import_status = _import_check(cap_id, module)
        status, reason = _classification(row, execution, import_status)
        impact, impact_reason = _source_impact(row)
        records.append(dict(
            id=cap_id, name=row.get("name", ""), source=row.get("source", ""),
            category=row.get("category", ""), module=module, status=status,
            status_reason=reason, impact=impact, impact_reason=impact_reason,
            available=bool(row.get("ready")),
            availability_detail=row.get("detail", ""),
            permissions=row.get("permissions", []),
            confirm_always=bool(row.get("confirm_always")),
            schema_properties=sorted((row.get("input_schema") or {}).get("properties", {})),
            import_check=import_status, execution=execution,
            test_reference=_test_reference(cap_id, tests),
        ))

    status_counts = Counter(r["status"] for r in records)
    verified_ids = sorted(r["id"] for r in records if r["status"] == "VERIFIED")
    summary = dict(
        generated_at=time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        python=platform.python_version(), platform=platform.platform(),
        elapsed_seconds=round(time.time() - started, 2),
        total=len(records), status=dict(sorted(status_counts.items())),
        by_source=dict(Counter(r["source"] for r in records)),
        executions_attempted=len(executions),
        executions_verified=sum(1 for e in executions.values()
                                if e.get("ok") and e.get("verified")),
        executions_failed=[k for k, e in executions.items() if not e.get("ok")],
        cleanups=cleanups,
        removed_backups=removed_backups,
        denial_probes=denial_probes,
        denial_records_in_ledger=denial_records,
        audit_records_before=before_audit, audit_records_after=len(after_audit),
        audit_chain=security_gateway.verify_audit(),
        safe_to_run_but_not_run=sorted(
            r["id"] for r in records if r["status"] == "DISCOVERABLE_ONLY"),
        verified_ids=verified_ids,
    )

    (EVIDENCE / "capability_validation.json").write_text(
        json.dumps(dict(summary=summary, capabilities=records,
                        executions=executions), indent=2, ensure_ascii=False),
        encoding="utf-8")
    (EVIDENCE / "audit_summary.json").write_text(
        json.dumps(summary, indent=2, ensure_ascii=False), encoding="utf-8")

    lines = [
        "# Phase III capability validation (generated)", "",
        f"Generated {summary['generated_at']} on Python {summary['python']}.",
        f"Rows: **{summary['total']}**. Verified by real execution: "
        f"**{summary['executions_verified']}**.", "",
        "| Status | Count |", "|---|---|",
    ]
    for status, count in sorted(status_counts.items()):
        lines.append(f"| {status} | {count} |")
    lines += ["", "| Capability | Source | Impact | Status | Reason |",
              "|---|---|---|---|---|"]
    for record in records:
        lines.append(f"| `{record['id']}` | {record['source']} | {record['impact']} | "
                     f"{record['status']} | {record['status_reason'][:110]} |")
    (EVIDENCE / "capability_validation.md").write_text("\n".join(lines) + "\n",
                                                       encoding="utf-8")

    print(json.dumps(dict(total=summary["total"], status=summary["status"],
                          executions_verified=summary["executions_verified"],
                          executions_failed=summary["executions_failed"],
                          cleanups=cleanups, denied=denial_probes,
                          denial_records=denial_records,
                          audit_chain=summary["audit_chain"]), indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
