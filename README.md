# GOD SPEAR MACE

Custom Paper plugin targeting **Minecraft 1.21.11** and **Java 21**.

## Current source snapshot

The current full project source is delivered in the ChatGPT conversation as `GOD-SPEAR-MACE-source.zip`. The archive is the authoritative source snapshot for this continuation. The previous README foundation/status text is superseded.

## Weapons

- **GOD MACE** — native Mace item with a unique persistent identity.
- **GOD SPEAR** — native `Material.NETHERITE_SPEAR`, not a Trident.

## Implemented source-level abilities

1. Wind Charge — right-click GOD MACE; real WindCharge entity.
2. Healing per Kill — eligible kill with GOD MACE heals to maximum health.
3. Angel Beam — activates on landing after the configured fall threshold.
4. Thunder Stick — Shift+Left Click GOD MACE.
5. Ground Breaker — three distinct player victims in a configurable attack window.
6. Divine Protection — 4/5/6/7 hits grant Strength II/III/IV/V with progressive Speed/Regeneration; unrelated effects are not removed.
7. Beyond — Shift+Right Click GOD MACE; tagged guards, target validation and cleanup.
8. Lunge — GOD SPEAR left-click with kill-based progression to level 10.
9. Thunder Dash — second left-click within configurable combo window triggers a double dash.
10. Spear Throw — hold/release right-click; the actual Netherite Spear ItemStack travels as an owner-locked Item entity and returns. This is not a Trident and not an ItemDisplay. Paper 1.21.11 does not expose a dedicated Bukkit spear-projectile entity interface, so flight/collision is custom server-side logic.
11. Shadow — Shift+Right Click GOD SPEAR; overlapping Sculk leases, chunk tickets and safe restoration.

Inventory protections cover click/shift-click, cursor, hotbar/offhand swaps, drag, creative clone, pickup and hopper pickup/transfer paths. `/goditem give <player> <mace|spear>` is implemented.

## Build status

- Java 21: available.
- Maven: not installed (`mvn: command not found`).
- Maven Central and Paper repository DNS: unresolved in the build environment.
- `mvn clean package`: blocked; no plugin JAR generated.
- Source parsing with javac found no Java syntax diagnostics, but API symbols cannot resolve without Paper API. This is not a successful compile.
- No Paper 1.21.11 gameplay testing has been performed.

See [BUILD-REPORT.txt](BUILD-REPORT.txt) for the detailed ability audit, implementation defaults, verification results and remaining live tests.

## Commands

- `/goditem` — open weapon GUI.
- `/goditem give <player> <mace|spear>` — give a unique weapon to an online player.
- `/goditem pack status|generate|reload` — resource-pack management.

All source changes belong on `full-rebuild`; do not modify `main`.
