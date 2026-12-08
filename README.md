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
or `/msdirector` command, so you still need op (moderator) on the server.

- Hover any button to see what it does and the exact command it runs. Greyed-out buttons say why they are off
  (for example "Pick a player above first").
- The Event tab only enables the steps that are valid in the current phase and outlines the recommended next one.
- Keys: **1-5** switch tabs, **Right Shift** or **Esc** closes. In text boxes, **Ctrl+V** pastes and
  **Ctrl+Backspace** clears.
- Red buttons need a second click within 3 seconds.
- The strip at the bottom shows the server's replies, with errors in red.

## Countdown upgrade

Off by default. Turn it on from the panel (Event tab > Countdown upgrade) or with `/mscore config countdownUpgrade on`;
set the length with `/mscore config countdownSeconds <3-60>` (default 10). Saved in `config/mcsunday_core.properties`.

When it is on, `/mscore countdown` runs a real timer and the event goes LIVE by itself at zero (Start still works early).
Players with this mod on their client get an animated dial (numbers slam in, sparks, a ring that fills as time runs
out) and a screen effect: the world starts grey and warped, colour pours in from the centre, warp-speed streaks build up
near the end and GO fires a shockwave and confetti. Spamming space fills a hype meter for a bigger confetti blast.
Players without the mod see the numbers as normal titles.

The same jar works on the server and the client. Only admins need it in their client `mods` folder; players without
it can still join. Labels use the small caps letters in the normal Minecraft font.
