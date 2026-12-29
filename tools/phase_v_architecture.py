"""Generate the Phase V architecture report without touching Phase IV evidence."""
from __future__ import annotations

import os
import runpy
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "tools" / "phase_v_evidence"
os.environ["OMEGA_PHASE_EVIDENCE_DIR"] = str(OUTPUT)
audit = runpy.run_path(str(ROOT / "tools" / "phase_iv_architecture.py"))
raise SystemExit(audit["main"]())
