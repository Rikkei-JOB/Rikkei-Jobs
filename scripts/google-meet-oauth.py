#!/usr/bin/env python3
"""One-time operator OAuth consent for the shared Google recruiting account."""
import argparse
import base64
import csv
import hashlib
import io
import json
import os
import re
from pathlib import Path
import secrets
import subprocess
import sys
import time
import webbrowser
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.parse import parse_qs, urlencode, urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

REDIRECT_URI = "http://127.0.0.1:8765/callback"
SCOPE = "https://www.googleapis.com/auth/meetings.space.created"


class SetupError(Exception):
    """Safe to display: never put upstream payloads or credentials in this error."""


def authorization_url(client_id, state, verifier):
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode("ascii")).digest()).decode().rstrip("=")
    return "https://accounts.google.com/o/oauth2/v2/auth?" + urlencode({
        "client_id": client_id, "redirect_uri": REDIRECT_URI, "response_type": "code",
        "scope": SCOPE, "access_type": "offline", "prompt": "consent",
        "state": state, "code_challenge": challenge, "code_challenge_method": "S256",
    })


class CallbackServer(HTTPServer):
    allow_reuse_address = False

    def __init__(self, state, port=8765):
        self.state = state
        self.code = None
        self.error = None
        self.deadline = None
        super().__init__(("127.0.0.1", port), CallbackHandler)

    def get_request(self):
        connection, address = super().get_request()
        remaining = 5 if self.deadline is None else max(0.01, self.deadline - time.monotonic())
        connection.settimeout(min(5, remaining))
        return connection, address

    def wait(self, timeout=300):
        self.deadline = time.monotonic() + timeout
        while self.code is None and self.error is None:
            remaining = self.deadline - time.monotonic()
            if remaining <= 0:
                raise SetupError("Timed out waiting for Google consent.")
            self.timeout = remaining
            self.handle_request()
        if self.error:
            raise SetupError(self.error)
        return self.code


class CallbackHandler(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass  # The request URL contains an authorization code.

    def do_GET(self):
        parsed = urlsplit(self.path)
        query = parse_qs(parsed.query, keep_blank_values=True)
        expected_host = "127.0.0.1:" + str(self.server.server_port)
        state = query.get("state", [])
        if (self.headers.get_all("Host") != [expected_host] or parsed.path != "/callback"
                or parsed.scheme or parsed.netloc or len(state) != 1
                or not secrets.compare_digest(state[0], self.server.state)):
            self.send_error(400, "Invalid OAuth callback")
            return
        if "error" in query:
            self.server.error = "Google authorization was declined. No token was saved."
        elif len(query.get("code", [])) == 1 and query["code"][0]:
            self.server.code = query["code"][0]
        else:
            self.send_error(400, "Missing authorization code")
            return
        body = b"Google authorization received. Return to the setup terminal."
        self.send_response(200)
        self.send_header("Content-Type", "text/plain; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("Referrer-Policy", "no-referrer")
        self.end_headers()
        self.wfile.write(body)


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *_):
        return None


def open_token_request(request, timeout):
    return build_opener(NoRedirect()).open(request, timeout=timeout)


def exchange_code(code, verifier, client_id, client_secret):
    request = Request("https://oauth2.googleapis.com/token", data=urlencode({
        "grant_type": "authorization_code", "code": code, "code_verifier": verifier,
        "redirect_uri": REDIRECT_URI, "client_id": client_id, "client_secret": client_secret,
    }).encode(), headers={"Content-Type": "application/x-www-form-urlencoded"}, method="POST")
    try:
        with open_token_request(request, timeout=10) as response:
            token = json.load(response).get("refresh_token")
        if not isinstance(token, str) or not token.strip():
            raise ValueError()
        return token
    except Exception:
        raise SetupError("Google token exchange failed or returned no refresh token. Re-run consent.") from None


def open_private_file(path):
    if os.name != "nt":
        fd = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        return os.fdopen(fd, "w", encoding="utf-8")
    return open_windows_private_file(path)


def open_windows_private_file(path):
    # Apply the protected DACL AT CREATE_NEW, never after exposing an inherited-ACL file.
    import ctypes
    from ctypes import wintypes
    import msvcrt
    kernel = ctypes.WinDLL("kernel32", use_last_error=True)
    advapi = ctypes.WinDLL("advapi32", use_last_error=True)
    kernel.GetVolumePathNameW.argtypes = [wintypes.LPCWSTR, wintypes.LPWSTR, wintypes.DWORD]
    kernel.GetVolumePathNameW.restype = wintypes.BOOL
    kernel.GetVolumeInformationW.argtypes = [wintypes.LPCWSTR, wintypes.LPWSTR, wintypes.DWORD,
        ctypes.POINTER(wintypes.DWORD), ctypes.POINTER(wintypes.DWORD), ctypes.POINTER(wintypes.DWORD),
        wintypes.LPWSTR, wintypes.DWORD]
    kernel.GetVolumeInformationW.restype = wintypes.BOOL
    volume, flags = ctypes.create_unicode_buffer(261), wintypes.DWORD()
    if not kernel.GetVolumePathNameW(str(path), volume, len(volume)):
        raise ctypes.WinError(ctypes.get_last_error())
    if not kernel.GetVolumeInformationW(volume, None, 0, None, None, ctypes.byref(flags), None, 0):
        raise ctypes.WinError(ctypes.get_last_error())
    if not flags.value & 0x8:  # FILE_PERSISTENT_ACLS
        raise OSError("Token output filesystem must support persistent ACLs")
    whoami = Path(os.environ["SystemRoot"]) / "System32" / "whoami.exe"
    result = subprocess.run([str(whoami), "/user", "/fo", "csv", "/nh"],
                            check=True, capture_output=True, text=True)
    sid = next(csv.reader(io.StringIO(result.stdout)))[1]
    if not re.fullmatch(r"S-1-(?:[0-9]+-)*[0-9]+", sid):
        raise OSError("Cannot identify current Windows user")

    class SecurityAttributes(ctypes.Structure):
        _fields_ = [("nLength", wintypes.DWORD), ("lpSecurityDescriptor", ctypes.c_void_p),
                    ("bInheritHandle", wintypes.BOOL)]

    advapi.ConvertStringSecurityDescriptorToSecurityDescriptorW.argtypes = [
        wintypes.LPCWSTR, wintypes.DWORD, ctypes.POINTER(ctypes.c_void_p), ctypes.POINTER(wintypes.DWORD)]
    advapi.ConvertStringSecurityDescriptorToSecurityDescriptorW.restype = wintypes.BOOL
    kernel.LocalFree.argtypes = [ctypes.c_void_p]
    kernel.LocalFree.restype = ctypes.c_void_p
    kernel.CloseHandle.argtypes = [wintypes.HANDLE]
    kernel.CloseHandle.restype = wintypes.BOOL
    kernel.CreateFileW.argtypes = [wintypes.LPCWSTR, wintypes.DWORD, wintypes.DWORD,
        ctypes.POINTER(SecurityAttributes), wintypes.DWORD, wintypes.DWORD, wintypes.HANDLE]
    kernel.CreateFileW.restype = wintypes.HANDLE
    descriptor = ctypes.c_void_p()
    if not advapi.ConvertStringSecurityDescriptorToSecurityDescriptorW(
            "D:P(A;;FA;;;" + sid + ")", 1, ctypes.byref(descriptor), None):
        raise ctypes.WinError(ctypes.get_last_error())
    try:
        attributes = SecurityAttributes(ctypes.sizeof(SecurityAttributes), descriptor, False)
        handle = kernel.CreateFileW(str(path), 0x40000000, 0, ctypes.byref(attributes), 1, 0x80, None)
    finally:
        kernel.LocalFree(descriptor)
    if handle == ctypes.c_void_p(-1).value:
        raise ctypes.WinError(ctypes.get_last_error())
    try:
        fd = msvcrt.open_osfhandle(handle, os.O_WRONLY | os.O_BINARY)
    except Exception:
        kernel.CloseHandle(handle)
        path.unlink(missing_ok=True)
        raise
    return os.fdopen(fd, "w", encoding="utf-8")


def validate_output(path):
    path = Path(path).expanduser().resolve()
    repo = Path(__file__).resolve().parents[1]
    if path.is_relative_to(repo) or any((parent / ".git").exists() for parent in [path.parent, *path.parents]):
        raise SetupError("Token output must be outside all Git repositories.")
    if path.exists():
        raise SetupError("Output already exists; choose a new private file.")
    if not path.parent.is_dir():
        raise SetupError("Output parent directory must already exist.")
    return path


def write_token_file(path, refresh_token):
    path = validate_output(path)
    try:
        stream = open_private_file(path)
    except Exception:
        raise SetupError("Cannot create a new private token file.") from None
    try:
        with stream:
            json.dump({"refresh_token": refresh_token}, stream)
            stream.write("\n")
    except Exception:
        path.unlink(missing_ok=True)
        raise SetupError("Could not secure and save the token file; no token was saved.") from None


def receive_authorization(client_id, state, verifier):
    with CallbackServer(state) as server:
        url = authorization_url(client_id, state, verifier)
        print("Authorize the shared recruiting account in your browser:")
        print(url)
        webbrowser.open(url)
        return server.wait()


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True, help="New private JSON file outside Git repositories")
    args = parser.parse_args(argv)
    try:
        output = validate_output(args.output)
        client_id = os.environ.get("GOOGLE_MEET_CLIENT_ID", "")
        client_secret = os.environ.get("GOOGLE_MEET_CLIENT_SECRET", "")
        if not client_id.strip() or not client_secret.strip():
            raise SetupError("Set GOOGLE_MEET_CLIENT_ID and GOOGLE_MEET_CLIENT_SECRET in this process environment.")
        state, verifier = secrets.token_urlsafe(32), secrets.token_urlsafe(64)
        code = receive_authorization(client_id, state, verifier)
        refresh_token = exchange_code(code, verifier, client_id, client_secret)
        write_token_file(output, refresh_token)
        print("Saved private refresh token file: " + str(output))
        print("Load refresh_token into GOOGLE_MEET_REFRESH_TOKEN using your secret configuration.")
        return 0
    except (SetupError, OSError):
        print("Google Meet setup failed. Check consent, local callback port and private output path. No credentials were printed.",
              file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
