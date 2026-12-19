package eu.hexasis.baseline.client.config;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Language category values, including fallback text for Baseline's built-in messages. */
public final class LanguageConfig {
	private static final Map<String, String> DEFAULT_MESSAGES = createDefaultMessages();
	private static final LanguageConfig DEFAULTS = new LanguageConfig(ConfigCategory.of(DEFAULT_MESSAGES));

	private final ConfigCategory category;

	public LanguageConfig(
			String whitelistLoginDenied,
			String whitelistAccessRevoked,
			String messageSendFailedTemplate,
			String imageShareFailedTemplate,
			String baselineBusy,
			String baselineNotReady,
			String baselineNotConnected,
			String imageUploadQueueFull,
			String imageUploadBusy,
			String imageUploadFailed,
			String privateMessagingUnavailable,
			String privateMessageSendFailed,
			String privateMessageSent,
			String privateMessageInvalidTarget,
			String privateMessageSenderUnavailable,
			String privateMessageRecipientUnavailable,
			String privateMessageRecipientAmbiguous) {
		this(ConfigCategory.of(Map.ofEntries(
				Map.entry("whitelist_login_denied", Objects.requireNonNull(whitelistLoginDenied)),
				Map.entry("whitelist_access_revoked", Objects.requireNonNull(whitelistAccessRevoked)),
				Map.entry("message_send_failed", Objects.requireNonNull(messageSendFailedTemplate)),
				Map.entry("image_share_failed", Objects.requireNonNull(imageShareFailedTemplate)),
				Map.entry("baseline_busy", Objects.requireNonNull(baselineBusy)),
				Map.entry("baseline_not_ready", Objects.requireNonNull(baselineNotReady)),
				Map.entry("baseline_not_connected", Objects.requireNonNull(baselineNotConnected)),
				Map.entry("image_upload_queue_full", Objects.requireNonNull(imageUploadQueueFull)),
				Map.entry("image_upload_busy", Objects.requireNonNull(imageUploadBusy)),
				Map.entry("image_upload_failed", Objects.requireNonNull(imageUploadFailed)),
				Map.entry("private_messaging_unavailable", Objects.requireNonNull(privateMessagingUnavailable)),
				Map.entry("private_message_send_failed", Objects.requireNonNull(privateMessageSendFailed)),
				Map.entry("private_message_sent", Objects.requireNonNull(privateMessageSent)),
				Map.entry("private_message_invalid_target", Objects.requireNonNull(privateMessageInvalidTarget)),
				Map.entry("private_message_sender_unavailable", Objects.requireNonNull(privateMessageSenderUnavailable)),
				Map.entry("private_message_recipient_unavailable",
						Objects.requireNonNull(privateMessageRecipientUnavailable)),
				Map.entry("private_message_recipient_ambiguous",
						Objects.requireNonNull(privateMessageRecipientAmbiguous)))));
	}

	private LanguageConfig(ConfigCategory category) {
		this.category = category;
	}

	public static LanguageConfig from(ConfigCategory category) {
		return new LanguageConfig(category);
	}

	public static LanguageConfig defaults() {
		return DEFAULTS;
	}

	public static Map<String, String> defaultMessages() {
		return DEFAULT_MESSAGES;
	}

	public String message(String key, String fallback) {
		return category.string(key, DEFAULT_MESSAGES.getOrDefault(key, fallback));
	}

	public String whitelistLoginDenied() {
		return message("whitelist_login_denied", "You are not on this server's whitelist.");
	}

	public String whitelistAccessRevoked() {
		return message("whitelist_access_revoked", "Your whitelist access was revoked.");
	}

	public String messageSendFailedTemplate() {
		return message("message_send_failed", "Your message could not be sent to other servers: {reason}");
	}

	public String imageShareFailedTemplate() {
		return message("image_share_failed", "Your image could not be shared: {reason}");
	}

	public String baselineBusy() {
		return message("baseline_busy", "The server is busy.");
	}

	public String baselineNotReady() {
		return message("baseline_not_ready", "The server is not ready.");
	}

	public String baselineNotConnected() {
		return message("baseline_not_connected", "The server is not connected.");
	}

	public String imageUploadQueueFull() {
		return message("image_upload_queue_full", "Image upload queue is full; try again shortly.");
	}

	public String imageUploadBusy() {
		return message("image_upload_busy", "The server is busy; try again shortly.");
	}

	public String imageUploadFailed() {
		return message("image_upload_failed", "Unexpected image upload failure.");
	}

	public String privateMessagingUnavailable() {
		return message("private_messaging_unavailable", "Private messaging is unavailable.");
	}

	public String privateMessageSendFailed() {
		return message("private_message_send_failed", "Could not send private message.");
	}

	public String privateMessageSent() {
		return message("private_message_sent", "Message sent.");
	}

	public String privateMessageInvalidTarget() {
		return message("private_message_invalid_target", "Enter one valid player name, optionally followed by @server.");
	}

	public String privateMessageSenderUnavailable() {
		return message("private_message_sender_unavailable", "Your player identity is not currently online on this server.");
	}

	public String privateMessageRecipientUnavailable() {
		return message("private_message_recipient_unavailable", "That player is not online on a connected server.");
	}

	public String privateMessageRecipientAmbiguous() {
		return message("private_message_recipient_ambiguous",
				"That name matches multiple online players; use player@server.");
	}

	public String messageSendFailed(String reason) {
		return messageSendFailedTemplate().replace("{reason}", reason == null ? "" : reason);
	}

	public String imageShareFailed(String reason) {
		return imageShareFailedTemplate().replace("{reason}", reason == null ? "" : reason);
	}

	private static Map<String, String> createDefaultMessages() {
		Map<String, String> messages = new LinkedHashMap<>();
		messages.put("whitelist_login_denied", "You are not on this server's whitelist.");
		messages.put("whitelist_access_revoked", "Your whitelist access was revoked.");
		messages.put("message_send_failed", "Your message could not be sent to other servers: {reason}");
		messages.put("image_share_failed", "Your image could not be shared: {reason}");
		messages.put("baseline_busy", "The server is busy.");
		messages.put("baseline_not_ready", "The server is not ready.");
		messages.put("baseline_not_connected", "The server is not connected.");
		messages.put("image_upload_queue_full", "Image upload queue is full; try again shortly.");
		messages.put("image_upload_busy", "The server is busy; try again shortly.");
		messages.put("image_upload_failed", "Unexpected image upload failure.");
		messages.put("private_messaging_unavailable", "Private messaging is unavailable.");
		messages.put("private_message_send_failed", "Could not send private message.");
		messages.put("private_message_sent", "Message sent.");
		messages.put("private_message_invalid_target", "Enter one valid player name, optionally followed by @server.");
		messages.put("private_message_sender_unavailable",
				"Your player identity is not currently online on this server.");
		messages.put("private_message_recipient_unavailable", "That player is not online on a connected server.");
		messages.put("private_message_recipient_ambiguous",
				"That name matches multiple online players; use player@server.");
		return Collections.unmodifiableMap(messages);
	}
}