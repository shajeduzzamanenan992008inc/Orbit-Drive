#!/usr/bin/env python3
"""Orbit-Drive isolated Desktop/PC relay agent (pure Python 3 stdlib).

Defaults:
- Binds to `127.0.0.1:8787` (loopback only).
- Refuses non-loopback binds unless both `--tls-cert` and `--tls-key` are supplied.
- Reads pairing token from `ORBITDRIVE_RELAY_TOKEN` env var; if unset, generates a
  cryptographic ephemeral token and prints it once to stdout on startup.
- Enforces HMAC-SHA256 + timestamp + nonce replay protection on all mutating &
  sensitive endpoints (`/command`, `/clipboard`, `/traces`, `/kill`).
- Truthfully reports GUI backend availability (`pyautogui` / `xdotool`); runs safely
  in headless dry-run mode when no GUI backend is installed.
"""

from __future__ import annotations

import argparse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
import secrets
import shutil
import ssl
import sys
import time
from typing import Any

from relay_protocol import (
    MonitorBounds,
    RelayState,
    evaluate_desktop_safety,
    map_normalized_to_monitor,
    validate_bind_security,
)


def detect_gui_backend() -> dict[str, Any]:
    pyautogui_ok = False
    try:
        import pyautogui  # type: ignore  # noqa: F401
        pyautogui_ok = True
    except Exception:
        pyautogui_ok = False
    xdotool_ok = shutil.which("xdotool") is not None
    if pyautogui_ok:
        name = "pyautogui"
    elif xdotool_ok:
        name = "xdotool"
    else:
        name = "headless_noop"
    return {
        "backend": name,
        "backend_available": pyautogui_ok or xdotool_ok,
        "pyautogui": pyautogui_ok,
        "xdotool": xdotool_ok,
    }


def make_handler(state: RelayState, backend_info: dict[str, Any], default_monitor: MonitorBounds):
    class RelayHandler(BaseHTTPRequestHandler):
        server_version = "OrbitDriveDesktopRelay/1.0"

        def log_message(self, format: str, *args: Any) -> None:
            sys.stderr.write(f"[OrbitDriveRelay] {self.address_string()} - {format % args}\n")

        def _send_json(self, code: int, body: dict[str, Any]) -> None:
            raw = json.dumps(body, ensure_ascii=False).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(raw)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.end_headers()
            self.wfile.write(raw)

        def _read_body_str(self) -> tuple[bool, str]:
            try:
                length = int(self.headers.get("Content-Length", "0"))
            except ValueError:
                return False, ""
            if length < 0 or length > 65536:
                return False, ""
            if length == 0:
                return True, ""
            return True, self.rfile.read(length).decode("utf-8", errors="replace")

        def _authenticate(self, method: str, path: str, payload_json: str) -> tuple[bool, str]:
            ts_hdr = self.headers.get("X-OrbitDrive-Timestamp", "").strip()
            nonce = self.headers.get("X-OrbitDrive-Nonce", "").strip()
            sig = self.headers.get("X-OrbitDrive-Signature", "").strip()
            try:
                ts_val = int(ts_hdr)
            except ValueError:
                return False, "missing_or_invalid_timestamp"
            return state.verify_request(ts_val, nonce, method, path, payload_json, sig)

        def do_GET(self) -> None:
            path = self.path.split("?", 1)[0]
            if path == "/health":
                self._send_json(
                    200,
                    {
                        "ok": True,
                        "service": "orbitdrive_desktop_relay",
                        "kill_switch_active": state.kill_switch_active,
                        "kill_reason": state.kill_reason,
                        "monitor": {
                            "name": default_monitor.name,
                            "origin_x": default_monitor.origin_x,
                            "origin_y": default_monitor.origin_y,
                            "width": default_monitor.width,
                            "height": default_monitor.height,
                        },
                        **backend_info,
                    },
                )
                return

            if path == "/traces":
                ok, reason = self._authenticate("GET", path, "")
                if not ok:
                    self._send_json(401, {"ok": False, "error": reason})
                    return
                self._send_json(200, {"ok": True, "traces": state.list_traces()})
                return

            if path == "/clipboard":
                ok, reason = self._authenticate("GET", path, "")
                if not ok:
                    self._send_json(401, {"ok": False, "error": reason})
                    return
                self._send_json(200, {"ok": True, "items": state.peek_clipboard()})
                return

            self._send_json(404, {"ok": False, "error": "not_found"})

        def do_POST(self) -> None:
            path = self.path.split("?", 1)[0]
            body_ok, payload_json = self._read_body_str()
            if not body_ok:
                self._send_json(400, {"ok": False, "error": "invalid_content_length"})
                return

            auth_ok, auth_reason = self._authenticate("POST", path, payload_json)
            if not auth_ok:
                state.record_trace("AUTH", "REJECTED", f"{path}: {auth_reason}")
                self._send_json(401, {"ok": False, "error": auth_reason})
                return

            try:
                data = json.loads(payload_json) if payload_json else {}
                if not isinstance(data, dict):
                    raise ValueError("Payload must be a JSON object")
            except ValueError as exc:
                self._send_json(400, {"ok": False, "error": f"invalid_json: {exc}"})
                return

            if path == "/kill":
                reason = str(data.get("reason", "USER_TAKEOVER"))
                state.trigger_kill(reason)
                self._send_json(
                    200,
                    {"ok": True, "kill_switch_active": True, "kill_reason": state.kill_reason},
                )
                return

            if path == "/clipboard":
                ok, status = state.enqueue_clipboard(
                    text=str(data.get("text", "")),
                    direction=str(data.get("direction", "")),
                    opt_in=bool(data.get("opt_in", False)),
                )
                code = 200 if ok else 400
                self._send_json(code, {"ok": ok, "status": status})
                return

            if path == "/command":
                if state.kill_switch_active:
                    self._send_json(
                        423,
                        {"ok": False, "error": "kill_switch_active", "reason": state.kill_reason},
                    )
                    return

                action = str(data.get("action", "")).strip()
                params = data.get("params") if isinstance(data.get("params"), dict) else {}
                confirm_token = data.get("confirm_token")
                decision = evaluate_desktop_safety(
                    action=action,
                    params=params,
                    confirm_token=str(confirm_token) if confirm_token is not None else None,
                )
                if decision.decision == "HARD_DENY":
                    state.record_trace("COMMAND", "HARD_DENY", f"{action}: {decision.reason}")
                    self._send_json(
                        403,
                        {"ok": False, "decision": decision.decision, "reason": decision.reason},
                    )
                    return
                if decision.decision == "REQUIRE_HUMAN_CONFIRMATION":
                    state.record_trace("COMMAND", "PAUSED_CONFIRM", f"{action}: {decision.reason}")
                    self._send_json(
                        409,
                        {"ok": False, "decision": decision.decision, "reason": decision.reason},
                    )
                    return

                mapped_coords = None
                if "x_norm" in params and "y_norm" in params:
                    try:
                        mx, my = map_normalized_to_monitor(
                            int(params["x_norm"]),
                            int(params["y_norm"]),
                            default_monitor,
                        )
                        mapped_coords = {"x": mx, "y": my, "monitor": default_monitor.name}
                    except (TypeError, ValueError):
                        self._send_json(400, {"ok": False, "error": "invalid_coordinates"})
                        return

                dispatched = False
                execution_mode = "headless_dry_run"
                if backend_info["backend_available"]:
                    execution_mode = f"ready:{backend_info['backend']}"
                    dispatched = False  # Real pointer dispatch intentionally gated on explicit local desktop approval.

                state.record_trace("COMMAND", "ACCEPTED", f"{action} ({execution_mode})")
                self._send_json(
                    200,
                    {
                        "ok": True,
                        "decision": decision.decision,
                        "action": action,
                        "mapped_coords": mapped_coords,
                        "execution_mode": execution_mode,
                        "backend_available": backend_info["backend_available"],
                        "dispatched": dispatched,
                        "ts": int(time.time()),
                    },
                )
                return

            self._send_json(404, {"ok": False, "error": "not_found"})

    return RelayHandler


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Orbit-Drive Desktop/PC Relay Agent")
    parser.add_argument("--host", default="127.0.0.1", help="Bind host (default: 127.0.0.1)")
    parser.add_argument("--port", type=int, default=8787, help="Bind port (default: 8787)")
    parser.add_argument("--tls-cert", default=None, help="Path to TLS certificate (required for non-loopback)")
    parser.add_argument("--tls-key", default=None, help="Path to TLS private key (required for non-loopback)")
    parser.add_argument("--monitor-width", type=int, default=1920, help="Primary monitor width in px")
    parser.add_argument("--monitor-height", type=int, default=1080, help="Primary monitor height in px")
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    safe_bind, reason = validate_bind_security(args.host, args.tls_cert, args.tls_key)
    if not safe_bind:
        sys.stderr.write(f"[OrbitDriveRelay] SECURITY ERROR: {reason}\n")
        return 2

    token = os.environ.get("ORBITDRIVE_RELAY_TOKEN", "").strip()
    ephemeral = False
    if not token:
        token = secrets.token_urlsafe(32)
        ephemeral = True

    backend_info = detect_gui_backend()
    monitor = MonitorBounds(0, 0, max(1, args.monitor_width), max(1, args.monitor_height), "primary")
    state = RelayState(secret_token=token)
    handler = make_handler(state, backend_info, monitor)
    server = ThreadingHTTPServer((args.host, args.port), handler)

    scheme = "http"
    if args.tls_cert and args.tls_key:
        ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        ctx.minimum_version = ssl.TLSVersion.TLSv1_2
        ctx.load_cert_chain(certfile=args.tls_cert, keyfile=args.tls_key)
        server.socket = ctx.wrap_socket(server.socket, server_side=True)
        scheme = "https"

    print(f"[OrbitDriveRelay] Listening on {scheme}://{args.host}:{args.port}")
    print(f"[OrbitDriveRelay] GUI backend: {backend_info['backend']} (available={backend_info['backend_available']})")
    if ephemeral:
        print(f"[OrbitDriveRelay] Ephemeral session pairing token (shown once): {token}")
    else:
        print("[OrbitDriveRelay] Using ORBITDRIVE_RELAY_TOKEN from environment.")
    sys.stdout.flush()

    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\n[OrbitDriveRelay] Shutting down.")
    finally:
        server.server_close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
