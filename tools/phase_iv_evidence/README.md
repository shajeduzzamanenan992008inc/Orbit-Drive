# Phase IV evidence

Every file here was produced by a command that can be re-run. Nothing is typed
by hand.

Environment for all of it: Ubuntu 24.04.5, x86_64, unprivileged container,
Python 3.15.2 (`.venv315`) unless the file name says otherwise, Qt 6.12.0
offscreen, ALSA `null` device, no provider API key, no Android toolchain, no
window server. Timestamps are inside each JSON.

| File | Produced by | Contains | Real / simulated |
|---|---|---|---|
| `capability_execution.json` | `.venv315/bin/python tools/phase_iv_audit.py` | 95 rows with status, impact, reason, import check and the full execution record (args, ok, verified, latency, error, text, isolation) | REAL handler executions |
| `capability_execution.md` | same | the same 95 rows as a table | — |
| `audit_summary.json` | same | counts, 55 refusal probes, duplicate features, deliverables created and removed, denial count, chain check | REAL |
| `end_to_end.json` | `.venv315/bin/python tools/phase_iv_e2e.py` | 10 workflows, every step with latency and outcome | REAL, in-process |
| `architecture.json` | `.venv315/bin/python tools/phase_iv_architecture.py` | orchestrator/registry/brain class inventory, 41 unrouted provider lines, local-only result, schema/permission completeness, duplicate list | REAL static + runtime |
| `performance.json` | `.venv315/bin/python tools/phase_iv_performance.py` | cold start, registry and execution latencies (min/median/p95/max), concurrency, timeout, memory growth | REAL measurements |
| `platform.json` | `.venv315/bin/python tools/phase_iv_platform.py` | Android toolchain probe and manifest facts, Termux link status and fail-closed test, audio devices, TTS no-device behaviour | REAL probes; no Android/voice run |
| `pytest_py315.xml` | `.venv315/bin/python -m pytest -q --continue-on-collection-errors --junitxml=…` | 736 passed, 0 failed, 0 errors, 0 skipped | REAL |
| `pytest_py312.xml` | `.venv/bin/python -m pytest … --junitxml=…` | 736 passed, 0 failed, 0 errors, 0 skipped | REAL |

## Commands

```bash
source tools/phase_iii_env.sh          # root-free Qt + audio runtime, offscreen
.venv315/bin/python tools/phase_iv_audit.py
.venv315/bin/python tools/phase_iv_e2e.py
.venv315/bin/python tools/phase_iv_architecture.py
.venv315/bin/python tools/phase_iv_performance.py
.venv315/bin/python tools/phase_iv_platform.py
.venv315/bin/python -m pytest -q --continue-on-collection-errors \
    --junitxml=tools/phase_iv_evidence/pytest_py315.xml
.venv/bin/python -m pytest -q --continue-on-collection-errors \
    --junitxml=tools/phase_iv_evidence/pytest_py312.xml
```

## What is not here, because it did not happen

- No APK, no `adb` output, no device log: no Android toolchain on this machine.
- No microphone or speaker capture, no live voice turn: no hardware, no key.
- No screenshot of the running desktop app: no window server.
- No commit, push or pull request.
