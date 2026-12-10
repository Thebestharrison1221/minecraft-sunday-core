# Minecraft Sunday Core

Server-side Fabric mod (`mcsunday_core`) for Minecraft 26.2.
Source was recovered by decompiling the released 0.4.2 jar.

| | Version (matches production) |
|---|---|
| Minecraft | 26.2 |
| Fabric Loader | 0.19.5 |
| Fabric API | 0.160.0+26.2 |
| Java | 25+ |

## Build

```powershell
.\gradlew build
```

The jar is written to `build/libs/minecraft-sunday-core-<version>.jar`.

## Tests

```powershell
.\gradlew runGameTest
```

Starts a headless test server with fake players that join, die, disconnect and reconnect through the normal
server code, and runs the game tests in `src/gametest`. `build` runs them too, so they also run on every pull request.
Each run starts from a fresh world in `build/run/gameTest`. One test waits out the 20 second Gulag reconnect grace
in real time, so a run takes about a minute.

```powershell
.\gradlew runGameTest -Pstress
```

Also runs a whole event with 50 and then 200 fake players (join, enrol, live, half die and go to the Gulag gallery,
everyone reconnects at once, finish, reset) and writes the timings to the log (search for `STRESS`). It fails if
the roster ends up wrong or the mod's own per-tick cost goes over 2 ms. Takes about two minutes.

## Releases and contributing

Releases are published by hand from the Actions tab (**release** > **Run workflow**, choose patch, minor or major).
It builds `main` and publishes a GitHub release with the next version number and the jars attached. Don't bump `version` in `gradle.properties` by hand; it is only the starting
point. Contributors fork the repo and open pull requests, which need an owner's approval. See [CONTRIBUTING.md](CONTRIBUTING.md).

## Local dev server

```powershell
.\gradlew runServer
```

Runs a dedicated server from `run/` with this mod and Fabric API loaded, bound to `127.0.0.1:25565`.
Join from a 26.2 client at `localhost`. Type `stop` in the console to shut it down.
On Windows always type `stop`: Ctrl-C kills the Gradle run without a clean shutdown.

First run only: set `eula=true` in `run/eula.txt` once you have read the Minecraft EULA.

To match production more closely, copy the other mods from the production `mods/` folder into `run/mods/`
(not `fabric-api` or `minecraft-sunday-core`: Gradle provides those). The mod checks for optional ones such as
stitch, foundry, mirror, kinetic, hyperspace, chatterbox and `mcsunday_recorder` (`/mscore integrations`).

Last checked against the production mod set (Dec 2026): amp 1.0.5, chatterbox 0.5.5, cloth-config 26.2.155,
fallingtree, ForgeConfigAPIPort 26.2.1, foundry 0.10.9, hyperspace 2.0.19, jamlib, kinetic 0.7.4, lithium 0.25.3,
mirror 0.58.21, nexus 1.7.1, PlayerAnimationLib 1.2.9, rightclickharvest, simple-voice-chat 2.6.24, sodium 0.9.2,
stitch 2.2.4, TACZ 0.8.1, toolbox 0.15.2, ui 0.0.25, vox 1.4.0 and minecraft-sunday-recorder 0.2.1. The server
starts clean and a full prepare, countdown, start, pause, resume, finish and reset runs without errors. The client
hooks for sodium and mirror were checked against those jars. When you update sodium or mirror, check that
`DefaultChunkRenderer.getVisibleFaces`, `ShaderChunkRenderer.createShader`, `UniformBufferManager$GlobalUniforms.write`,
`GpuShaderIncludeResolver.expand`, `SodiumTerrainCapture.capture` and `WorldGeometryRenderer$Frame.addSection`
still exist, or the countdown effect won't hook into chunk rendering.

## Dev client

```powershell
.\gradlew runClient --args='--quickPlayMultiplayer 127.0.0.1:25565'
```

Starts a Fabric dev client in `run-client/` as `Player801` and joins the local server. The dev client uses an offline
name (`Player###`), so the local server's `run/server.properties` has `online-mode=false`. That's safe because it only
listens on 127.0.0.1. A `Failed to fetch user properties ... 401` error in the client log is expected.

## Admin panel (client side)

Press **Right Shift** in game (rebind under Controls > Multiplayer) to open a translucent admin panel with
tabs for Event, Players, Duos, Gulag and Director. Every button runs the matching `/mscore`, `/msduo`, `/msgulag`
or `/msdirector` command, so you still need the op level for it on the server (see Staff permissions).

- Hover any button to see what it does and the exact command it runs. Greyed-out buttons say why they are off
  (for example "Pick a player above first").
- The Event tab only enables the steps that are valid in the current phase and outlines the recommended next one.
- Keys: **1-5** switch tabs, **Right Shift** or **Esc** closes. In text boxes, **Ctrl+V** pastes and
  **Ctrl+Backspace** clears.
- Red buttons need a second click within 3 seconds.
- The strip at the bottom shows the server's replies, with errors in red.

## Staff permissions

Staff commands are split by what they can do. Levels are the vanilla op levels (`ops.json`, `/op` gives
`op-permission-level`, 4 by default).

| Op level | Can run |
|---|---|
| any player | `/msduo status`, `invite`, `accept`, `decline` |
| 1 (moderator) | Looking only: `/mscore status`, `diagnostics`, `integrations`, `players summary/get`, `recovery check/latest/privacy`, `config`, `report`; `/msgulag status`, `inspect`, `exits list`, `arena info`; `/msdirector status/list`; `/msduo overview` |
| 2 (gamemaster) | Running the event: prepare, countdown, start, pause, emergency, resume, finish, enroll, revive, release, snapshots, countdown settings, every Gulag fight and arena command, director cues, duo lock/unlock/autolock/unpair |
| 3 (admin) | Things that can't be undone: `/mscore reset confirm`, `/mscore recovery reload confirm`, `/msgulag close` |

Command blocks and functions run at level 2 (`function-permission-level`), so they can run the event but not reset it.

## Emergency pause

`/mscore emergency` (op level 2, or the panel's Emergency pause button) is for when something goes wrong mid-event.
During a live run it pauses it; during the countdown it freezes the countdown where it is. Everyone gets a title,
and no player can take damage of any kind until staff carry on with `/mscore resume` (or `/mscore countdown` /
`/mscore start` if it was the countdown). `/mscore recovery check` shows `EMERGENCY PAUSE ON` while it's active.
If the server restarts during an emergency pause, the run still comes back paused, but damage is no longer blocked.

## Bug reports

`/mscore report <what happened>` (op level 1, or Save bug report in the panel) writes one text file to
`world/data/minecraft_sunday/reports/report-<date>-<time>.txt` with the event state and file health, player counts,
Java, memory and online players (with ping), every loaded mod and its version, and the last 128 KB of
`logs/latest.log`. Nothing is sent anywhere: download the file from the panel and attach it to the issue. The log part
can contain player IPs and chat, so look it over before posting it publicly.

## Performance

`/mscore perf` (op level 1) shows the server's average and worst tick time next to how long each of this mod's hooks
took since start-up: the core, Gulag, duo, director and countdown tick handlers, the damage and death handlers,
joins and leaves, and the core state and Gulag journal saves (calls, average, worst, total). `/mscore perf reset`
(level 2) starts the counts again, for example right before an event. A tick has 50 ms; if the mod's own numbers are
small and the tick time is still high, the cost is somewhere else (use spark or the vanilla `/debug start` profiler
for that). The same numbers go into `/mscore report`.

## Getting ready for a 200 player event

Measured with `-Pstress` on a desktop (Dec 2026), 200 players:

| | |
|---|---|
| mod cost per tick, everyone alive / half in the Gulag gallery | 0.13 / 0.24 ms (a tick has 50 ms) |
| join, leave | 0.2 ms, 0.05 ms (the save happens once at the end of the tick) |
| death (eliminates and saves straight away) | about 5 ms each |
| enrol (saves straight away) | about 4 ms each, so enrolling 200 at once is about a second; do it while PREPARED |
| finish + reset with 200 online | about 70 ms |

So the mod itself isn't what will limit a 200 player event: vanilla chunk loading, entities and the other mods
will. Before the event, on the live server:

- `server.properties` has `max-players=20`. Raise it above the expected players plus staff.
- `view-distance=10` and `simulation-distance=10` are the defaults. For 200 players something like 8 and 6 cuts the
  chunk work a lot; try it in a rehearsal.
- Stitch logs a big warning when it runs its scripts without GraalVM's JIT (about 50-125x slower). Check the live
  server's start-up log for it; if it's there, run the server on GraalVM for Java 26 or keep Stitch scripts light.
- Give the server enough memory for 200 players and their chunks, and watch it during a rehearsal.
- Rehearse with as many real players as you can get, run `/mscore perf reset` at the start and `/mscore perf`
  during it. If tick time is high but the mod's numbers are small, profile the server with spark or `/debug start`.
- If something goes wrong: `/mscore emergency`, then `/mscore report <what happened>`.

## After a restart or crash

Event state is saved as it changes (the live timer every 5 seconds), so a restart picks up where it left off:

- A **LIVE** run comes back **PAUSED**. Staff see a notice when they join; players are told the event is paused.
  Run `/mscore resume` once everyone is back. Gulag duels keep their score; `/msgulag resume <match>` puts both
  fighters back on their spawns, and anyone still offline 20 seconds after the resume forfeits.
- A **countdown** cut off by the restart stays in COUNTDOWN. Run `/mscore countdown` again or `/mscore start`.
- `/mscore recovery check` shows whether the event, Gulag, director and duo files all loaded.
- If one failed to load (for example a damaged file), fix or restore it, then run `/mscore recovery reload confirm`
  to read everything again without another restart. It refuses while LIVE; pause first.

Resetting an event (`/mscore reset confirm`) puts everyone who was eliminated in that run back in survival at world
spawn, including players who are offline at the time (on their next join).

## Countdown upgrade

Off by default. Turn it on from the panel (Event tab > Countdown upgrade) or with `/mscore config countdownUpgrade on`;
set the length with `/mscore config countdownSeconds <3-60>` (default 10). Saved in `config/mcsunday_core.properties`.

When it is on, `/mscore countdown` runs a real timer and the event goes LIVE by itself at zero (Start still works early).
Players with this mod on their client get cinematic bars and a large number. The world drops away into a black-and-white
void, then the chunks rise back into place, nearest first, as the colour returns; the last land on zero. Mobs, items
and block entities move with their chunk. Works with vanilla rendering, Sodium and Mirror. Players without the mod see the numbers as normal titles.

The same jar works on the server and the client. Only admins need it in their client `mods` folder; players without
it can still join. Labels use the small caps letters in the normal Minecraft font.
