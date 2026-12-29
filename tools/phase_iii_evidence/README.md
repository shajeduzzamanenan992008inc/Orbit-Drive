# Phase III evidence

Every file here was produced by a command that can be re-run. None of it is
typed by hand.

Environment for all of it: Ubuntu 24.04.5, x86_64, unprivileged container,
`python 3.15.2` (`.venv315`) unless the file name says otherwise, Qt 6.12.0
offscreen, ALSA `null` device, no provider API key, no Android toolchain.
Timestamps are inside each JSON.

| File | Produced by | Contains | Real / simulated |
|---|---|---|---|
| `environment.json` | `.venv315/bin/python tools/phase_iii_environment.py` | interpreters, uv, sysroot `.deb` list, `lib_map`, Qt probe (version, platform, screens, render size, WebEngine), audio probe (devices, host APIs), Android/Termux probe, installed packages | REAL probes |
| `dependency_matrix.json` | same script | all 46 `requirements.txt` lines resolved against 3.15.2 and 3.12.3 (92 rows) | REAL `uv` resolution; not an install |
| `capability_validation.json` | `.venv315/bin/python tools/phase_iii_audit.py` | 95 rows with status, impact class, reason, import check, test reference, and the full execution record (args, ok, verified, latency, error, text) | REAL handler executions |
| `capability_validation.md` | same script | the same 95 rows as a table | — |
| `audit_summary.json` | same script | counts, cleanups, backup files removed, 38 denial probes, audit-chain check | REAL |
| `pytest_py315_final2.xml` | `.venv315/bin/python -m pytest -q --continue-on-collection-errors --junitxml=…` | 709 passed, 9 failed, 0 errors, 0 skipped | REAL |
| `pytest_py312_final4.xml` | same with `.venv` | 709 passed, 9 failed, 0 errors, 0 skipped | REAL |
| `pytest_py315_run3.xml`, `pytest_py315_qt.xml`, `pytest_py312_final*.xml` | earlier runs in this phase | kept to show the change as Qt, PortAudio and the assets were fixed | REAL, superseded |
| `generated/` | the audit | `phase3.docx` (real Word file written by the handler), `probe.png` (input for the conversion), `probe_note.txt` | REAL |
| `.evidence/qt_offscreen_py315.png` | Qt probe | the actual rendered `QLabel` pixmap | REAL (offscreen) |

## Commands

```bash
source tools/phase_iii_env.sh
.venv315/bin/python tools/phase_iii_environment.py
.venv315/bin/python tools/phase_iii_audit.py
.venv315/bin/python -m pytest -q --continue-on-collection-errors \
    --junitxml=tools/phase_iii_evidence/pytest_py315_final2.xml
.venv/bin/python -m pytest -q --continue-on-collection-errors \
    --junitxml=tools/phase_iii_evidence/pytest_py312_final4.xml
```

## What is not here, because it did not happen

- No APK, no `adb` output, no device log: no Android toolchain here.
- No microphone or speaker capture.
- No screenshot of the running desktop app: no window server.
