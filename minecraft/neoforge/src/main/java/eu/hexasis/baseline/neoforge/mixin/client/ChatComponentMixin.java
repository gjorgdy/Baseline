package eu.hexasis.baseline.neoforge.mixin.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.llamalad7.mixinextras.sugar.Local;
import eu.hexasis.baseline.client.chat.ChannelPolicy;
import eu.hexasis.baseline.client.chat.EmojiClickTarget;
import eu.hexasis.baseline.client.chat.EmojiRenderLayout;
import eu.hexasis.baseline.client.chat.EventDisplayPolicy;
import eu.hexasis.baseline.client.chat.ImagePreview;
import eu.hexasis.baseline.client.chat.ImagePreviews;
import eu.hexasis.baseline.client.chat.MediaPreviewHitbox;
import eu.hexasis.baseline.client.chat.MediaPreviewHitboxes;
import eu.hexasis.baseline.client.chat.MediaPreviewHoverTarget;
import eu.hexasis.baseline.client.chat.MediaPreviewLineLayout;
import eu.hexasis.baseline.client.chat.MediaPreviewSlot;
import eu.hexasis.baseline.client.chat.PreviewRowBounds;
import eu.hexasis.baseline.client.chat.LinkCardLayout;
import eu.hexasis.baseline.client.chat.LinkCardTextLine;
import eu.hexasis.baseline.client.chat.LinkParser;
import eu.hexasis.baseline.client.chat.LinkPreview;
import eu.hexasis.baseline.client.chat.LinkPreviews;
import eu.hexasis.baseline.client.chat.PreviewScrollAnchor;
import eu.hexasis.baseline.client.image.ScreenshotShareState;
import eu.hexasis.baseline.neoforge.LegacyCursor;
import eu.hexasis.baseline.protocol.DiscordEmoji;
import eu.hexasis.baseline.protocol.DiscordSticker;
import eu.hexasis.baseline.protocol.UnicodeEmoji;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.ChatVisiblity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mixin(ChatComponent.class)
abstract class ChatComponentMixin {
	private static final int EMBED_CHAT_LINES = 12;
	private static final int MAX_IMAGE_HEIGHT = 100;
	private static final Pattern EMBED_LABEL = Pattern.compile("\\[embed_\\d+]");
	private static final Pattern RAW_EMBED_LINK =
			Pattern.compile("\\[\\[embed_\\d+]]\\(<?(https?://[^\\s)>]+)>?\\)");
	private static final int MAX_TEXTURES = 64;
	private static final Map<String, List<ResourceLocation>> TEXTURES = new LinkedHashMap<>(16, 0.75f, true);
	private static final Set<String> FAILED_TEXTURES = new HashSet<>();
	private static final Set<GuiMessage> HIDDEN_MESSAGES =
			Collections.newSetFromMap(new IdentityHashMap<>());
	private static final Map<GuiMessage, Integer> MEDIA_SLOT_COUNTS = new IdentityHashMap<>();
	private static final Map<GuiMessage, String> LOADED_LINK_PREVIEWS = new IdentityHashMap<>();
	private static final Map<GuiMessage, String> INLINE_IMAGE_STATES = new IdentityHashMap<>();
	private static final Map<GuiMessage.Line, GuiMessage> LINE_OWNERS = new IdentityHashMap<>();
	private static final System.Logger LOGGER = System.getLogger(ChatComponentMixin.class.getName());
	private static int textureCount;

	@Accessor("allMessages")
	abstract List<GuiMessage> baseline$getAllMessages();

	@Accessor("trimmedMessages")
	abstract List<GuiMessage.Line> baseline$getTrimmedMessages();

	@Accessor("chatScrollbarPos")
	abstract int baseline$getChatScrollbarPos();

	@Accessor("chatScrollbarPos")
	abstract void baseline$setChatScrollbarPos(int position);

	@Invoker("refreshTrimmedMessages")
	abstract void baseline$refreshTrimmedMessages();

	@ModifyArg(method = "render", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/gui/GuiGraphics;fill(IIIII)V", ordinal = 0),
			index = 4)
	private int baseline$darkenEventBackground(int backgroundColor, @Local GuiMessage.Line line) {
		GuiMessage message = LINE_OWNERS.get(line);
		if (message == null || !EventDisplayPolicy.hasColoredPipePrefix(
				message.content().getString(), message.content().getStyle().getColor() != null)) {
			return backgroundColor;
		}
		return EventDisplayPolicy.slightlyDarkenBackground(backgroundColor);
	}

	@ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;)V",
			at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private Component baseline$addScreenshotShareAction(Component message) {
		var integratedServer = Minecraft.getInstance().getSingleplayerServer();
		if (!ChannelPolicy.isEnabled(
				integratedServer != null, integratedServer != null && integratedServer.isPublished())) {
			return message;
		}
		Path screenshot = ScreenshotShareState.latestScreenshot();
		if (screenshot == null || !message.getString().contains(screenshot.getFileName().toString())) {
			return message;
		}
		String token = ScreenshotShareState.registerShareableScreenshot(screenshot);
		if (token == null) {
			return message;
		}
		Component shareAction = Component.literal(" [Share]").withStyle(style -> style
				.withColor(ChatFormatting.GREEN)
				.withBold(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, "baseline://share/" + token))
				.withHoverEvent(new net.minecraft.network.chat.HoverEvent(
						net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,
						Component.literal("Share screenshot to Discord"))));
		return message.copy().append(shareAction);
	}

	@Inject(method = "render", at = @At("HEAD"))
	private void baseline$prepareChatImages(GuiGraphics graphics, int tickCount, int mouseX, int mouseY,
			boolean focused, CallbackInfo callback) {
		boolean refresh = false;
		List<GuiMessage> messages = baseline$getAllMessages();
		List<GuiMessage.Line> previousLines = baseline$getTrimmedMessages();
		baseline$updateLineOwners(messages, previousLines);
		PreviewScrollAnchor<GuiMessage> scrollAnchor = PreviewScrollAnchor.capture(
				baseline$trimmedMessageOwners(messages, previousLines), baseline$getChatScrollbarPos());
		Set<GuiMessage> currentMessages = Collections.newSetFromMap(new IdentityHashMap<>());
		currentMessages.addAll(messages);
		HIDDEN_MESSAGES.retainAll(currentMessages);
		MEDIA_SLOT_COUNTS.keySet().retainAll(currentMessages);
		LOADED_LINK_PREVIEWS.keySet().retainAll(currentMessages);
		INLINE_IMAGE_STATES.keySet().retainAll(currentMessages);
		for (GuiMessage message : messages) {
			List<LinkPreview> linkPreviews = baseline$linkPreviews(message.content());
			String previousLinkPreviewFingerprint = LOADED_LINK_PREVIEWS.get(message);
			if (!linkPreviews.isEmpty() || previousLinkPreviewFingerprint != null) {
				String fingerprint = baseline$linkPreviewFingerprint(linkPreviews);
				if (!fingerprint.equals(previousLinkPreviewFingerprint)) {
					LOADED_LINK_PREVIEWS.put(message, fingerprint);
					refresh = true;
				}
			}
			List<ClickableLink> inlineImageLinks = baseline$inlineImageLinks(message.content());
			if (!inlineImageLinks.isEmpty() || INLINE_IMAGE_STATES.containsKey(message)) {
				String imageState = baseline$inlineImageState(inlineImageLinks);
				String previousImageState = INLINE_IMAGE_STATES.put(message, imageState);
				if (previousImageState != null && !imageState.equals(previousImageState)) {
					refresh = true;
				}
			}
			int mediaSlotCount = baseline$mediaSlotCount(message.content());
			int previousMediaSlotCount = MEDIA_SLOT_COUNTS.getOrDefault(message, 0);
			if (mediaSlotCount != previousMediaSlotCount) {
				MEDIA_SLOT_COUNTS.put(message, mediaSlotCount);
				refresh = true;
			}
			if (baseline$embedCount(message.content()) > 0) {
				if (HIDDEN_MESSAGES.add(message)) {
					refresh = true;
				}
				continue;
			}
			String url = baseline$standaloneUrl(message.content());
			if (url != null && (ImagePreviews.isCached(url)
					|| ImagePreviews.hasFailed(url))
					&& HIDDEN_MESSAGES.add(message)) {
				refresh = true;
			}
		}
		if (refresh) {
			baseline$refreshTrimmedMessages();
			List<GuiMessage.Line> refreshedLines = baseline$getTrimmedMessages();
			baseline$updateLineOwners(messages, refreshedLines);
			if (scrollAnchor != null) {
				List<GuiMessage> refreshedLineMessages = baseline$trimmedMessageOwners(messages, refreshedLines);
				int maximumScrollPosition = Math.max(0,
						refreshedLineMessages.size() - ((ChatComponent) (Object) this).getLinesPerPage());
				baseline$setChatScrollbarPos(
						scrollAnchor.findPosition(refreshedLineMessages, maximumScrollPosition));
			}
		}
	}

	private static List<GuiMessage> baseline$trimmedMessageOwners(
			List<GuiMessage> messages, List<GuiMessage.Line> lines) {
		Map<Integer, List<int[]>> lineRanges = new HashMap<>();
		for (int start = 0; start < lines.size();) {
			int end = start + 1;
			while (end < lines.size() && !lines.get(end).endOfEntry()) {
				end++;
			}
			lineRanges.computeIfAbsent(lines.get(start).addedTime(), ignored -> new ArrayList<>())
					.add(new int[]{start, Math.min(lines.size() - 1, end - 1)});
			start = end;
		}
		Map<Integer, Integer> usedRanges = new HashMap<>();
		List<GuiMessage> lineOwners = new ArrayList<>(Collections.nCopies(lines.size(), null));
		for (GuiMessage message : messages) {
			List<int[]> ranges = lineRanges.get(message.addedTime());
			int rangeIndex = usedRanges.merge(message.addedTime(), 1, Integer::sum) - 1;
			if (ranges == null || rangeIndex >= ranges.size()) {
				continue;
			}
			int[] range = ranges.get(rangeIndex);
			for (int lineIndex = range[0]; lineIndex <= range[1]; lineIndex++) {
				lineOwners.set(lineIndex, message);
			}
		}
		return lineOwners;
	}

	private static void baseline$updateLineOwners(
			List<GuiMessage> messages, List<GuiMessage.Line> lines) {
		LINE_OWNERS.clear();
		List<GuiMessage> owners = baseline$trimmedMessageOwners(messages, lines);
		for (int index = 0; index < lines.size(); index++) {
			GuiMessage owner = owners.get(index);
			if (owner != null) {
				LINE_OWNERS.put(lines.get(index), owner);
			}
		}
	}

	@Redirect(method = "addMessageToDisplayQueue", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/ComponentRenderUtils;wrapComponents("
					+ "Lnet/minecraft/network/chat/FormattedText;ILnet/minecraft/client/gui/Font;)Ljava/util/List;"))
	private List<FormattedCharSequence> baseline$replaceStandaloneUrl(
			FormattedText formattedMessage, int width, net.minecraft.client.gui.Font font) {
		Component message = (Component) formattedMessage;
		int embedCount = baseline$embedCount(message);
		if (embedCount > 0) {
			List<FormattedCharSequence> lines =
					net.minecraft.client.gui.components.ComponentRenderUtils.wrapComponents(
							baseline$renderInlineImageLabels(baseline$hideEmbedLinks(message), font), width, font);
			return MediaPreviewLineLayout.appendReservedRows(
					lines, FormattedCharSequence.EMPTY, baseline$reservedChatLines(message, font));
		}
		String standaloneUrl = baseline$standaloneUrl(message);
		if (standaloneUrl != null
				&& (ImagePreviews.hasFailed(standaloneUrl) || FAILED_TEXTURES.contains(standaloneUrl))) {
			String prefix = baseline$standalonePrefix(message);
			return net.minecraft.client.gui.components.ComponentRenderUtils.wrapComponents(
					baseline$failedImageComponent(message, prefix, standaloneUrl), width, font);
		}
		Component visibleMessage = baseline$renderInlineImageLabels(baseline$hideEmbedLinks(message), font);
		int mediaSlotCount = baseline$mediaSlotCount(message);
		List<LinkPreview> linkPreviews = baseline$linkPreviews(message);
		if (mediaSlotCount == 0 && linkPreviews.isEmpty()) {
			return net.minecraft.client.gui.components.ComponentRenderUtils.wrapComponents(
					visibleMessage, width, font);
		}
		if (!linkPreviews.isEmpty()) {
			List<FormattedCharSequence> lines =
					net.minecraft.client.gui.components.ComponentRenderUtils.wrapComponents(
							visibleMessage, width, font);
			return MediaPreviewLineLayout.appendReservedRows(
					lines, FormattedCharSequence.EMPTY, baseline$reservedChatLines(message, font));
		}
		List<FormattedCharSequence> lines = new ArrayList<>();
		String prefix = baseline$standalonePrefix(message);
		if (prefix != null) {
			if (!prefix.isEmpty()) {
				lines.addAll(net.minecraft.client.gui.components.ComponentRenderUtils.wrapComponents(
						baseline$prefixComponent(message, prefix), width, font));
			}
		} else {
			lines.addAll(net.minecraft.client.gui.components.ComponentRenderUtils.wrapComponents(
					visibleMessage, width, font));
		}
		return MediaPreviewLineLayout.appendReservedRows(
				lines, FormattedCharSequence.EMPTY, baseline$reservedChatLines(message, font));
	}

	@Inject(method = "render", at = @At("TAIL"))
	private void baseline$renderChatImages(GuiGraphics graphics, int tickCount, int mouseX, int mouseY,
			boolean focused, CallbackInfo callback) {
		MediaPreviewHitboxes.clear();
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.options.chatVisibility().get() == ChatVisiblity.HIDDEN) {
			LegacyCursor.setPointingHand(false);
			return;
		}
		ChatComponent chat = (ChatComponent) (Object) this;
		List<GuiMessage.Line> lines = baseline$getTrimmedMessages();
		int scroll = baseline$getChatScrollbarPos();
		int linesPerPage = chat.getLinesPerPage();
		double scale = chat.getScale();
		int lineHeight = (int) (9.0 * (minecraft.options.chatLineSpacing().get() + 1.0));
		int screenHeight = minecraft.getWindow().getGuiScaledHeight();
		int bottom = (int) ((screenHeight - 40) / scale);
		Map<Integer, List<int[]>> lineRanges = new HashMap<>();
		for (int start = 0; start < lines.size();) {
			int end = start + 1;
			while (end < lines.size() && !lines.get(end).endOfEntry()) {
				end++;
			}
			lineRanges.computeIfAbsent(lines.get(start).addedTime(), ignored -> new java.util.ArrayList<>())
					.add(new int[]{start, Math.min(lines.size() - 1, end - 1)});
			start = end;
		}
		Map<Integer, Integer> usedRanges = new HashMap<>();
		List<MediaPreviewHitbox> hitboxes = new ArrayList<>();
		List<EmojiClickTarget> emojiClickTargets = new ArrayList<>();
		List<MediaPreviewHoverTarget> hoverTargets = new ArrayList<>();

		for (GuiMessage message : baseline$getAllMessages()) {
			float alpha = focused
					? 1.0F
				: LinkCardLayout.messageFadeAlpha(tickCount, message.addedTime());
			if (alpha < 0.02F) {
				continue;
			}
			List<int[]> ranges = lineRanges.get(message.addedTime());
			int rangeIndex = usedRanges.merge(message.addedTime(), 1, Integer::sum) - 1;
			if (ranges == null || rangeIndex >= ranges.size()) {
				continue;
			}
			int[] range = ranges.get(rangeIndex);
			int first = range[0];
			int last = range[1];
			if (last < first) {
				continue;
			}
			int reservedLineCount = baseline$reservedChatLines(message.content(), minecraft.font);
			if (!PreviewRowBounds.hasReservedRows(last - first + 1, reservedLineCount)) {
				continue;
			}
			List<Integer> messageRows = new ArrayList<>(reservedLineCount);
			for (int lineIndex = first; lineIndex < first + reservedLineCount; lineIndex++) {
				messageRows.add(lineIndex);
			}
			int lowestRow = messageRows.getFirst();
			int highestRow = messageRows.getLast();
			if (highestRow < scroll || lowestRow >= scroll + linesPerPage) {
				continue;
			}
			List<MediaPreviewSlot> mediaSlots = baseline$mediaSlots(message.content());
			List<LinkPreview> linkPreviews = baseline$linkPreviews(message.content());
			if (mediaSlots.isEmpty() && linkPreviews.isEmpty()) {
				continue;
			}
			boolean standaloneEmoji = baseline$isStandaloneEmojiMessage(message.content());
			int x = (int) Math.round(4 * scale);
			int screenBottom = screenHeight - 40;
			int clipTop = Math.max(0, screenBottom - (int) Math.ceil(linesPerPage * lineHeight * scale));
			int clipLeft = Math.max(0, (int) Math.floor(4 * scale));
			int clipRight = Math.min(minecraft.getWindow().getGuiScaledWidth(),
					(int) Math.ceil((4 + chat.getWidth() + 4) * scale));
			if (clipTop >= screenBottom || clipLeft >= clipRight) {
				continue;
			}
			graphics.enableScissor(clipLeft, clipTop, clipRight, screenBottom);
			try {
				graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
				int mediaSlotRowOffset = 0;
				for (int index = 0; index < mediaSlots.size(); index++) {
					MediaPreviewSlot mediaSlot = mediaSlots.get(index);
					int slotLines = EmojiRenderLayout.slotChatLines(index, EMBED_CHAT_LINES, standaloneEmoji);
					int rowTopLine = highestRow - mediaSlotRowOffset;
					mediaSlotRowOffset += slotLines;
					if (mediaSlot.loading()) {
						if (!standaloneEmoji) {
							LinkPreview loadingMedia = LinkPreview.loadingMedia(mediaSlot.url());
							LinkCardLayout layout = baseline$linkCardLayout(
									loadingMedia, null, minecraft.font, chat.getWidth(), scale, lineHeight);
							int cardTop = LinkCardLayout.centeredSlotTop(bottom, rowTopLine,
									slotLines, scroll, lineHeight, scale, layout.height());
							baseline$renderLinkCard(
									graphics, minecraft.font, minecraft, null, layout, x, cardTop, alpha);
							MediaPreviewHitbox urlHitbox = MediaPreviewHitboxes.clippedUrlHitbox(
									x, cardTop, layout.width(), layout.height(),
									clipLeft, clipTop, clipRight, screenBottom,
									EmojiRenderLayout.shouldCreateMediaHitbox(mediaSlot.url()) ? mediaSlot.url() : null);
							if (urlHitbox != null) hitboxes.add(urlHitbox);
						}
						continue;
					}
					ImagePreview preview = mediaSlot.preview();
					ResourceLocation texture = baseline$texture(minecraft, preview);
					if (texture == null) {
						continue;
					}
					int availableWidth = Math.max(1, (int) Math.ceil(chat.getWidth() / scale) - 8);
					float imageScale = Math.min((float) availableWidth / preview.width(),
							(float) EmojiRenderLayout.maximumImageHeight(lineHeight, MAX_IMAGE_HEIGHT, standaloneEmoji)
									/ preview.height());
					int width = Math.max(1, (int) (preview.width() * imageScale));
					int height = Math.max(1, (int) (preview.height() * imageScale));
					int scaledWidth = (int) Math.round(width * scale);
					int scaledHeight = (int) Math.round(height * scale);
					int imageX = x;
					int top = LinkCardLayout.centeredSlotTop(
							bottom, rowTopLine, slotLines, scroll, lineHeight, scale, scaledHeight);
					graphics.blit(texture, imageX, top, scaledWidth, scaledHeight, 0, 0,
							preview.width(), preview.height(), preview.width(), preview.height());
					int hitboxLeft = Math.max(imageX, clipLeft);
					int hitboxTop = Math.max(top, clipTop);
					int hitboxRight = Math.min(imageX + scaledWidth, clipRight);
					int hitboxBottom = Math.min(top + scaledHeight, screenBottom);
					EmojiClickTarget emojiClickTarget = EmojiClickTarget.clipped(
							imageX, top, scaledWidth, scaledHeight,
							clipLeft, clipTop, clipRight, screenBottom,
							baseline$emojiInputText(message.content(), mediaSlot.url()));
					if (emojiClickTarget != null) emojiClickTargets.add(emojiClickTarget);
					MediaPreviewHoverTarget hoverTarget = MediaPreviewHoverTarget.clippedEmojiImage(
							imageX, top, scaledWidth, scaledHeight,
							clipLeft, clipTop, clipRight, screenBottom, mediaSlot.url());
					if (hoverTarget != null) hoverTargets.add(hoverTarget);
					if (EmojiRenderLayout.shouldCreateMediaHitbox(mediaSlot.url())
							&& hitboxRight > hitboxLeft && hitboxBottom > hitboxTop) {
						hitboxes.add(new MediaPreviewHitbox(hitboxLeft, hitboxTop,
								hitboxRight - hitboxLeft, hitboxBottom - hitboxTop, preview));
					}
				}
				graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
				int mediaSlotCount = Math.max(baseline$embedCount(message.content()), mediaSlots.size());
				int cardRowOffset = EmojiRenderLayout.reservedChatLines(
						mediaSlotCount, EMBED_CHAT_LINES, standaloneEmoji);
				for (int index = 0; index < linkPreviews.size(); index++) {
					LinkPreview linkPreview = linkPreviews.get(index);
					int rowTopLine = highestRow - cardRowOffset;
					ImagePreview thumbnail = baseline$openGraphThumbnail(linkPreview);
					LinkCardLayout layout = baseline$linkCardLayout(
							linkPreview, thumbnail, minecraft.font, chat.getWidth(), scale, lineHeight);
					int cardTop = LinkCardLayout.centeredSlotTop(bottom, rowTopLine,
							layout.reservedChatLines(), scroll, lineHeight, scale, layout.height());
					baseline$renderLinkCard(
							graphics, minecraft.font, minecraft, thumbnail, layout, x, cardTop, alpha);
					MediaPreviewHitbox urlHitbox = MediaPreviewHitboxes.clippedUrlHitbox(
							x, cardTop, layout.width(), layout.height(),
							clipLeft, clipTop, clipRight, screenBottom, linkPreview.sourceUrl());
					if (urlHitbox != null) hitboxes.add(urlHitbox);
					cardRowOffset += layout.reservedChatLines();
				}
			} finally {
				graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
				graphics.disableScissor();
			}
		}
		int chatWidth = chat.getWidth();
		int screenBottom = screenHeight - 40;
		int clipTop = Math.max(0, screenBottom - (int) Math.ceil(linesPerPage * lineHeight * scale));
		int clipLeft = Math.max(0, (int) Math.floor(4 * scale));
		int clipRight = Math.min(minecraft.getWindow().getGuiScaledWidth(),
				(int) Math.ceil((4 + chatWidth + 4) * scale));
		if (clipTop < screenBottom && clipLeft < clipRight) {
			graphics.enableScissor(clipLeft, clipTop, clipRight, screenBottom);
			try {
				for (int index = Math.max(0, scroll); index < Math.min(lines.size(), scroll + linesPerPage); index++) {
					GuiMessage.Line line = lines.get(index);
					float alpha = focused
							? 1.0F : LinkCardLayout.messageFadeAlpha(tickCount, line.addedTime());
					if (alpha >= 0.02F) {
						baseline$renderInlineImageLine(graphics, minecraft.font, minecraft, line.content(), index,
								scroll, bottom, lineHeight, scale, alpha);
					}
				}
			} finally {
				graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
				graphics.disableScissor();
			}
		}
		if (focused && minecraft.screen instanceof ChatScreen) {
			MediaPreviewHitboxes.replace(hitboxes);
			MediaPreviewHitboxes.replaceEmojiClickTargets(emojiClickTargets);
			MediaPreviewHitboxes.replaceHoverTargets(hoverTargets);
			LegacyCursor.setPointingHand(MediaPreviewHitboxes.findHitbox(mouseX, mouseY) != null
					|| MediaPreviewHitboxes.findEmojiInputText(mouseX, mouseY) != null);
		} else {
			MediaPreviewHitboxes.clear();
			LegacyCursor.setPointingHand(false);
		}
		String emojiHoverText = MediaPreviewHitboxes.findHoverText(mouseX, mouseY);
		if (emojiHoverText != null) {
			graphics.renderTooltip(minecraft.font, Component.literal(emojiHoverText), mouseX, mouseY);
		}
	}

	private static List<MediaPreviewSlot> baseline$mediaSlots(Component component) {
		return ImagePreviews.findSlots(List.of(component.getString()), baseline$additionalMediaUrls(component));
	}

	private static String baseline$emojiInputText(Component component, String url) {
		for (ClickableLink inlineImage : baseline$inlineImageLinks(component)) {
			if (inlineImage.url().equals(url)) {
				return EmojiRenderLayout.chatInputForImageUrl(url, inlineImage.text());
			}
		}
		return EmojiRenderLayout.chatInputForImageUrl(url, null);
	}

	private static int baseline$mediaSlotCount(Component component) {
		return ImagePreviews.countSlots(List.of(component.getString()), baseline$additionalMediaUrls(component));
	}

	private static List<String> baseline$additionalMediaUrls(Component component) {
		Set<String> inlineImageUrls = new LinkedHashSet<>();
		for (ClickableLink inlineImage : baseline$inlineImageLinks(component)) {
			inlineImageUrls.add(inlineImage.url());
		}
		LinkedHashSet<String> urls = new LinkedHashSet<>();
		for (ClickableLink link : baseline$clickableLinks(component)) {
			if (!inlineImageUrls.contains(link.url())) {
				urls.add(link.url());
			}
		}
		ClickableLink singleInlineImage = baseline$singleInlineImageLink(component);
		if (singleInlineImage != null) {
			urls.add(singleInlineImage.url());
		}
		return List.copyOf(urls);
	}

	private static List<LinkPreview> baseline$linkPreviews(Component component) {
		LinkedHashSet<String> urls = new LinkedHashSet<>();
		for (LinkParser.Link link : LinkParser.findLinks(component.getString())) {
			urls.add(link.target());
		}
		for (ClickableLink link : baseline$clickableLinks(component)) {
			urls.add(link.url());
		}
		List<LinkPreview> previews = new ArrayList<>();
		for (String url : urls) {
			if (!ImagePreviews.isPreviewMediaUrl(url)) {
				LinkPreview preview = LinkPreviews.get(url);
				if (preview != null) {
					previews.add(preview);
				} else if (LinkPreviews.isLoading(url)) {
					previews.add(LinkPreview.loading(url));
				}
			}
		}
		return List.copyOf(previews);
	}

	private static int baseline$embedCount(Component component) {
		return baseline$embedLinks(component).size();
	}

	private static List<ClickableLink> baseline$embedLinks(Component component) {
		List<ClickableLink> embeds = new ArrayList<>();
		for (ClickableLink link : baseline$clickableLinks(component)) {
			if (EMBED_LABEL.matcher(link.text()).find()) {
				embeds.add(link);
			}
		}
		Matcher rawEmbeds = RAW_EMBED_LINK.matcher(component.getString());
		while (rawEmbeds.find()) {
			embeds.add(new ClickableLink(
					rawEmbeds.group(), rawEmbeds.group(1), rawEmbeds.start(), rawEmbeds.end()));
		}
		return List.copyOf(embeds);
	}

	private static int baseline$reservedChatLines(Component component, net.minecraft.client.gui.Font font) {
		int embedCount = baseline$embedCount(component);
		int mediaSlots = Math.max(embedCount, baseline$mediaSlotCount(component));
		int reservedLines = EmojiRenderLayout.reservedChatLines(
				mediaSlots, EMBED_CHAT_LINES, baseline$isStandaloneEmojiMessage(component));
		List<LinkPreview> linkPreviews = baseline$linkPreviews(component);
		if (!linkPreviews.isEmpty()) {
			Minecraft minecraft = Minecraft.getInstance();
			ChatComponent chat = minecraft.gui.getChat();
			double scale = chat.getScale();
			int chatWidth = chat.getWidth();
			int lineHeight = (int) (9.0 * (minecraft.options.chatLineSpacing().get() + 1.0));
			for (LinkPreview preview : linkPreviews) {
				ImagePreview thumbnail = baseline$openGraphThumbnail(preview);
				reservedLines += baseline$linkCardLayout(
						preview, thumbnail, font, chatWidth, scale, lineHeight).reservedChatLines();
			}
		}
		return reservedLines;
	}


	private static String baseline$linkPreviewFingerprint(List<LinkPreview> previews) {
		List<String> fingerprints = new ArrayList<>(previews.size());
		for (LinkPreview preview : previews) {
			boolean imageLoaded = baseline$openGraphThumbnail(preview) != null;
			fingerprints.add(preview + ":" + imageLoaded);
		}
		return fingerprints.toString();
	}

	private static ImagePreview baseline$openGraphThumbnail(LinkPreview preview) {
		if (preview.imageUrl() == null) {
			return null;
		}
		ImagePreview image = ImagePreviews.findOpenGraphImage(preview.imageUrl());
		return image != null && !FAILED_TEXTURES.contains(image.url()) ? image : null;
	}

	private static LinkCardLayout baseline$linkCardLayout(
			LinkPreview preview, ImagePreview thumbnail, net.minecraft.client.gui.Font font,
			int chatWidth, double scale, int lineHeight) {
		int maxCardWidth = Math.max(1, (int) Math.round((chatWidth - 8) * scale));
		int sourceWidth = thumbnail == null ? 0 : thumbnail.width();
		int sourceHeight = thumbnail == null ? 0 : thumbnail.height();
		return LinkCardLayout.compute(
				preview, sourceWidth, sourceHeight, maxCardWidth, scale, lineHeight, font.lineHeight,
				font::width, (text, maxWidth) -> baseline$fitText(font, text, maxWidth));
	}

	private static void baseline$renderLinkCard(
			GuiGraphics graphics, net.minecraft.client.gui.Font font, Minecraft minecraft,
			ImagePreview thumbnail, LinkCardLayout layout, int x, int y, float alpha) {
		int cardWidth = layout.width();
		int cardHeight = layout.height();
		graphics.fill(x, y, x + cardWidth, y + cardHeight,
				LinkCardLayout.applyAlpha(0xE6101218, alpha));
		graphics.renderOutline(x, y, cardWidth, cardHeight,
				LinkCardLayout.applyAlpha(0xFF3C424B, alpha));

		int padding = layout.padding();
		if (thumbnail != null && layout.thumbnailWidth() > 0 && layout.thumbnailHeight() > 0) {
			ResourceLocation texture = baseline$texture(minecraft, thumbnail);
			if (texture != null) {
				graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
				try {
					graphics.blit(texture, x + padding, y + padding,
							layout.thumbnailWidth(), layout.thumbnailHeight(), 0, 0,
							thumbnail.width(), thumbnail.height(),
							thumbnail.width(), thumbnail.height());
				} finally {
					graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
				}
			}
		}
		int textX = x + padding;
		for (LinkCardTextLine line : layout.textLines()) {
			graphics.drawString(font, line.text(), textX, y + line.yOffset(),
				LinkCardLayout.applyAlpha(line.color(), alpha));
		}
	}

	private static String baseline$fitText(
			net.minecraft.client.gui.Font font, String text, int width) {
		if (font.width(text) <= width) {
			return text;
		}
		String shortened = font.plainSubstrByWidth(text, Math.max(1, width - font.width("...")));
		return shortened + "...";
	}

	private static String baseline$standaloneUrl(Component component) {
		String text = component.getString();
		String directUrl = ImagePreviews.standaloneUrl(text);
		if (directUrl != null) {
			return directUrl;
		}
		for (ClickableLink link : baseline$clickableLinks(component)) {
			if (ImagePreviews.standalonePrefix(text, link.text()) != null) {
				return link.url();
			}
		}
		return null;
	}

	private static String baseline$standalonePrefix(Component component) {
		String text = component.getString();
		String directPrefix = ImagePreviews.standalonePrefix(text);
		if (!directPrefix.isEmpty() || ImagePreviews.standaloneUrl(text) != null) {
			return directPrefix;
		}
		for (ClickableLink link : baseline$clickableLinks(component)) {
			String prefix = ImagePreviews.standalonePrefix(text, link.text());
			if (prefix != null) {
				return prefix;
			}
		}
		return null;
	}

	private static List<ClickableLink> baseline$clickableLinks(Component component) {
		List<ClickableLink> links = new ArrayList<>();
		int[] offset = {0};
		int[] previousEnd = {-1};
		component.visit((style, text) -> {
			ClickEvent clickEvent = style.getClickEvent();
			if (clickEvent != null && clickEvent.getAction() == ClickEvent.Action.OPEN_URL) {
				String url = clickEvent.getValue();
				if (!links.isEmpty() && previousEnd[0] == offset[0] && links.getLast().url().equals(url)) {
					ClickableLink previous = links.removeLast();
					links.add(new ClickableLink(previous.text() + text, url, previous.start(),
							offset[0] + text.length()));
				} else {
					links.add(new ClickableLink(text, url, offset[0], offset[0] + text.length()));
				}
				previousEnd[0] = offset[0] + text.length();
			} else {
				previousEnd[0] = -1;
			}
			offset[0] += text.length();
			return Optional.empty();
		}, Style.EMPTY);
		return links;
	}

	private static List<ClickableLink> baseline$inlineImageLinks(Component component) {
		List<ClickableLink> links = new ArrayList<>();
		int[] offset = {0};
		component.visit((style, text) -> {
			ClickEvent clickEvent = style.getClickEvent();
			if (clickEvent != null && clickEvent.getAction() == ClickEvent.Action.OPEN_URL) {
				String url = clickEvent.getValue();
				if (baseline$isInlineImageLink(text, url)) {
					links.add(new ClickableLink(text, url, offset[0], offset[0] + text.length()));
				}
			}
			offset[0] += text.length();
			return Optional.empty();
		}, Style.EMPTY);
		return List.copyOf(links);
	}

	private static boolean baseline$isInlineImageLink(String label, String url) {
		return DiscordEmoji.isLink(label, url) || UnicodeEmoji.isLink(label, url) || DiscordSticker.isLink(label, url);
	}

	private static ClickableLink baseline$singleInlineImageLink(Component component) {
		List<ClickableLink> inlineImageLinks = baseline$inlineImageLinks(component);
		if (inlineImageLinks.size() != 1) {
			return null;
		}
		ClickableLink inlineImage = inlineImageLinks.getFirst();
		String message = component.getString();
		return (EmojiRenderLayout.isEmojiImageUrl(inlineImage.url())
				&& DiscordEmoji.isOnlyEmojiMessage(message, inlineImage.start(), inlineImage.end()))
				|| DiscordSticker.isOnlyStickerMessage(message, inlineImage.start(), inlineImage.end())
				? inlineImage : null;
	}

	private static boolean baseline$isStandaloneEmojiMessage(Component component) {
		ClickableLink inlineImage = baseline$singleInlineImageLink(component);
		return inlineImage != null && EmojiRenderLayout.isEmojiImageUrl(inlineImage.url());
	}

	private static String baseline$inlineImageState(List<ClickableLink> inlineImageLinks) {
		List<String> states = new ArrayList<>(inlineImageLinks.size());
		for (ClickableLink inlineImage : inlineImageLinks) {
			states.add(inlineImage.url() + ":"
					+ (ImagePreviews.hasFailed(inlineImage.url()) || FAILED_TEXTURES.contains(inlineImage.url())));
		}
		return states.toString();
	}

	private static Component baseline$renderInlineImageLabels(
			Component component, net.minecraft.client.gui.Font font) {
		List<ClickableLink> inlineImageLinks = baseline$inlineImageLinks(component);
		if (inlineImageLinks.isEmpty()) {
			return component;
		}
		ClickableLink singleInlineImage = baseline$singleInlineImageLink(component);
		String placeholder = baseline$inlineImagePlaceholder(font);
		MutableComponent rendered = Component.empty();
		int[] offset = {0};
		component.visit((style, text) -> {
			String replacement = text;
			Style renderedStyle = style;
			ClickEvent clickEvent = style.getClickEvent();
			if (clickEvent != null && clickEvent.getAction() == ClickEvent.Action.OPEN_URL) {
				String url = clickEvent.getValue();
				String hoverText = EmojiRenderLayout.hoverTextForImageUrl(url);
				String inputText = EmojiRenderLayout.chatInputForImageUrl(url, text);
				if (inputText != null) {
					renderedStyle = renderedStyle.withInsertion(inputText);
				}
				if (hoverText != null) {
					renderedStyle = style.withUnderlined(false).withHoverEvent(
							new net.minecraft.network.chat.HoverEvent(
									net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,
									Component.literal(hoverText)));
				}
				if (baseline$isInlineImageLink(text, url)
						&& !ImagePreviews.hasFailed(url)
						&& !FAILED_TEXTURES.contains(url)) {
					boolean isSingleInlineImage = singleInlineImage != null
							&& singleInlineImage.start() == offset[0]
							&& singleInlineImage.end() == offset[0] + text.length();
					replacement = isSingleInlineImage && hoverText == null ? "" : placeholder;
				}
			}
			rendered.append(Component.literal(replacement).withStyle(renderedStyle));
			offset[0] += text.length();
			return Optional.empty();
		}, Style.EMPTY);
		return rendered;
	}

	private static String baseline$inlineImagePlaceholder(net.minecraft.client.gui.Font font) {
		String bestPlaceholder = "\u00A0";
		int bestDifference = Math.abs(font.width(bestPlaceholder) - 12);
		String placeholder = bestPlaceholder;
		for (int count = 2; count <= 6; count++) {
			placeholder += "\u00A0";
			int difference = Math.abs(font.width(placeholder) - 12);
			if (difference < bestDifference) {
				bestPlaceholder = placeholder;
				bestDifference = difference;
			}
		}
		return bestPlaceholder;
	}

	private static void baseline$renderInlineImageLine(
			GuiGraphics graphics, net.minecraft.client.gui.Font font, Minecraft minecraft,
			FormattedCharSequence content, int lineIndex, int scroll, int bottom, int lineHeight,
			double scale, float alpha) {
		int placeholderLength = baseline$inlineImagePlaceholder(font).length();
		String[] currentUrl = {null};
		int[] placeholderCharacters = {0};
		float[] textWidth = {0};
		content.accept((charIndex, style, codePoint) -> {
			String url = baseline$inlineImageUrl(style);
			if (url != null && codePoint == '\u00A0') {
				if (!url.equals(currentUrl[0])) {
					currentUrl[0] = url;
					placeholderCharacters[0] = 0;
				}
				if (placeholderCharacters[0] == 0) {
					ImagePreview preview = ImagePreviews.findOpenGraphImage(url);
					ResourceLocation texture = preview == null ? null : baseline$texture(minecraft, preview);
					if (texture != null) {
						int imageSize = Math.max(1, (int) Math.round(
								EmojiRenderLayout.inlineImageSize(12, url) * scale));
						int x = (int) Math.round((4 + textWidth[0]) * scale);
						int y = LinkCardLayout.centeredSlotTop(
								bottom, lineIndex, 1, scroll, lineHeight, scale, imageSize);
						graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
						graphics.blit(texture, x, y, imageSize, imageSize, 0, 0,
								preview.width(), preview.height(), preview.width(), preview.height());
						graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
					}
				}
				placeholderCharacters[0]++;
				if (placeholderCharacters[0] == placeholderLength) {
					placeholderCharacters[0] = 0;
				}
			} else {
				currentUrl[0] = null;
				placeholderCharacters[0] = 0;
			}
			textWidth[0] += font.width(new String(Character.toChars(codePoint)));
			return true;
		});
	}

	private static String baseline$inlineImageUrl(Style style) {
		ClickEvent clickEvent = style.getClickEvent();
		if (clickEvent != null && clickEvent.getAction() == ClickEvent.Action.OPEN_URL
				&& (DiscordEmoji.isImageUrl(clickEvent.getValue())
						|| UnicodeEmoji.isImageUrl(clickEvent.getValue())
						|| DiscordSticker.isImageUrl(clickEvent.getValue()))) {
			return clickEvent.getValue();
		}
		return null;
	}

	private static Component baseline$hideEmbedLinks(Component component) {
		List<int[]> ranges = new ArrayList<>();
		String componentText = component.getString();
		Matcher rawEmbeds = RAW_EMBED_LINK.matcher(componentText);
		while (rawEmbeds.find()) {
			ranges.add(new int[]{rawEmbeds.start(), rawEmbeds.end()});
		}
		Matcher labels = EMBED_LABEL.matcher(componentText);
		while (labels.find()) {
			boolean insideRawEmbed = ranges.stream()
					.anyMatch(range -> range[0] <= labels.start() && labels.end() <= range[1]);
			if (!insideRawEmbed) {
				ranges.add(new int[]{labels.start(), labels.end()});
			}
		}
		ranges.sort(Comparator.comparingInt(range -> range[0]));
		if (ranges.isEmpty()) {
			return component;
		}
		MutableComponent result = Component.empty();
		int[] position = {0};
		int[] rangeIndex = {0};
		component.visit((style, text) -> {
			int segmentStart = position[0];
			int segmentEnd = segmentStart + text.length();
			int cursor = segmentStart;
			while (rangeIndex[0] < ranges.size() && ranges.get(rangeIndex[0])[1] <= segmentStart) {
				rangeIndex[0]++;
			}
			while (rangeIndex[0] < ranges.size() && ranges.get(rangeIndex[0])[0] < segmentEnd) {
				int[] range = ranges.get(rangeIndex[0]);
				int visibleEnd = Math.max(cursor, Math.min(segmentEnd, range[0]));
				if (visibleEnd > cursor) {
					result.append(Component.literal(text.substring(cursor - segmentStart, visibleEnd - segmentStart))
							.withStyle(style));
				}
				cursor = Math.max(cursor, Math.min(segmentEnd, range[1]));
				if (range[1] <= segmentEnd) {
					rangeIndex[0]++;
				} else {
					break;
				}
			}
			if (cursor < segmentEnd) {
				result.append(Component.literal(text.substring(cursor - segmentStart)).withStyle(style));
			}
			position[0] = segmentEnd;
			return Optional.empty();
		}, Style.EMPTY);
		return result;
	}

	private static Component baseline$prefixComponent(Component component, String prefix) {
		MutableComponent result = Component.empty();
		int[] remaining = {prefix.length()};
		component.visit((style, text) -> {
			int length = Math.min(remaining[0], text.length());
			if (length > 0) {
				result.append(Component.literal(text.substring(0, length)).withStyle(style));
				remaining[0] -= length;
			}
			return Optional.empty();
		}, Style.EMPTY);
		return result;
	}

	private static Component baseline$failedImageComponent(Component message, String prefix, String url) {
		MutableComponent result = Component.empty();
		if (prefix != null && !prefix.isEmpty()) {
			result.append(baseline$prefixComponent(message, prefix));
		}
		String emojiHoverText = EmojiRenderLayout.hoverTextForImageUrl(url);
		result.append(Component.literal("[Media could not be loaded]").withStyle(style -> {
			Style errorStyle = style.withColor(ChatFormatting.RED);
			if (emojiHoverText != null) {
				return errorStyle.withHoverEvent(new net.minecraft.network.chat.HoverEvent(
						net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, Component.literal(emojiHoverText)));
			}
			return errorStyle.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))
					.withHoverEvent(new net.minecraft.network.chat.HoverEvent(
							net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, Component.literal(url)));
		}));
		return result;
	}

	private record ClickableLink(String text, String url, int start, int end) {
	}

	private static ResourceLocation baseline$texture(Minecraft minecraft, ImagePreview preview) {
		if (FAILED_TEXTURES.contains(preview.url())) {
			return null;
		}
		List<ResourceLocation> textures = TEXTURES.get(preview.url());
		if (textures == null) {
			try {
				List<ResourceLocation> created = new ArrayList<>(preview.frameCount());
				String baseName = UUID.nameUUIDFromBytes(
						preview.url().getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
				for (int index = 0; index < preview.frameCount(); index++) {
					NativeImage image = NativeImage.read(new ByteArrayInputStream(preview.framePngBytes(index)));
					ResourceLocation identifier = ResourceLocation.fromNamespaceAndPath(
							"baseline", "chat_images/" + baseName + "_" + index);
					minecraft.getTextureManager().register(identifier, new DynamicTexture(image));
					created.add(identifier);
				}
				textures = List.copyOf(created);
				TEXTURES.put(preview.url(), textures);
				textureCount += textures.size();
				while (textureCount > MAX_TEXTURES && !TEXTURES.isEmpty()) {
					String oldestUrl = TEXTURES.keySet().iterator().next();
					List<ResourceLocation> oldestTextures = TEXTURES.remove(oldestUrl);
					textureCount -= oldestTextures.size();
					oldestTextures.forEach(minecraft.getTextureManager()::release);
				}
			} catch (IOException exception) {
				FAILED_TEXTURES.add(preview.url());
				LOGGER.log(System.Logger.Level.WARNING, "Could not decode a downloaded chat image.", exception);
				return null;
			}
		}
		if (textures == null || textures.isEmpty()) {
			return null;
		}
		int frame = preview.currentFrameIndex(System.currentTimeMillis());
		return textures.get(Math.min(frame, textures.size() - 1));
	}
}
