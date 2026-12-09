"""Behavior checks for the local OAuth setup tool; Google token exchange is stubbed."""
import contextlib
import importlib.util
import io
import json
import os
from pathlib import Path
import stat
import tempfile
import threading
import time
import unittest
from unittest.mock import patch
from urllib.parse import parse_qs, urlsplit
from urllib.request import urlopen
from urllib.error import HTTPError

spec = importlib.util.spec_from_file_location("google_meet_oauth", Path(__file__).with_name("google-meet-oauth.py"))
oauth = importlib.util.module_from_spec(spec)
spec.loader.exec_module(oauth)


class GoogleMeetOAuthTest(unittest.TestCase):
    def test_authorization_requests_offline_access_and_pkce(self):
        query = parse_qs(urlsplit(oauth.authorization_url("client-id", "state", "a" * 43)).query)
        self.assertEqual(["https://www.googleapis.com/auth/meetings.space.created"], query["scope"])
        self.assertEqual(["offline"], query["access_type"])
        self.assertEqual(["consent"], query["prompt"])
        self.assertEqual(["S256"], query["code_challenge_method"])
        self.assertEqual(["http://127.0.0.1:8765/callback"], query["redirect_uri"])
        self.assertNotIn("client_secret", query)
        self.assertNotEqual(["a" * 43], query["code_challenge"])

    def callback(self, suffix, host=None):
        with oauth.CallbackServer("expected", port=0) as server:
            def send():
                try:
                    import http.client
                    connection = http.client.HTTPConnection("127.0.0.1", server.server_port, timeout=2)
                    headers = {} if host is None else {"Host": host}
                    connection.request("GET", suffix, headers=headers)
                    connection.getresponse().read()
                    connection.close()
                except OSError:
                    pass
            sender = threading.Thread(target=send)
            sender.start()
            try:
                return server.wait(timeout=0.15)
            finally:
                sender.join(timeout=2)

    def test_valid_callback_returns_only_authorization_code(self):
        self.assertEqual("auth-code", self.callback("/callback?state=expected&code=auth-code"))

    def test_wrong_missing_duplicate_state_and_wrong_host_never_authorize(self):
        for suffix in ["/callback?code=stolen", "/callback?state=wrong&code=stolen",
                       "/callback?state=expected&state=wrong&code=stolen", "/other?state=expected&code=stolen"]:
            with self.subTest(suffix=suffix):
                with self.assertRaises(oauth.SetupError):
                    self.callback(suffix)
        with self.assertRaises(oauth.SetupError):
            self.callback("/callback?state=expected&code=stolen", "attacker.example")

    def test_declined_consent_and_callback_timeout_are_safe(self):
        with self.assertRaises(oauth.SetupError) as caught:
            self.callback("/callback?state=expected&error=access_denied&error_description=private")
        self.assertNotIn("private", str(caught.exception))
        with oauth.CallbackServer("state", port=0) as server:
            with self.assertRaises(oauth.SetupError):
                server.wait(timeout=0.01)

    def test_exchange_uses_code_verifier_and_returns_refresh_token(self):
        def answer(request, timeout):
            form = parse_qs(request.data.decode())
            self.assertEqual("https://oauth2.googleapis.com/token", request.full_url)
            self.assertEqual(["authorization_code"], form["grant_type"])
            self.assertEqual(["verifier"], form["code_verifier"])
            self.assertEqual(["private-secret"], form["client_secret"])
            self.assertEqual(10, timeout)
            return contextlib.closing(io.BytesIO(b'{"refresh_token":"private-refresh","access_token":"access"}'))
        with patch.object(oauth, "open_token_request", side_effect=answer):
            self.assertEqual("private-refresh", oauth.exchange_code("code", "verifier", "id", "private-secret"))

    def test_exchange_failure_never_exposes_google_response(self):
        with patch.object(oauth, "open_token_request", side_effect=ValueError("private-secret")):
            with self.assertRaises(oauth.SetupError) as caught:
                oauth.exchange_code("code", "verifier", "id", "private-secret")
            self.assertNotIn("private", str(caught.exception))
            self.assertTrue(caught.exception.__suppress_context__)

    def test_file_is_private_and_existing_file_is_never_overwritten(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "meet.json"
            oauth.write_token_file(path, "private-refresh")
            self.assertEqual({"refresh_token": "private-refresh"}, json.loads(path.read_text()))
            if os.name != "nt":
                self.assertEqual(0, stat.S_IMODE(path.stat().st_mode) & 0o077)
            with self.assertRaises(oauth.SetupError):
                oauth.write_token_file(path, "replacement")
            self.assertEqual("private-refresh", json.loads(path.read_text())["refresh_token"])

    def test_secret_is_not_written_if_permissions_fail_or_output_is_in_repo(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "meet.json"
            with patch.object(oauth, "open_private_file", side_effect=OSError("cannot restrict")):
                with self.assertRaises(oauth.SetupError):
                    oauth.write_token_file(path, "private-refresh")
            self.assertFalse(path.exists())
        with self.assertRaises(oauth.SetupError):
            oauth.write_token_file(Path(__file__).with_name("never-write-token.json"), "private-refresh")

    @unittest.skipUnless(os.name == "nt", "Windows atomic ACL and sharing test")
    def test_windows_private_file_cannot_be_opened_by_a_reader_before_first_write(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "atomic.json"
            with oauth.open_private_file(path) as stream:
                with self.assertRaises(PermissionError):
                    with path.open("rb"):
                        pass
                stream.write("private-refresh")
            self.assertEqual("private-refresh", path.read_text())

    def test_main_does_not_print_token_and_error_does_not_create_output(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "meet.json"
            stdout, stderr = io.StringIO(), io.StringIO()
            env = {"GOOGLE_MEET_CLIENT_ID": "id", "GOOGLE_MEET_CLIENT_SECRET": "private-secret"}
            with patch.dict(os.environ, env), patch.object(oauth, "receive_authorization", return_value="code"), \
                 patch.object(oauth, "exchange_code", return_value="private-refresh"), \
                 contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
                self.assertEqual(0, oauth.main(["--output", str(path)]))
            self.assertNotIn("private-refresh", stdout.getvalue() + stderr.getvalue())
            self.assertEqual("private-refresh", json.loads(path.read_text())["refresh_token"])
            failed = Path(directory) / "failed.json"
            with patch.dict(os.environ, env), patch.object(oauth, "receive_authorization", side_effect=oauth.SetupError("Consent failed")), \
                 contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
                self.assertEqual(1, oauth.main(["--output", str(failed)]))
            self.assertFalse(failed.exists())


if __name__ == "__main__":
    unittest.main()
