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

First run only: set `eula=true` in `run/eula.txt` once you have read the Minecraft EULA.

To match production more closely, copy the other mods from the production `mods/` folder into `run/mods/`
(not `fabric-api` or `minecraft-sunday-core`: Gradle provides those). The mod checks for optional ones such as
stitch, foundry, mirror, kinetic, hyperspace, chatterbox and `mcsunday_recorder` (`/mscore integrations`).
