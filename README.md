# AdvancementHunt (Paper 26.1.2)

A feature-packed two-player Minecraft Java Edition advancement-hunting plugin built for **Paper 26.1.2** (Java 25).

## Features

- **Multiple Game Modes**
  - **Single** — First player to complete the target advancement wins.
  - **Best of 3 / Best of 5** — Multi-round race; first player to 2 or 3 wins takes the match.
  - **Points Race** — Timed match where `EASY = 1`, `MEDIUM = 2`, `HARD = 3` points; completing a target rotates immediately to the next!
  - **Lockout 5 / Lockout 9** — Bingo-style shared board; completing any advancement locks it out for your opponent!
- **Minecraft Title Reveal & Boss Bar Timer**
  - Optional `3-2-1` countdown followed by bold Minecraft **Title & Subtitle** reveal (colored by frame: Task green, Goal aqua, Challenge light purple).
  - Optional & customizable **Boss Bar Timer**: `10m`, `20m`, `30m`, **`off` (No Timer)**, or any custom duration (`5m`, `15m30s`, `1h`, `90s`, `12:30`). Smoothly shifts `GREEN → YELLOW → RED` with warning pings.
- **Match Rules Toggles in `/hunt setup` GUI** — Click to toggle **PvP**, **Keep Inventory**, **Revoke Target**, **Headstart Grace (0s/30s/60s/120s)**, **Tracker Compass**, **Hints**, **Fair Spawn Sync**, and **Rematch New World**.
- **Paginated In-Game Advancement Picker (`/hunt pick`)** — Shows each advancement's actual `ItemStack` icon, frame color, description, hint, difficulty, and your **personal best completion time**. Left-click to select; Shift-click to start immediately!
- **Fair Spawn Sync & Fresh World Rematch (`/hunt rematch [newworld]`)** — Optional spread spawn sync and automatic fresh random-seed arena world generation via `WorldCreator`.
- **Skip / Vote-to-Reroll (`/hunt skip`)** — When both hunters vote yes, rerolls the current target (or swaps an unclaimed Lockout goal).
- **Live Criteria Progress & Hints** — Action bar updates (`Progress: 12/36`) for multi-criteria advancements; automatic halfway hints + `/hunt hint`.
- **Opponent Tracker Compass** — Optional tagged compass that tracks your opponent in the same dimension (even in the Nether/End via lodestone tracking) with right-click & periodic distance pings.
- **Persistent Stats & Match History (`stats.yml`)** — Tracks wins, losses, draws, win streaks, best streaks, personal bests per advancement, and recent match history.
- **Async Discord Webhooks** — Optional embeds posted off the main thread for match start, round wins, victories, and draws.

## Commands

| Command | Description | Permission |
| --- | --- | --- |
| `/hunt join` / `/hunt leave` | Join or leave the 2-player queue | `advancementhunt.play` |
| `/hunt skip` | Vote to reroll target (2/2 required) | `advancementhunt.play` |
| `/hunt hint` | Show hint for current target or open Lockout goals | `advancementhunt.play` |
| `/hunt goals` | View current target or Lockout board status | `advancementhunt.play` |
| `/hunt status` | View current match status, mode, hunters, and timer | `advancementhunt.play` |
| `/hunt list [easy\|medium\|hard\|all]` | Browse advancements (hover for goal/hint, click to fill start command) | `advancementhunt.play` |
| `/hunt stats [player]` | View W/L/D, streaks, and completed advancements | `advancementhunt.play` |
| `/hunt history` | View recent match history | `advancementhunt.play` |
| `/hunt setup` | Open the 54-slot visual setup dashboard | `advancementhunt.admin` |
| `/hunt pick` | Open the paginated advancement picker GUI | `advancementhunt.admin` |
| `/hunt mode <single\|bo3\|bo5\|points\|lockout5\|lockout9>` | Change the game mode | `advancementhunt.admin` |
| `/hunt players <p1> <p2>` | Explicitly set the two hunters | `advancementhunt.admin` |
| `/hunt start [timer] [mode] [diff\|adv]` | Start a match | `advancementhunt.admin` |
| `/hunt rematch [newworld]` | Replay previous setup (optional fresh seed world) | `advancementhunt.admin` |
| `/hunt timer <10m\|20m\|30m\|off\|custom>` | Set or disable boss bar timer (live or lobby) | `advancementhunt.admin` |
| `/hunt reroll` | Force-reroll target (or swap Lockout goal) | `advancementhunt.admin` |
| `/hunt stop` | Stop the active hunt | `advancementhunt.admin` |
| `/hunt reload` | Reload `config.yml` | `advancementhunt.admin` |

Aliases: `/advhunt`, `/ah`

### Examples

```text
/hunt setup
/hunt pick
/hunt start 10m easy
/hunt start 20m bo3 all
/hunt start 30m points all
/hunt start off lockout5 medium
/hunt start 15m story/lava_bucket
/hunt rematch newworld
/hunt skip
/hunt hint
/hunt stats
```

## Building

Requires **JDK 25** (`C:\Program Files\Java\jdk-25.0.2`) and **Gradle 9.1+**.

```powershell
gradle build
```

Output JAR: `build/libs/AdvancementHunt-1.0.0.jar`.

Drop it into your Paper 26.1.2 server's `plugins/` folder and restart. Configure defaults, advancement hints, point values, and Discord webhooks in `plugins/AdvancementHunt/config.yml`.
