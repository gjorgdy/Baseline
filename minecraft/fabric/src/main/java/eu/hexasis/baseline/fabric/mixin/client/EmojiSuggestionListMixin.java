package eu.hexasis.baseline.fabric.mixin.client;

import com.mojang.brigadier.suggestion.Suggestion;
import eu.hexasis.baseline.client.chat.ImagePreview;
import eu.hexasis.baseline.client.chat.ImagePreviews;
import eu.hexasis.baseline.fabric.EmojiTextureRenderer;
import eu.hexasis.baseline.shared.chat.EmojiMenuSuggestion;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = CommandSuggestions.SuggestionsList.class, remap = false)
abstract class EmojiSuggestionListMixin {
	@Unique
	private static final int baseline$rowHeight = 12;
	@Unique
	private static final int baseline$iconSize = 10;
	@Shadow(remap = false)
	@Final
	private Rect2i rect;
	@Shadow(remap = false)
	@Final
	private List<Suggestion> suggestionList;
	@Shadow(remap = false)
	private int offset;
	@Shadow(remap = false)
	public abstract void select(int index);
	@Shadow(remap = false)
	public abstract void useSuggestion();

	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V",
			at = @At("TAIL"), remap = false)
	private void baseline$renderEmojiSuggestions(
			GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo callback) {
		int visibleRows = Math.min(suggestionList.size() - offset, rect.getHeight() / baseline$rowHeight);
		for (int row = 0; row < visibleRows; row++) {
			Suggestion suggestion = suggestionList.get(offset + row);
			if (!(suggestion instanceof EmojiMenuSuggestion emojiSuggestion) || emojiSuggestion.imageUrl() == null) {
				continue;
			}
			ImagePreview preview = ImagePreviews.findUrl(emojiSuggestion.imageUrl());
			if (preview == null) {
				continue;
			}
			EmojiTextureRenderer.render(graphics, preview,
					rect.getX() + 2, rect.getY() + row * baseline$rowHeight + 1,
					baseline$iconSize, baseline$iconSize);
		}
	}

	@Inject(method = "mouseClicked(II)Z", at = @At("HEAD"), cancellable = true, remap = false)
	private void baseline$insertEmojiOnIconClick(
			int mouseX, int mouseY, CallbackInfoReturnable<Boolean> callback) {
		if (!rect.contains(mouseX, mouseY)
				|| mouseX < rect.getX() + 2 || mouseX >= rect.getX() + 2 + baseline$iconSize) {
			return;
		}
		int row = (mouseY - rect.getY()) / baseline$rowHeight;
		int suggestionIndex = offset + row;
		if (row >= rect.getHeight() / baseline$rowHeight || suggestionIndex >= suggestionList.size()
				|| !(suggestionList.get(suggestionIndex) instanceof EmojiMenuSuggestion)) {
			return;
		}
		select(suggestionIndex);
		useSuggestion();
		callback.setReturnValue(true);
	}
}