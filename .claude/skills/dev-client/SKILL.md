---
name: dev-client
description: Launch, restart, check and stop the AE Singularity dev client (Minecraft with the mod, AE2 and the testbed rigs) so the user can hand test, or so you can see a change working in game. Use when asked to start, launch, run, restart or reload the game, the client, the test game or the dev world, or to run a testbed rig.
---

# The dev client

The dev client is NeoForge's `runClient`: Minecraft 1.21.1 with this mod and AE2, from `packages/ae-singularity`. It joins a saved world on its own, and the mod's testbed builds test rigs in that world as it loads. The user plays it on display `:1`.

This is separate from the automated tests: `./gradlew test runGameTestServer` runs the JUnit and GameTests headless and is what CI runs. Use the dev client for hand testing.

## Before you launch

1. Check that no client is already running:
   ```
   pgrep -af '[d]evlaunch\.Main'
   ```
   If one is, it may be the user's. Don't stop a client you didn't start this session: ask the user first.
2. Compile errors show up only after a slow Gradle start, so build first if you changed code: `./gradlew compileJava` from `packages/ae-singularity`.

## Launch

From `packages/ae-singularity`, in the background, with a new log file each time (a log name you haven't used before, in your scratchpad):

```
cd /devcontainer/repos/ae-singularity/packages/ae-singularity
DISPLAY=:1 ALSOFT_DRIVERS=null nohup ./gradlew runClient -PquickPlay="New World" -PwithShips -PwithJei -PwithJade > <scratchpad>/clientN.log 2>&1 &
```

- `DISPLAY=:1` is the KasmVNC display the user watches in a browser (`Xkasmvnc :1`, 1920x1080, web on port 6080). Without it the client has no window. Don't use `:0` or `:2`: those are leftover sockets with no server behind them.
- `ALSOFT_DRIVERS=null` turns off sound; there is no audio device in the container.
- `-PquickPlay="<world>"` joins a world from `packages/ae-singularity/run/saves`:
  - `New World`: the stationary rigs. Use this unless told otherwise.
  - `Moving Rigs`: the rigs on Create contraptions and Aeronautics ships. It needs `-PwithShips`.
  - Leave out `-PquickPlay` to stop at the title screen.
- `-PwithShips` adds Sable, Create and Create Aeronautics. `-PwithJei` adds JEI. `-PwithJade` adds Jade. Keep all three unless asked otherwise: the rigs and the user's checks expect them.
- `-PtestbedRun=name[*loops][,name...]` plays rig scripts once the world loads (moving rigs, in `Moving Rigs`). Results come out as `PASS` and `FAIL` lines in the log.

## Wait until it's up

A launch takes one to a few minutes. Don't sleep in the foreground: wait with Monitor (or an until-loop) on the log, with a timeout of about 10 minutes, for either:

- `joined the game`: the client is in the world. Done.
- `BUILD FAILED`, `Exception`, `Crash report` or `---- Minecraft Crash Report ----`: it failed. Read the log around it.

Useful lines in the log:

- `Testbed: built N rig(s) at 16 16`: rigs whose version was bumped, or new rigs, were rebuilt on load. `built 0` means none changed.
- `Testbed run <rig>: PASS ...` and `FAIL ...`: results of a rig script.

Then tell the user it's up, which world it's in, how many rigs were rebuilt, and what to check.

## In the game (for the user)

- Rigs sit in lanes from x 16, z 16, each with a sign at its west end saying what it tests.
- `/aesdev testbed tp` goes there.
- `/aesdev testbed rebuild [name]` resets one rig, or all of them.
- `/aesdev testbed run <name>` plays a rig's script.

## Restart

Stop the client (below), wait until it's gone, then launch again with a new log name. A restart is needed for any code, resource or texture change.

## Stop

Only stop a client you started (or the user asked you to stop):

```
pkill -f '[d]evlaunch\.Main'
```

Then wait until `pgrep -f '[d]evlaunch\.Main'` prints nothing before launching again. Two clients on the same world corrupt it.

## Rules

- Don't send keys, clicks or commands into the game while the user may be playing. Launch it, then hand it over.
- Never press F3+T (reload resources) while Jade is loaded: it crashes the game. Restart instead.
- Minecraft rewrites `run/options.txt` when it exits, so an edit to it made while the client runs is lost. Stop the client before changing it.
- Testbed rigs: when a change affects a rig's build, bump that rig's version in `dev/Testbed.java` so it rebuilds on the next load, and add new rigs at the end of their group (stationary rigs before the moving ones).
