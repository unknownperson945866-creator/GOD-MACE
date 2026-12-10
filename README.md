# GOD SPEAR MACE

Paper 1.21.11 plugin targeting Java 21.

## Weapons
- **GOD MACE** — tagged native Mace item.
- **GOD SPEAR** — tagged native `Material.NETHERITE_SPEAR`. It is not a Trident.

## Ability implementation

The source contains all seven GOD MACE and four GOD SPEAR abilities. Left-click abilities use Paper's main-hand arm-swing event. Angel Beam is armed after a fall of at least 15 blocks and landing, then fires on the next successful GOD MACE attack within its configured window.

Spear Throw carries the actual GOD SPEAR ItemStack in a moving Item entity, hits eligible targets once along the first 10 blocks, travels to configured maximum distance and returns. This is custom Loyalty-style item motion, not an ItemDisplay or Trident projectile.

Inventory protection covers click/shift-click, cursor, hotbar/offhand swaps, drag, creative clone, double-click collection, player pickup, middle-click entity pick, hopper pickup/transfer and crafting. The `/goditem give <player> <mace|spear>` command is implemented.

The embedded resource pack is `src/main/resources/resources-pack.zip`; the plugin extracts it safely before generating/hosting the server pack.

See [BUILD-REPORT.txt](BUILD-REPORT.txt) for the detailed ability values, source-level verification and remaining tests.

## Commands
- `/goditem` — open the weapon selector.
- `/goditem give <player> <mace|spear>` — give a unique weapon to an online player.
- `/goditem pack status|generate|reload` — resource-pack tools.

## Build

Requires JDK 21, Maven and access to the Paper Maven repository:

```bash
mvn clean package
```

Output: `target/god-spear-mace-1.0.0.jar`.

**Current environment status:** Java 21 is available, but Maven is not installed and DNS to Maven Central/Paper's repository is blocked. `mvn clean package` cannot run here; no plugin JAR has been generated. No Paper server gameplay testing has been performed.

All source changes are on `full-rebuild`. Do not push to, merge into or modify `main`.
