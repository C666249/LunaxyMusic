"""Local HTTP transport check: real Http + AudioUrlProbe, no external services."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import Thread
import subprocess

CASES = {
    "/html-range": (206, "text/html", b"<html>Gone", False),
    "/bom": (206, "application/json", bytes.fromhex("efbbbf20207b7d"), False),
    "/json": (200, "application/json; charset=UTF-8", b'{"error":"redacted"}', False),
    "/html": (200, "text/html", b"<!doctype html><title>No</title>", False),
    "/empty": (204, "audio/mpeg", b"", False),
    "/json-range": (206, "application/problem+json", b'{"', False),
    "/mislabeled": (206, "application/json", b"\xff\xfb", True),
    "/binary": (206, "application/octet-stream", b"ID", True),
    "/audio": (206, "audio/mpeg", b"ID", True),
    "/playlist": (200, "application/vnd.apple.mpegurl", b"#EXTM3U", True),
    "/deny": (403, "application/json", b"{}", False),
    "/gone": (410, "application/json", b"{}", False),
    "/limit": (429, "application/json", b"{}", False),
}
requests = []


class Fixture(BaseHTTPRequestHandler):
    def do_GET(self):
        requests.append((self.path, self.headers.get("Range")))
        status, mime, body, _ = CASES[self.path]
        if status == 206: body = body[:int(self.headers["Range"].split("-")[1])+1]
        self.send_response(status)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if body:
            try:
                self.wfile.write(body)
            except (BrokenPipeError, ConnectionResetError):
                pass

    def log_message(self, *_args):
        pass


with TemporaryDirectory() as tmp, ThreadingHTTPServer(("127.0.0.1", 0), Fixture) as server:
    root = Path(tmp)
    start = Path(__file__).resolve().parents[1] / "app/src/main/java/com/xingyu/music/data"
    stub = root / "ResolverHttpDiagnostics.java"
    stub.write_text("package com.xingyu.music.data; final class ResolverHttpDiagnostics { "
                    "static void observe(String url, Http.Response result) {} }")
    test = root / "Run.java"
    test.write_text("""
import com.xingyu.music.data.AudioUrlProbe;
public class Run {
 public static void main(String[] args) {
   for (int i=1; i<args.length; i+=3) {
     AudioUrlProbe.Result r = AudioUrlProbe.check(args[0]+args[i]);
     if (!r.checked || r.statusCode!=Integer.parseInt(args[i+1]) ||
         r.playable!=Boolean.parseBoolean(args[i+2]) || r.reason.contains("redacted"))
         throw new AssertionError(args[i]+" status="+r.statusCode+" playable="+r.playable);
   }
 }
}
""")
    Thread(target=server.serve_forever, daemon=True).start()
    try:
        subprocess.run(["javac", "-d", tmp, start / "Http.java", start / "AudioUrlProbe.java", stub, test], check=True)
        args = [str(v).lower() for path, (status, _, _, ok) in CASES.items() for v in (path, status, ok)]
        subprocess.run(["java", "-cp", tmp, "Run", "http://127.0.0.1:" + str(server.server_port), *args], check=True)
        assert requests == [(path, "bytes=0-47") for path in CASES], requests
        print(f"PASS {len(CASES)} actual local HTTP cases, one existing Range request per candidate")
    finally:
        server.shutdown()
