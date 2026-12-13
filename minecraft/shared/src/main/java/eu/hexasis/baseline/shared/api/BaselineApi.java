package eu.hexasis.baseline.shared.api;

import com.mojang.datafixers.util.Pair;
import eu.hexasis.baseline.client.nickname.Registry;
import eu.hexasis.baseline.shared.runtime.MinecraftServerRuntime;
import eu.hexasis.baseline.protocol.BaselineRole;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Public static API for reading Baseline player identity, color, access, and role data. */
public final class BaselineApi {
	private BaselineApi() {
	}

	/** Returns the Baseline display name for a player, falling back to the player's current Minecraft name. */
	public static String getDisplayNameString(Player player) {
		Objects.requireNonNull(player, "player");
		return Registry.displayNameFor(player.getUUID(), player.getName().getString());
	}

	/** Returns the cached Baseline display name for a UUID, falling back to its known Minecraft name or UUID. */
	public static String getDisplayNameString(UUID uuid) {
		Objects.requireNonNull(uuid, "uuid");
		return Registry.displayNameFor(uuid, Registry.originalUsernameFor(uuid, uuid.toString()));
	}

	/** Returns the player's Baseline display name as a component using its current Baseline color. */
	public static Component getDisplayName(Player player) {
		Objects.requireNonNull(player, "player");
		return coloredName(getDisplayNameString(player), getColor(player));
	}

	/** Returns the cached Baseline display name for a UUID as a colored component. */
	public static Component getDisplayName(UUID uuid) {
		Objects.requireNonNull(uuid, "uuid");
		return coloredName(getDisplayNameString(uuid), getColor(uuid));
	}

	/** Returns the Baseline role color as a packed RGB integer, defaulting to white. */
	public static int getColor(Player player) {
		Objects.requireNonNull(player, "player");
		return getColor(player.getUUID());
	}

	/** Returns the cached Baseline role color as a packed RGB integer, defaulting to white. */
	public static int getColor(UUID uuid) {
		Objects.requireNonNull(uuid, "uuid");
		return Registry.roleColorValueFor(uuid);
	}

	/** Returns whether the active Baseline server currently allows this UUID to join. */
	public static boolean canJoin(UUID uuid) {
		return MinecraftServerRuntime.canJoin(uuid);
	}

	/**
	 * Returns the cached effective roles as {@code (serverId, roleId)} pairs; a {@code null} server ID is global.
	 */
	@SuppressWarnings("unchecked")
	public static Pair<String, String>[] getRoles(UUID uuid) {
		Objects.requireNonNull(uuid, "uuid");
		List<BaselineRole> roles = Registry.rolesFor(uuid);
		Pair<String, String>[] result = (Pair<String, String>[]) new Pair<?, ?>[roles.size()];
		for (int index = 0; index < roles.size(); index++) {
			BaselineRole role = roles.get(index);
			result[index] = Pair.of(role.serverId(), role.roleId());
		}
		return result;
	}

	private static Component coloredName(String name, int color) {
		return Component.literal(name).withStyle(style -> style.withColor(color));
	}
}