# WhymerCraft

A Paper 26.4.1 plugin (Java 25, Maven). Read [README.md](README.md) before you install or update a server.

- Pulling doesn't update the plugin. Build it with `mvn package`, copy `target/worldresetondeath-0.1.jar` to the server's `plugins/update/`, and restart.
- Only install from `master`. Other branches may not be finished or tested.
- The live server's `lobby` and `plugins/worldresetondeath` folders hold everyone's progress, including every world and its backups (`plugins/worldresetondeath/worlds`). Never replace them with the old copies in this repository's `server` folder, and never run git commands that discard changes there.
- Ask before restarting while people are playing.
