# Baseline

Baseline is a Gradle multi-project with a shared protocol, the central chat relay, and Minecraft server mods for **Fabric 26.3** and **NeoForge 1.21.1**. Each loader module targets its own Minecraft version; the mod jars are not interchangeable.

## Requirements

- JDK 25 or newer for Gradle and the central service
- Java 25 or newer to run Minecraft 26.3
- Review and accept the Minecraft EULA before starting a development server

## Build

From the repository root:

```powershell
.\gradlew.bat build
```

The Fabric 26.3 Loom plugin requires Gradle to run on Java 25 or newer. In IntelliJ IDEA, set **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JVM** to JDK 25+. This project sets its IntelliJ Gradle JVM and project SDK to JDK 25; install/register a JDK 25 SDK if IDEA cannot resolve that project SDK name.

Artifacts:

- Fabric 26.3: `minecraft\fabric\build\libs\baseline-fabric-0.1.0.jar`
- NeoForge 1.21.1: `minecraft\neoforge\build\libs\baseline-neoforge-0.1.0.jar`

The Gradle modules are `core` (shared wire protocol and channel utilities), `client` (loader-independent relay connection with injected logging and chat handling), `central` (chat relay), `minecraft:fabric`, and `minecraft:neoforge`. The Minecraft mods provide their own logger and chat-rendering adapters when constructing `BaselineConnection`; other clients can supply their own implementations without depending on Minecraft classes. `BaselineClientConfig.fromEnvironment` accepts each client's default server ID, name, channel label, and `#RRGGBB` channel color; Fabric and NeoForge provide their own defaults. When Baseline is disconnected, chat stays local on `local/<server-id>` with a red `[/]` label; each player receives one private delivery warning before their first such message.

## Run a development server

Start Baseline in one terminal:

```powershell
.\gradlew.bat :central:run --args="--host 127.0.0.1 --port 25579"
```

Set a unique server ID for each Minecraft server connecting to the relay, then launch the chosen loader's dedicated-server development task.

Fabric 26.3:

```powershell
$env:BASELINE_SERVER_ID = "fabric-server"
$env:BASELINE_SERVER_NAME = "Fabric Server"
$env:BASELINE_HOST = "127.0.0.1"
$env:BASELINE_PORT = "25579"
.\gradlew.bat :minecraft:fabric:runServer
```

NeoForge 1.21.1:

```powershell
$env:BASELINE_SERVER_ID = "neoforge-server"
$env:BASELINE_SERVER_NAME = "NeoForge Server"
$env:BASELINE_HOST = "127.0.0.1"
$env:BASELINE_PORT = "25579"
.\gradlew.bat :minecraft:neoforge:runServer
```

The first launch creates the development server's `eula.txt`. Set `eula=true` only after reviewing and accepting the EULA, then launch again. Server IDs must be kebab case (lowercase letters and numbers separated by single hyphens, with no spaces). Each connected server gets a channel named `baseline/<server-id>`; `baseline/global` is the fixed shared channel. Minecraft chat displays as `[<initial>] <player> <message>`; the bracket contains only the uppercase first letter of the channel name, and hovering it shows the full channel name. Server labels use stable, ID-derived hex colors (global uses cyan). Messages beginning with `!` go to global with the exclamation mark removed. Hovering the player name shows their identity information. When disconnected, the local fallback message is shown, with a one-time warning that it could not be sent to other servers. The relay sends channel messages to all connected servers. The `BASELINE_HOST`, `BASELINE_PORT`, `BASELINE_SERVER_ID`, and `BASELINE_SERVER_NAME` environment variables configure each connection.

## Initial protocol and limitations

The protocol is newline-delimited UTF-8 with URL-safe Base64 fields: clients register their kebab-case ID and name with `HELLO`, then send channel-scoped `MESSAGE`s containing the player UUID and name; the service replies with `WELCOME` and broadcasts channel-scoped `CHAT`s with that player metadata. Clients may publish only to their derived server channel or `baseline/global`. The service currently has no authentication or encryption; keep it on a trusted network. Accounts, Discord, roles, persistence, and production credentials are not implemented yet.
