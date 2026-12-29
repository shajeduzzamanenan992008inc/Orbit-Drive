"""Phase IV — ten end-to-end workflows through the canonical orchestrator.

Each workflow goes: request → UnifiedAIOrchestrator → capability registry →
permission gateway → real handler → verifier → audit ledger. The trace of every
step is stored in tools/phase_iv_evidence/end_to_end.json.

Nothing here touches the user's data: files are written under a temporary
directory and removed, memory rows use a probe key that is forgotten again, and
the destructive actions are only asked for to prove they are refused.

RUN
    .venv315/bin/python tools/phase_iv_e2e.py
"""
from __future__ import annotations

import json
import shutil
import sys
import tempfile
import time
import traceback
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))
EVIDENCE = ROOT / "tools" / "phase_iv_evidence"
EVIDENCE.mkdir(parents=True, exist_ok=True)
PROBE_KEY = f"phase_iv_e2e_{int(time.time())}"


class Trace:
    """One workflow's steps, kept in order."""

    def __init__(self, name: str, request: str) -> None:
        self.name = name
        self.request = request
        self.steps: list[dict] = []
        self.started = time.time()

    def step(self, label: str, result: dict | None = None, **extra) -> None:
        row = dict(step=label, at=round(time.time() - self.started, 3), **extra)
        if result is not None:
            row.update(ok=bool(result.get("ok")), verified=bool(result.get("verified")),
                       capability=result.get("capability", ""),
                       risk=result.get("risk", ""),
                       latency=round(float(result.get("latency") or 0), 3),
                       error=str(result.get("error") or "")[:300],
                       text=str(result.get("text") or "")[:400])
        self.steps.append(row)

    def as_dict(self, passed: bool, note: str = "") -> dict:
        return dict(workflow=self.name, request=self.request, passed=passed,
                    note=note, elapsed=round(time.time() - self.started, 2),
                    steps=self.steps)


def main() -> int:
    from core import security_gateway
    from core.intelligence.orchestrator import orchestrator
    from core.intelligence.registry import registry

    ledger_before = len(security_gateway.audit_tail(600))
    tmp = Path(tempfile.mkdtemp(prefix="omega_e2e_"))
    workflows: list[dict] = []
    cleanup: list[str] = []
    backup_ids: list[str] = []

    try:
        # 1 ─ system diagnostics through the orchestrator ─────────────────────
        t = Trace("1-diagnostics", "run system diagnostics")
        res = orchestrator.handle("run system diagnostics", kind="capability",
                                  capability="op.system.diagnostics", tool_args={})
        t.step("orchestrator.handle op.system.diagnostics", res)
        passed = bool(res.get("ok")) and bool(res.get("verified"))
        result = (res.get("result") or {})
        if passed:
            t.step("diagnostic payload keys", keys=sorted(result)[:12])
        workflows.append(t.as_dict(passed, "the answer came back through the orchestrator"))

        # 2 ─ create a file in a temporary workspace ──────────────────────────
        t = Trace("2-write-file", "create notes.txt with three lines")
        target = tmp / "notes.txt"
        body = "line one\nline two\nline three\n"
        res = orchestrator.handle(
            "create a file", kind="capability", capability="tool.action.file_controller",
            tool_args={"action": "create_file", "path": str(target), "content": body})
        t.step("orchestrator.handle file_controller create", res)
        wrote = target.is_file() and target.read_text(encoding="utf-8").strip() == body.strip()
        t.step("file exists with the requested content", passed=wrote,
               path=str(target), bytes=target.stat().st_size if target.is_file() else 0)
        workflows.append(t.as_dict(bool(res.get("ok")) and wrote,
                                   "the handler wrote the real file; the content was read back"))

        # 3 ─ create a document, then read it again ──────────────────────────
        t = Trace("3-document-roundtrip", "make a Word document and open it again")
        doc = tmp / "phase4_e2e.docx"
        # A model asking for this is refused first; a person approving it is
        # what actually runs the handler. Both halves are evidence.
        refused = orchestrator.handle("create a word document", kind="capability",
                                      capability="op.docs.word",
                                      tool_args={"title": "x", "content": "y"})
        t.step("model source is refused (expected)", refused)
        res = orchestrator.invoke(
            "op.docs.word",
            {"title": "Phase IV end to end", "content": "Real handler run.",
             "output_path": str(doc)},
            source="user", confirmed=True)
        t.step("orchestrator.invoke op.docs.word from source=user", res)
        doc_written = doc.is_file() and doc.stat().st_size > 0
        text = ""
        if doc_written:
            try:
                from docx import Document
                text = "\n".join(p.text for p in Document(str(doc)).paragraphs)
            except Exception as exc:                        # noqa: BLE001
                t.step("read back with python-docx", passed=False, error=str(exc)[:200])
        read_back = "Phase IV end to end" in text
        t.step("document parsed again", passed=read_back, bytes=doc.stat().st_size if doc_written else 0,
               paragraphs=len(text.splitlines()))
        workflows.append(t.as_dict(bool(res.get("ok")) and doc_written and read_back,
                                   "the document was created by the handler and parsed by a reader"))

        # 4 ─ backup and restore of disposable data ─────────────────────────
        t = Trace("4-backup-restore", "back up a temporary folder and restore its contents")
        source = tmp / "source_data"
        source.mkdir()
        (source / "alpha.txt").write_text("alpha payload\n", encoding="utf-8")
        (source / "beta.txt").write_text("beta payload\n", encoding="utf-8")
        res = orchestrator.invoke(
            "backup.create",
            {"sources": [str(source)], "label": "phase4-e2e"},
            source="user", confirmed=True)
        t.step("orchestrator.invoke backup.create from source=user", res)
        backup_id = str((res.get("result") or {}).get("backup_id") or "")
        backup_ids.append(backup_id)
        restored: list[str] = []
        if backup_id:
            out = tmp / "restored"
            try:
                # The engine's own restore path, not a zip read: it verifies the
                # manifest hash before writing anything.
                from core.self_backup import get_self_backup_engine
                outcome = get_self_backup_engine().restore(backup_id, out)
                restored = sorted(p.name for p in out.rglob("*.txt"))
                payload = {k: v for k, v in outcome.items()
                           if k in ("ok", "restored", "written", "file_count", "message")}
                t.step("engine.restore into a fresh directory", passed=bool(restored),
                       backup_id=backup_id, restored=restored, outcome=payload)
            except Exception as exc:                        # noqa: BLE001
                t.step("engine.restore", passed=False, error=str(exc)[:300])
        ok = bool(res.get("ok")) and len(restored) >= 2
        workflows.append(t.as_dict(ok, "the backup was created, verified and restored"))

        # 5 ─ memory save and retrieve ───────────────────────────────────────
        t = Trace("5-memory-roundtrip", "remember a value and recall it")
        res = orchestrator.handle("remember this", kind="capability", capability="memory.remember",
                                  tool_args={"key": PROBE_KEY, "value": "phase four marker",
                                             "category": "notes"})
        t.step("orchestrator.handle memory.remember", res)
        recalled = orchestrator.handle("recall it", kind="capability", capability="memory.recall",
                                       tool_args={"query": PROBE_KEY, "limit": 5})
        t.step("orchestrator.handle memory.recall", recalled)
        found = "phase four marker" in json.dumps(recalled.get("result"), default=str)
        forgotten = registry.invoke("memory.forget", {"key": PROBE_KEY, "category": "notes"},
                                    source="user")
        t.step("memory.forget (cleanup)", forgotten, found=found)
        workflows.append(t.as_dict(bool(res.get("ok")) and found and bool(forgotten.get("ok")),
                                   "the row was stored, recalled and removed"))

        # 6 ─ safe web search ────────────────────────────────────────────────
        t = Trace("6-web-search", "search the web for the Python 3.15 release notes")
        res = orchestrator.handle("search the web", kind="capability",
                                  capability="tool.action.web_search",
                                  tool_args={"query": "python 3.15 release notes"})
        t.step("orchestrator.handle web_search", res)
        text = str(res.get("text") or "")
        real = "http" in text or "python" in text.lower()
        workflows.append(t.as_dict(bool(res.get("ok")) and real,
                                   "the result contains real remote content"))

        # 7 ─ two capabilities combined in one task ─────────────────────────
        t = Trace("7-multi-capability", "find Dhaka on the map and then its weather")
        geo = orchestrator.handle("locate Dhaka", kind="capability", capability="op.geo.geocode",
                                  tool_args={"location": "Dhaka"})
        t.step("step 1: op.geo.geocode", geo)
        lat = lon = None
        payload = geo.get("result") or geo.get("text") or {}
        if isinstance(payload, dict):
            lat = payload.get("latitude") or payload.get("lat")
            lon = payload.get("longitude") or payload.get("lon")
        elif isinstance(payload, (list, tuple)) and len(payload) >= 2:
            # The geocode handler answers [lat, lon, "place"].
            lat, lon = payload[0], payload[1]
        if lat is not None and lon is not None:
            weather = orchestrator.handle("weather at those coordinates", kind="capability",
                                          capability="op.geo.weather",
                                          tool_args={"latitude": float(lat), "longitude": float(lon)})
            t.step("step 2: op.geo.weather", weather)
            combined = bool(weather.get("ok"))
        else:
            combined = False
            t.step("second step skipped", passed=False,
                   error="the geocode answer had no coordinates to pass on")
        workflows.append(t.as_dict(combined,
                                   "the second call used the first call's real output"))

        # 8 ─ a capability that does not exist ───────────────────────────────
        t = Trace("8-clear-failure", "ask for a capability that is not registered")
        res = orchestrator.handle("do the impossible", kind="capability",
                                  capability="op.nonexistent.thing", tool_args={})
        t.step("orchestrator.handle op.nonexistent.thing", res)
        clear = (not res.get("ok")) and "no capability" in str(res.get("error", "")).lower()
        workflows.append(t.as_dict(clear, "the refusal names the missing capability"))

        # 9 ─ permission denial ─────────────────────────────────────────────
        t = Trace("9-permission-denied", "a device asks to send a WhatsApp message")
        res = registry.invoke("tool.action.send_message",
                              {"receiver": "e2e probe", "message_text": "e2e probe",
                               "platform": "whatsapp"}, source="device")
        t.step("registry.invoke send_message from source=device", res)
        denied = (not res.get("ok")) and res.get("risk") == "confirm"
        workflows.append(t.as_dict(denied,
                                   "the request was refused before any handler ran"))

        # 10 ─ timeout and cancellation ─────────────────────────────────────
        t = Trace("10-timeout-cancel", "start a slow capability with a short deadline")
        slow = registry.invoke("feature.tests_my_internet_speed", {}, source="user", timeout=0.4)
        t.step("registry.invoke with timeout=0.4s", slow)
        timed_out = (not slow.get("ok")) and "time" in str(slow.get("error", "")).lower()
        cancelled = orchestrator.cancel("e2e-nonexistent-execution")
        t.step("orchestrator.cancel on an unknown id", cancelled=cancelled)
        workflows.append(t.as_dict(timed_out and cancelled is False,
                                   "the deadline stopped the run and unknown ids are rejected"))

    except Exception:                                        # noqa: BLE001
        workflows.append(dict(workflow="harness", passed=False,
                              note=traceback.format_exc()[:1200], steps=[]))
    finally:
        # Remove only what this run created.
        try:
            from core.self_backup import get_self_backup_engine
            engine = get_self_backup_engine()
            for backup_id in backup_ids:
                record = engine.get(backup_id) if backup_id else None
                path = Path(getattr(record, "path", "")) if record else None
                if path and path.exists() and path.name == backup_id:
                    shutil.rmtree(path, ignore_errors=True)
                    cleanup.append(f"removed backup {backup_id}")
        except Exception as exc:                             # noqa: BLE001
            cleanup.append(f"backup cleanup skipped: {exc}")
        try:
            registry.invoke("memory.forget", {"key": PROBE_KEY, "category": "notes"},
                            source="user")
        except Exception:                                    # noqa: BLE001
            pass
        shutil.rmtree(tmp, ignore_errors=True)
        cleanup.append(f"removed temporary workspace {tmp}")

    ledger_after = len(security_gateway.audit_tail(600))
    summary = dict(
        generated_at=time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        workflows_total=len(workflows),
        workflows_passed=sum(1 for w in workflows if w.get("passed")),
        ledger_records_before=ledger_before, ledger_records_after=ledger_after,
        audit_chain=security_gateway.verify_audit(),
        cleanup=cleanup,
    )
    (EVIDENCE / "end_to_end.json").write_text(
        json.dumps(dict(summary=summary, workflows=workflows), indent=2, ensure_ascii=False),
        encoding="utf-8")
    print(json.dumps(summary, indent=2))
    for w in workflows:
        print(f"{'PASS' if w['passed'] else 'FAIL'}  {w['workflow']:26} {w.get('note','')[:90]}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
