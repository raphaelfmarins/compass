"""HTTP API of the embeddings service: GET /health and POST /embed. Never logs request content."""

import json
import logging
import threading
from collections.abc import Sequence
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Protocol

MAX_INPUTS = 64
MAX_INPUT_CHARS = 32_000
MAX_BODY_BYTES = 4 * 1024 * 1024
INPUT_TYPES = ("query", "document")

log = logging.getLogger("compass_embeddings")


class Embedder(Protocol):
    def embed(self, inputs: Sequence[str], input_type: str) -> list[list[float]]: ...


class BadRequest(Exception):
    pass


def parse_request(body: bytes) -> tuple[list[str], str]:
    """Validates an /embed body: {"inputs": [1..64 non-empty strings], "type": "query" | "document"}."""
    try:
        request = json.loads(body)
    except (ValueError, UnicodeDecodeError) as e:
        raise BadRequest("Body must be JSON") from e
    if not isinstance(request, dict):
        raise BadRequest("Body must be a JSON object")
    inputs = request.get("inputs")
    input_type = request.get("type")
    if input_type not in INPUT_TYPES:
        raise BadRequest("type must be query or document")
    if not isinstance(inputs, list) or not 1 <= len(inputs) <= MAX_INPUTS:
        raise BadRequest(f"inputs must be a list of 1 to {MAX_INPUTS} strings")
    if not all(isinstance(text, str) and text.strip() for text in inputs):
        raise BadRequest("inputs must be non-empty strings")
    if any(len(text) > MAX_INPUT_CHARS for text in inputs):
        raise BadRequest(f"Each input must have at most {MAX_INPUT_CHARS} characters")
    return inputs, input_type


class Handler(BaseHTTPRequestHandler):
    embedder: Embedder
    # One model call at a time: torch already uses every core for a single batch.
    lock = threading.Lock()

    def do_GET(self) -> None:
        if self.path == "/health":
            self._send(HTTPStatus.OK, {"status": "UP"})
        else:
            self._send(HTTPStatus.NOT_FOUND, {"error": "Not found"})

    def do_POST(self) -> None:
        if self.path != "/embed":
            self._send(HTTPStatus.NOT_FOUND, {"error": "Not found"})
            return
        length = int(self.headers.get("Content-Length") or 0)
        if length > MAX_BODY_BYTES:
            self._send(HTTPStatus.REQUEST_ENTITY_TOO_LARGE, {"error": "Body too large"})
            return
        try:
            inputs, input_type = parse_request(self.rfile.read(length))
        except BadRequest as e:
            self._send(HTTPStatus.BAD_REQUEST, {"error": str(e)})
            return
        try:
            with self.lock:
                embeddings = self.embedder.embed(inputs, input_type)
        except Exception:
            log.exception("Embedding failed for %d inputs", len(inputs))
            self._send(HTTPStatus.INTERNAL_SERVER_ERROR, {"error": "Embedding failed"})
            return
        self._send(HTTPStatus.OK, {"embeddings": embeddings})

    def log_message(self, format: str, *args: object) -> None:
        # Request lines only (method, path, status); bodies are never logged.
        log.info(format, *args)

    def _send(self, status: HTTPStatus, payload: dict) -> None:
        body = json.dumps(payload).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


def server(embedder: Embedder, port: int, host: str = "0.0.0.0") -> ThreadingHTTPServer:
    handler = type("BoundHandler", (Handler,), {"embedder": embedder})
    return ThreadingHTTPServer((host, port), handler)
