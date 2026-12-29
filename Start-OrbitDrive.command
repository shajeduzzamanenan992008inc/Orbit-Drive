#!/bin/zsh
set -eu
cd "${0:A:h}"
export PATH="$HOME/.local/bin:$HOME/Library/Android/sdk/platform-tools:/opt/homebrew/bin:$PATH"
if ! adb get-state >/dev/null 2>&1; then
  echo "Connect one authorized Android phone over USB or Wireless Debugging first."
  exit 1
fi
ORBITDRIVE_MCP_TOKEN="${ORBITDRIVE_MCP_TOKEN:-${SKYDIVE_MCP_TOKEN:-}}"
ORBITDRIVE_TOKEN_FILE="${ORBITDRIVE_TOKEN_FILE:-${SKYDIVE_TOKEN_FILE:-$HOME/.orbitdrive_token}}"
if [[ -z "$ORBITDRIVE_MCP_TOKEN" && ! -s "$ORBITDRIVE_TOKEN_FILE" && ! -s "$HOME/.skydive_token" ]]; then
  read -rs 'ORBITDRIVE_MCP_TOKEN?Paste your Orbit-Drive MCP token locally (hidden): '
  echo
  export ORBITDRIVE_MCP_TOKEN
  export SKYDIVE_MCP_TOKEN="$ORBITDRIVE_MCP_TOKEN"
fi
exec python3 antigem_live_listener.py "$@"
