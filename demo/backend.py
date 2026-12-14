"""Tiny HTTP/1.1 backend for the TrafficJam Compose demo."""
import json
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

NODE = os.environ["NODE_ID"]


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def reply(self, body, content_type, status=200):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("X-Backend", NODE)
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        body = json.dumps({
            "node": NODE,
            "method": "GET",
            "path": self.path,
            "message": "Hello from " + NODE,
        }).encode("utf-8")
        self.reply(body, "application/json")

    def do_POST(self):
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            self.send_error(400)
            return
        if not 0 <= length <= 2 * 1024 * 1024:
            self.send_error(413)
            return
        self.reply(self.rfile.read(length), "application/octet-stream")

    def log_message(self, fmt, *args):
        if self.path != "/health":
            super().log_message(fmt, *args)


if __name__ == "__main__":
    print(f"{NODE} listening on :8081", flush=True)
    ThreadingHTTPServer(("0.0.0.0", 8081), Handler).serve_forever()
