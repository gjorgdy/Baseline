package eu.hexasis.baseline.client.config;

import java.util.Objects;

/** Configurable Baseline text shown by a Minecraft server. */
public record LanguageConfig(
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
	private static final LanguageConfig DEFAULTS = new LanguageConfig(
			"You are not on this server's Baseline whitelist.",
			"Your Baseline whitelist access was revoked.",
			"Your message could not be sent to other servers: {reason}",
			"Your image could not be shared: {reason}",
			"Baseline is busy.",
			"Baseline is not ready.",
			"Baseline is not connected.",
			"Image upload queue is full; try again shortly.",
			"Baseline is busy; try again shortly.",
			"Unexpected image upload failure.",
			"Baseline private messaging is unavailable.",
			"Could not send private message to Baseline.",
			"Message sent.",
			"Enter one valid player name, optionally followed by @server.",
			"Your player identity is not currently online on this server.",
			"That player is not online on a connected server.",
			"That name matches multiple online players; use player@server.");

	public LanguageConfig {
		Objects.requireNonNull(whitelistLoginDenied);
		Objects.requireNonNull(whitelistAccessRevoked);
		Objects.requireNonNull(messageSendFailedTemplate);
		Objects.requireNonNull(imageShareFailedTemplate);
		Objects.requireNonNull(baselineBusy);
		Objects.requireNonNull(baselineNotReady);
		Objects.requireNonNull(baselineNotConnected);
		Objects.requireNonNull(imageUploadQueueFull);
		Objects.requireNonNull(imageUploadBusy);
		Objects.requireNonNull(imageUploadFailed);
		Objects.requireNonNull(privateMessagingUnavailable);
		Objects.requireNonNull(privateMessageSendFailed);
		Objects.requireNonNull(privateMessageSent);
		Objects.requireNonNull(privateMessageInvalidTarget);
		Objects.requireNonNull(privateMessageSenderUnavailable);
		Objects.requireNonNull(privateMessageRecipientUnavailable);
		Objects.requireNonNull(privateMessageRecipientAmbiguous);
	}

	public static LanguageConfig defaults() {
		return DEFAULTS;
	}

	public String messageSendFailed(String reason) {
		return messageSendFailedTemplate.replace("{reason}", reason == null ? "" : reason);
	}

	public String imageShareFailed(String reason) {
		return imageShareFailedTemplate.replace("{reason}", reason == null ? "" : reason);
	}
}