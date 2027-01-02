"""Orbit-Drive isolated Desktop/PC relay protocol (pure Python 3 stdlib).

Matches `app/src/main/java/ai/orbitdrive/agent/computeruse/CrossDeviceRelayClient.kt`
byte-for-byte on canonical HMAC-SHA256 signing format:
    f"{timestamp_sec}|{nonce}|{method.upper()}|{normalized_path}|{payload_json}"

Security guarantees:
- Constant-time HMAC-SHA256 verification (`hmac.compare_digest`).
- Replay protection via bounded nonce cache + timestamp skew window.
- Draft-First Desktop Safety Gate requiring explicit confirmation token for sensitive/destructive actions.
- Instant kill-switch blocking all command execution until explicitly reset.
- Redacted 40-entry step trace ring buffer (masks secrets, tokens, passwords, OTPs, keys).
- Opt-in clipboard handoff queue (rejects non-consented transfers).
- Multi-monitor normalized (0..1000) coordinate mapping.
"""

from __future__ import annotations

from collections import deque
from dataclasses import dataclass, field
import hashlib
import hmac
import re
import secrets
import threading
import time
from typing import Any

LOOPBACK_HOSTS = frozenset({"127.0.0.1", "localhost", "::1"})

HIGH_RISK_PATTERNS = (
    "send",
    "submit",
    "pay",
    "payment",
    "purchase",
    "buy",
    "transfer",
    "wire",
    "otp",
    "pin",
    "password",
    "passcode",
    "cvv",
    "delete",
    "remove",
    "erase",
    "wipe",
    "uninstall",
    "format",
    "factory reset",
    "shutdown",
    "reboot",
    "shell",
    "exec",
    "powershell",
    "bash",
    "cmd.exe",
    "sudo",
    "rm -rf",
    "mkfs",
    "drop table",
    "পাঠাও",
    "সেন্ড",
    "পেমেন্ট",
    "ডিলিট",
    "মুছে",
    "পাসওয়ার্ড",
    "ওটিপি",
    "পিন",
)

HARD_BLOCK_PATTERNS = (
    re.compile(r"(?i)\brm\s+-rf\s+/(?:\s|$|\*)"),
    re.compile(r"(?i)\brm\s+-rf\s+~(?:\s|$|/\*)"),
    re.compile(r"(?i)\bmkfs\."),
    re.compile(r"(?i)\bformat\s+c:"),
    re.compile(r"(?i)\bdrop\s+table\s+"),
    re.compile(r"(?i)\bdrop\s+database\s+"),
    re.compile(r":\(\)\{\s*:\|:&\s*\};:"),
)

_SECRET_SCRUB_PATTERNS = (
    re.compile(r"(?i)\b(AIza[0-9A-Za-z\-_]{16,})"),
    re.compile(r"(?i)\b(sk-[0-9A-Za-z\-_]{16,})"),
    re.compile(r"(?i)\b(bearer\s+)[0-9A-Za-z\.\-_]{10,}"),
    re.compile(r"(?i)((?:password|passcode|otp|pin|token|secret|api_key)\s*[:=]\s*)[^\s,\"']+"),
    re.compile(r"\b\d{6}\b"),
)


def generate_nonce(num_bytes: int = 16) -> str:
    size = max(12, min(32, int(num_bytes)))
    return secrets.token_hex(size)


def normalize_path(path: str) -> str:
    clean = path.strip() or "/"
    return clean if clean.startswith("/") else f"/{clean}"


def canonical_message(
    timestamp_sec: int,
    nonce: str,
    method: str,
    path: str,
    payload_json: str,
) -> str:
    return f"{int(timestamp_sec)}|{nonce}|{method.strip().upper()}|{normalize_path(path)}|{payload_json}"


def compute_hmac_sha256_hex(secret_token: str, message: str) -> str:
    if not secret_token or not secret_token.strip():
        raise ValueError("Relay pairing token must not be empty")
    return hmac.new(
        secret_token.encode("utf-8"),
        message.encode("utf-8"),
        hashlib.sha256,
    ).hexdigest()


def sign_envelope(
    secret_token: str,
    method: str,
    path: str,
    payload_json: str,
    timestamp_sec: int | None = None,
    nonce: str | None = None,
) -> dict[str, Any]:
    ts = int(time.time()) if timestamp_sec is None else int(timestamp_sec)
    nc = generate_nonce() if nonce is None else nonce
    msg = canonical_message(ts, nc, method, path, payload_json)
    sig = compute_hmac_sha256_hex(secret_token, msg)
    return {
        "timestamp_sec": ts,
        "nonce": nc,
        "method": method.strip().upper(),
        "path": normalize_path(path),
        "payload_json": payload_json,
        "signature_hex": sig,
    }


def is_loopback_host(host: str) -> bool:
    return host.strip().lower().strip("[]") in LOOPBACK_HOSTS


def validate_bind_security(host: str, tls_cert: str | None, tls_key: str | None) -> tuple[bool, str]:
    if is_loopback_host(host):
        return True, "Loopback bind allowed"
    if tls_cert and tls_key:
        return True, "Non-loopback bind protected by TLS"
    return (
        False,
        f"Refusing plaintext bind on non-loopback host '{host}'. Pass --tls-cert and --tls-key or bind to 127.0.0.1.",
    )


def redact_text(text: str, max_len: int = 160) -> str:
    out = str(text or "")
    for pat in _SECRET_SCRUB_PATTERNS:
        if pat.groups >= 1 and "bearer" in pat.pattern.lower():
            out = pat.sub(r"\1[REDACTED]", out)
        elif pat.groups >= 1 and ":" in pat.pattern:
            out = pat.sub(r"\1[REDACTED]", out)
        else:
            out = pat.sub("[REDACTED]", out)
    out = out.replace("\n", " ").replace("\r", " ").strip()
    if len(out) > max_len:
        return out[: max_len - 3] + "..."
    return out


@dataclass(frozen=True)
class MonitorBounds:
    origin_x: int
    origin_y: int
    width: int
    height: int
    name: str = "primary"


def map_normalized_to_monitor(x_norm: int, y_norm: int, monitor: MonitorBounds) -> tuple[int, int]:
    safe_w = max(1, int(monitor.width))
    safe_h = max(1, int(monitor.height))
    nx = max(0, min(1000, int(x_norm)))
    ny = max(0, min(1000, int(y_norm)))
    x = monitor.origin_x + min(safe_w - 1, max(0, int((nx / 1000.0) * safe_w)))
    y = monitor.origin_y + min(safe_h - 1, max(0, int((ny / 1000.0) * safe_h)))
    return x, y


@dataclass(frozen=True)
class SafetyDecision:
    decision: str  # "ALLOW" | "REQUIRE_HUMAN_CONFIRMATION" | "HARD_DENY"
    reason: str


def evaluate_desktop_safety(
    action: str,
    params: dict[str, Any] | None = None,
    confirm_token: str | None = None,
) -> SafetyDecision:
    params = params or {}
    combined = f"{action} {params.get('text', '')} {params.get('command', '')} {params.get('target', '')}".lower()
    for pat in HARD_BLOCK_PATTERNS:
        if pat.search(combined):
            return SafetyDecision("HARD_DENY", f"Hard-blocked destructive pattern: {pat.pattern}")

    is_sensitive = any(pat in combined for pat in HIGH_RISK_PATTERNS)
    if is_sensitive:
        if confirm_token and len(confirm_token.strip()) >= 8:
            return SafetyDecision("ALLOW", "Sensitive action explicitly confirmed")
        return SafetyDecision(
            "REQUIRE_HUMAN_CONFIRMATION",
            "Draft-First safety gate paused sensitive desktop action until confirmed",
        )
    return SafetyDecision("ALLOW", "Standard reversible desktop action")


@dataclass
class RelayState:
    secret_token: str
    max_skew_sec: int = 60
    max_traces: int = 40
    max_nonces: int = 2048
    max_clipboard: int = 16
    kill_switch_active: bool = False
    kill_reason: str = ""
    _lock: threading.Lock = field(default_factory=threading.Lock, repr=False)
    _nonces: dict[str, int] = field(default_factory=dict, repr=False)
    _traces: deque[dict[str, Any]] = field(init=False, repr=False)
    _clipboard: deque[dict[str, Any]] = field(init=False, repr=False)

    def __post_init__(self) -> None:
        if not self.secret_token or not self.secret_token.strip():
            raise ValueError("RelayState requires a non-empty secret_token")
        self._traces = deque(maxlen=self.max_traces)
        self._clipboard = deque(maxlen=self.max_clipboard)

    def _prune_nonces(self, now_sec: int) -> None:
        cutoff = now_sec - max(self.max_skew_sec * 2, 120)
        expired = [k for k, ts in self._nonces.items() if ts < cutoff]
        for k in expired:
            self._nonces.pop(k, None)
        while len(self._nonces) > self.max_nonces:
            oldest_key = next(iter(self._nonces))
            self._nonces.pop(oldest_key, None)

    def verify_request(
        self,
        timestamp_sec: int,
        nonce: str,
        method: str,
        path: str,
        payload_json: str,
        signature_hex: str,
        now_sec: int | None = None,
    ) -> tuple[bool, str]:
        now = int(time.time()) if now_sec is None else int(now_sec)
        if not nonce or len(nonce) < 16 or len(nonce) > 128:
            return False, "invalid_nonce"
        if abs(now - int(timestamp_sec)) > self.max_skew_sec:
            return False, "timestamp_out_of_window"
        msg = canonical_message(timestamp_sec, nonce, method, path, payload_json)
        expected = compute_hmac_sha256_hex(self.secret_token, msg)
        if not hmac.compare_digest(expected, str(signature_hex or "").strip().lower()):
            return False, "invalid_signature"
        with self._lock:
            self._prune_nonces(now)
            if nonce in self._nonces:
                return False, "replayed_nonce"
            self._nonces[nonce] = now
        return True, "ok"

    def trigger_kill(self, reason: str = "EMERGENCY_STOP") -> None:
        with self._lock:
            self.kill_switch_active = True
            self.kill_reason = redact_text(reason, max_len=120) or "EMERGENCY_STOP"
            self._traces.append(
                {
                    "ts": int(time.time()),
                    "event": "KILL_SWITCH",
                    "status": "STOPPED",
                    "detail": self.kill_reason,
                }
            )

    def reset_kill_local(self) -> None:
        with self._lock:
            self.kill_switch_active = False
            self.kill_reason = ""
            self._traces.append(
                {
                    "ts": int(time.time()),
                    "event": "KILL_RESET",
                    "status": "READY",
                    "detail": "Reset locally by user",
                }
            )

    def record_trace(self, event: str, status: str, detail: str) -> None:
        with self._lock:
            self._traces.append(
                {
                    "ts": int(time.time()),
                    "event": redact_text(event, 48),
                    "status": redact_text(status, 32),
                    "detail": redact_text(detail, 160),
                }
            )

    def list_traces(self) -> list[dict[str, Any]]:
        with self._lock:
            return list(self._traces)

    def enqueue_clipboard(self, text: str, direction: str, opt_in: bool) -> tuple[bool, str]:
        if opt_in is not True:
            self.record_trace("CLIPBOARD", "DENIED", "Rejected clipboard transfer without explicit opt_in")
            return False, "opt_in_required"
        clean_dir = direction.strip().lower()
        if clean_dir not in {"pc_to_phone", "phone_to_pc"}:
            return False, "invalid_direction"
        if len(text) > 16384:
            return False, "clipboard_too_large"
        with self._lock:
            entry = {
                "ts": int(time.time()),
                "direction": clean_dir,
                "length": len(text),
                "text": text,
            }
            self._clipboard.append(entry)
        self.record_trace("CLIPBOARD", "QUEUED", f"{clean_dir} ({len(text)} chars)")
        return True, "queued"

    def peek_clipboard(self, direction: str | None = None) -> list[dict[str, Any]]:
        with self._lock:
            if not direction:
                return list(self._clipboard)
            target = direction.strip().lower()
            return [e for e in self._clipboard if e["direction"] == target]
