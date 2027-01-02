"""Unit tests for desktop/relay_protocol.py (pure Python stdlib unittest)."""

from __future__ import annotations

import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from relay_protocol import (  # noqa: E402
    MonitorBounds,
    RelayState,
    canonical_message,
    compute_hmac_sha256_hex,
    evaluate_desktop_safety,
    map_normalized_to_monitor,
    redact_text,
    sign_envelope,
    validate_bind_security,
)


class RelayProtocolTest(unittest.TestCase):
    def setUp(self) -> None:
        self.token = "test-pairing-token-not-a-real-secret-0123456789"
        self.state = RelayState(secret_token=self.token, max_skew_sec=60)

    def test_hmac_sign_verify_and_tamper_rejection(self) -> None:
        payload = '{"device":"desktop","action":"move_cursor","params":{"x_norm":500,"y_norm":500}}'
        env = sign_envelope(self.token, "POST", "/command", payload, timestamp_sec=1_700_000_000)
        ok, reason = self.state.verify_request(
            env["timestamp_sec"],
            env["nonce"],
            env["method"],
            env["path"],
            env["payload_json"],
            env["signature_hex"],
            now_sec=1_700_000_005,
        )
        self.assertTrue(ok, reason)

        # Replay of identical nonce must be rejected.
        ok_replay, reason_replay = self.state.verify_request(
            env["timestamp_sec"],
            env["nonce"],
            env["method"],
            env["path"],
            env["payload_json"],
            env["signature_hex"],
            now_sec=1_700_000_006,
        )
        self.assertFalse(ok_replay)
        self.assertEqual(reason_replay, "replayed_nonce")

        # Tampered payload must fail signature check.
        ok_tamper, reason_tamper = self.state.verify_request(
            env["timestamp_sec"],
            env["nonce"] + "ab",
            env["method"],
            env["path"],
            payload.replace("500", "900"),
            env["signature_hex"],
            now_sec=1_700_000_006,
        )
        self.assertFalse(ok_tamper)
        self.assertEqual(reason_tamper, "invalid_signature")

    def test_timestamp_skew_rejected(self) -> None:
        env = sign_envelope(self.token, "GET", "/traces", "", timestamp_sec=1_700_000_000)
        ok, reason = self.state.verify_request(
            env["timestamp_sec"],
            env["nonce"],
            env["method"],
            env["path"],
            env["payload_json"],
            env["signature_hex"],
            now_sec=1_700_000_120,
        )
        self.assertFalse(ok)
        self.assertEqual(reason, "timestamp_out_of_window")

    def test_canonical_matches_kotlin_contract(self) -> None:
        msg = canonical_message(1700000000, "a1b2c3d4e5f60718", "post", "command", "{}")
        self.assertEqual(msg, "1700000000|a1b2c3d4e5f60718|POST|/command|{}")
        sig = compute_hmac_sha256_hex(self.token, msg)
        self.assertEqual(len(sig), 64)

    def test_bind_security_blocks_plain_non_loopback(self) -> None:
        ok_loop, _ = validate_bind_security("127.0.0.1", None, None)
        self.assertTrue(ok_loop)
        ok_lan_plain, _ = validate_bind_security("0.0.0.0", None, None)
        self.assertFalse(ok_lan_plain)
        ok_lan_tls, _ = validate_bind_security("0.0.0.0", "cert.pem", "key.pem")
        self.assertTrue(ok_lan_tls)

    def test_draft_first_safety_gate(self) -> None:
        self.assertEqual(evaluate_desktop_safety("type_draft", {"text": "Hello"}).decision, "ALLOW")
        self.assertEqual(
            evaluate_desktop_safety("send_email", {"text": "Invoice"}).decision,
            "REQUIRE_HUMAN_CONFIRMATION",
        )
        self.assertEqual(
            evaluate_desktop_safety("send_email", {"text": "Invoice"}, confirm_token="usr_ok_1234").decision,
            "ALLOW",
        )
        self.assertEqual(
            evaluate_desktop_safety("shell", {"command": "rm -rf /tmp/x"}).decision,
            "REQUIRE_HUMAN_CONFIRMATION",
        )
        self.assertEqual(
            evaluate_desktop_safety("shell", {"command": "rm -rf /"}).decision,
            "HARD_DENY",
        )
        self.assertEqual(
            evaluate_desktop_safety("type_draft", {"text": "পেমেন্ট পাঠাও"}).decision,
            "REQUIRE_HUMAN_CONFIRMATION",
        )

    def test_kill_switch_and_redacted_traces(self) -> None:
        self.state.record_trace("INPUT", "OK", "api_key=AIzaFakeKey123456789012345678 otp=482913")
        traces = self.state.list_traces()
        self.assertEqual(len(traces), 1)
        self.assertNotIn("AIzaFakeKey", traces[0]["detail"])
        self.assertNotIn("482913", traces[0]["detail"])

        self.state.trigger_kill("EMERGENCY_STOP")
        self.assertTrue(self.state.kill_switch_active)
        self.state.reset_kill_local()
        self.assertFalse(self.state.kill_switch_active)

    def test_multi_monitor_coordinate_mapping(self) -> None:
        secondary = MonitorBounds(origin_x=1920, origin_y=0, width=2560, height=1440, name="right")
        x, y = map_normalized_to_monitor(500, 500, secondary)
        self.assertEqual(x, 1920 + 1280)
        self.assertEqual(y, 720)
        x_max, y_max = map_normalized_to_monitor(1500, -100, secondary)
        self.assertEqual(x_max, 1920 + 2559)
        self.assertEqual(y_max, 0)

    def test_clipboard_requires_explicit_opt_in(self) -> None:
        ok_denied, status = self.state.enqueue_clipboard("hello", "pc_to_phone", opt_in=False)
        self.assertFalse(ok_denied)
        self.assertEqual(status, "opt_in_required")

        ok_yes, status_yes = self.state.enqueue_clipboard("hello", "pc_to_phone", opt_in=True)
        self.assertTrue(ok_yes)
        self.assertEqual(status_yes, "queued")
        self.assertEqual(len(self.state.peek_clipboard("pc_to_phone")), 1)

    def test_redact_text_masks_tokens_and_secrets(self) -> None:
        raw = "Bearer abcDEF1234567890 password=mySuperSecret sk-1234567890abcdef12345"
        clean = redact_text(raw)
        self.assertNotIn("mySuperSecret", clean)
        self.assertNotIn("sk-1234567890abcdef12345", clean)
        self.assertNotIn("abcDEF1234567890", clean)


if __name__ == "__main__":
    unittest.main()
