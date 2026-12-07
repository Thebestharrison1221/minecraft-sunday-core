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

The jar is written to `build/libs/minecraft-sunday-core-<version>.jar`. Bump `version` in `gradle.properties` for a new release.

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
or `/msdirector` command, so you still need op (moderator) on the server. Red buttons need a second click within
3 seconds. The OUTPUT strip shows the server's replies.

The same jar works on the server and the client. Only admins need it in their client `mods` folder; players without
it can still join. Text uses IBM Plex Mono (SIL Open Font License, see `assets/mcsunday_core/font/OFL-IBMPlexMono.txt`).
