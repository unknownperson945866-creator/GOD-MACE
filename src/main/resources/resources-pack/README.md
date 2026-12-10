# GOD SPEAR MACE resource pack

This pack targets Minecraft Java 1.21.11 (resource-pack format 75). The plugin assigns item-model component IDs `godspearmace:god_mace` and `godspearmace:god_spear` to its tagged weapon items.

Each item definition in `assets/godspearmace/items/` selects a model under `assets/godspearmace/models/item/`; those models reference the PNG textures under `assets/godspearmace/textures/item/`. The CI workflow checks the JSON, item-model IDs, model paths, texture paths and PNG signatures.

The plugin extracts the embedded ZIP, rebuilds the hosted ZIP from the extracted source assets, computes SHA-1 and serves `/pack.zip`. Set `resource-pack.public-url` in the plugin's `config.yml` to a public HTTP(S) URL that reaches the server's configured port (default 8765). Without that public URL the pack can be generated and hosted locally, but clients will not be sent a download request.
