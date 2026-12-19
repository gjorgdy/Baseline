package eu.hexasis.baseline.hytale;

import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefChangeSystem;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.function.BiConsumer;

final class HytaleDeathEventSystem extends RefChangeSystem<EntityStore, DeathComponent> {
	private static final Query<EntityStore> PLAYER_QUERY =
			Query.and(Player.getComponentType(), PlayerRef.getComponentType());

	private final BiConsumer<PlayerRef, DeathComponent> playerDeathHandler;

	HytaleDeathEventSystem(BiConsumer<PlayerRef, DeathComponent> playerDeathHandler) {
		this.playerDeathHandler = playerDeathHandler;
	}

	@Override
	public ComponentType<EntityStore, DeathComponent> componentType() {
		return DeathComponent.getComponentType();
	}

	@Nonnull
	@Override
	public Query<EntityStore> getQuery() {
		return PLAYER_QUERY;
	}

	@Override
	public void onComponentAdded(
			@Nonnull Ref<EntityStore> ref,
			@Nonnull DeathComponent component,
			@Nonnull Store<EntityStore> store,
			@Nonnull CommandBuffer<EntityStore> commandBuffer) {
		PlayerRef player = store.getComponent(ref, PlayerRef.getComponentType());
		if (player != null) {
			playerDeathHandler.accept(player, component);
		}
	}

	@Override
	public void onComponentSet(
			@Nonnull Ref<EntityStore> ref,
			@Nullable DeathComponent oldComponent,
			@Nonnull DeathComponent newComponent,
			@Nonnull Store<EntityStore> store,
			@Nonnull CommandBuffer<EntityStore> commandBuffer) {
	}

	@Override
	public void onComponentRemoved(
			@Nonnull Ref<EntityStore> ref,
			@Nonnull DeathComponent component,
			@Nonnull Store<EntityStore> store,
			@Nonnull CommandBuffer<EntityStore> commandBuffer) {
	}
}