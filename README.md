# WhymerCraft

A Paper plugin that turns Minecraft into a roguelike. Players pick a role in the lobby and go into a world together to find an objective. When the run ends, everyone loses their items and a new run starts in the same world. What players built is still there, and what they mined has grown back.

- **Needs:** Paper 26.4.1, Java 25, and Maven to build it
- **Plugin name:** `worldresetondeath`

## Set up a new server

See [server/README.md](server/README.md). The `server` folder has the lobby map, settings and saves.

## Update a running server

The repository only has the source code. **Pulling doesn't update the plugin**: it has to be built and installed too.

1. Pull `master`. It's the only branch to install from, because the others may not be finished or tested.
2. Run `mvn package` in the root of this repository, with Java 25 (`JAVA_HOME` has to point to it).
3. Copy `target/worldresetondeath-0.1.jar` to `plugins/update/` in the server's folder. Make that folder if it isn't there.
4. Restart the server. Paper moves the new file into `plugins` by itself.
5. Check that the log says `Enabling worldresetondeath` with no errors after it.

Restarting is safe in the middle of a run. Everything is saved, and the run goes on afterwards. Don't use `/reload`.

## Don't overwrite the live server's files

The files in the repository's `server` folder are an old copy from 1 January 2027. They're only for setting up a new server. Never copy them over a server that's in use, because these change while people play:

| File or folder | What's in it |
|---|---|
| `plugins/worldresetondeath/game_log.yml` | The current run, every earlier run, and all settings |
| `plugins/worldresetondeath/unlocks.yml` | The roles each player has unlocked |
| `plugins/worldresetondeath/death_log.yml` | Who ended how many runs |
| `plugins/worldresetondeath/seedFile.yml` | Seeds for new runs |
| `plugins/worldresetondeath/worlds/saved` | Every world that isn't being played in right now |
| `plugins/worldresetondeath/worlds/backups` | Backups of worlds |
| The rest of `plugins/worldresetondeath` | Blueprints and arenas |
| `lobby` | The lobby, the world that's being played in, and each player's inventory and statistics |

It's best to run the server outside of this repository. If it does run from the `server` folder, don't use `git reset --hard`, `git checkout`, `git restore`, `git stash` or `git clean` there, because they would replace or delete those files. Make a backup before pulling, and if git reports a conflict in `server`, keep the live files.

## Worlds

Each seed has its own world, and it stays when a run ends. The next run is in the same world unless an operator chooses another one.

| Stays | Gone or reset when the next run starts |
|---|---|
| Everything players have built, including farms, rails and portals | Items, wherever they are: players, ender chests, containers, furnaces, item frames, minecarts, animals |
| Animals, villagers and named mobs | Experience, and items on the ground |
| Tunnels and rooms that have something built in them, and the way between them | Mines: ores, terrain and trees grow back |
| Loot chests nobody has opened | Opened loot chests are full again, and vaults and trial spawners work again |
| | The dragon and its crystals come back. Dragon eggs and heavy cores that were placed are gone |

- **Torches alone don't keep a tunnel open**, because mines have them too. Rails, doors, chests, planks and so on do. To keep a plain tunnel, stand in it and use `/keep`.
- Ores in the walls of a tunnel that stays grow back too, unless they'd be in the way.
- **Worlds from before this was added** only get back ores that are mined from now on, because nobody wrote down what was mined before. Reset them to get everything.
- This happens in each part of a world when someone gets there, so it doesn't slow down the start of a run.

| Command | What it does |
|---|---|
| `/worlds` | Lists all worlds. Operators get buttons for everything below |
| `/worlds play <world>` | The next run is in that world |
| `/worlds reset <world>` | Starts that world over, and makes a backup first. If it's being played in, the run ends |
| `/worlds backup <world>` | Makes a backup |
| `/worlds backups` | Lists all backups |
| `/worlds restore <backup>` | Puts a backup back. What was there becomes a backup too |
| `/worlds deletebackup <backup>` | Deletes a backup for good |
| `/keep` | Any player can use this to keep the tunnel or room they're in |

Backups are zip files. Nothing deletes backups or old worlds automatically, so keep an eye on the disk, especially with `/nextseed random`.

## Settings

Players open the menu with the eye of ender in the lobby. It has the roles, the roles they still have to unlock, and a settings page.

**Anyone can change the settings until the first player joins a run.** After that, players can only change their own handicaps. Most settings stay the same for later runs. Operators can also use commands:

| Command | What it does |
|---|---|
| `/handicap calm <nights>` | No augments or extra difficulty for the first nights |
| `/handicap respawn <nights>` | Everyone respawns for the first nights |
| `/handicap base <potions>` | A home base at spawn that can revive dead players. `off` to turn it off |
| `/handicap resources <percent>` | That much of everyone's ores, metals, gems, coal and redstone is in a chest near spawn in the next run. `off` to turn it off |
| `/handicap <player> respawn on` | One player always respawns |
| `/handicap <player> damage <percent>` | One player takes less damage |
| `/minerspawn underground` or `spawn` | Where Miners start |
| `/augments <off, 1, 2 or 3>` | How many new augments there are each day |
| `/scaling <on or off>` | Mobs get more dangerous, and ambush players |
| `/stages <on or off>` | One objective after another, or only one |
| `/revive <on or off>` | Whether dead players can be revived |
| `/unlocks <on or off>` | Whether roles have to be unlocked first |
| `/nextseed <seed>` | The seed of the next run. If it was played before, its world is still there |
| `/nextseed same`, `random` or `pool` | What comes after each run: the same world (normal), a new one, or one of the seeds from `/addseed` |
| `/kys` | Ends the run and starts a new one |

Players can also use `/settings`, and these:

| Command | What it does |
|---|---|
| `/stats [player]` | What someone has done in all runs together. The book in the lobby opens it too |
| `/newrun` | Starts over, if you're dead and nobody else is online |
| `/worlds` and `/keep` | See [Worlds](#worlds) |

Every command is in [plugin.yml](src/main/resources/plugin.yml).

**The home base** starts with its potions in the ender chest. Someone has to put them in the dispenser before it can revive anyone. Each potion revives one player. The splash also weakens players within about 4 blocks. Revived players appear in the room. Anyone who ends up inside the reviver can get out by opening its trapdoor. Zombies can't open it, and they're too tall to fit through.
