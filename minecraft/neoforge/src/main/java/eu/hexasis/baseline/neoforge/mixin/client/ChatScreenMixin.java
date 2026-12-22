package eu.hexasis.baseline.neoforge.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.context.StringRange;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import eu.hexasis.baseline.client.chat.EmojiCompletionState;
import eu.hexasis.baseline.client.chat.EmojiRenderLayout;
import eu.hexasis.baseline.client.chat.ImagePreview;
import eu.hexasis.baseline.client.chat.MediaPreviewHitboxes;
import eu.hexasis.baseline.client.chat.MentionCompletionState;
import eu.hexasis.baseline.client.connection.MentionSuggestionsReceiver;
import eu.hexasis.baseline.client.image.UploadProcessor;
import eu.hexasis.baseline.client.image.ScreenshotShareState;
import eu.hexasis.baseline.neoforge.ImageSharing;
import eu.hexasis.baseline.neoforge.LegacyCursor;
import eu.hexasis.baseline.neoforge.MentionQueryPayload;
import eu.hexasis.baseline.neoforge.MediaViewerScreen;
import eu.hexasis.baseline.neoforge.ScreenshotShareScreen;
import eu.hexasis.baseline.protocol.BaselineMentionQuery;
import eu.hexasis.baseline.shared.chat.EmojiMenuSuggestion;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
	@Shadow @Final private EditBox input;
	@Shadow private CommandSuggestions commandSuggestions;
	@Unique private MentionCompletionState baseline$mentionState;
	@Unique private EmojiCompletionState baseline$emojiState;
	@Unique private boolean baseline$nativeSuggestionsVisible;
	@Unique private boolean baseline$replacingCompletedEmoji;

	@Inject(method = "init", at = @At("TAIL"))
	private void baseline$registerMentionSuggestionHandler(CallbackInfo callback) {
		baseline$mentionState().clear();
		baseline$emojiState().clear();
		MentionSuggestionsReceiver.setHandler(suggestions -> {
			baseline$refreshCompletionStates();
			if (baseline$mentionState().accept(suggestions, input.getValue(), input.getCursorPosition(),
					baseline$canSendMentionQueries())) {
				baseline$showNativeSuggestions();
			}
		});
	}

	@Inject(method = "onEdited(Ljava/lang/String;)V", at = @At("TAIL"))
	private void baseline$trackMentionInput(String value, CallbackInfo callback) {
		if (baseline$replacingCompletedEmoji) {
			return;
		}
		baseline$replaceCompletedEmoji();
		baseline$refreshCompletionStates();
		baseline$showNativeSuggestions();
	}

	@Inject(method = "keyPressed(III)Z", at = @At("HEAD"), cancellable = true)
	private void baseline$pasteClipboardImage(int keyCode, int scanCode, int modifiers,
			CallbackInfoReturnable<Boolean> callback) {
		baseline$refreshCompletionStates();
		if (keyCode != InputConstants.KEY_V
				|| (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) == 0
				|| !UploadProcessor.clipboardContainsImage()) {
			return;
		}
		String caption = input.getValue().isBlank() ? null : input.getValue();
		ImageSharing.openClipboardImageShare(
				(ChatScreen) (Object) this, caption, () -> input.setValue(""));
		callback.setReturnValue(true);
	}

	@Inject(method = "removed", at = @At("HEAD"))
	private void baseline$resetCursor(CallbackInfo callback) {
		LegacyCursor.setPointingHand(false);
		baseline$hideNativeSuggestions();
		baseline$mentionState().clear();
		baseline$emojiState().clear();
		MentionSuggestionsReceiver.setHandler(ignored -> { });
	}

	@Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("TAIL"))
	private void baseline$updateMentionSuggestions(
			GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo callback) {
		baseline$refreshCompletionStates();
	}

	@Inject(method = "mouseClicked(DDI)Z", at = @At("HEAD"), cancellable = true)
	private void baseline$openMediaViewer(double mouseX, double mouseY, int button,
			CallbackInfoReturnable<Boolean> callback) {
		baseline$refreshCompletionStates();
		if (button != 0) {
			return;
		}
		if (baseline$openScreenshotShareAction(mouseX, mouseY)) {
			callback.setReturnValue(true);
			return;
		}
		String url = MediaPreviewHitboxes.findUrl(mouseX, mouseY);
		if (url != null) {
			ConfirmLinkScreen.confirmLinkNow((ChatScreen) (Object) this, URI.create(url), false);
			callback.setReturnValue(true);
			return;
		}
		ImagePreview preview = MediaPreviewHitboxes.find(mouseX, mouseY);
		if (preview != null) {
			Minecraft.getInstance().setScreen(new MediaViewerScreen((ChatScreen) (Object) this, preview));
			callback.setReturnValue(true);
		}
	}

	@Inject(method = "handleComponentClicked", at = @At("HEAD"), cancellable = true)
	private void baseline$preventEmojiImageClick(Style style, boolean includeInsertion,
			CallbackInfoReturnable<Boolean> callback) {
		ClickEvent clickEvent = style.getClickEvent();
		if (clickEvent != null && clickEvent.getAction() == ClickEvent.Action.OPEN_URL
				&& EmojiRenderLayout.isEmojiImageUrl(clickEvent.getValue())) {
			callback.setReturnValue(true);
		}
	}

	@Unique
	private boolean baseline$openScreenshotShareAction(double mouseX, double mouseY) {
		Minecraft minecraft = Minecraft.getInstance();
		Style hoveredStyle = minecraft.gui.getChat().getClickedComponentStyleAt(mouseX, mouseY);
		if (hoveredStyle == null || hoveredStyle.getClickEvent() == null
				|| hoveredStyle.getClickEvent().getAction() != ClickEvent.Action.OPEN_URL) {
			return false;
		}
		URI uri;
		try {
			uri = URI.create(hoveredStyle.getClickEvent().getValue());
		} catch (IllegalArgumentException exception) {
			return false;
		}
		if (!"baseline".equals(uri.getScheme()) || !"share".equals(uri.getHost())) {
			return false;
		}
		String token = uri.getPath();
		Path screenshot = token == null ? null : ScreenshotShareState.screenshotForShareToken(
				token.startsWith("/") ? token.substring(1) : token);
		if (screenshot == null) {
			return true;
		}
		String caption = input.getValue().isBlank() ? null : input.getValue();
		minecraft.setScreen(new ScreenshotShareScreen((Screen) (Object) this,
				screenshot, caption, () -> input.setValue("")));
		return true;
	}

	@Unique
	private MentionCompletionState baseline$mentionState() {
		if (baseline$mentionState == null) {
			baseline$mentionState = new MentionCompletionState();
		}
		return baseline$mentionState;
	}

	@Unique
	private EmojiCompletionState baseline$emojiState() {
		if (baseline$emojiState == null) {
			baseline$emojiState = new EmojiCompletionState();
		}
		return baseline$emojiState;
	}

	@Unique
	private boolean baseline$canSendMentionQueries() {
		var connection = Minecraft.getInstance().getConnection();
		return connection != null && connection.hasChannel(
				new MentionQueryPayload(new UUID(0, 0), "x"));
	}

	@Unique
	private void baseline$refreshCompletionStates() {
		baseline$replaceCompletedEmoji();
		MentionCompletionState state = baseline$mentionState();
		EmojiCompletionState emojiState = baseline$emojiState();
		emojiState.update(input.getValue(), input.getCursorPosition());
		boolean serverSupportsQueries = baseline$canSendMentionQueries();
		BaselineMentionQuery query = state.update(input.getValue(), input.getCursorPosition(),
				System.currentTimeMillis(), serverSupportsQueries);
		if (!state.isVisible() && !emojiState.isVisible()) {
			baseline$hideNativeSuggestions();
		}
		if (query != null) {
			PacketDistributor.sendToServer(new MentionQueryPayload(query.requestId(), query.prefix()));
		}
	}

	@Unique
	private void baseline$replaceCompletedEmoji() {
		if (baseline$replacingCompletedEmoji) {
			return;
		}
		String value = input.getValue();
		int cursorPosition = input.getCursorPosition();
		String replacedValue = baseline$emojiState().replaceCompletedEmojiAtCursor(value, cursorPosition);
		if (replacedValue == null) {
			return;
		}
		baseline$replacingCompletedEmoji = true;
		try {
			input.setValue(replacedValue);
			input.setCursorPosition(cursorPosition + replacedValue.length() - value.length());
		} finally {
			baseline$replacingCompletedEmoji = false;
		}
	}

	@Unique
	private void baseline$showNativeSuggestions() {
		MentionCompletionState state = baseline$mentionState();
		EmojiCompletionState emojiState = baseline$emojiState();
		if (!state.isVisible() && !emojiState.isVisible()) {
			return;
		}
		baseline$hideNativeSuggestions();
		StringRange range;
		List<Suggestion> suggestions;
		if (emojiState.isVisible()) {
			range = StringRange.between(emojiState.tokenStart(), emojiState.tokenEnd());
			StringRange suggestionRange = range;
			suggestions = emojiState.suggestions().stream()
					.<Suggestion>map(suggestion -> new EmojiMenuSuggestion(suggestionRange, suggestion))
					.toList();
		} else {
			range = StringRange.between(state.tokenStart(), state.tokenEnd());
			StringRange suggestionRange = range;
			suggestions = state.suggestions().stream()
					.map(suggestion -> new Suggestion(suggestionRange, "@" + suggestion.displayName()))
					.toList();
		}
		Suggestions nativeSuggestions = new Suggestions(range, suggestions);
		((CommandSuggestionsAccessor) (Object) commandSuggestions).baseline$setPendingSuggestions(
				CompletableFuture.completedFuture(nativeSuggestions));
		commandSuggestions.showSuggestions(true);
		baseline$nativeSuggestionsVisible = commandSuggestions.isVisible();
	}

	@Unique
	private void baseline$hideNativeSuggestions() {
		if (baseline$nativeSuggestionsVisible) {
			commandSuggestions.hide();
			baseline$nativeSuggestionsVisible = false;
		}
	}
}