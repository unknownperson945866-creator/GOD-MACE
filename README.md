# GOD SPEAR MACE

Paper 1.21.11 plugin targeting Java 21.

## Weapons
- **GOD MACE** — tagged native Mace item.
- **GOD SPEAR** — tagged native `Material.NETHERITE_SPEAR`. It is not a Trident.

## GOD MACE abilities
- Wind Charge — right-click.
- Healing per Kill.
- Angel Aura — automatically activates at or below the configured health threshold, or after the configured number of eligible player kills. Either trigger is sufficient. Default duration is 10 seconds; Strength, Speed, Jump Boost, Regeneration and Resistance are Level V when those effects are not already active. Existing potion effects are deliberately left untouched. A configurable healing burst and cooldown are applied.
- Thunder Stick — automatically triggers from a successful GOD MACE hit whose final damage meets the configured threshold. It uses the existing target-protection rules and a configurable cooldown, radius, damage and target categories.
- Ground Breaker.
- Divine Protection.
- Beyond.

## GOD SPEAR abilities
- Lunge.
- Thunder Dash.
- Spear Shower — Shift + Left Click creates a 10-block ground-centered flame-particle boundary, drops one oversized GOD SPEAR at the exact centre, and rains down 12 smaller visual ItemDisplays using the custom 3D model. The centre spear remains planted during the active area, then rises and returns to the owner; the original weapon is restored once. Eligible enemies are slowed while inside the area and can take damage only once per activation. No blocks are changed and no collectible items or Tridents are spawned.
- Shadow — Shift + Right Click. Temporary Sculk is placed only in verified ground-level air cells, away from entity bounding boxes, with radial escape corridors left open. Only plugin-owned cells are restored, and overlapping casts share restoration leases.

## Protection and commands
Inventory protection covers click/shift-click, cursor, hotbar/offhand swaps, drag, creative clone, double-click collection, player pickup, middle-click entity pick, hopper pickup/transfer and crafting. The `/goditem give <player> <mace|spear>` command is implemented.

## Resource pack
The source assets are in `src/main/resources/resources-pack/`; the build regenerates a reproducible embedded ZIP from those files. Item definitions use the 1.21.11 item-model component paths `godspearmace:god_mace` and `godspearmace:god_spear`, with model and PNG references validated in CI.

The plugin generates and serves `/pack.zip` on the configured HTTP port (default 8765). Set `resource-pack.public-url` in `config.yml` to a publicly reachable HTTP(S) URL that points to that endpoint. The default is blank, so the plugin cannot send the pack to clients until a public URL is configured. The plugin calculates the SHA-1 from the generated ZIP and sends it with the resource-pack request.

## Build
Requires JDK 21, Maven 3.9+ and access to the Paper Maven repository:

```bash
mvn -B -ntp clean package
```

Output: `target/god-spear-mace-1.0.0.jar`. Copy the JAR into the Paper server's `plugins/` directory and restart the server; back up the existing plugin data folder before upgrading.

The GitHub Actions build artifact includes the plugin JAR, regenerated resource-pack ZIP, complete Maven source archive and build report. The source archive contains the Maven project, Java sources, configuration, resource-pack source assets and CI workflow. See [BUILD-REPORT.txt](BUILD-REPORT.txt) for verified build results and remaining test limitations.

All source changes are on `full-rebuild`. Do not push to, merge into or modify `main`.
