"""voyage-4-nano through sentence-transformers, loaded from the files baked into the image."""

from collections.abc import Sequence

DIMENSIONS = 1024
MAX_TOKENS = 8192


class VoyageEmbedder:
    def __init__(self, model_dir: str):
        # Imported here so the HTTP layer and its tests do not need torch.
        import torch
        from sentence_transformers import SentenceTransformer

        # float32: the checkpoint is bfloat16, which is many times slower on CPUs without bf16 support (Graviton2).
        self._model = SentenceTransformer(
            model_dir,
            trust_remote_code=True,
            truncate_dim=DIMENSIONS,
            device="cpu",
            model_kwargs={"dtype": torch.float32},
        )
        # Rules and questions are short; a bound keeps memory predictable (inputs are capped at 32,000 characters).
        self._model.max_seq_length = MAX_TOKENS

    def embed(self, inputs: Sequence[str], input_type: str) -> list[list[float]]:
        # encode_query / encode_document prepend the model's own retrieval prompts.
        encode = self._model.encode_query if input_type == "query" else self._model.encode_document
        vectors = encode(list(inputs), convert_to_numpy=True, show_progress_bar=False)
        # Normalised after the Matryoshka truncation to 1024 dimensions, so cosine distance is a dot product.
        return [_normalised(vector) for vector in vectors.tolist()]


def _normalised(vector: list[float]) -> list[float]:
    norm = sum(x * x for x in vector) ** 0.5
    return [x / norm for x in vector] if norm else vector
