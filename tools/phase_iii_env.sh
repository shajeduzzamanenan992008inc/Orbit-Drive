#!/usr/bin/env bash
# Local, root-free Qt and audio runtime for this container.
#
# This image ships no Qt system libraries and no PortAudio. Instead of installing
# packages system-wide (no root here), the .debs are unpacked into
# .apt/sysroot and pointed at with the environment below. Nothing outside the
# project is modified.
#
# Usage:  source tools/phase_iii_env.sh
#         .venv315/bin/python -m pytest -q
#
# To rebuild .apt/sysroot from an empty checkout:
#   python3 -m venv .bootstrap && .bootstrap/bin/pip install uv
#   .bootstrap/bin/python .apt/fetch_indices.py     # Packages indices
#   .bootstrap/bin/python .apt/resolve_libs.py \
#       libEGL.so.1 libGL.so.1 libX11.so.6 libdbus-1.so.3 libfontconfig.so.1 \
#       libfreetype.so.6 libglib-2.0.so.0 libgthread-2.0.so.0 libxkbcommon.so.0 \
#       libportaudio.so.2
#   .bootstrap/bin/python .apt/fix_qt_deps.py       # walks the whole Qt lib set

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SYSROOT="$ROOT/.apt/sysroot"
LIBDIR="$SYSROOT/usr/lib/x86_64-linux-gnu"

if [ -d "$LIBDIR" ]; then
  export LD_LIBRARY_PATH="$LIBDIR:$LIBDIR/pulseaudio:${LD_LIBRARY_PATH:-}"
  # ctypes.util.find_library() builds a test program with gcc -lportaudio, so the
  # unversioned symlink in the sysroot must be on gcc's search path.
  export LIBRARY_PATH="$LIBDIR:${LIBRARY_PATH:-}"
  if [ -f "$SYSROOT/etc/fonts/fonts.conf" ]; then
    export FONTCONFIG_PATH="$SYSROOT/etc/fonts"
    export FONTCONFIG_FILE="$SYSROOT/etc/fonts/fonts.conf"
  fi
fi

# No sound card: define one ALSA null device so PortAudio can initialise instead
# of aborting. Nothing is recorded or played.
if [ -f "$ROOT/.apt/asoundrc" ]; then
  export ALSA_CONFIG_PATH="$ROOT/.apt/asoundrc"
fi

# No display in this container: Qt renders through the offscreen platform plugin.
export QT_QPA_PLATFORM="${QT_QPA_PLATFORM:-offscreen}"
export XDG_RUNTIME_DIR="${XDG_RUNTIME_DIR:-$ROOT/.runtime}"
mkdir -p "$XDG_RUNTIME_DIR"
chmod 700 "$XDG_RUNTIME_DIR" 2>/dev/null || true
