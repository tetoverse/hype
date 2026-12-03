# hype

Minecraft **Fabric 1.21.1** mod connecting directly to TikTok LIVE from inside the game.

## Requirements
- Minecraft `1.21.1`
- Fabric Loader `>= 0.16.0`
- Fabric API (`fabric-api`)
- Java `21`

## Features
- **TikTok LIVE Connection & Simulator:** Connect directly with your `@username` (optional EulerStream API key / Session ID), use a local WebSocket/TikFinity bridge, or test events offline with the built-in simulator (`/hype sim`).
- **Configurable Rule Engine & Rate-Limited Queue:** Map gifts (by exact/comma-separated name or coin range), like thresholds, follows, shares, joins, comment keywords, viewer milestones, and stream goals to multi-action chains with cooldowns, scaling multipliers, and `ActionQueue` throttling.
- **TNT Pit Mode:**
  - Protected stadium arena (`ExplosionMixin`) with giant 1/2/3 MVP billboards (`hype:mvp_billboard`) and dynamic **`hype:avatar_block`** profile-photo tiles (`PER_BLOCK` or `GLOBAL` mode).
  - Four stadium architectures (`Obsidian Esports`, `Sakura Arena`, `Volcanic Crater`, `Celestial Amethyst`) with optional automatic theme rotation between rounds.
  - Seven TNT types (`Normal`, `Fast`, `Mega`, staggered `Rain`, 5-way `Cluster`, 3-stage `Drill`, layer-clearing `Nuke`) with landing-aware impact fuses and 3D fuse holograms.
  - Energy Shield canopy (`8s` default, configurable), active TNT Defuse, final-30s `OVERDRIVE` lights, win streak tracking, Top Rescuer tracking, and rising 3D damage popups.
- **Parkour Mode (Sky Parkour & Spiral Parkour):**
  - Procedural 4-biome **Sky Parkour** (`Sakura Isles`, `Quartz Temple`, `Emerald Canopy`, `Celestial Citadel`) with compact jumping islands, calibrated ballistic slime launch pads, ice glide speedways, ladder towers, step-exact fall detection, 3D rotating crystal checkpoint beacons, and automatic seed regeneration on finish.
  - Bundled 281k-block **Spiral Parkour** tower with 8 checkpoints, Y-height + checkpoint progress tracking, and custom map markers.
  - Viewer troll and assist actions: Golden Bridge, knockback, temporary glass wall, temporary ice floor, block vanish, safe TNT, and potion effects.
- **Pixel Studio UI & Broadcast HUD:**
  - Built-in `hype_studio_pack` resource pack (`279` PNGs) styling vanilla containers, HUD bars, tooltips, and menus with chamfered pixel frames.
  - Custom `studio_banner` swallowtail ribbon notifications replacing vanilla Minecraft titles, movable via the drag-and-drop HUD layout editor (`16:9` horizontal and `9:16` vertical presets).
  - **Living Stage Title Screen (`HypeTitleScreen`)** & upgraded Splash Screen replacing vanilla `TitleScreen` (with a resize-safe classic escape hatch): full-viewport 3-layer mouse-parallax pixel scenes (TNT Pit Stadium, 4-biome Sky Parkour archipelago, Spiral megatower), live real-skin 2.5D character showcase pedestal, asymmetric left navigation spine with one-click latest studio resume, floating theme/language pills, expandable TikTok LIVE pre-flight dock, and keyboard shortcuts (`Enter`, `W`, `N`, `H`, `M`, `L`, `1`-`3`).
  - Searchable `GiftPickerScreen`, `HypeSettingsScreen` (`ESC -> hype settings` when paused or `H` in-game), live TR/EN language switch, optional Windows TTS readout, **Studio Worlds Hub** (`HypeWorldsScreen` replacing the Singleplayer list with filters, world pinning, telemetry inspector, backup/rename/delete), and animated Void studio world creation.
- **HWID Licensing:** Activation screen verified against `hype-license` with Ed25519-signed 24-hour offline grace tokens and an in-game Admin tab.

## Default Profiles
- **TNT Pit Classic (`tnt_cukur_klasik`):**
  - Free: `300 Likes -> 2x Normal TNT`, `Follow -> +8 Blocks`, `Share -> Defuse TNT`, `Join (3s cd) -> +1 Block`, `Comment !tnt (10s cd) -> 1x TNT`
  - Gifts: `Rose -> 1x TNT`, `GG -> 8s Shield`, `Finger Heart -> 3x Fast TNT`, `Doughnut -> Mega TNT`, `50-99c -> Cluster TNT`, `100-249c -> Staggered Rain`, `250-499c -> Drill TNT`, `500+c -> Nuke TNT`
- **Parkour Chaos (`parkur_kaos`):**
  - Free: `100 Likes -> Speed + Jump Boost`, `Follow -> Slow Falling + Firework`, `Share -> Golden Bridge`, `Join -> Welcome Spark`
  - Gifts: Configurable knockback, blind/nausea/slowness debuffs, glass walls, ice floors, vanish blocks, and safe TNT

## Commands
| Command | Action |
|---|---|
| `/hype status` | Show live connection state, metrics, and queue count |
| `/hype connect <username>` | Connect to a TikTok LIVE stream |
| `/hype disconnect` | Disconnect active stream |
| `/hype sim <gift\|like\|follow\|share\|join\|comment> ...` | Simulate TikTok LIVE events locally |
| `/hype pit <build\|reset\|clear\|mark\|give\|resetscore\|refreshmvp>` | Manage TNT Pit arena and scores |
| `/hype pit <theme\|shield\|defuse\|cluster\|drill\|nuke>` | Switch stadium theme or trigger pit abilities/TNTs |
| `/hype parkour <sky [steps]\|build\|attach\|start\|reset\|cp>` | Generate, attach, run, or reset Parkour courses |

## Build & Test
```bash
./gradlew clean test build
```
- Output jar: `build/libs/hype-0.1.0.jar`
- Verify bundled studio resource pack assets:
```bash
python tools/generate_studio_assets.py --verify
```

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
