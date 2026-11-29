# Embeddings service

Internal service that turns text into 1024-dimension vectors with **voyage-4-nano**, self-hosted on CPU. The api and the workers call it (`EMBEDDINGS_URL`): workers index policy rules into pgvector when files are processed or published, and the api embeds the manager's question. It is not reachable from the internet (Service Connect, `infra/terraform/ecs.tf`).

## API

| Method | Path | Body | Response |
|---|---|---|---|
| `GET` | `/health` | — | `200 {"status": "UP"}` once the model is loaded |
| `POST` | `/embed` | `{"inputs": ["..."], "type": "query" \| "document"}`, 1–64 non-empty inputs of at most 32,000 characters | `200 {"embeddings": [[1024 floats], ...]}`, L2-normalised, in input order; `400` for bad input |

`type` selects the model's own retrieval prompts (`encode_query` / `encode_document`): use `document` for policy rules and `query` for questions. Vectors are truncated to 1024 dimensions (Matryoshka) and normalised, so cosine similarity is a dot product. Request bodies are never logged.

Requests are served concurrently, but the model runs one call at a time. Documents are embedded in chunks of 8, and a waiting query goes before waiting document chunks, so a question waits for at most one chunk while rules are being indexed.

## Model

- [MongoDB/voyage-4-nano](https://huggingface.co/MongoDB/voyage-4-nano) (published by Voyage AI, now under MongoDB), revision `587d8d6dcaec029a9779c2098d6af020e4a07c01`, ~340M parameters, multilingual.
- Licence: **Apache License 2.0**; the model's `LICENSE.txt` and `NOTICE.txt` are baked into the image under `/model`.
- It shares one embedding space with the Voyage 4 API models, so switching to the API later needs no re-indexing.
- Loaded in float32: the checkpoint is bfloat16, which is many times slower on CPUs without bf16 support.

The model is downloaded at build time, at that revision, and baked into the image. The container runs offline (`HF_HUB_OFFLINE=1`).

## Image

Multi-stage build for linux/arm64 on `python:3.15.2-slim-trixie` pinned by digest, CPU-only torch, non-root user (uid 10001). It is not distroless because the torch wheels need the CPython version they were built for, which distroless Python images do not ship. Size: ~2.1 GB, mostly torch and the model. Memory at runtime: ~1.9 GB.

## Develop

```sh
python3 -m venv .venv && .venv/bin/pip install -r requirements-dev.txt
.venv/bin/pytest                      # fakes the model; coverage must stay above 85%
docker build -t compass/embeddings:local .
docker run --rm -p 8090:8090 compass/embeddings:local
```

Version: `version` in `pyproject.toml`. Bump it in every pull request that changes this folder (`docs/deploy.md`).
