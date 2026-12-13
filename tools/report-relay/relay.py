#!/usr/bin/env python3
"""Intake report relay: files problem reports from the app as GitHub issues. Python 3 standard library only.

Environment: GITHUB_TOKEN, APP_KEY (required); GITHUB_REPO (default ZeroIndex-x636A06/intake), PORT (8787),
RATE_PER_HOUR (10), MAX_BYTES (16384), DATA_DIR (/data), TRUST_PROXY (0; set 1 to read X-Forwarded-For).
"""
import hmac
import json
import os
import re
import threading
import time
import urllib.error
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


def env(name, default=""):
    return os.environ.get(name, default)


def sanitise(text, limit):
    """Plain text only: no tags, no control characters, @mentions defused so nobody is notified."""
    s = "" if text is None else str(text)
    s = re.sub(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]", "", s)
    s = re.sub(r"<[^>]*>", "", s)
    s = re.sub(r"@(?=[A-Za-z0-9])", "", s)  # drop the @ so GitHub cannot link the name
    return s[:limit]


class Relay:
    def __init__(self):
        self.token = env("GITHUB_TOKEN")
        self.repo = env("GITHUB_REPO", "ZeroIndex-x636A06/intake")
        self.app_key = env("APP_KEY")
        self.rate_per_hour = int(env("RATE_PER_HOUR", "10"))
        self.max_bytes = int(env("MAX_BYTES", "16384"))
        self.trust_proxy = env("TRUST_PROXY") == "1"
        self.data_dir = env("DATA_DIR", "/data")
        self.lock = threading.Lock()
        self.hits = {}  # ip -> [timestamps]
        self.filed = self._load_filed()

    # --- filed ids -------------------------------------------------------------------------------
    @property
    def _filed_path(self):
        return os.path.join(self.data_dir, "filed.json")

    def _load_filed(self):
        try:
            with open(self._filed_path) as f:
                return list(json.load(f))
        except (OSError, ValueError):
            return []

    def _save_filed(self):
        try:
            os.makedirs(self.data_dir, exist_ok=True)
            tmp = self._filed_path + ".tmp"
            with open(tmp, "w") as f:
                json.dump(self.filed[-5000:], f)
            os.replace(tmp, self._filed_path)
        except OSError as e:
            print("could not save filed.json:", e, flush=True)

    # --- rate limit ------------------------------------------------------------------------------
    def rate_limited(self, ip, now=None):
        now = time.time() if now is None else now
        with self.lock:
            recent = [t for t in self.hits.get(ip, []) if now - t < 3600]
            if len(recent) >= self.rate_per_hour:
                self.hits[ip] = recent
                return True
            recent.append(now)
            self.hits[ip] = recent
            return False

    # --- GitHub ----------------------------------------------------------------------------------
    def create_issue(self, title, body):
        """POST the issue; returns the HTTP status. Overridden in tests."""
        req = urllib.request.Request(
            f"https://api.github.com/repos/{self.repo}/issues",
            data=json.dumps({"title": title, "body": body, "labels": ["from-app"]}).encode(),
            method="POST",
            headers={
                "Authorization": f"Bearer {self.token}",
                "User-Agent": "intake-report-relay",
                "Accept": "application/vnd.github+json",
                "Content-Type": "application/json",
            },
        )
        try:
            with urllib.request.urlopen(req, timeout=20) as r:
                return r.status
        except urllib.error.HTTPError as e:
            return e.code
        except (urllib.error.URLError, OSError):
            return 0

    # --- the report ------------------------------------------------------------------------------
    def handle_report(self, key, raw, ip):
        """Returns (status, json-able body)."""
        if not self.app_key or not hmac.compare_digest(key or "", self.app_key):
            return 401, {"ok": False, "error": "bad key"}
        if len(raw) > self.max_bytes:
            return 413, {"ok": False, "error": "too large"}
        try:
            data = json.loads(raw.decode("utf-8"))
        except (ValueError, UnicodeDecodeError):
            return 400, {"ok": False, "error": "not JSON"}
        if not isinstance(data, dict):
            return 400, {"ok": False, "error": "not an object"}
        report_id = re.sub(r"[^A-Za-z0-9-]", "", sanitise(data.get("reportId"), 64))
        title = re.sub(r"\s+", " ", sanitise(data.get("title"), 120)).strip()
        body = sanitise(data.get("body"), 12000).strip()
        if not (report_id and title and body):
            return 400, {"ok": False, "error": "missing fields"}
        if self.rate_limited(ip):
            return 429, {"ok": False, "error": "rate limited"}
        with self.lock:
            if report_id in self.filed:
                return 201, {"ok": True, "duplicate": True}
        status = self.create_issue("[App] " + title, f"{body}\n\n---\nreportId: {report_id}")
        if not 200 <= status < 300:
            print(f"report {report_id[:8]} github status {status}", flush=True)
            return 502, {"ok": False, "error": "could not file the issue"}  # 5xx: the app retries
        with self.lock:
            self.filed.append(report_id)
            self._save_filed()
        print(f"report {report_id[:8]} filed ({len(body)} chars)", flush=True)
        return 201, {"ok": True}


def make_handler(relay):
    class Handler(BaseHTTPRequestHandler):
        server_version = "intake-relay"

        def log_message(self, *args):  # one line per report is logged by the relay; nothing from request bodies
            pass

        def _send(self, status, obj):
            out = json.dumps(obj).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(out)))
            self.end_headers()
            self.wfile.write(out)

        def _ip(self):
            if relay.trust_proxy:
                fwd = self.headers.get("X-Forwarded-For", "")
                if fwd:
                    return fwd.split(",")[0].strip()
            return self.client_address[0]

        def do_GET(self):
            if self.path == "/health":
                self._send(200, {"ok": True})
            else:
                self._send(404, {"ok": False, "error": "not found"})

        def do_POST(self):
            if self.path != "/report":
                return self._send(404, {"ok": False, "error": "not found"})
            try:
                length = int(self.headers.get("Content-Length", "0"))
            except ValueError:
                return self._send(400, {"ok": False, "error": "bad length"})
            if length < 0:
                return self._send(400, {"ok": False, "error": "bad length"})
            if length > relay.max_bytes:
                return self._send(413, {"ok": False, "error": "too large"})
            raw = self.rfile.read(length)
            status, obj = relay.handle_report(self.headers.get("X-Intake-Key"), raw, self._ip())
            self._send(status, obj)

        do_PUT = do_DELETE = do_PATCH = lambda self: self._send(405, {"ok": False, "error": "POST /report only"})

    return Handler


def main():
    relay = Relay()
    if not relay.token or not relay.app_key:
        raise SystemExit("GITHUB_TOKEN and APP_KEY must be set")
    port = int(env("PORT", "8787"))
    print(f"intake-report-relay on :{port} -> {relay.repo}", flush=True)
    ThreadingHTTPServer(("0.0.0.0", port), make_handler(relay)).serve_forever()


if __name__ == "__main__":
    main()
