# SKILL SMP 1.2.0

A server-side Paper plugin designed for Minecraft Java 1.21.11. Bedrock players can use the same server-side commands and inventory menus when they connect through compatible Geyser + Floodgate versions.

## Requirements

- Minecraft Java server: Paper 1.21.11
- Java runtime and build toolchain: Java 21
- Gradle 8.8 or newer
- Geyser-Spigot and Floodgate are optional soft dependencies for Bedrock cross-play (install versions compatible with your server build)

## Build

From this directory, run:

```bash
gradle build
```

The plugin JAR is generated in `build/libs/`.

## Install

1. Stop the Paper server and make a backup of the server folder, especially `plugins/SkillSMP/data.yml` and `plugins/SkillSMP/config.yml`.
2. Copy the generated `SKILL-SMP-1.2.0.jar` into `plugins/`.
3. Keep Geyser-Spigot and Floodgate installed if Bedrock clients will join.
4. Start the server and review `plugins/SkillSMP/config.yml`.
5. Give admin access only to trusted operators. The owner can grant the plugin admin role with `/tag <player> add admin`.

## Commands

### Player commands

- `/skill` — open the main menu
- `/tpa <player>`, `/tpaccept`, `/tpdeny`
- `/sethome [name]`, `/home [name]`, `/homes`, `/delhome <name>` — five homes by default
- `/rtp`
- `/kits`, `/kit <name>`
- `/crates`, `/shards`, `/shardshop`
- `/jobs [miner|farmer|hunter|builder]`
- `/team create <name>`, `/team invite <player>`, `/team accept`, `/team leave`, `/team info`
- `/enderchest` (alias `/ec`)
- `/bal`, `/money`, `/pay`, `/shop`, `/sell`, `/ah`, `/leaderboard`

### Admin commands

- `/skadmin` — admin menu
- `/skadmin reload`
- `/skadmin balance <player> <amount>`
- `/skadmin shards <player> <amount>`
- `/skadmin shop add|remove ...`
- `/skadmin sell add|remove ...`
- `/skadmin kit ...`, `/skadmin crate ...`
- `/skadmin setting <key> <value>`
- `/crates give <player> <crate> [amount]`
- `/tag <player> add|remove admin` — owner/operator role management

## 1.2.0 additions

- Jobs: miner, farmer, hunter and builder; configurable money and shard rewards with a per-player action cooldown.
- Shard balances and a configurable shard shop.
- Basic persistent teams with owner invites, accept and leave.
- `/enderchest` and `/ec`.
- Configurable first-join and returning-player messages.
- Crates now roll weighted random rewards. Configure each reward as `MATERIAL:AMOUNT:WEIGHT`; weights are relative. For example, `DIAMOND:2:1` and `IRON_INGOT:16:8` give the iron reward eight times the weight of the diamond reward.
- RTP has an in-progress guard and avoids the player's previous RTP destination within 100 blocks, fixing rapid double activation and repeated nearby destinations.
- Compact scoreboard with kills, deaths, balance, shards and online count.

## Configuration notes

- `server.max-homes` defaults to 5.
- `jobs.reward-cooldown-millis` controls how often a player can receive a job reward.
- `jobs.rewards.<job>.money` and `.shards` set per-action rewards.
- `shard-shop.items.<MATERIAL>.cost` and `.amount` configure shard shop offers.
- `messages.first-join` and `messages.join` support `%player%` and legacy `&` color codes.
- Crate reward weights are relative weights, not percentages. The preview calculates each reward's percentage from the configured valid total weight.

## Cross-play and performance

This plugin uses Bukkit/Paper inventory menus and commands rather than Java-only client mods, so Geyser-connected Bedrock players can access the same core features. Bedrock UI rendering is handled by Geyser; test each menu on the exact Geyser/Floodgate build you run. This plugin cannot raise a player's device FPS. It can only reduce or manage server-side work. Avoid claiming zero lag; performance depends on server hardware, view distance, plugins and player count.

## Testing status

The source and YAML were reviewed for structural consistency. This workspace did not have Gradle or the Paper API dependency available, so a full Java compilation and live Paper/Geyser integration test have not been performed here. Build and test on a backup server before production use. Existing `data.yml` should be preserved when updating to avoid losing balances, homes and player statistics.
