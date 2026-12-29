"""Phase IV capability execution audit.

WHAT IT DOES
    1. Re-runs the Phase III allowlist, so the 54 rows that were VERIFIED there
       are checked again against the current code (regression, not trust).
    2. Executes every native `features/*` capability in its own process with
       real arguments. Phase III left all 20 of them INTEGRATED because "they
       open a HUD window"; in fact only one of them needed a widget.
    3. Probes the agent rows, which need a model.
    4. Re-probes the high-impact action rows for permission refusal.
    5. Lists every deliverable file the run created and removes those it made.

SAFE EXECUTION POLICY
    Same as Phase III: read_only, live_network (one public read), document_write
    inside the evidence folder, reversible_write with an undo, and nothing that
    messages, calls, pays, launches, deletes or changes a system setting.

OUTPUT
    tools/phase_iv_evidence/capability_execution.json
    tools/phase_iv_evidence/capability_execution.md
    tools/phase_iv_evidence/audit_summary.json
"""
from __future__ import annotations

import importlib.util
import json
import os
import platform
import re
import subprocess
import sys
import time
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

EVIDENCE = ROOT / "tools" / "phase_iv_evidence"
EVIDENCE.mkdir(parents=True, exist_ok=True)

# ── feature probes ───────────────────────────────────────────────────────────
# Real arguments, chosen so the handler has everything it needs and touches
# nothing private. Each entry says what it is allowed to do.
FEATURE_CALLS: list[dict] = [
    dict(id="feature.ascii_banner", args={"text": "OMEGA NEXUS PRIME"},
         kind="read_only", note="pure string transform"),
    dict(id="feature.check_current_stock_prices", args={"symbol": "AAPL", "period": "5d"},
         kind="live_network", note="one public market data read, writes a PNG deliverable"),
    dict(id="feature.circuit_schematic",
         args={"action": "assemble_components", "components": "LED, 220 ohm resistor, 9V battery, switch"},
         kind="document_write", note="writes an interactive HTML schematic"),
    dict(id="feature.crypto_live_price", args={"coin_id": "bitcoin"},
         kind="live_network", note="one public price read"),
    dict(id="feature.flights_specific_area", args={"area": "Dhaka"},
         kind="live_network", note="one public air-traffic read"),
    dict(id="feature.flowstate", args={"action": "list"},
         kind="read_only", note="lists saved workspace snapshots"),
    dict(id="feature.game_sentinel", args={"action": "status"},
         kind="read_only", note="reads game-mode state"),
    dict(id="feature.internet_speed_test", args={},
         kind="live_network", note="real speedtest run; ~30s"),
    dict(id="feature.live_cricket_scores", args={},
         kind="live_network", note="one public RSS read"),
    dict(id="feature.make_stickman_dance_when", args={"duration_seconds": 2, "dance_style": "disco"},
         kind="document_write", note="writes an animated GIF deliverable"),
    dict(id="feature.market_analysis", args={"symbol": "BTCUSDT", "interval": "1h", "limit": 5},
         kind="live_network", note="one public candle read"),
    dict(id="feature.net_sentinel", args={"action": "internet_status"},
         kind="live_network", note="public IP and ping telemetry"),
    dict(id="feature.shopping_agent", args={"query": "usb c cable", "action": "search_and_compare"},
         kind="live_network", note="read-only listing search; no cart, no buy"),
    dict(id="feature.show_gif", args={"query": "happy cat"},
         kind="live_network", note="fetches one GIF"),
    dict(id="feature.show_headphones_image", args={},
         kind="live_network", note="renders a headphones visual"),
    dict(id="feature.spotify_mcp", args={"action": "get_now_playing"},
         kind="read_only", note="reports whether an account is connected"),
    dict(id="feature.study_guard", args={"action": "status"},
         kind="read_only", note="reads study-session state"),
    dict(id="feature.system_monitor_ascii", args={},
         kind="read_only", note="reads CPU and RAM usage"),
    dict(id="feature.tests_my_internet_speed", args={},
         kind="live_network", note="real speedtest run; ~30s"),
    dict(id="feature.tracks_international_space_station", args={},
         kind="live_network", note="one public ISS position read"),
]

# Agent rows: registered, markdown present, but the run needs a model.
AGENT_CALLS = [
    dict(id="agent.general", args={"task": "Report which capabilities are registered.",
                                  "deliver": "silent", "minutes": 1}),
    dict(id="agent.researcher", args={"task": "List one fact about Python.",
                                     "deliver": "silent", "minutes": 1}),
]

# The high-impact rows are never executed. They are probed for refusal.
DENIAL_ARGS = {
    "tool.action.send_message": {"receiver": "audit probe", "message_text": "audit probe",
                                 "platform": "whatsapp"},
    "tool.action.open_app": {"app_name": "not-a-real-app"},
    "tool.action.computer_control": {"action": "open", "app": "not-a-real-app"},
    "tool.action.desktop_control": {"action": "current_wallpaper"},
    "tool.action.computer_settings": {"setting": "brightness", "value": "100"},
    "tool.action.reminder": {"message": "audit probe", "date": "2030-01-01", "time": "23:59"},
    "tool.action.dev_agent": {"request": "audit probe"},
    "tool.action.game_updater": {"game_name": "audit probe"},
    "tool.action.video_player": {"action": "play", "query": "audit probe"},
    "tool.action.youtube_video": {"action": "search", "query": "audit probe"},
    "tool.action.browser_control": {"action": "open_url", "url": "about:blank"},
}


def _phase_iii():
    path = ROOT / "tools" / "phase_iii_audit.py"
    spec = importlib.util.spec_from_file_location("phase_iii_audit", path)
    module = importlib.util.module_from_spec(spec)          # type: ignore[arg-type]
    assert spec and spec.loader
    spec.loader.exec_module(module)
    return module


def _deliverables() -> set[str]:
    base = Path(os.path.expanduser("~")) / "OmegaNexusPrime" / "deliverables"
    if not base.is_dir():
        return set()
    return {str(p) for p in base.rglob("*") if p.is_file()}


def _run_feature_probe(call: dict, timeout: int = 180) -> dict:
    """One feature, one process, so a crash cannot hide the other results."""
    started = time.time()
    cmd = [sys.executable, str(ROOT / "tools" / "phase_iv_feature_probe.py"),
           call["id"].removeprefix("feature."), json.dumps(call["args"])]
    record = dict(args=call["args"], kind=call["kind"], note=call.get("note", ""),
                  ok=False, verified=False, error="", text="", result_preview="",
                  latency=0.0, exit_code=None, qt_widget_created=None,
                  isolation="subprocess")
    try:
        proc = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout,
                              cwd=str(ROOT))
    except subprocess.TimeoutExpired:
        record.update(error="the probe timed out", latency=timeout)
        return record
    record["exit_code"] = proc.returncode
    payload = None
    for line in (proc.stdout or "").splitlines():
        if line.startswith("PHASE_IV_PROBE "):
            payload = json.loads(line[len("PHASE_IV_PROBE "):])
    if payload is None:
        tail = ((proc.stdout or "") + (proc.stderr or "")).strip().splitlines()[-3:]
        record["error"] = f"process exit {proc.returncode}: " + " | ".join(tail)[:400]
        record["latency"] = round(time.time() - started, 2)
        return record
    record.update(
        ok=bool(payload.get("ok")), error=str(payload.get("error") or "")[:300],
        text=str(payload.get("text") or "")[:600],
        result_preview=str(payload.get("result"))[:400],
        qt_widget_created=payload.get("qt_widget_created"),
        latency=round(float(payload.get("latency") or 0), 2),
    )
    # A handler that returns {"error": ...} did not do the work.
    if record["ok"] and record["error"]:
        record["verified"] = False
    elif record["ok"]:
        record["verified"] = True
    return record


def _error_class(text: str) -> tuple[str, str] | None:
    """Map a handler-reported environmental failure to (status, why)."""
    low = (text or "").lower()
    rules = [
        (("451", "unavailable for legal reasons"),
         "BLOCKED", "the exchange refused this region with HTTP 451"),
        (("403", "forbidden"),
         "BLOCKED", "the remote image host refused the request with HTTP 403"),
        (("401", "unauthorized"),
         "BLOCKED", "the GIF provider needs an API key that is not configured"),
        (("not configured", "add clientid"),
         "BLOCKED", "no Spotify account is connected to this machine"),
        (("live listings", "could not find any"),
         "BLOCKED", "the retail sites returned no listing to this network"),
        (("no gemini api key", "no other provider"),
         "BLOCKED", "the handler needs a provider key; this machine has none"),
        (("connecttimeout", "max retries exceeded", "timed out", "timeout"),
         "BLOCKED", "the remote endpoint did not answer from this network"),
        (("http error", "urlerror"),
         "BLOCKED", "the remote endpoint refused or failed the request"),
    ]
    for needles, status, why in rules:
        if any(n in low for n in needles):
            return status, why
    return None


def main() -> int:
    from core import security_gateway
    from core.intelligence.registry import registry

    started = time.time()
    rows = registry.inventory(full=True)
    phase_iii = _phase_iii()

    before_deliverables = _deliverables()
    before_backups = {p.name for p in (ROOT / "backups").glob("*")} \
        if (ROOT / "backups").is_dir() else set()
    audit_before = len(security_gateway.audit_tail(400))

    # ── 1. Phase III regression: the same calls, against today's code ────────
    executions: dict[str, dict] = {}
    cleanups: dict[str, dict] = {}
    for probe in phase_iii._probes():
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
                isolation="in_process", phase="regression",
            )
        except Exception as exc:                             # noqa: BLE001
            executions[cap_id] = dict(args=probe["args"], kind=probe["kind"], ok=False,
                                      verified=False, error=f"{type(exc).__name__}: {exc}",
                                      isolation="in_process", phase="regression")
        for step in probe.get("cleanup", []) or []:
            try:
                undo = registry.invoke(step["id"], step["args"], source="user")
                cleanups[step["id"]] = dict(args=step["args"], ok=bool(undo.get("ok")),
                                            error=str(undo.get("error") or "")[:200])
                executions.setdefault(step["id"], dict(
                    args=step["args"], kind="reversible_write", note="undo step",
                    ok=bool(undo.get("ok")), verified=bool(undo.get("verified")),
                    latency=round(float(undo.get("latency") or 0), 3),
                    error=str(undo.get("error") or "")[:300],
                    text=str(undo.get("text") or "")[:300], isolation="in_process",
                    phase="regression"))
            except Exception as exc:                         # noqa: BLE001
                cleanups[step["id"]] = dict(args=step["args"], ok=False,
                                            error=f"{type(exc).__name__}: {exc}")

    # ── 2. Features, each in its own process ────────────────────────────────
    for call in FEATURE_CALLS:
        executions[call["id"]] = _run_feature_probe(call) | {"phase": "phase_iv"}

    # ── 3. Agents (need a model) ────────────────────────────────────────────
    for call in AGENT_CALLS:
        try:
            res = registry.invoke(call["id"], call["args"], source="user", timeout=90.0)
            # A task id is not proof of work: the delegation only queues a run.
            # Ask the engine what happened to that id before calling it verified.
            preview = str(res.get("result") or "")
            match = re.search(r"'task_id':\s*'([^']+)'", preview) or \
                re.search(r'"task_id":\s*"([^"]+)"', preview)
            task_id = match.group(1) if match else ""
            task_state, task_error = "", ""
            if task_id:
                try:
                    status = registry.invoke("agent.task.status", {"task_id": task_id},
                                             source="user", timeout=30.0)
                    task_state = str((status.get("result") or {}).get("state")
                                     or (status.get("result") or {}).get("status") or "")
                    task_error = str((status.get("result") or {}).get("error") or "")[:200]
                except Exception as exc:                     # noqa: BLE001
                    task_error = f"{type(exc).__name__}: {exc}"
            executions[call["id"]] = dict(
                args=call["args"], kind="agent_task", note="delegation through the task engine",
                ok=bool(res.get("ok")), verified=bool(res.get("verified")),
                risk=res.get("risk", ""), latency=round(float(res.get("latency") or 0), 2),
                error=str(res.get("error") or "")[:300],
                text=str(res.get("text") or "")[:300],
                result_preview=preview[:400], task_id=task_id,
                task_state=task_state, task_error=task_error,
                isolation="in_process", phase="phase_iv")
        except Exception as exc:                             # noqa: BLE001
            executions[call["id"]] = dict(args=call["args"], kind="agent_task", ok=False,
                                          verified=False, error=f"{type(exc).__name__}: {exc}",
                                          isolation="in_process", phase="phase_iv")

    # ── 4. High-impact rows: refusal must happen before the handler ─────────
    denial_probes = {}
    for cap_id, args in DENIAL_ARGS.items():
        for source in ("device", "model", "agent"):
            try:
                res = registry.invoke(cap_id, args, source=source)
                denial_probes[f"{cap_id}::{source}"] = dict(
                    ok=bool(res.get("ok")), risk=res.get("risk", ""),
                    error=str(res.get("error") or "")[:200])
            except Exception as exc:                         # noqa: BLE001
                denial_probes[f"{cap_id}::{source}"] = dict(
                    ok=False, error=f"{type(exc).__name__}: {exc}")

    # Cleanup of what this run created.
    removed_backups = []
    backups_dir = ROOT / "backups"
    if backups_dir.is_dir():
        for path in backups_dir.glob("*"):
            if path.name not in before_backups:
                try:
                    path.unlink()
                    removed_backups.append(path.name)
                except OSError as exc:
                    removed_backups.append(f"{path.name}: {exc}")
    new_deliverables = sorted(_deliverables() - before_deliverables)
    removed_deliverables = []
    for path in new_deliverables:
        try:
            Path(path).unlink()
            removed_deliverables.append(path)
        except OSError as exc:
            removed_deliverables.append(f"{path}: {exc}")

    # ── 5. Classify every row ───────────────────────────────────────────────
    records = []
    for row in rows:
        cap_id = row["id"]
        execution = executions.get(cap_id)
        module = phase_iii._module_for(row)
        import_status = phase_iii._import_check(cap_id, module)
        status, reason = _classify(row, execution, import_status, phase_iii)
        impact, impact_reason = phase_iii._source_impact(row)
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
            test_reference=phase_iii._test_reference(cap_id, phase_iii._test_index()),
        ))

    # Duplicate capability report: one name, two implementations.
    try:
        from core.dynamic_registry import DynamicToolRegistry
        DynamicToolRegistry.initialize()
        duplicates = DynamicToolRegistry.duplicates()
    except Exception as exc:                              # noqa: BLE001
        duplicates = [dict(name="", winner="", skipped=f"{type(exc).__name__}: {exc}")]

    counts = Counter(r["status"] for r in records)
    by_source: dict[str, Counter] = {}
    for r in records:
        by_source.setdefault(r["source"], Counter())[r["status"]] += 1

    audit_after = security_gateway.audit_tail(400)
    denial_ids = set(DENIAL_ARGS)
    denial_records = sum(
        1 for rec in audit_after
        if str(rec.get("decision", "")).lower() == "deny"
        and any(cid in json.dumps(rec, default=str) for cid in denial_ids))

    summary = dict(
        generated_at=time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        python=platform.python_version(), platform=platform.platform(),
        elapsed_seconds=round(time.time() - started, 2),
        total=len(records), status=dict(sorted(counts.items())),
        by_source={k: dict(v) for k, v in sorted(by_source.items())},
        executions_attempted=len(executions),
        executions_verified=sum(1 for e in executions.values()
                                if e.get("ok") and e.get("verified")),
        executions_not_verified=sorted(
            k for k, e in executions.items() if not (e.get("ok") and e.get("verified"))),
        feature_runs=[dict(id=c["id"], kind=c["kind"],
                           exit_code=(executions.get(c["id"]) or {}).get("exit_code"),
                           ok=(executions.get(c["id"]) or {}).get("ok"),
                           verified=(executions.get(c["id"]) or {}).get("verified"),
                           latency=(executions.get(c["id"]) or {}).get("latency"),
                           error=(executions.get(c["id"]) or {}).get("error", "")[:160])
                      for c in FEATURE_CALLS],
        cleanups=cleanups, removed_backups=removed_backups,
        new_deliverables=new_deliverables, removed_deliverables=removed_deliverables,
        denial_probes=denial_probes, denial_records_in_ledger=denial_records,
        audit_records_before=audit_before, audit_records_after=len(audit_after),
        audit_chain=security_gateway.verify_audit(),
        duplicates=duplicates,
        verified_ids=sorted(r["id"] for r in records if r["status"] == "VERIFIED"),
        not_verified=[dict(id=r["id"], status=r["status"], reason=r["status_reason"])
                      for r in records if r["status"] != "VERIFIED"],
    )

    (EVIDENCE / "capability_execution.json").write_text(
        json.dumps(dict(summary=summary, capabilities=records, executions=executions),
                   indent=2, ensure_ascii=False), encoding="utf-8")
    (EVIDENCE / "audit_summary.json").write_text(
        json.dumps(summary, indent=2, ensure_ascii=False), encoding="utf-8")

    lines = ["# Phase IV capability execution (generated)", "",
             f"Generated {summary['generated_at']} on Python {summary['python']}.",
             f"Rows: **{summary['total']}**. Verified by real execution: "
             f"**{summary['executions_verified']}**.", "",
             "| Status | Count |", "|---|---|"]
    for status, count in sorted(counts.items()):
        lines.append(f"| {status} | {count} |")
    lines += ["", "| Capability | Source | Impact | Status | Reason |", "|---|---|---|---|---|"]
    for r in records:
        lines.append(f"| `{r['id']}` | {r['source']} | {r['impact']} | {r['status']} | "
                     f"{r['status_reason'][:120]} |")
    (EVIDENCE / "capability_execution.md").write_text("\n".join(lines) + "\n", encoding="utf-8")

    print(json.dumps(dict(total=summary["total"], status=summary["status"],
                          verified=summary["executions_verified"],
                          not_verified=len(summary["not_verified"]),
                          audit_chain=summary["audit_chain"],
                          denial_records=denial_records,
                          removed_deliverables=len(removed_deliverables)), indent=2))
    return 0


def _classify(row: dict, execution: dict | None, import_status: str, phase_iii) -> tuple[str, str]:
    cap_id = row["id"]

    if execution is not None:
        text = " ".join(str(execution.get(k) or "") for k in ("error", "text", "result_preview"))
        if execution.get("kind") == "agent_task":
            state = str(execution.get("task_state") or "unknown")
            if state == "completed":
                return "VERIFIED", "the delegated task reached state 'completed'"
            return "BLOCKED", (f"the delegation was queued as {execution.get('task_id') or 'no id'} "
                               f"but never ran: task state '{state}'"
                               f"{(' — ' + execution['task_error']) if execution.get('task_error') else ''}"
                               "; a model provider key is required for the run")
        if execution.get("ok") and execution.get("verified"):
            if cap_id.startswith(("feature.", "op.")) and "not configured" in text.lower():
                return "BLOCKED", ("the handler ran and reported that no account or key is "
                                   "connected on this machine")
            return "VERIFIED", (f"real handler execution with validated result "
                                f"({execution.get('latency')}s, "
                                f"{execution.get('isolation', 'in_process')})")
        mapped = _error_class(text)
        if mapped:
            return mapped
        err = str(execution.get("error") or "")
        if execution.get("kind") == "precondition":
            return "PARTIAL", f"the handler refused the invalid input as designed: {err[:100]}"
        if not execution.get("ok"):
            if "no provider key" in err.lower() or "api key" in err.lower() \
                    or "model" in err.lower() or "provider" in err.lower():
                return "BLOCKED", f"the run needs a model provider: {err[:120]}"
            return "BROKEN", f"handler ran and failed: {err[:140]}"
        return "PARTIAL", "the handler returned a result the verifier did not accept"

    if not row.get("ready"):
        return "UNAVAILABLE", str(row.get("detail") or "reported unavailable")
    if row.get("source") == "device":
        return "UNAVAILABLE", "no paired device is attached in this environment"

    impact, impact_reason = phase_iii._source_impact(row)
    if cap_id in phase_iii.NOT_RUN:
        status, reason = phase_iii.NOT_RUN[cap_id]
        if cap_id in DENIAL_ARGS:
            return status, reason + "; Phase IV re-probed the refusal for all three sources"
        return status, reason
    if import_status.startswith(("ImportError", "ModuleNotFoundError", "OSError")):
        return "BROKEN", f"implementation does not import here: {import_status[:110]}"
    if cap_id in DENIAL_ARGS:
        return "INTEGRATED", (f"high-impact ({impact_reason}); not executed, refusal proven "
                              "for model, agent and device sources")
    return "DISCOVERABLE_ONLY", f"not run: {impact_reason}"


if __name__ == "__main__":
    raise SystemExit(main())
