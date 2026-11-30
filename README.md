> **Notice:** This project is mostly vibecoded and intended for personal use. Expect rough edges; review and test it before relying on it.

# Baseline

### One conversation across all your Minecraft servers.

Baseline is a lightweight chat relay for Minecraft communities running more than one server. Connect your Fabric and NeoForge servers to one central service, and players can talk across server boundaries without leaving the game.

Run a modded survival world, a creative build server, and a minigame hub? Give each one its own channel, keep local conversation focused, and let players reach everyone with a quick global message.

**Fabric 26.3 · NeoForge 1.21.1 · UUID-based nicknames · Per-server and global chat**

## What you can do

- **Chat across servers.** Each connected server gets a dedicated channel, with a shared global channel for community-wide conversation.
- **Keep server identities clear.** Messages show a short, color-coded channel label; hover it to see the full channel name.
- **Use global chat when it matters.** Prefix a message with `!` to send it to the global channel. The exclamation mark is removed from the message.
- **Give players recognizable names.** Configure nicknames by UUID, so a player's identity stays consistent even if their Minecraft username changes. Nicknames flow through server chat and identity-sensitive features.
- **Keep signed books in sync.** Baseline-tagged books can refresh their author display when seen in an inventory or container, picked up, or when their author's nickname changes. Existing untagged books are left alone.
- **Stay informed when the relay is down.** Players can still talk locally; those messages get a red offline label and a one-time notice that they weren't relayed.
- **Send announcements from the console.** Use `say <channel> <message>` to post as Baseline. Unknown channels safely fall back to global.

## Good fits

- A community with separate **survival, creative, and event** servers that still wants one shared conversation.
- A **network or friend group** where announcements should reach players wherever they are online.
- A modded setup where **UUID-based nicknames** are more useful than account names for roleplay or community identity.
- A small self-hosted server group that wants **simple chat relay infrastructure** rather than a full proxy migration.

## Quick start

### Requirements

- JDK 25 or newer to build and run the central service.
- Java 25 or newer to run Minecraft 26.3.
- Review and accept Minecraft's EULA before starting a development server.

### Build

From the repository root:

```powershell
.\gradlew.bat build
```

Artifacts:

- Fabric 26.3: `minecraft\fabric\build\libs\baseline-fabric-0.1.0.jar`
- NeoForge 1.21.1: `minecraft\neoforge\build\libs\baseline-neoforge-0.1.0.jar`

The loader jars target different Minecraft versions and are **not interchangeable**.

The Fabric 26.3 Loom plugin requires Gradle to run on Java 25 or newer. In IntelliJ IDEA, set **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JVM** to JDK 25+. This project sets its IntelliJ Gradle JVM and project SDK to JDK 25; install/register a JDK 25 SDK if IDEA cannot resolve that project SDK name.

### Configure player nicknames

The central service loads the repository-root `nicknames.json` in a project checkout, or `nicknames.json` in its working directory when run as a distribution. The tracked file is a template:

```json
{
  "nicknames": {
    "00000000-0000-0000-0000-000000000000": "Example Name"
  }
}
```

Use canonical player UUIDs as keys. Nicknames can be 1–32 characters and contain letters, numbers, underscores, and spaces; leading and trailing spaces aren't allowed. The service logs which file it loaded and how many entries it found. Override the location with `--nicknames <path>`.

Restart the central service after editing the file. Connected servers receive the nickname map on connection and request an individual player's current nickname when they join.

### Start the central relay

In one terminal:

```powershell
.\gradlew.bat :central:run --args="--host 127.0.0.1 --port 25579"
```

The first launch creates the nickname template if it's missing. By default, the relay listens only on `127.0.0.1`; set `--host` to an appropriate interface when connecting servers on another machine.

### Connect Minecraft servers

Set a unique server ID for every server. IDs use lowercase letters and numbers with single hyphens, such as `creative` or `survival-2`.

**Fabric 26.3:**

```powershell
$env:BASELINE_SERVER_ID = "survival"
$env:BASELINE_SERVER_NAME = "Survival"
$env:BASELINE_HOST = "127.0.0.1"
$env:BASELINE_PORT = "25579"
.\gradlew.bat :minecraft:fabric:runServer
```

**NeoForge 1.21.1:**

```powershell
$env:BASELINE_SERVER_ID = "creative"
$env:BASELINE_SERVER_NAME = "Creative"
$env:BASELINE_HOST = "127.0.0.1"
$env:BASELINE_PORT = "25579"
.\gradlew.bat :minecraft:neoforge:runServer
```

The first development-server launch creates `eula.txt`. Set `eula=true` only after reviewing and accepting the EULA, then launch again.

Install the matching built mod jar on a dedicated server, or use the Gradle development tasks above. Configure production servers with `BASELINE_SERVER_ID`, `BASELINE_SERVER_NAME`, `BASELINE_HOST`, and `BASELINE_PORT`.

## How chat works

- Normal messages go to the server's `baseline/<server-id>` channel.
- Messages beginning with `!` go to `baseline/global`.
- The central console can send `say <channel> <message>` (or `/say ...`) as **Baseline**. Use `global`, `baseline/global`, a connected server ID, or `baseline/<server-id>`. An unknown channel name goes to global.
- The relay broadcasts channel messages to all connected Minecraft servers. Each server displays chat locally with a short label: for example, `[S] <Player> Hello`. Hover the label to see its full channel; each server channel has a stable, ID-derived color, while global is cyan.
- If the relay connection is unavailable, the server continues with local chat under a red `[/]` label. Local messages are not delivered to other servers.

## Project layout

- `core` — shared protocol, channel utilities, and chat-message model.
- `client` — loader-independent relay connection, nickname registry, and chat dispatch.
- `central` — TCP relay, nickname file loading, console announcements, and a small console client.
- `minecraft/fabric` — Fabric 26.3 dedicated-server mod.
- `minecraft/neoforge` — NeoForge 1.21.1 dedicated-server mod.

Minecraft integration is server-side. The Fabric and NeoForge modules adapt their respective server APIs to the shared connection and protocol.

## Protocol and limitations

See [PROTOCOL.md](PROTOCOL.md) for wire-message formats, directions, fields, and validation rules.

The relay currently has **no authentication or encryption**: keep it on a trusted network or protect it with suitable network controls. Accounts, Discord integration, roles, and production credentials are not implemented.
