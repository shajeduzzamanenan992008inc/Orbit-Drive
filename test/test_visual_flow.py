import importlib.util
import tempfile
import unittest
from unittest.mock import patch, Mock
import sys
from pathlib import Path
_ROOT = str(Path(__file__).resolve().parent.parent)
if _ROOT not in sys.path:
    sys.path.insert(0, _ROOT)
import antigem_live_listener as bridge

class FlowTest(unittest.TestCase):
    def test_private_output_only(self):
        def renderer(command, cwd, **kw):
            self.assertIn("orbitdrive_generate", command[-1])
            self.assertIn("photosynthesis", command[-1])
            (Path(cwd) / "illustration.png").write_bytes(b"\x89PNG\r\n\x1a\n")
            return Mock(returncode=0, stdout="Plants use light to make sugars.")
        with patch.object(bridge.subprocess, "run", side_effect=renderer), \
             patch.object(bridge, "_encode_illustration_jpeg", return_value="data:image/jpeg;base64,/9j/AAA") as encode:
            reply = bridge.flow_illustration("en|photosynthesis")
            encode.assert_called_once()
            self.assertEqual(reply, "data:image/jpeg;base64,/9j/AAA\nPlants use light to make sugars.")

    @unittest.skipUnless(importlib.util.find_spec("PIL"), "Pillow not installed (optional visual dependency)")
    def test_illustration_jpeg_encoding(self):
        from PIL import Image
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "illustration.png"
            Image.new("RGB", (64, 32), "green").save(path)
            data_url = bridge._encode_illustration_jpeg(path)
        self.assertTrue(data_url.startswith("data:image/jpeg;base64,/9j/"))

    def test_no_render_no_success(self):
        with patch.object(bridge.subprocess,"run",return_value=Mock(returncode=0,stdout="queued")) as run:
            self.assertEqual("",bridge.flow_illustration("fr|topic"))
            run.assert_not_called()
            self.assertEqual("",bridge.flow_illustration("en|topic"))

    def test_flow_failure_returns_correlated_empty_reply(self):
        with patch.object(bridge,"OrbitDriveKeepAliveClient") as client, patch.object(bridge,"flow_illustration",side_effect=TimeoutError):
            bridge.deliver_visual("http://localhost", "test", {"id":"v1","source":"flow_illustration","text":"en|topic"})
            client.return_value.call_tool.assert_called_once_with("send_reply",{"visual_request_id":"v1","text":"","speak":False})
