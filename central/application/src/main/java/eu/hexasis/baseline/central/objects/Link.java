package eu.hexasis.baseline.central.objects;

/**
 * An external identity linked to an account.
 *
 * @param platform identity provider
 * @param externalId provider-specific identity identifier
 * @param linkedAt link creation time in epoch milliseconds
 */
public record Link(String platform, String externalId, long linkedAt) {
}
