# syntax=docker/dockerfile:1
# Embeddings service: voyage-4-nano on CPU (arm64). The model is baked in at a pinned revision, so the
# container never downloads anything at runtime and runs offline.
# Python slim, not distroless: the CPU torch wheels need the CPython ABI they were built for (3.15),
# which distroless python images (Debian's 3.13) do not ship.

ARG PYTHON_IMAGE=python:3.15.2-slim-trixie@sha256:08a4c22c92b79ec821a7ad49768480039ee5b7accac3955228e75366e30abc8e

FROM ${PYTHON_IMAGE} AS build
ENV PIP_NO_CACHE_DIR=1 PIP_DISABLE_PIP_VERSION_CHECK=1
RUN python -m venv /venv
COPY requirements.txt /tmp/requirements.txt
RUN /venv/bin/pip install --extra-index-url https://download.pytorch.org/whl/cpu -r /tmp/requirements.txt
# MongoDB/voyage-4-nano (Apache-2.0, ungated), pinned to one revision.
ARG MODEL_ID=MongoDB/voyage-4-nano
ARG MODEL_REVISION=587d8d6dcaec029a9779c2098d6af020e4a07c01
RUN /venv/bin/python -c "from huggingface_hub import snapshot_download; \
snapshot_download('${MODEL_ID}', revision='${MODEL_REVISION}', local_dir='/model', allow_patterns=['*.json','*.txt','*.py','*.safetensors'])"

FROM ${PYTHON_IMAGE}
ENV PATH=/venv/bin:$PATH \
    PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    HF_HUB_OFFLINE=1 \
    TRANSFORMERS_OFFLINE=1 \
    HF_HOME=/tmp/hf \
    MODEL_DIR=/model \
    PORT=8090
RUN useradd --uid 10001 --no-create-home --shell /usr/sbin/nologin app
COPY --from=build /venv /venv
COPY --from=build /model /model
COPY compass_embeddings /app/compass_embeddings
WORKDIR /app
USER 10001
EXPOSE 8090
CMD ["python", "-m", "compass_embeddings"]
