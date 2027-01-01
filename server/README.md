# Server files

Everything needed to run the WhymerCraft server somewhere else: the lobby map, the current run, player data, settings and the plugin's game log.

Not included, because they can be downloaded or built: Java 25, Paper 26.4.1 and the plugin itself. Two secrets that were generated for the old server are left empty, and the server works without them.

To set it up:

1. Copy this folder to where the server should run.
2. Put `paper-26.4.1-94.jar` in it, from https://papermc.io/downloads/paper.
3. Put Java 25 in `java\jdk-25.0.5.1+2`, or change the path in `start.bat`.
4. Run `mvn package` in the root of this repository and copy `target/worldresetondeath-0.1.jar` to `plugins`.
5. Run `start.bat`. The first time, it asks you to accept Minecraft's EULA in `eula.txt`.

These files are a copy from 1 January 2027, and don't change when the server runs. Don't copy them over a server that's already in use. To update one, see the [main README](../README.md).
