import json
import sys
import threading
import time
import types
import urllib.error
import urllib.request

import pytest

from compass_embeddings import service
from compass_embeddings.service import BadRequest, QueryFirstLock, embed_in_turn, parse_request, server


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


def test_documents_are_embedded_in_small_chunks_in_order(running):
    embedder = FakeEmbedder()
    url = running(embedder)

    status, payload = call(url, "/embed", {"inputs": [f"rule {i}" for i in range(20)], "type": "document"})

    assert status == 200
    assert [len(inputs) for inputs, _ in embedder.calls] == [8, 8, 4]
    assert [vector[0] for vector in payload["embeddings"]] == [float(i % 8) for i in range(20)]


def test_a_query_is_one_call():
    embedder = FakeEmbedder()
    assert len(embed_in_turn(embedder, QueryFirstLock(), ["q"] * 20, "query")) == 20
    assert len(embedder.calls) == 1


def test_a_waiting_query_goes_before_waiting_documents():
    lock = QueryFirstLock()
    order = []
    holding = lock.hold("document")
    holding.__enter__()

    def take(input_type):
        with lock.hold(input_type):
            order.append(input_type)

    document = threading.Thread(target=take, args=("document",))
    document.start()
    query = threading.Thread(target=take, args=("query",))
    query.start()
    _wait_until(lambda: lock._queries_waiting == 1)
    holding.__exit__(None, None, None)
    document.join(2)
    query.join(2)

    assert order == ["query", "document"]


def test_a_query_is_served_while_documents_are_being_indexed():
    release = threading.Event()

    class SlowDocuments(FakeEmbedder):
        def embed(self, inputs, input_type):
            if input_type == "document":
                release.wait(2)
            return super().embed(inputs, input_type)

    embedder = SlowDocuments()
    httpd = server(embedder, 0, host="127.0.0.1")
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    url = f"http://127.0.0.1:{httpd.server_address[1]}"
    lock = httpd.RequestHandlerClass.lock
    try:
        indexing = threading.Thread(target=call, args=(url, "/embed", {"inputs": ["d"] * 24, "type": "document"}))
        indexing.start()
        _wait_until(lambda: lock._busy)
        answered = []
        asking = threading.Thread(target=lambda: answered.append(call(url, "/embed", {"inputs": ["q"], "type": "query"})))
        asking.start()
        _wait_until(lambda: lock._queries_waiting == 1)
        release.set()
        asking.join(2)
        indexing.join(2)
    finally:
        httpd.shutdown()
        httpd.server_close()

    assert answered[0][0] == 200
    assert [input_type for _, input_type in embedder.calls] == ["document", "query", "document", "document"]


def test_a_client_that_left_is_not_an_error(running, caplog):
    class GoneClient(service.Handler):
        def __init__(self):
            pass

    handler = GoneClient()
    handler.request_version = "HTTP/1.1"
    handler.requestline = "POST /embed HTTP/1.1"
    handler.command = "POST"
    handler.client_address = ("127.0.0.1", 0)
    handler._headers_buffer = []

    class BrokenPipe:
        def write(self, _):
            raise BrokenPipeError

    handler.wfile = BrokenPipe()
    handler.flush_headers = lambda: None
    with caplog.at_level("INFO", logger="compass_embeddings"):
        handler._send(service.HTTPStatus.OK, {"embeddings": []})
    assert "Client closed the connection" in caplog.text


def _wait_until(condition, timeout=2.0):
    deadline = time.monotonic() + timeout
    while not condition():
        assert time.monotonic() < deadline, "timed out"
        time.sleep(0.01)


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
