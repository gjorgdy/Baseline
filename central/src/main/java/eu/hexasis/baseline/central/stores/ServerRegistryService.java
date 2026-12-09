package eu.hexasis.baseline.central.stores;

import eu.hexasis.baseline.discord.BaselineChannelReference;
import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

final class ServerRegistryService {
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();

	private final AccountStore store;
	private final String generalChannelId;

	ServerRegistryService(AccountStore store, String generalChannelId) {
		this.store = store;
		this.generalChannelId = generalChannelId;
		new BaselineChannelReference(null, generalChannelId);
	}

	String registerServer(String serverId, String displayName, String profilePictureUrl) throws SQLException {
		validateServer(serverId, displayName);
		if (profilePictureUrl != null) {
			BaselineProtocol.validateImageUrl(profilePictureUrl, "server profile picture");
		}
		if (store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is already registered: " + serverId);
		}
		String token = generateServerToken();
		try {
			store.registerServer(serverId, displayName, profilePictureUrl, hashToken(token), generalChannelId,
					ChannelRegistryService.defaultDisplayName(displayName, generalChannelId));
		} catch (SQLException e) {
			if (AccountService.isConstraintViolation(e)) {
				throw new IllegalArgumentException("Server is already registered: " + serverId, e);
			}
			throw e;
		}
		return token;
	}

	void deleteServer(String serverId) throws SQLException {
		AccountService.validateServerId(serverId);
		if (!store.deleteServer(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
	}

	String serverProfilePictureUrl(String serverId) throws SQLException {
		AccountService.validateServerId(serverId);
		if (!store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		return store.serverProfilePictureUrl(serverId);
	}

	String serverDisplayName(String serverId) throws SQLException {
		AccountService.validateServerId(serverId);
		String displayName = store.serverDisplayName(serverId);
		if (displayName == null) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		return displayName;
	}

	Map<String, String> serverDisplayNames() throws SQLException {
		return store.serverDisplayNames();
	}

	void updateServerDisplayName(String serverId, String displayName) throws SQLException {
		validateServer(serverId, displayName);
		if (!store.setServerDisplayName(serverId, displayName)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
	}

	void updateServerProfilePictureUrl(String serverId, String profilePictureUrl) throws SQLException {
		AccountService.validateServerId(serverId);
		if (profilePictureUrl != null) {
			BaselineProtocol.validateImageUrl(profilePictureUrl, "server profile picture");
		}
		if (!store.setServerProfilePictureUrl(serverId, profilePictureUrl)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
	}

	Map<String, String> discordStatusChannels() throws SQLException {
		return store.discordStatusChannels();
	}

	void setDiscordStatusChannel(String serverId, String channelId) throws SQLException {
		AccountService.validateServerId(serverId);
		if (!store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		if (channelId == null || !channelId.matches("[0-9]{1,24}")) {
			throw new IllegalArgumentException("Discord status channel ID must be numeric");
		}
		store.setDiscordStatusChannel(serverId, channelId);
	}

	void removeDiscordStatusChannel(String serverId) throws SQLException {
		AccountService.validateServerId(serverId);
		store.removeDiscordStatusChannel(serverId);
	}

	void registerConnectedServer(String serverId, String displayName, String profilePictureUrl) throws SQLException {
		validateServer(serverId, displayName);
		if (profilePictureUrl != null) {
			BaselineProtocol.validateImageUrl(profilePictureUrl, "server profile picture");
		}
		if (!store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		store.setServerProfilePictureUrl(serverId, profilePictureUrl);
	}

	String createServerToken(String serverId) throws SQLException {
		AccountService.validateServerId(serverId);
		if (!store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		String token = generateServerToken();
		store.setServerAuthTokenHash(serverId, hashToken(token));
		return token;
	}

	boolean authenticateServer(String serverId, String token) throws SQLException {
		AccountService.validateServerId(serverId);
		if (token == null || token.isBlank() || token.length() > 256) {
			return false;
		}
		String storedHash = store.serverAuthTokenHash(serverId);
		return storedHash != null && MessageDigest.isEqual(
				storedHash.getBytes(StandardCharsets.US_ASCII),
				hashToken(token).getBytes(StandardCharsets.US_ASCII));
	}

	boolean isRegisteredServer(String serverId) throws SQLException {
		AccountService.validateServerId(serverId);
		return store.serverExists(serverId);
	}

	private static void validateServer(String serverId, String displayName) {
		AccountService.validateServerId(serverId);
		AccountService.validateDisplayName(displayName, "Server", 128);
	}

	private static String generateServerToken() {
		byte[] tokenBytes = new byte[32];
		SECURE_RANDOM.nextBytes(tokenBytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
	}

	private static String hashToken(String token) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(token.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is not available", e);
		}
	}
}