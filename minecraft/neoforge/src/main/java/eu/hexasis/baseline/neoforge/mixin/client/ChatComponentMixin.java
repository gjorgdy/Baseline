package eu.hexasis.baseline.neoforge.mixin.client;

import com.mojang.blaze3d.platform.NativeImage;
import eu.hexasis.baseline.client.ChatImagePreview;
import eu.hexasis.baseline.client.ChatImagePreviews;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.ChatVisiblity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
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
	private static final Map<GuiMessage, Integer> LOADED_EMBED_COUNTS = new IdentityHashMap<>();
	private static final System.Logger LOGGER = System.getLogger(ChatComponentMixin.class.getName());
	private static int textureCount;

	@Inject(method = "render", at = @At("HEAD"))
	private void baseline$prepareChatImages(GuiGraphics graphics, int tickCount, int mouseX, int mouseY,
			boolean focused, CallbackInfo callback) {
		ChatComponentAccessor accessor = (ChatComponentAccessor) this;
		boolean refresh = false;
		List<GuiMessage> messages = accessor.baseline$getAllMessages();
		Set<GuiMessage> currentMessages = Collections.newSetFromMap(new IdentityHashMap<>());
		currentMessages.addAll(messages);
		HIDDEN_MESSAGES.retainAll(currentMessages);
		LOADED_EMBED_COUNTS.keySet().retainAll(currentMessages);
		for (GuiMessage message : messages) {
			if (baseline$embedCount(message.content()) > 0) {
				int loadedCount = baseline$previews(message.content()).size();
				int previousLoadedCount = LOADED_EMBED_COUNTS.getOrDefault(message, 0);
				if (loadedCount > previousLoadedCount) {
					LOADED_EMBED_COUNTS.put(message, loadedCount);
					refresh = true;
				}
				if (HIDDEN_MESSAGES.add(message)) {
					refresh = true;
				}
				continue;
			}
			String url = baseline$standaloneUrl(message.content());
			if (url != null && (baseline$preview(message.content()) != null
					|| ChatImagePreviews.hasFailed(url))
					&& HIDDEN_MESSAGES.add(message)) {
				refresh = true;
			}
		}
		if (refresh) {
			accessor.baseline$refreshTrimmedMessages();
		}
	}

	@Redirect(method = "addMessageToDisplayQueue", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/ComponentRenderUtils;wrapComponents("
					+ "Lnet/minecraft/network/chat/Component;ILnet/minecraft/client/gui/Font;)Ljava/util/List;"))
	private List<FormattedCharSequence> baseline$replaceStandaloneUrl(
			Component message, int width, net.minecraft.client.gui.Font font) {
		int embedCount = baseline$embedCount(message);
		if (embedCount > 0) {
			List<FormattedCharSequence> lines = new ArrayList<>(
					net.minecraft.client.gui.components.ComponentRenderUtils.wrapComponents(
							baseline$hideEmbedLinks(message), width, font));
			lines.addAll(Collections.nCopies(baseline$reservedChatLines(embedCount), FormattedCharSequence.EMPTY));
			return lines;
		}
		String standaloneUrl = baseline$standaloneUrl(message);
		if (standaloneUrl != null && ChatImagePreviews.hasFailed(standaloneUrl)) {
			String prefix = baseline$standalonePrefix(message);
			return net.minecraft.client.gui.components.ComponentRenderUtils.wrapComponents(
					baseline$failedImageComponent(message, prefix, standaloneUrl), width, font);
		}
		Component visibleMessage = baseline$hideEmbedLinks(message);
		if (baseline$preview(message) == null) {
			return net.minecraft.client.gui.components.ComponentRenderUtils.wrapComponents(
					visibleMessage, width, font);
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
		lines.addAll(Collections.nCopies(baseline$reservedChatLines(0), FormattedCharSequence.EMPTY));
		return lines;
	}

	@Inject(method = "render", at = @At("TAIL"))
	private void baseline$renderChatImages(GuiGraphics graphics, int tickCount, int mouseX, int mouseY,
			boolean focused, CallbackInfo callback) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.options.chatVisibility().get() == ChatVisiblity.HIDDEN) {
			return;
		}
		ChatComponent chat = (ChatComponent) (Object) this;
		ChatComponentAccessor accessor = (ChatComponentAccessor) this;
		List<GuiMessage.Line> lines = accessor.baseline$getTrimmedMessages();
		int scroll = accessor.baseline$getChatScrollbarPos();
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

		for (GuiMessage message : accessor.baseline$getAllMessages()) {
			if (!focused && tickCount - message.addedTime() >= 200) {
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
			int reservedLineCount = baseline$reservedChatLines(message.content());
			if (last - first + 1 < reservedLineCount) {
				continue;
			}
			List<Integer> messageRows = new ArrayList<>(reservedLineCount);
			for (int lineIndex = first; lineIndex < first + reservedLineCount; lineIndex++) {
				messageRows.add(lineIndex);
			}
			List<ChatImagePreview> previews = baseline$previews(message.content());
			if (previews.isEmpty()) {
				continue;
			}
			int lowestRow = messageRows.getFirst();
			int highestRow = messageRows.getLast();
			if (highestRow < scroll || lowestRow >= scroll + linesPerPage) {
				continue;
			}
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
				for (int index = 0; index < previews.size(); index++) {
					ChatImagePreview preview = previews.get(index);
					ResourceLocation texture = baseline$texture(minecraft, preview);
					if (texture == null) {
						continue;
					}
					int rowTopLine = highestRow - index * EMBED_CHAT_LINES;
					int availableWidth = Math.max(1, (int) Math.ceil(chat.getWidth() / scale) - 8);
					float imageScale = Math.min((float) availableWidth / preview.width(),
							(float) MAX_IMAGE_HEIGHT / preview.height());
					int width = Math.max(1, (int) (preview.width() * imageScale));
					int height = Math.max(1, (int) (preview.height() * imageScale));
					int scaledWidth = (int) Math.round(width * scale);
					int scaledHeight = (int) Math.round(height * scale);
					int imageX = x;
					int rowTop = (int) Math.round(
							(bottom - (rowTopLine - scroll + 1) * lineHeight) * scale);
					int top = rowTop;
					graphics.blit(texture, imageX, top, scaledWidth, scaledHeight, 0, 0,
							preview.width(), preview.height(), preview.width(), preview.height());
				}
			} finally {
				graphics.disableScissor();
			}
		}
	}

	private static ChatImagePreview baseline$preview(Component component) {
		List<ChatImagePreview> direct = ChatImagePreviews.find(List.of(component.getString()), 1);
		if (!direct.isEmpty()) {
			return direct.getFirst();
		}
		for (ClickableLink link : baseline$clickableLinks(component)) {
			ChatImagePreview preview = ChatImagePreviews.findUrl(link.url());
			if (preview != null) {
				return preview;
			}
		}
		return null;
	}

	private static List<ChatImagePreview> baseline$previews(Component component) {
		int embedCount = baseline$embedCount(component);
		if (embedCount == 0) {
			List<ChatImagePreview> direct = ChatImagePreviews.find(List.of(component.getString()), 1);
			if (!direct.isEmpty()) {
				return direct;
			}
			for (ClickableLink link : baseline$clickableLinks(component)) {
				ChatImagePreview preview = ChatImagePreviews.findUrl(link.url());
				if (preview != null) {
					return List.of(preview);
				}
			}
			return List.of();
		}
		List<ChatImagePreview> previews = new ArrayList<>();
		for (ClickableLink link : baseline$embedLinks(component)) {
			ChatImagePreview preview = ChatImagePreviews.findUrl(link.url());
			if (preview != null) {
				previews.add(preview);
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

	private static int baseline$reservedChatLines(Component component) {
		return baseline$reservedChatLines(baseline$embedCount(component));
	}

	private static int baseline$reservedChatLines(int embedCount) {
		return EMBED_CHAT_LINES * Math.max(1, embedCount);
	}

	private static String baseline$standaloneUrl(Component component) {
		String text = component.getString();
		String directUrl = ChatImagePreviews.standaloneUrl(text);
		if (directUrl != null) {
			return directUrl;
		}
		for (ClickableLink link : baseline$clickableLinks(component)) {
			if (ChatImagePreviews.standalonePrefix(text, link.text()) != null) {
				return link.url();
			}
		}
		return null;
	}

	private static String baseline$standalonePrefix(Component component) {
		String text = component.getString();
		String directPrefix = ChatImagePreviews.standalonePrefix(text);
		if (!directPrefix.isEmpty() || ChatImagePreviews.standaloneUrl(text) != null) {
			return directPrefix;
		}
		for (ClickableLink link : baseline$clickableLinks(component)) {
			String prefix = ChatImagePreviews.standalonePrefix(text, link.text());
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
		result.append(Component.literal("[Media could not be loaded]").withStyle(style -> style
				.withColor(ChatFormatting.RED)
				.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url))
				.withHoverEvent(new net.minecraft.network.chat.HoverEvent(
						net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, Component.literal(url)))));
		return result;
	}

	private record ClickableLink(String text, String url, int start, int end) {
	}

	private static ResourceLocation baseline$texture(Minecraft minecraft, ChatImagePreview preview) {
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
