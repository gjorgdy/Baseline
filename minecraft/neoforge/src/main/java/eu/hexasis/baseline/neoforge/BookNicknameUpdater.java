package eu.hexasis.baseline.neoforge;

import eu.hexasis.baseline.client.nickname.NicknameRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WrittenBookContent;

import java.util.UUID;

public final class BookNicknameUpdater {
	static final String AUTHOR_UUID_KEY = "baseline_author_uuid";
	static final String AUTHOR_NAME_KEY = "baseline_author_name";

	private BookNicknameUpdater() {
	}

	public static void tagSignedBook(ServerPlayer author, int inventorySlot) {
		ItemStack stack = author.getInventory().getItem(inventorySlot);
		WrittenBookContent content = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
		if (!stack.is(Items.WRITTEN_BOOK) || content == null) {
			return;
		}
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			tag.putString(AUTHOR_UUID_KEY, author.getUUID().toString());
			tag.putString(AUTHOR_NAME_KEY, content.author());
		});
	}

	public static void refreshInventory(ServerPlayer player) {
		boolean inventoryChanged = false;
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			inventoryChanged |= updateBook(player.getInventory().getItem(slot));
		}
		if (inventoryChanged) {
			player.getInventory().setChanged();
		}
		refreshMenu(player.containerMenu);
	}

	public static void refreshBooksForAuthor(ServerPlayer viewer, UUID authorId) {
		boolean inventoryChanged = false;
		for (int slot = 0; slot < viewer.getInventory().getContainerSize(); slot++) {
			inventoryChanged |= updateBook(viewer.getInventory().getItem(slot), authorId);
		}
		if (inventoryChanged) {
			viewer.getInventory().setChanged();
		}
		refreshMenu(viewer.containerMenu, authorId);
	}

	private static void refreshMenu(AbstractContainerMenu menu) {
		refreshMenu(menu, null);
	}

	private static void refreshMenu(AbstractContainerMenu menu, UUID authorId) {
		boolean changed = false;
		for (Slot slot : menu.slots) {
			if (updateBook(slot.getItem(), authorId)) {
				slot.setChanged();
				changed = true;
			}
		}
		if (changed) {
			menu.broadcastChanges();
		}
	}

	private static boolean updateBook(ItemStack stack) {
		return updateBook(stack, null);
	}

	private static boolean updateBook(ItemStack stack, UUID authorFilter) {
		if (!stack.is(Items.WRITTEN_BOOK)) {
			return false;
		}
		CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
		WrittenBookContent content = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
		if (customData == null || content == null) {
			return false;
		}

		CompoundTag tag = customData.copyTag();
		String authorIdString = tag.getString(AUTHOR_UUID_KEY);
		if (authorIdString.isEmpty()) {
			return false;
		}
		UUID authorId;
		try {
			authorId = UUID.fromString(authorIdString);
		} catch (IllegalArgumentException exception) {
			return false;
		}
		if (authorFilter != null && !authorFilter.equals(authorId)) {
			return false;
		}
		String fallbackName = tag.getString(AUTHOR_NAME_KEY);
		if (fallbackName.isEmpty()) {
			fallbackName = content.author();
		}
		String authorName = NicknameRegistry.displayNameFor(authorId, fallbackName);
		if (content.author().equals(authorName)) {
			return false;
		}

		stack.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
				content.title(), authorName, content.generation(), content.pages(), content.resolved()));
		return true;
	}
}
