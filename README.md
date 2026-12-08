# SKILL SMP v3.1  (Paper plugin for Minecraft Java 26.3 - Java + Bedrock through Geyser)

## v3.1 = Minecraft 26.3 "Wilderness Bound" update
- Built for Java 26.3 (Paper 26.3, Java 25). plugin.yml api-version is now 26.3, pom.xml uses the Paper 26.3 API
  (range [26.3.build,26.4)). If Maven cannot find it, change that line to [26.1.2.build,) and build again.
- Texture pack updated for pack format 97.1 (26.3). It also works with newer versions (max_format 130).
- Shop version 4: +4 categories for the new 26.3 blocks: Wilderness (poplar wood set, red/orange/yellow poplar leaves and
  saplings, shelf mushrooms, red shrub, straw bed), Cushions (16 colors), Wool Stairs & Slabs, Concrete Stairs & Slabs.
  The item names were taken from the 26.3 update notes; if one of them has a different name on your server it simply stays
  hidden and the console tells you how many (look for "shop items are not in this Minecraft version").
- Update the server first: Paper 26.3 (papermc.io/downloads/paper), and the LATEST Geyser + Floodgate builds
  (geysermc.org/download) so Bedrock players (26.50+) can join. EssentialsX is not needed by this plugin.
- Minecraft 26.4 "The Deep Freeze" comes out on December 8. This plugin has api-version 26.3, so it keeps loading on 26.4,
  but update Paper, Geyser and Floodgate together and test on a copy first.
- Note for your world rules: since 1.21.11 the gamerule is  /gamerule keep_inventory true  (old name keepInventory).
- Idea for the next update: 26.3 added the /posteffect command (resource-pack screen shaders per player), it could be used
  for real screen filters in the Visual FX menu. Not included yet because it must be tested on a 26.3 client first.

# (older notes) SKILL SMP v3.0

DonutSMP / FireMC / BattlePie style all-in-one plugin, made light for phones (Bedrock) and PC (Java).

## What is in v3.0
- NEW MENU LAYOUT: the compass opens a small main menu with 5 categories (Travel, Economy, Rewards, Fight, Profile),
  every category opens a hub with its buttons. Fewer slots on screen = big, easy buttons on phones.
- ADMIN PANEL (6 categories): Players, Economy, Content, Server, Customize, PvP & Bosses.
  Customize = server name, theme/colors/gradients, menu editor (rename buttons, icons), messages editor,
  and an editor for EVERY setting of config.yml. Nothing is hard-coded.
- SERVER NAME + THEME: /servername <name> (owner), /theme, or Admin -> Customize. Blue, purple, green, gold, red,
  gradients (sunset, fire, ocean, rainbow, your own hex colors). Changes menus, dashboard, chat, titles.
- SEE PLAYER INVENTORY / ENDER CHEST (admin / owner only): Admin -> Players, or /invsee <player>, /ecsee <player>.
  Online players: live view, you can move items. Offline players: read-only copy saved when they logged out.
- MISSIONS: 9 daily missions per player (missions.yml). Finish, claim the reward, the mission comes back 24 hours
  after the claim. Types: break ores/logs/crops, kill monsters, kill players, fish, play time, job earnings, crates.
- ANNOUNCEMENTS: gradient text in purple, blue, green, fire, gold, ocean, sunset, rainbow.
  /announce [title|bar|boss] <style> <text>  or Admin -> Server -> Announcements. Auto announcer uses styles too.
- RANKS: Member, Rich, Ultra Rich (automatic by money), VIP, Mod, Admin, Owner (given by admins: /rank set <player> <rank>).
  Prefix in chat and in the tab list. All names, prefixes and limits are in config.yml -> ranks.
- OP ITEMS: kits op-armor, op-sword, op-tools, op-bow, op-mace, op-god (full netherite armor with every enchant,
  elytra, mace with Density + Breach + Wind Burst, netherite sword...). OP Crate + GOD Crate (keys can be bought
  with money or shards), OP gear in the shard shop.
- /enchant <enchantment|all|clear> [level]  (owner / operators only). Level up to 255 on the item in your hand,
  any item, conflicting enchants work together (Density + Breach on a mace, Sharpness + Smite ...).
  Example: /enchant efficiency 255      /enchant all 255
- BOSS FIGHTS: Wither and Ender Dragon get 20x health (boss.health-multiplier), hit 4x harder, 4 phases
  (lightning, minions, healing, rage), a boss bar and rewards for everybody who fought. All in config.yml -> boss.
- EVENTS: double job pay, double shards, airdrop chest, boss event. Random every hour or start one yourself
  (/event start <id>, Admin -> Server -> Events).
- LAG CLEAR TIMER: choose 5, 10, 15, 20 or 30 minutes (Admin -> Server -> Lag clear timer). Items and XP orbs are
  removed with a warning. Mobs per chunk are limited by the optimizer.
- VISUAL FX (compass -> Profile -> Visual FX): twinkling stars and an aurora at night, golden sunrise / sunset /
  midnight sky, soft rain / always clear weather, full brightness (Nether + caves), End sparkles and a black hole with
  a glowing accretion disk. Opt-in per player, 4 levels (OFF, LITE, BALANCED, ULTRA), switches off by itself when
  the server TPS is low and when FPS boost is on.
- TEXTURE PACK (made for you): custom soft sun, silver moon with 8 phases, fluffy clouds, calm rain and snow, and a
  nebula sky for the End. Java and Bedrock versions are included (see below).
- Everything from v2: shards + AFK zone, teams, PvP + arena, jobs, 648-item shop, crates with % chances and keys,
  player settings, FPS boost, /enderchest, bounties, daily reward, warps, lag-free optimizer.

## Install / update
1. Upload all files to GitHub (same names replace, new files are added), run the build, put the new jar in plugins/.
2. First start: config.yml is replaced by the new layout (old one saved as config-old.yml). shop.yml stays.
   Your data.yml, kits.yml, crates.yml, jobs.yml, shards.yml are kept. NOTE: the OP kits / OP crates are added to
   kits.yml and crates.yml only on a NEW install. To get them on an existing server delete plugins/SkillSMP/kits.yml and
   crates.yml (the plugin writes the new ones) or copy the text from the new files.
3. Make yourself owner: /op <you> or /tag <you> add owner.

## Texture pack
- Java: upload SkillSMP-Visuals-Java.zip to a place with a DIRECT download link (a public GitHub release works),
  then in config.yml: resourcepack.url = the link, resourcepack.sha1 = 6a95f97539d8e990b8cd98fa344eea55cc58ccc5, resourcepack.auto-send = true.
  Players can also tap Profile -> Texture Pack. (Pack format 97.1 for 26.3, min_format 69, max_format 130.)
- Bedrock: put SkillSMP-Visuals-Bedrock.mcpack into plugins/Geyser-Spigot/packs/ and restart. Geyser sends it to Bedrock players.

## About "shaders" (please read)
A server plugin cannot run a real shader (Iris / BSL / OptiFine): shaders run on the player's own GPU.
What this plugin does instead is light on every device: particle effects + per-player sky mood + the texture pack.
For real shadows on PC (Java) players can install Iris + a shader pack themselves. On Bedrock, mobile players can
turn on Vibrant Visuals in their own video settings (if their device supports it).
The black hole is made of particles (a glowing ring), it is not a texture. Redesigned mob textures are NOT included in this version.

## Commands (new in 3.0)
/servername /theme /announce /rank /enchant /event /invsee /ecsee /missions /visuals /pack
(plus all older commands: /menu /tpa /home /warp /spawn /kit /crates /rtp /shop /sell /ah /top /jobs /shards /afk
/team /tc /arena /enderchest /settings /lag /lagclear /bounty /daily /adminpanel /economy ...)

## Known limits
- Not tested on a live server by the author: send errors / bugs and they will be fixed.
- Visual FX particles are visible about 25 blocks around the player (client limit), so stars / aurora / black hole follow the player's view.
- No Vault bridge, auction listings don't expire, crate keys are virtual, /pay works for online players.
