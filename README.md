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
| `plugins/worldresetondeath/guides.yml` | Where the guides stand in the lobby |
| `plugins/worldresetondeath/training` | The items of everyone who's in the training ground right now. Without it, they'd lose them |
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
| [Relics](#trials-and-relics) | Trials that weren't finished |
| Loot chests nobody has opened | Opened loot chests are full again, and vaults and trial spawners work again |
| | The dragon and its crystals come back. Dragon eggs and heavy cores that were placed are gone |

- **Torches alone don't keep a tunnel open**, because mines have them too. Rails, doors, chests, planks and so on do. To keep a plain tunnel, stand in it and use `/keep`.
- Ores in the walls, floor and ceiling of a tunnel that stays grow back too, also after `/keep`. Only ones that would be in the way don't. Places that were kept with `/keep` before this was added don't get theirs back, because nobody wrote down where they were.
- **Worlds from before this was added** only get back ores that are mined from now on, because nobody wrote down what was mined before. Reset them to get everything.
- This happens in each part of a world when someone gets there, so it doesn't slow down the start of a run.

| Command | What it does |
|---|---|
| `/worlds` | Lists all worlds, and how many relics each has. Operators get buttons for everything below |
| `/worlds play <world>` | The next run is in that world |
| `/worlds reset <world>` | Starts that world over without its relics, and makes a backup first. If it's being played in, the run ends |
| `/worlds backup <world>` | Makes a backup |
| `/worlds backups` | Lists all backups |
| `/worlds restore <backup>` | Puts a backup back. What was there becomes a backup too |
| `/worlds deletebackup <backup>` | Deletes a backup for good |
| `/keep` | Any player can use this to keep the tunnel or room they're in |

Backups are zip files. Nothing deletes backups or old worlds automatically, so keep an eye on the disk, especially with `/nextseed random`.

## Trials and relics

Players can take on trials near spawn. Each one gives a relic, an item that works in every later run in the same world.

1. When a run starts, everyone gets 3 trials to choose from, and sees what each one gives. Later in a world it's 4. Use `/trials`, or the board at spawn, to vote.
2. Only the trial that wins the vote appears, within about 300 blocks of spawn. Everyone gets a compass that points to it.
3. Right-click the lodestone there when everyone is inside. There's only one try. Whoever is defeated is put back outside, and doesn't leave a zombie behind. Players can't hurt each other in there.
4. The land is put back afterwards. After winning or losing, there's a new set to choose from in the morning. One that was lost comes back later.

Losing a trial counts as one death, however it was lost and however many players were defeated: monsters get 25% more health and damage for the rest of the run. The next day also has one more augment than usual. Giving up before it starts, a server restart, or the run ending doesn't count as losing.

Every trial has fighting, and its monsters get stronger with deaths and cleared objectives, just like all others. In the sky, the clock stands still during a fight for up to 3 minutes. Monsters along the way leave players alone on the start and on platforms where a fight was won. Falling off takes 3 hearts, less with armor. Operators can use `/trials difficulty <easy | normal | hard>`, which is also on the settings page. Easy has 30% more time and 30% fewer monsters, and hard has 20% less time and 40% more monsters.

Relics belong to the world they were won in. A new world starts without any, and resetting a world takes them away. Every player in the world has their own copy of each one, even if they weren't there when it was won. A new relic comes to everyone right away, or when they're revived or join. In later runs, and after dying, everyone takes theirs from the vault at spawn, as many as they like unless there's a limit.

| Trial | Relic |
|---|---|
| The Headhunters | Giant Slayer, a sword that hurts big monsters more |
| The Shooting Gallery | Endless Bow |
| Chained | Blood Bond, a chestplate that shares damage with teammates |
| Hold the Bell | Raid Horn, which starts a raid anywhere, once per run for the whole team |
| The Climb | Wind Boots, for jumping again in the air |
| Phase Run | Blink Stone, for jumping 8 blocks forward in an instant |
| Stepping Stones | Endless Pearl |
| Ring Race | Elytra. The Hat also learns to hover, by sneaking while gliding |
| The Heist | Backpack with 18 slots |
| Rush Hour | Endless Lunchbox |
| Treasure Hunt | Seeker's Compass, which finds what the objective needs |

| Command | What it does |
|---|---|
| `/trials` | Shows the trials to choose from, or where the chosen one is. It can also give up on it, and then there's a new choice in the morning |
| `/relics` | Shows the vault. Relics can only be taken and returned at spawn |
| `/pouch` | Opens the charm pouch, to take out the charms you use by right-clicking |

## Duelists

Duelists are characters out in the world who offer a duel for a prize. They don't attack anyone. For now there's only one, The Ash Knight, who fights with fire and gives 4 blaze rods. They don't come by themselves yet: an operator has to call them.

1. Right-click a duelist to see the prize, what's in the pot, and what it costs to try: 4 iron ingots or 8 cooked meat. It's taken right away.
2. After a countdown of 5 seconds, it's one on one in a ring of 32 blocks across. Nobody else can hurt or help either of them. Blocks can't be placed or broken in there, and leaving the ring for 5 seconds loses the duel.
3. The winner gets the prize, their stake, and the pot, and the duelist leaves. A lost stake goes in the pot, so a teammate can win it back.

Every player gets one try. Losing isn't a death, and doesn't make monsters stronger. After 5 minutes it's a draw, and the stake goes back. That also happens when the server restarts or the run ends during a duel. Logging off counts as losing. Duelists get stronger with deaths and cleared objectives, like other monsters, and leave the next morning.

| Command | What it does |
|---|---|
| `/duels` | Shows which duelists are around, where they are, and what there is to win |
| `/duels spawn ash_knight rookie` | Operators only. Calls one to where you stand. If they're already around, they move, and everyone can try again |

## Bosses

The Ender Dragon and the Wither are much harder than in ordinary Minecraft. Operators can turn that off with `/bosses normal`, or on the settings page. A run that was already going on when this was installed keeps the ordinary ones.

**The dragon**

1. **The crystals:** each tower gives it a power, like lightning, a shield or healing. The name is above each crystal, and it's different every run. Breaking a crystal takes that power away, but makes the others 10% stronger.
2. **The home base:** at half its health, it attacks the home base. It announces what it goes for, and enough damage makes it break off. First come the zombies of dead players, which survive two dives, then the reviver, then buildings. Containers with items in them are left alone. The way to The End is closed in the meantime.
3. **The island:** at a quarter, it flees to The End, and leaves a portal near spawn that leads there. The island falls apart from the outside in.

Everything it broke at home is put back when the run ends. The island comes back right after the dragon dies, or when the run ends.

**The Wither**

- Ten seconds after the last skull, it pulls everyone in the run into an arena above the Nether, except dead players and anyone in a trial or another arena. A portal stays where the skulls were, so that others can come later. The skulls and soul sand are gone, whatever happens.
- It splits into three. The Thief steals potion effects, the Gravedigger raises skeletons until someone breaks their graves, and the Gunner shoots where players are going to be. When one dies, the others get faster and learn from it.
- When the first and the second die, their ghosts take over a player's body, which attacks the others. That player fights the ghost in a room of their own. Winning brings them back. If they lose, someone has to splash Weakness on the body or beat it, which doesn't hurt the player. When nobody is there to do that, they get another duel after 15 seconds.
- Dying to the Wither itself is a real death. Losing a duel isn't.

**Both** have more health with more players and more deaths, and heal when nobody is there. Explosions do at most 5% of their health each. After a server restart, the dragon goes back to the start of the part it was in, and the Wither's heads that are still alive are healthy again.

## Guides in the lobby

Seven characters in the lobby explain the game to new players. Right-click one to ask questions. Some of them also take players to the matching part of the training ground. The answers go by the current settings and run, for example what the objective is or who's dead.

**They aren't there until an operator places them.** Stand in the lobby where one should be, look the way it should look, and use the command:

| Command | Who comes |
|---|---|
| `/guide place guide` | The Guide, for new players: what the game is and how to win. Anyone who has never played sees a trail to them |
| `/guide place coach` | The Coach: roles |
| `/guide place undertaker` | The Undertaker: dying and reviving |
| `/guide place challenger` | The Challenger: trials and fights for roles |
| `/guide place collector` | The Collector: relics |
| `/guide place watchman` | The Watchman: nights, ambushes, augments and curses |
| `/guide place slayer` | The Slayer: the Ender Dragon and the Wither |
| `/guide remove <name>` | Takes one away |
| `/guide list` | Shows where each one stands |

Placing one again moves it.

## Training ground

With `/training`, players can try every role and relic, and a few trials, in a room of their own. That includes roles they haven't unlocked and relics nobody has won. Nothing that happens there counts, and nobody really dies.

- **Who can go:** everyone who's in the lobby, and dead players while they wait. They're pulled out as soon as they're revived. Someone who's alive in the run can't, unless they're an operator.
- **Their own things are safe.** They're saved in a file when a player goes in, and given back when they leave, log off, or the run ends. That also works after a crash. What they had in a run that has ended is gone, as always.
- **Each role has 3 small tasks** that show what's special about it. They start when a player picks a role in the yard, and the control panel can skip them or bring them back. At the end, players see what the role is there for and what to do first. That's also on a page of the role's book.
- **Other places**, all from the control panel: a graveyard to practice reviving, a dark street to see ambushes, a whole run in 5 minutes for new players, and trials.
- **Practice trials** cost nothing to lose and have no prize. Everyone can practice The Headhunters, The Climb and The Heist. Operators can test all the others too, except the Treasure Hunt, which needs a whole world. Friends they've invited can join in.
- **Nobody has to wait for teammates.** In the yard, a teammate who isn't a player can be healed by a Blood Medic or a Glutton.
- **The control panel** in the hotbar changes the role, calls monsters, and sets how strong they are, the time of day and the rain. It also has supplies and a button for everything that has to recharge.
- **Relics** are in the hall behind the yard. Click on a stand to take one or put it back.
- **Friends** can be invited, up to 4 players in a room. There are 6 rooms. When they're all taken, players wait in line.

| Command | What it does |
|---|---|
| `/training` | Goes there, or opens the control panel |
| `/training first` | Starts the short run for new players |
| `/training yard` | Goes to the yard, where roles are tried |
| `/training relics` | Goes to the relics |
| `/training graveyard` | Goes to where reviving is practiced |
| `/training street` | Goes to where ambushes are practiced |
| `/training trials` | Shows the trials to practice |
| `/training trial <name>` | Goes to one of them |
| `/training <role>` | Changes the role in there |
| `/training invite <player>` | Invites someone who can come right now |
| `/training join <player>` | Goes to someone who sent an invitation |
| `/training leave` | Goes back |

It's a world of its own, called `training`. There's nothing in it to keep, because rooms are built again every time. The last things that each player got back stay in `plugins/worldresetondeath/training/given-back`, in case something went wrong.

## Settings

Players open the menu with the eye of ender in the lobby. It has the roles, the roles they still have to unlock, and a settings page.

**Anyone can change the settings until the first player joins a run.** After that, players can only change their own handicaps. Most settings stay the same for later runs. Operators can also use commands:

| Command | What it does |
|---|---|
| `/handicap calm <nights>` | No augments or extra difficulty for the first nights |
| `/handicap respawn <nights>` | Everyone respawns for the first nights |
| `/handicap base <potions>` | A home base at spawn that can revive dead players. `off` to turn it off |
| `/handicap resources <percent>` | When a run ends, that much of what everyone found in it is added to what every next run starts with, in a chest near spawn. That goes for ores, metals, gems, coal and redstone, and for [rare things](#saved-resources). What was saved before always stays. `off` to turn it off and start over |
| `/handicap resources limit <on\|off>` | Whether there's a limit to how many rare things are saved. On by default |
| `/handicap <player> respawn on` | One player always respawns |
| `/handicap <player> damage <percent>` | One player takes less damage |
| `/minerspawn underground` or `spawn` | Where Miners start |
| `/augments <off, 1, 2 or 3>` | How many new augments there are each day |
| `/scaling <on or off>` | Mobs get more dangerous, and ambush players |
| `/bosses <normal or hard>` | Whether the Ender Dragon and the Wither are [harder than usual](#bosses) |
| `/stages <on or off>` | One objective after another, or only one |
| `/revive <on or off>` | Whether dead players can be revived |
| `/unlocks <on or off>` | Whether roles have to be unlocked first |
| `/relics limit <number or off>` | How many relics each player can bring into a run. Normally there's no limit |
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

### Saved resources

With `/handicap resources 25`, every run starts with a quarter of what was found in all runs before it. Ores, metals, gems, coal and redstone have no limit. These do, so that there's always something left to do:

| Resource | Also counts | Most that's saved |
|---|---|---|
| Blaze rods | 2 blaze powder as a rod | 4 |
| Ender pearls | Eyes of ender | 8 |
| Nether wart | Nether wart blocks, as 9 | 16 |
| Wither skeleton skulls | | 2 |
| Soul sand | Soul soil | 16 |
| Ghast tears | | 2 |
| Gunpowder | | 32 |
| Glowstone dust | Glowstone, as 4 | 32 |

What's too little for a whole item isn't lost: at 25%, 1 skull in each of 4 runs makes 1 saved skull. Things have to be in an inventory or a chest, or lie on the ground. Skulls that have been put down and wart that's still growing don't count.
