package eu.hexasis.baseline.client.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.ToIntFunction;

public record ChatLinkCardLayout(
		int width,
		int height,
		int padding,
		int thumbnailWidth,
		int thumbnailHeight,
		int reservedChatLines,
		List<ChatLinkCardTextLine> textLines) {
	private static final int MAX_THUMBNAIL_HEIGHT = 80;
	private static final int SITE_NAME_COLOR = 0xFFB7BBC4;
	private static final int TITLE_COLOR = 0xFFFFFFFF;
	private static final int DESCRIPTION_COLOR = 0xFFD1D4DA;

	public static ChatLinkCardLayout compute(
			ChatLinkPreview preview,
			int sourceThumbnailWidth,
			int sourceThumbnailHeight,
			int maxCardWidth,
			double scale,
			int chatLineHeight,
			int fontHeight,
			ToIntFunction<String> textWidth,
			BiFunction<String, Integer, String> textFitter) {
		int clampedMaxWidth = Math.max(1, maxCardWidth);
		int padding = Math.max(4, (int) Math.round(6 * scale));
		int maxContentWidth = Math.max(1, clampedMaxWidth - 2 * padding);
		int maxThumbnailHeight = Math.max(1, (int) Math.round(MAX_THUMBNAIL_HEIGHT * scale));

		int thumbnailWidth = 0;
		int thumbnailHeight = 0;
		if (sourceThumbnailWidth > 0 && sourceThumbnailHeight > 0) {
			double imageScale = Math.min(
					(double) maxContentWidth / sourceThumbnailWidth,
					(double) maxThumbnailHeight / sourceThumbnailHeight);
			thumbnailWidth = Math.max(1, (int) Math.round(sourceThumbnailWidth * imageScale));
			thumbnailHeight = Math.max(1, (int) Math.round(sourceThumbnailHeight * imageScale));
		}

		int effectiveFontHeight = Math.max(1, fontHeight);
		int lineStep = Math.max(effectiveFontHeight, (int) Math.round(10 * scale));
		int imageGap = thumbnailHeight > 0 ? Math.max(2, (int) Math.round(4 * scale)) : 0;
		int currentTextY = padding + thumbnailHeight + imageGap;

		List<ChatLinkCardTextLine> textLines = new ArrayList<>(3);
		int maxTextWidth = 0;
		maxTextWidth = appendTextLine(
				textLines, preview.siteName(), SITE_NAME_COLOR, currentTextY,
				maxContentWidth, maxTextWidth, textWidth, textFitter);
		if (textLines.size() > 0) {
			currentTextY += lineStep;
		}
		int countBeforeTitle = textLines.size();
		maxTextWidth = appendTextLine(
				textLines, preview.title(), preview.loading() ? SITE_NAME_COLOR : TITLE_COLOR, currentTextY,
				maxContentWidth, maxTextWidth, textWidth, textFitter);
		if (textLines.size() > countBeforeTitle) {
			currentTextY += lineStep;
		}
		maxTextWidth = appendTextLine(
				textLines, preview.description(), DESCRIPTION_COLOR, currentTextY,
				maxContentWidth, maxTextWidth, textWidth, textFitter);

		int contentWidth = Math.max(thumbnailWidth, maxTextWidth);
		int cardWidth = contentWidth > 0
				? Math.min(clampedMaxWidth, contentWidth + 2 * padding)
				: clampedMaxWidth;
		int contentBottom = textLines.isEmpty()
				? padding + thumbnailHeight
				: textLines.getLast().yOffset() + effectiveFontHeight;
		int cardHeight = Math.max(1, contentBottom + padding);
		int verticalMargin = Math.max(4, (int) Math.round(4 * scale));
		double scaledLineHeight = Math.max(1.0, chatLineHeight * scale);
		int reservedChatLines = Math.max(1, (int) Math.ceil((cardHeight + verticalMargin) / scaledLineHeight));

		return new ChatLinkCardLayout(
				cardWidth,
				cardHeight,
				padding,
				thumbnailWidth,
				thumbnailHeight,
				reservedChatLines,
				List.copyOf(textLines));
	}

	public static int centeredSlotTop(
			int bottom,
			int rowTopLine,
			int slotLines,
			int scroll,
			int lineHeight,
			double scale,
			int contentHeight) {
		int slotTop = (int) Math.round((bottom - (rowTopLine - scroll + 1) * lineHeight) * scale);
		int slotBottom = (int) Math.round(
				(bottom - (rowTopLine - slotLines + 1 - scroll) * lineHeight) * scale);
		return slotTop + Math.max(0, (slotBottom - slotTop - contentHeight) / 2);
	}

	public static float messageFadeAlpha(int currentTicks, int messageAddedTicks) {
		int age = currentTicks - messageAddedTicks;
		if (age >= 200) {
			return 0.0F;
		}
		if (age <= 0) {
			return 1.0F;
		}
		double normalized = 1.0 - (double) age / 200.0;
		double clamped = Math.max(0.0, Math.min(1.0, normalized * 10.0));
		return (float) (clamped * clamped);
	}

	public static int applyAlpha(int argbColor, float alpha) {
		int clampedAlpha = Math.round(((argbColor >>> 24) & 0xFF) * Math.max(0.0F, Math.min(1.0F, alpha)));
		if (clampedAlpha <= 0) {
			return 0;
		}
		return (clampedAlpha << 24) | (argbColor & 0x00FFFFFF);
	}

	private static int appendTextLine(
			List<ChatLinkCardTextLine> textLines,
			String rawText,
			int color,
			int yOffset,
			int maxContentWidth,
			int currentMaxWidth,
			ToIntFunction<String> textWidth,
			BiFunction<String, Integer, String> textFitter) {
		if (rawText == null || rawText.isBlank()) {
			return currentMaxWidth;
		}
		String fitted = textFitter.apply(rawText, maxContentWidth);
		textLines.add(new ChatLinkCardTextLine(fitted, color, yOffset));
		return Math.max(currentMaxWidth, textWidth.applyAsInt(fitted));
	}
}
