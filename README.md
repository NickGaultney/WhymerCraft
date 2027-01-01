# WhymerCraft

A Paper plugin that turns Minecraft into a roguelike. Players pick a role in the lobby and go into a fresh world together to find an objective. When the run ends, the worlds are deleted and a new run starts.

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
| The rest of `plugins/worldresetondeath` | Blueprints, arenas and where players have built |
| `lobby` | The lobby, the worlds of the current run, and each player's inventory and statistics |

It's best to run the server outside of this repository. If it does run from the `server` folder, don't use `git reset --hard`, `git checkout`, `git restore`, `git stash` or `git clean` there, because they would replace or delete those files. Make a backup before pulling, and if git reports a conflict in `server`, keep the live files.

## Settings

Players open the menu with the eye of ender in the lobby. It has the roles, the roles they still have to unlock, and a settings page.

**Anyone can change the settings until the first player joins a run.** After that, players can only change their own handicaps. Most settings stay the same for later runs. Operators can also use commands:

| Command | What it does |
|---|---|
| `/handicap calm <nights>` | No augments or extra difficulty for the first nights |
| `/handicap respawn <nights>` | Everyone respawns for the first nights |
| `/handicap base <potions>` | A home base at spawn that can revive dead players. `off` to turn it off |
| `/handicap <player> respawn on` | One player always respawns |
| `/handicap <player> damage <percent>` | One player takes less damage |
| `/minerspawn underground` or `spawn` | Where Miners start |
| `/augments <off, 1, 2 or 3>` | How many new augments there are each day |
| `/scaling <on or off>` | Mobs get more dangerous, and ambush players |
| `/stages <on or off>` | One objective after another, or only one |
| `/revive <on or off>` | Whether dead players can be revived |
| `/unlocks <on or off>` | Whether roles have to be unlocked first |
| `/nextseed <seed>`, `random` or `pool` | The seed of the next run |
| `/kys` | Ends the run and starts a new one |

Players can also use `/settings`, and these:

| Command | What it does |
|---|---|
| `/stats [player]` | What someone has done in all runs together. The book in the lobby opens it too |
| `/newrun` | Starts over, if you're dead and nobody else is online |

Every command is in [plugin.yml](src/main/resources/plugin.yml).

**The home base** starts with its potions in the ender chest. Someone has to put them in the dispenser before it can revive anyone. Each potion revives one player. The splash also weakens players within about 4 blocks.
