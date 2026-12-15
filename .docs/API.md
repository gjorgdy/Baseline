# Baseline mod API

Baseline exposes a small Java API for other Minecraft mods through its Fabric and NeoForge mod jars. Use the artifact for the same loader as your mod; these artifacts include the complete Baseline mod, not a standalone API-only jar.

## Publish to Maven Local

From the Baseline repository root, publish both loader artifacts:

```powershell
.\gradlew.bat publishMinecraftApisToMavenLocal
```

The current coordinates are:

- Fabric: `eu.hexasis.baseline:baseline-fabric:0.1.0`
- NeoForge: `eu.hexasis.baseline:baseline-neoforge:0.1.0`

Add Maven Local and the matching compile-only dependency to your mod project. For a Fabric Loom project:

```groovy
repositories {
    mavenLocal()
}

dependencies {
    modCompileOnly 'eu.hexasis.baseline:baseline-fabric:0.1.0'
}
```

For a NeoForge project:

```groovy
repositories {
    mavenLocal()
}

dependencies {
    compileOnly 'eu.hexasis.baseline:baseline-neoforge:0.1.0'
}
```

The Baseline mod must also be installed at runtime on the corresponding loader. Keep this dependency compile-only to avoid bundling a second copy of Baseline in your mod.

## Using the API

Import `eu.hexasis.baseline.shared.api.BaselineApi`. The API methods are static:

```java
import com.mojang.datafixers.util.Pair;
import eu.hexasis.baseline.shared.api.BaselineApi;
import net.minecraft.network.chat.Component;

String displayName = BaselineApi.getDisplayNameString(player);
Component coloredName = BaselineApi.getDisplayName(player);
int color = BaselineApi.getColor(player.getUUID());
boolean allowed = BaselineApi.canJoin(player.getUUID());

for (Pair<String, String> role : BaselineApi.getRoles(player.getUUID())) {
    String serverId = role.getFirst(); // null means the role is global
    String roleId = role.getSecond();
}
```

`getDisplayNameString` and `getDisplayName` accept either a Minecraft `Player` or UUID. The `Player` overload falls back to the player's current Minecraft name. UUID-only lookups use Baseline's cached name and otherwise fall back to the known Minecraft username or the UUID string. `getDisplayName` returns a `Component` styled with the player's Baseline role color.

`getColor` returns a packed RGB integer (`0xRRGGBB`), defaulting to white (`0xFFFFFF`). `getRoles` returns effective assigned roles, including inherited roles, as Mojang `Pair<String, String>` values in `(serverId, roleId)` order; a `null` first value means a global role. Role data is available only while Baseline has the player's current profile in memory, and otherwise the returned array is empty.

`canJoin(UUID)` reports the active Baseline server's configured whitelist decision. It uses the current live whitelist snapshot while connected and the persisted player cache only while disconnected; before Baseline has an active server, or when whitelist enforcement is disabled, it returns `true`. Call it from server-side code when possible. A client process has no active server policy and therefore returns `true`.

The API reads current data maintained by Baseline; it does not change player names, roles, whitelist configuration, or permissions. `Player` and `Component` are Minecraft classes, while the `Pair` type is `com.mojang.datafixers.util.Pair`.