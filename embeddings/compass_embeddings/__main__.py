"""Loads the model, then serves; /health answers only once the model is ready."""

import logging
import os

from compass_embeddings.service import server


def main() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    from compass_embeddings.model import VoyageEmbedder

    embedder = VoyageEmbedder(os.environ.get("MODEL_DIR", "/model"))
    port = int(os.environ.get("PORT", "8090"))
    logging.getLogger("compass_embeddings").info("Serving on port %d", port)
    server(embedder, port).serve_forever()


if __name__ == "__main__":
    main()
