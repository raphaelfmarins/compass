import json
import sys
import threading
import types
import urllib.error
import urllib.request

import pytest

from compass_embeddings import service
from compass_embeddings.service import BadRequest, parse_request, server


class FakeEmbedder:
    def __init__(self, fail: bool = False):
        self.calls = []
        self.fail = fail

    def embed(self, inputs, input_type):
        if self.fail:
            raise RuntimeError("model failed")
        self.calls.append((list(inputs), input_type))
        return [[float(i), 1.0] for i, _ in enumerate(inputs)]


@pytest.fixture
def running():
    def start(embedder):
        httpd = server(embedder, 0, host="127.0.0.1")
        threading.Thread(target=httpd.serve_forever, daemon=True).start()
        started.append(httpd)
        return f"http://127.0.0.1:{httpd.server_address[1]}"

    started = []
    yield start
    for httpd in started:
        httpd.shutdown()
        httpd.server_close()


def call(url, path, body=None, raw=None):
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    request = urllib.request.Request(url + path, data=data, method="POST" if data is not None else "GET")
    try:
        with urllib.request.urlopen(request) as response:
            return response.status, json.loads(response.read())
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read())


def test_embeds_inputs_in_order_with_their_type(running):
    embedder = FakeEmbedder()
    url = running(embedder)

    status, payload = call(url, "/embed", {"inputs": ["a", "b"], "type": "document"})

    assert status == 200
    assert payload == {"embeddings": [[0.0, 1.0], [1.0, 1.0]]}
    assert embedder.calls == [(["a", "b"], "document")]


def test_health_answers_up(running):
    assert call(running(FakeEmbedder()), "/health") == (200, {"status": "UP"})


def test_unknown_paths_are_not_found(running):
    url = running(FakeEmbedder())
    assert call(url, "/nope")[0] == 404
    assert call(url, "/nope", {"inputs": ["a"], "type": "query"})[0] == 404


def test_bad_input_is_a_bad_request(running):
    status, payload = call(running(FakeEmbedder()), "/embed", {"inputs": [], "type": "query"})
    assert status == 400
    assert "inputs" in payload["error"]


def test_too_large_body_is_rejected(running, monkeypatch):
    monkeypatch.setattr(service, "MAX_BODY_BYTES", 10)
    status, _ = call(running(FakeEmbedder()), "/embed", {"inputs": ["a long enough body"], "type": "query"})
    assert status == 413


def test_model_failure_is_a_server_error_without_content(running):
    status, payload = call(running(FakeEmbedder(fail=True)), "/embed", {"inputs": ["secret"], "type": "query"})
    assert status == 500
    assert payload == {"error": "Embedding failed"}


@pytest.mark.parametrize(
    "body",
    [
        b"not json",
        b"[1]",
        json.dumps({"inputs": ["a"], "type": "other"}).encode(),
        json.dumps({"inputs": "a", "type": "query"}).encode(),
        json.dumps({"inputs": ["a"] * 65, "type": "query"}).encode(),
        json.dumps({"inputs": ["  "], "type": "query"}).encode(),
        json.dumps({"inputs": [1], "type": "query"}).encode(),
        json.dumps({"inputs": ["x" * 32_001], "type": "query"}).encode(),
    ],
)
def test_parse_request_rejects_invalid_bodies(body):
    with pytest.raises(BadRequest):
        parse_request(body)


def test_parse_request_accepts_up_to_64_inputs():
    assert parse_request(json.dumps({"inputs": ["a"] * 64, "type": "query"}).encode()) == (["a"] * 64, "query")


def test_voyage_embedder_uses_the_model_prompts(monkeypatch):
    class Encoded:
        def __init__(self, value):
            self.value = value

        def tolist(self):
            return self.value

    class FakeSentenceTransformer:
        def __init__(self, model_dir, **kwargs):
            self.args = (model_dir, kwargs)

        def encode_query(self, inputs, **kwargs):
            calls.append(("query", inputs, kwargs))
            return Encoded([[3.0, 4.0]])

        def encode_document(self, inputs, **kwargs):
            calls.append(("document", inputs, kwargs))
            return Encoded([[0.0, 2.0], [0.0, 0.0]])

    calls = []
    monkeypatch.setitem(sys.modules, "sentence_transformers", types.SimpleNamespace(SentenceTransformer=FakeSentenceTransformer))
    monkeypatch.setitem(sys.modules, "torch", types.SimpleNamespace(float32="float32"))
    from compass_embeddings.model import VoyageEmbedder

    embedder = VoyageEmbedder("/model")

    assert embedder._model.args == (
        "/model",
        {"trust_remote_code": True, "truncate_dim": 1024, "device": "cpu", "model_kwargs": {"dtype": "float32"}},
    )
    assert embedder._model.max_seq_length == 8192
    assert embedder.embed(("q",), "query") == [[0.6, 0.8]]
    assert embedder.embed(["d", "e"], "document") == [[0.0, 1.0], [0.0, 0.0]]
    assert calls[0] == ("query", ["q"], {"convert_to_numpy": True, "show_progress_bar": False})
    assert calls[1][0] == "document"


def test_main_loads_the_model_and_serves(monkeypatch):
    from compass_embeddings import __main__ as entry
    from compass_embeddings import model

    served = []

    class FakeServer:
        def serve_forever(self):
            served.append(True)

    monkeypatch.setattr(model, "VoyageEmbedder", lambda model_dir: ("embedder", model_dir))
    monkeypatch.setattr(entry, "server", lambda embedder, port: served.append((embedder, port)) or FakeServer())
    monkeypatch.setenv("MODEL_DIR", "/m")
    monkeypatch.setenv("PORT", "9999")

    entry.main()

    assert served == [(("embedder", "/m"), 9999), True]
