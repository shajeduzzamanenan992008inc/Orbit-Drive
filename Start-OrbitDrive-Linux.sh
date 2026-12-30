#!/usr/bin/env bash
# Orbit-Drive for Linux desktop launcher (runs linux/stage/orbit_drive_linux_boot.py).
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT/linux/stage"
export PYTHONPATH="$PWD${PYTHONPATH:+:$PYTHONPATH}"

if [[ -x "$ROOT/.venv/bin/python" ]]; then
  PY="$ROOT/.venv/bin/python"
else
  PY="${PYTHON:-python3}"
fi

exec "$PY" orbit_drive_linux_boot.py "$@"
