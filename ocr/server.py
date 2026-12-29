"""Text-recognition service for recipe photos.

One endpoint: POST /read takes an image and returns the lines it found with their positions.
Only the main app may call it. Milestone 10 adds RapidOCR; until then /read answers 501.
"""

import json
import os
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

MAX_IMAGE_BYTES = 10 * 1024 * 1024


class Handler(BaseHTTPRequestHandler):
    server_version = "recipes-ocr"

    def do_GET(self):
        if self.path == "/health":
            self._json(HTTPStatus.OK, {"status": "UP"})
        else:
            self._json(HTTPStatus.NOT_FOUND, {"error": "not found"})

    def do_POST(self):
        if self.path != "/read":
            self._json(HTTPStatus.NOT_FOUND, {"error": "not found"})
            return
        length = int(self.headers.get("Content-Length") or 0)
        if length > MAX_IMAGE_BYTES:
            self._json(HTTPStatus.REQUEST_ENTITY_TOO_LARGE, {"error": "image too large"})
            return
        self.rfile.read(length)
        self._json(HTTPStatus.NOT_IMPLEMENTED, {"error": "text recognition arrives in milestone 10"})

    def _json(self, status, body):
        data = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def log_message(self, format, *args):
        # Never log request bodies; the path and status are enough.
        super().log_message(format, *args)


def make_server(port):
    return ThreadingHTTPServer(("0.0.0.0", port), Handler)


if __name__ == "__main__":
    port = int(os.environ.get("PORT", "8090"))
    print(f"ocr listening on {port}", flush=True)
    make_server(port).serve_forever()
