# hype

Minecraft **Fabric 1.21.1** mod connecting directly to TikTok LIVE from inside the game.

## Features
- **Direct TikTok LIVE + WebSocket Backup + Simulator:** Connect directly with your `@username` (optional EulerStream API key / Session ID), use a local WebSocket/TikFinity bridge, or test everything offline using the built-in event simulator.
- **Zero-Hardcode Rule Engine:** Map gifts (by name or coin range), like thresholds, follows, shares, comment keywords, stream joins, viewer milestones, and goals to multi-action chains with lag-safe rate limiting (`ActionQueue`).
- **TNT / Pit Fill Minigame:** Configurable arena, 100% protected walls/floor/world (`ExplosionMixin`), 4 customizable TNT profiles (`Normal`, `Fast`, `Mega`, `Rain`) with sender nametags, Win/Lose/timer loop, and dynamic **`hype:avatar_block`** blocks textured with the latest supporter's TikTok profile photo (`PER_BLOCK` or `GLOBAL` mode). Default rule: `300 likes -> 2x TNT`.
- **Spiral Parkour Challenge:** Bundled 281k-block Spiral Parkour map with 8 checkpoints, Y-height + checkpoint progress tracking, fall recovery, custom map markers, and self-healing temporary troll actions.
- **Flat Matte HUD & Settings (`hype settings`):** Anti-slop flat UI (zero gradients, zero neon), drag-and-drop HUD layout editor (`16:9` & `9:16`), TR/EN live language toggle, optional Windows TTS readout, accessible via **`ESC -> hype settings`** (paused) or **`H`** (live unpaused).
- **HWID License Protection:** Mandatory activation screen verified against `hype-license` with Ed25519 signed 24-hour offline grace tokens.

## Build
Requires **Java 21**:
```bash
./gradlew clean test build
```
Output jar: `build/libs/hype-0.1.0.jar`

## License Admin CLI (Server)
```bash
hype-admin create --note "owner"
hype-admin create --days 30 --note "customer"
hype-admin list
hype-admin stats
hype-admin audit 25
hype-admin extend HYPE-XXXX-XXXX-XXXX --days 30
hype-admin reset-hwid HYPE-XXXX-XXXX-XXXX
hype-admin revoke HYPE-XXXX-XXXX-XXXX
```
