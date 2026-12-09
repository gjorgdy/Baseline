package eu.hexasis.baseline.central.stores;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.RoleDefinition;
import eu.hexasis.baseline.central.objects.RoleDetails;
import eu.hexasis.baseline.discord.AccountStore.ChannelMapping;
import eu.hexasis.baseline.discord.AccountStore.LinkResult;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;
import eu.hexasis.baseline.stats.BaselineStatistics;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.function.Consumer;

/**
 * Validates account operations and coordinates access to the account database.
 */
public final class AccountService implements AutoCloseable {
	private static final Pattern NICKNAME_PATTERN =
			Pattern.compile("[A-Za-z0-9_](?:[A-Za-z0-9_ ]{0,30}[A-Za-z0-9_])?");
	private static final Pattern ROLE_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
	private static final Pattern COLOR_PATTERN = Pattern.compile("#[0-9a-fA-F]{6}");
	private static final SecureRandom SECURE_RANDOM = new SecureRandom();

	private final AccountStore store;
	private Consumer<UUID> accountChangeListener = ignored -> { };

	/**
	 * Opens the account database, creating its parent directory and schema if necessary.
	 *
	 * @param databasePath SQLite database path
	 * @throws IllegalArgumentException if the path is null
	 * @throws SQLException if the database cannot be opened or initialized
	 */
	public AccountService(Path databasePath) throws SQLException {
		if (databasePath == null) {
			throw new IllegalArgumentException("Database path must not be null");
		}
		store = new AccountStore(databasePath);
	}

	/**
	 * Creates a new account with an optional nickname.
	 *
	 * @param nickname optional nickname satisfying the account nickname rules
	 * @return the new account UUID
	 * @throws IllegalArgumentException if the nickname is invalid
	 * @throws SQLException if the account cannot be stored
	 */
	public synchronized UUID create(String nickname) throws SQLException {
		if (nickname != null) {
			validateNickname(nickname);
		}
		return store.create(nickname);
	}

	/**
	 * Finds an account by UUID.
	 *
	 * @param userId account UUID
	 * @return the account, or {@code null} if it does not exist
	 * @throws IllegalArgumentException if the UUID is null
	 * @throws SQLException if the account cannot be read
	 */
	public synchronized Account find(UUID userId) throws SQLException {
		requireUserId(userId);
		return store.find(userId);
	}

	/**
	 * Finds an account by one of its linked identities.
	 *
	 * @param platform {@code minecraft} or {@code discord}, case-insensitive
	 * @param externalId linked identity identifier
	 * @return the account, or {@code null} if the identity is not linked
	 * @throws IllegalArgumentException if the platform or identity is invalid
	 * @throws SQLException if the account cannot be read
	 */
	public synchronized Account find(String platform, String externalId) throws SQLException {
		String normalizedPlatform = normalizePlatform(platform);
		String normalizedExternalId = normalizeExternalId(normalizedPlatform, externalId);
		return store.find(normalizedPlatform, normalizedExternalId);
	}

	/**
	 * Finds an account by a linked Minecraft identity UUID.
	 *
	 * @param platform identity provider, normally {@code minecraft}
	 * @param externalId linked Minecraft UUID
	 * @return the account, or {@code null} if the identity is not linked
	 * @throws IllegalArgumentException if the platform or identity is invalid
	 * @throws SQLException if the account cannot be read
	 */
	public synchronized Account find(String platform, UUID externalId) throws SQLException {
		requireUserId(externalId);
		return find(platform, externalId.toString());
	}

	/**
	 * Lists accounts in their creation order.
	 *
	 * @return an immutable list of accounts
	 * @throws SQLException if the accounts cannot be read
	 */
	public synchronized List<Account> list() throws SQLException {
		return store.list();
	}

	/**
	 * Merges two accounts, retaining the account created first.
	 *
	 * @param firstId first account UUID
	 * @param secondId second account UUID
	 * @return UUID of the surviving, oldest account
	 * @throws IllegalArgumentException if either account does not exist or an ID is null
	 * @throws SQLException if the merge cannot be committed
	 */
	public synchronized UUID merge(UUID firstId, UUID secondId) throws SQLException {
		requireUser(firstId);
		requireUser(secondId);
		UUID survivor = store.merge(firstId, secondId);
		accountChanged(survivor);
		return survivor;
	}

	/**
	 * Links a Minecraft or Discord identity to an account.
	 *
	 * @param userId account UUID
	 * @param platform {@code minecraft} or {@code discord}, case-insensitive
	 * @param externalId platform-specific UUID or numeric account ID
	 * @throws IllegalArgumentException if the account or identity is invalid, or the identity is already linked
	 * @throws SQLException if the link cannot be stored
	 */
	public synchronized void link(UUID userId, String platform, String externalId) throws SQLException {
		requireUser(userId);
		String normalizedPlatform = normalizePlatform(platform);
		String normalizedExternalId = normalizeExternalId(normalizedPlatform, externalId);
		if (store.linkExists(normalizedPlatform, normalizedExternalId)) {
			throw new IllegalArgumentException("That " + normalizedPlatform + " identity is already linked");
		}
		try {
			store.link(userId, normalizedPlatform, normalizedExternalId);
			accountChanged(userId);
		} catch (SQLException e) {
			if (isConstraintViolation(e)) {
				throw new IllegalArgumentException("That identity is already linked or the account no longer exists", e);
			}
			throw e;
		}
	}

	/**
	 * Removes an identity link from an account.
	 *
	 * @param userId account UUID
	 * @param platform {@code minecraft} or {@code discord}, case-insensitive
	 * @param externalId platform-specific UUID or numeric account ID
	 * @throws IllegalArgumentException if the account does not exist or the identity is not linked
	 * @throws SQLException if the link cannot be removed
	 */
	public synchronized void unlink(UUID userId, String platform, String externalId) throws SQLException {
		requireUser(userId);
		String normalizedPlatform = normalizePlatform(platform);
		String normalizedExternalId = normalizeExternalId(normalizedPlatform, externalId);
		if (!store.unlink(userId, normalizedPlatform, normalizedExternalId)) {
			throw new IllegalArgumentException("That identity is not linked to this user");
		}
		accountChanged(userId);
	}

	/** Deletes the account linked to a Discord identity, including its other links and roles. */
	public synchronized boolean deleteDiscordAccount(String discordId) throws SQLException {
		String normalizedDiscordId = normalizeExternalId("discord", discordId);
		Account account = store.find("discord", normalizedDiscordId);
		if (account == null || !store.delete(account.id())) {
			return false;
		}
		accountChanged(account.id());
		return true;
	}

	/** Links a Discord identity and Minecraft UUID to one account, creating it if needed. */
	public synchronized UUID linkDiscordToMinecraft(String discordId, UUID minecraftId) throws SQLException {
		return linkDiscordToMinecraftWithResult(discordId, minecraftId).accountId();
	}

	/** Links a Discord identity and Minecraft UUID, reporting an existing Minecraft link that was replaced. */
	public synchronized LinkResult linkDiscordToMinecraftWithResult(String discordId, UUID minecraftId)
			throws SQLException {
		String normalizedDiscordId = normalizeExternalId("discord", discordId);
		requireUserId(minecraftId);
		LinkResult result = store.linkDiscordToMinecraft(normalizedDiscordId, minecraftId.toString());
		if (result.replacedAccountId() != null) {
			accountChanged(result.replacedAccountId());
		}
		accountChanged(result.accountId());
		return result;
	}

	/** Installs a callback used by integrations to synchronize account changes. */
	public synchronized void setAccountChangeListener(Consumer<UUID> listener) {
		accountChangeListener = listener == null ? ignored -> { } : listener;
	}

	/**
	 * Sets an account nickname.
	 *
	 * @param userId account UUID
	 * @param nickname nickname satisfying the account nickname rules
	 * @throws IllegalArgumentException if the account does not exist or the nickname is invalid
	 * @throws SQLException if the nickname cannot be stored
	 */
	public synchronized void setNickname(UUID userId, String nickname) throws SQLException {
		requireUser(userId);
		validateNickname(nickname);
		if (!store.setNickname(userId, nickname)) {
			throw new IllegalArgumentException("Account does not exist: " + userId);
		}
		accountChanged(userId);
	}

	/**
	 * Removes an account nickname.
	 *
	 * @param userId account UUID
	 * @throws IllegalArgumentException if the account does not exist
	 * @throws SQLException if the nickname cannot be removed
	 */
	public synchronized void clearNickname(UUID userId) throws SQLException {
		requireUser(userId);
		store.clearNickname(userId);
		accountChanged(userId);
	}

	/** Stores the current Discord display name as the nickname for a linked account. */
	public synchronized boolean updateDiscordNickname(String discordId, String nickname) throws SQLException {
		if (nickname == null || nickname.isBlank() || nickname.length() > 128) {
			throw new IllegalArgumentException("Discord display name must be 1-128 non-blank characters");
		}
		Account account = find("discord", discordId);
		if (account == null) {
			return false;
		}
		if (Objects.equals(account.nickname(), nickname)) {
			return true;
		}
		store.setNickname(account.id(), nickname);
		accountChanged(account.id());
		return true;
	}

	/**
	 * Registers a server and issues the credential it must present when connecting to the relay.
	 *
	 * @param serverId lowercase kebab-case server identifier
	 * @param displayName non-blank server display name of at most 128 characters
	 * @return the one-time server authentication token
	 * @throws IllegalArgumentException if either value is invalid or the ID is already registered
	 * @throws SQLException if the server cannot be stored
	 */
	public synchronized String registerServer(String serverId, String displayName) throws SQLException {
		return registerServer(serverId, displayName, null);
	}

	/**
	 * Registers a server and its optional Discord webhook profile picture URL, then issues its connection token.
	 *
	 * @param serverId lowercase kebab-case server identifier
	 * @param displayName non-blank server display name of at most 128 characters
	 * @param profilePictureUrl optional HTTP(S) image URL
	 * @return the one-time server authentication token
	 * @throws IllegalArgumentException if any value is invalid or the ID is already registered
	 * @throws SQLException if the server cannot be stored
	 */
	public synchronized String registerServer(
			String serverId, String displayName, String profilePictureUrl) throws SQLException {
		validateServer(serverId, displayName);
		if (profilePictureUrl != null) {
			BaselineProtocol.validateImageUrl(profilePictureUrl, "server profile picture");
		}
		if (store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is already registered: " + serverId);
		}
		String token = generateServerToken();
		try {
			store.registerServer(serverId, displayName, profilePictureUrl, hashToken(token));
		} catch (SQLException e) {
			if (isConstraintViolation(e)) {
				throw new IllegalArgumentException("Server is already registered: " + serverId, e);
			}
			throw e;
		}
		return token;
	}

	/** Returns the optional profile picture URL for a registered server. */
	public synchronized String serverProfilePictureUrl(String serverId) throws SQLException {
		validateServerId(serverId);
		if (!store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		return store.serverProfilePictureUrl(serverId);
	}

	/** Returns the display name for a registered server. */
	public synchronized String serverDisplayName(String serverId) throws SQLException {
		validateServerId(serverId);
		String displayName = store.serverDisplayName(serverId);
		if (displayName == null) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		return displayName;
	}

	/** Returns all registered server IDs and display names. */
	public synchronized Map<String, String> serverDisplayNames() throws SQLException {
		return store.serverDisplayNames();
	}

	/** Updates the display name for an existing registered server. */
	public synchronized void updateServerDisplayName(String serverId, String displayName) throws SQLException {
		validateServer(serverId, displayName);
		if (!store.setServerDisplayName(serverId, displayName)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
	}

	/** Updates the optional profile picture URL for an existing registered server. */
	public synchronized void updateServerProfilePictureUrl(String serverId, String profilePictureUrl)
			throws SQLException {
		validateServerId(serverId);
		if (profilePictureUrl != null) {
			BaselineProtocol.validateImageUrl(profilePictureUrl, "server profile picture");
		}
		if (!store.setServerProfilePictureUrl(serverId, profilePictureUrl)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
	}

	public synchronized Map<String, String> discordStatusChannels() throws SQLException {
		return store.discordStatusChannels();
	}

	public synchronized void setDiscordStatusChannel(String serverId, String channelId) throws SQLException {
		validateServerId(serverId);
		if (!store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		if (channelId == null || !channelId.matches("[0-9]{1,24}")) {
			throw new IllegalArgumentException("Discord status channel ID must be numeric");
		}
		store.setDiscordStatusChannel(serverId, channelId);
	}

	public synchronized void removeDiscordStatusChannel(String serverId) throws SQLException {
		validateServerId(serverId);
		store.removeDiscordStatusChannel(serverId);
	}

	/**
	 * Updates the optional profile picture URL received from an already authenticated, registered server.
	 */
	public synchronized void registerConnectedServer(
			String serverId, String displayName, String profilePictureUrl) throws SQLException {
		validateServer(serverId, displayName);
		if (profilePictureUrl != null) {
			BaselineProtocol.validateImageUrl(profilePictureUrl, "server profile picture");
		}
		if (!store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		store.setServerProfilePictureUrl(serverId, profilePictureUrl);
	}

	/** Creates or rotates the credential used by a registered Minecraft server. */
	public synchronized String createServerToken(String serverId) throws SQLException {
		validateServerId(serverId);
		if (!store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		String token = generateServerToken();
		store.setServerAuthTokenHash(serverId, hashToken(token));
		return token;
	}

	private String generateServerToken() {
		byte[] tokenBytes = new byte[32];
		SECURE_RANDOM.nextBytes(tokenBytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);
	}

	/** Checks a configured Minecraft-server credential without exposing its stored hash. */
	public synchronized boolean authenticateServer(String serverId, String token) throws SQLException {
		validateServerId(serverId);
		if (token == null || token.isBlank() || token.length() > 256) {
			return false;
		}
		String storedHash = store.serverAuthTokenHash(serverId);
		return storedHash != null && MessageDigest.isEqual(
				storedHash.getBytes(StandardCharsets.US_ASCII),
				hashToken(token).getBytes(StandardCharsets.US_ASCII));
	}

	/**
	 * Defines a role for a registered server, or a global role when {@code serverId} is null.
	 *
	 * @param serverId lowercase kebab-case registered server identifier, or null for global scope
	 * @param roleId lowercase kebab-case role identifier
	 * @param displayName non-blank role display name of at most 100 characters
	 * @param color optional six-digit hexadecimal color, such as {@code #55AAFF}
	 * @throws IllegalArgumentException if a value is invalid, the server is unregistered, or the role exists
	 * @throws SQLException if the role cannot be stored
	 */
	public synchronized void registerRole(String serverId, String roleId, String displayName, String color)
			throws SQLException {
		registerRole(serverId, roleId, displayName, color, 0);
	}

	/** Lists all defined Baseline roles, including roles that are not assigned to any account. */
	public synchronized List<RoleDefinition> roleDefinitions() throws SQLException {
		return store.roleDefinitions();
	}

	/** Returns each child role and its single inherited parent role. */
	public synchronized Map<RoleDefinition, RoleDefinition> roleParents() throws SQLException {
		return store.roleParents();
	}

	/** Lists all role definitions with their editable display metadata. */
	public synchronized List<RoleDetails> roleDetails() throws SQLException {
		return store.roleDetails();
	}

	/**
	 * Defines a role for a registered server, or a global role when {@code serverId} is null.
	 *
	 * @param serverId lowercase kebab-case registered server identifier, or null for global scope
	 * @param roleId lowercase kebab-case role identifier
	 * @param displayName non-blank role display name of at most 100 characters
	 * @param color optional six-digit hexadecimal color, such as {@code #55AAFF}
	 * @param priority higher values take precedence over lower values
	 * @throws IllegalArgumentException if a value is invalid, the server is unregistered, or the role exists
	 * @throws SQLException if the role cannot be stored
	 */
	public synchronized void registerRole(
			String serverId, String roleId, String displayName, String color, int priority) throws SQLException {
		validateRoleScope(serverId);
		validateRoleId(roleId);
		validateDisplayName(displayName, "Role", 100);
		if (color != null && !COLOR_PATTERN.matcher(color).matches()) {
			throw new IllegalArgumentException("Role color must use #RRGGBB format");
		}
		if (serverId != null && !store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		if (store.roleExists(serverId, roleId)) {
			throw new IllegalArgumentException("Role is already registered: " + roleScopeName(serverId, roleId));
		}
		try {
			store.registerRole(serverId, roleId, displayName, color, priority);
		} catch (SQLException e) {
			if (isConstraintViolation(e)) {
				throw new IllegalArgumentException(
						"Server is not registered or role is already defined: " + roleScopeName(serverId, roleId), e);
			}
			throw e;
		}
	}

	/** Creates a missing role definition in the requested scope and leaves existing definitions unchanged. */
	public synchronized boolean ensureRole(String serverId, String roleId, String displayName, String color)
			throws SQLException {
		validateRoleReference(serverId, roleId);
		if (serverId != null && !store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		if (store.roleExists(serverId, roleId)) {
			return false;
		}
		registerRole(serverId, roleId, displayName, color);
		return true;
	}

	/** Updates a mapped role's display name and color from its Discord role. */
	public synchronized boolean synchronizeRoleDefinition(
			String serverId, String roleId, String displayName, String color) throws SQLException {
		validateRoleReference(serverId, roleId);
		validateDisplayName(displayName, "Role", 100);
		if (color != null && !COLOR_PATTERN.matcher(color).matches()) {
			throw new IllegalArgumentException("Role color must use #RRGGBB format");
		}
		if (serverId != null && !store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		if (!store.roleExists(serverId, roleId)) {
			throw new IllegalArgumentException("Role is not registered: " + roleScopeName(serverId, roleId));
		}
		if (!store.synchronizeRoleDefinition(serverId, roleId, displayName, color)) {
			return false;
		}
		for (Account account : store.list()) {
			accountChanged(account.id());
		}
		return true;
	}

	/** Updates all editable metadata for an existing role definition. */
	public synchronized boolean updateRoleDefinition(
			String serverId, String roleId, String displayName, String color, int priority) throws SQLException {
		validateRoleReference(serverId, roleId);
		validateDisplayName(displayName, "Role", 100);
		if (color != null && !COLOR_PATTERN.matcher(color).matches()) {
			throw new IllegalArgumentException("Role color must use #RRGGBB format");
		}
		if (serverId != null && !store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		if (!store.roleExists(serverId, roleId)) {
			throw new IllegalArgumentException("Role is not registered: " + roleScopeName(serverId, roleId));
		}
		if (!store.updateRoleDefinition(serverId, roleId, displayName, color, priority)) {
			return false;
		}
		for (Account account : store.list()) {
			accountChanged(account.id());
		}
		return true;
	}

	/**
	 * Assigns a defined role to an account.
	 *
	 * @param userId account UUID
	 * @param serverId lowercase kebab-case server identifier, or null for a global role
	 * @param roleId lowercase kebab-case role identifier
	 * @throws IllegalArgumentException if the account, server, or role is missing or the role is already assigned
	 * @throws SQLException if the assignment cannot be stored
	 */
	public synchronized void grantRole(UUID userId, String serverId, String roleId) throws SQLException {
		if (!grantRoleIfAbsent(userId, serverId, roleId)) {
			throw new IllegalArgumentException("Role is already assigned to this user");
		}
	}

	/** Assigns a role unless the account already has it. */
	public synchronized boolean grantRoleIfAbsent(UUID userId, String serverId, String roleId) throws SQLException {
		requireUser(userId);
		validateRoleReference(serverId, roleId);
		requireDefinedRole(serverId, roleId);
		if (store.hasRole(userId, serverId, roleId)) {
			return false;
		}
		try {
			store.grantRole(userId, serverId, roleId);
			accountChanged(userId);
			return true;
		} catch (SQLException e) {
			if (isConstraintViolation(e)) {
				if (store.hasRole(userId, serverId, roleId)) {
					return false;
				}
				throw new IllegalArgumentException("Account, role, or assignment changed while granting the role", e);
			}
			throw e;
		}
	}

	/**
	 * Revokes a role from an account.
	 *
	 * @param userId account UUID
	 * @param serverId lowercase kebab-case server identifier, or null for a global role
	 * @param roleId lowercase kebab-case role identifier
	 * @throws IllegalArgumentException if the account does not exist or the role is not assigned
	 * @throws SQLException if the assignment cannot be removed
	 */
	public synchronized void revokeRole(UUID userId, String serverId, String roleId) throws SQLException {
		if (!revokeRoleIfPresent(userId, serverId, roleId)) {
			throw new IllegalArgumentException("That role is not assigned to this user");
		}
	}

	/** Revokes a role and all descendant roles unless the account lacks the role. */
	public synchronized boolean revokeRoleIfPresent(UUID userId, String serverId, String roleId) throws SQLException {
		requireUser(userId);
		validateRoleReference(serverId, roleId);
		if (!store.revokeRole(userId, serverId, roleId)) {
			return false;
		}
		accountChanged(userId);
		return true;
	}

	/** Sets the single parent role inherited by a child role. */
	public synchronized boolean setRoleParent(
			String childServerId, String childRoleId, String parentServerId, String parentRoleId)
			throws SQLException {
		validateRoleReference(childServerId, childRoleId);
		validateRoleReference(parentServerId, parentRoleId);
		requireDefinedRole(childServerId, childRoleId);
		requireDefinedRole(parentServerId, parentRoleId);
		if (parentServerId != null && !Objects.equals(childServerId, parentServerId)) {
			throw new IllegalArgumentException("A server-scoped parent role must share the child's server scope");
		}
		boolean changed = store.setRoleParent(childServerId, childRoleId, parentServerId, parentRoleId);
		if (changed) {
			for (Account account : store.list()) {
				accountChanged(account.id());
			}
		}
		return changed;
	}

	/** Removes a child's parent role relation. */
	public synchronized boolean removeRoleParent(String childServerId, String childRoleId) throws SQLException {
		validateRoleReference(childServerId, childRoleId);
		requireDefinedRole(childServerId, childRoleId);
		boolean removed = store.removeRoleParent(childServerId, childRoleId);
		if (removed) {
			for (Account account : store.list()) {
				accountChanged(account.id());
			}
		}
		return removed;
	}

	/** Maps a Baseline channel identifier to a Discord text channel snowflake. */
	public synchronized boolean linkDiscordChannel(
			String baselineChannel, String discordChannelId, String webhookId, String webhookToken)
			throws SQLException {
		if (baselineChannel == null || baselineChannel.isBlank() || baselineChannel.length() > 257) {
			throw new IllegalArgumentException("Baseline channel must be a non-blank channel identifier");
		}
		validateDiscordSnowflake(discordChannelId, "Discord channel ID");
		validateDiscordSnowflake(webhookId, "Discord webhook ID");
		if (webhookToken == null || webhookToken.isBlank()) {
			throw new IllegalArgumentException("Discord webhook token must not be blank");
		}
		return store.linkDiscordChannel(baselineChannel, discordChannelId, webhookId, webhookToken);
	}

	/** Maps a defined Baseline role to a Discord role snowflake. */
	public synchronized boolean linkDiscordRole(String serverId, String roleId, String discordRoleId)
			throws SQLException {
		validateRoleReference(serverId, roleId);
		validateDiscordSnowflake(discordRoleId, "Discord role ID");
		requireDefinedRole(serverId, roleId);
		boolean replaced = store.linkDiscordRole(serverId, roleId, discordRoleId);
		return replaced;
	}

	/** Removes a Discord mapping for a defined Baseline role. */
	public synchronized boolean unlinkDiscordRole(String serverId, String roleId) throws SQLException {
		validateRoleReference(serverId, roleId);
		requireDefinedRole(serverId, roleId);
		return store.unlinkDiscordRole(serverId, roleId);
	}

	/** Removes a Discord mapping for a Baseline channel identifier. */
	public synchronized boolean unlinkDiscordChannel(String baselineChannel) throws SQLException {
		if (baselineChannel == null || baselineChannel.isBlank() || baselineChannel.length() > 257) {
			throw new IllegalArgumentException("Baseline channel must be a non-blank channel identifier");
		}
		return store.unlinkDiscordChannel(baselineChannel);
	}

	public synchronized Map<String, ChannelMapping> discordChannelMappings() throws SQLException {
		return store.discordChannelMappings();
	}

	public synchronized Map<String, String> discordRoleMappings() throws SQLException {
		return store.discordRoleMappings();
	}

	/** Returns current counts of Discord-linked accounts, channels, roles, and parent-role relationships. */
	public synchronized BaselineStatistics statistics() throws SQLException {
		return store.statistics();
	}

	public synchronized boolean isRegisteredServer(String serverId) throws SQLException {
		validateServerId(serverId);
		return store.serverExists(serverId);
	}

	/**
	 * Resolves a Minecraft identity to its account nickname, using the supplied fallback when absent.
	 *
	 * @param playerId Minecraft player UUID
	 * @param fallback name to return when there is no linked account nickname
	 * @return account nickname or {@code fallback}
	 * @throws IllegalArgumentException if the UUID or fallback is null
	 * @throws SQLException if the nickname cannot be read
	 */
	public synchronized String nicknameForMinecraft(UUID playerId, String fallback) throws SQLException {
		requireUserId(playerId);
		if (fallback == null) {
			throw new IllegalArgumentException("Fallback nickname must not be null");
		}
		return store.nicknameForMinecraft(playerId, fallback);
	}

	/**
	 * Resolves any linked platform identity to its Baseline account, retaining supplied data if unlinked.
	 */
	public synchronized BaselineUser resolveChatUser(BaselineUser suppliedUser) throws SQLException {
		for (Map.Entry<String, String> link : suppliedUser.links().entrySet()) {
			if (!link.getKey().equals("minecraft") && !link.getKey().equals("discord")) {
				continue;
			}
			Account account = store.find(link.getKey(), link.getValue());
			if (account != null) {
				Map<String, String> links = new java.util.LinkedHashMap<>();
				account.links().forEach(identity -> links.put(identity.platform(), identity.externalId()));
				String nickname = account.nickname() == null ? suppliedUser.nickname() : account.nickname();
				String roleColor = highestRoleColor(account);
				return new BaselineUser(
						account.id(), nickname, links, roleColor == null ? "#FFFFFF" : roleColor);
			}
		}
		return new BaselineUser(suppliedUser.id(), suppliedUser.nickname(), suppliedUser.links(), "#FFFFFF");
	}

	/**
	 * Returns nicknames for linked Minecraft identities.
	 *
	 * @return immutable map of Minecraft UUIDs to account nicknames
	 * @throws SQLException if nicknames cannot be read
	 */
	public synchronized Map<UUID, String> minecraftNicknames() throws SQLException {
		return store.minecraftNicknames();
	}

	/**
	 * Returns the highest-priority role color for each linked Minecraft identity.
	 *
	 * @return immutable map of Minecraft UUIDs to role colors, omitting white defaults
	 * @throws SQLException if role colors cannot be read
	 */
	public synchronized Map<UUID, String> minecraftRoleColors() throws SQLException {
		return store.minecraftRoleColors();
	}

	/** Returns linked Minecraft UUIDs with the global or requested server's whitelist role. */
	public synchronized List<UUID> whitelistedMinecraftPlayers(String serverId) throws SQLException {
		validateServerId(serverId);
		if (serverId == null || !store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		return store.whitelistedMinecraftPlayers(serverId);
	}

	/**
	 * Returns the highest-priority assigned role color for a linked Minecraft identity.
	 *
	 * @param playerId Minecraft player UUID
	 * @return role color, or {@code null} if there is no colored role
	 * @throws IllegalArgumentException if the UUID is null
	 * @throws SQLException if the account cannot be read
	 */
	public synchronized String roleColorForMinecraft(UUID playerId) throws SQLException {
		requireUserId(playerId);
		Account account = store.find("minecraft", playerId.toString());
		return account == null ? null : highestRoleColor(account);
	}

	/**
	 * Closes the underlying database connection.
	 *
	 * @throws SQLException if the connection cannot be closed
	 */
	@Override
	public synchronized void close() throws SQLException {
		store.close();
	}

	/** Verifies that an account UUID is valid and refers to a stored user. */
	private void requireUser(UUID userId) throws SQLException {
		requireUserId(userId);
		if (!store.userExists(userId)) {
			throw new IllegalArgumentException("Account does not exist: " + userId);
		}
	}

	/** Rejects a missing account identifier. */
	private static void requireUserId(UUID userId) {
		if (userId == null) {
			throw new IllegalArgumentException("Account ID must not be null");
		}
	}

	/** Ensures that a role in the requested scope has a registered definition. */
	private void requireDefinedRole(String serverId, String roleId) throws SQLException {
		if (!store.roleExists(serverId, roleId)) {
			throw new IllegalArgumentException("Role is not registered: " + roleScopeName(serverId, roleId));
		}
	}

	private static String highestRoleColor(Account account) {
		int highestPriority = Integer.MIN_VALUE;
		String color = null;
		for (var role : account.roles()) {
			if (role.priority() > highestPriority) {
				highestPriority = role.priority();
				color = role.color();
			}
		}
		return color;
	}

	/** Validates the scope and role components of a role reference. */
	private static void validateRoleReference(String serverId, String roleId) {
		validateRoleScope(serverId);
		validateRoleId(roleId);
	}

	private static void validateRoleScope(String serverId) {
		if (serverId != null) {
			validateServerId(serverId);
		}
	}

	private static String roleScopeName(String serverId, String roleId) {
		return (serverId == null ? "global" : serverId) + "/" + roleId;
	}

	private static String hashToken(String token) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(token.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is not available", e);
		}
	}

	/** Validates a server identifier and its display name. */
	private static void validateServer(String serverId, String displayName) {
		validateServerId(serverId);
		validateDisplayName(displayName, "Server", 128);
	}

	/** Validates a server identifier against the relay's lowercase kebab-case format. */
	private static void validateServerId(String serverId) {
		if (serverId == null || !BaselineProtocol.isValidServerId(serverId)) {
			throw new IllegalArgumentException("Server ID must be lowercase kebab case");
		}
	}

	/** Validates a role identifier using lowercase kebab-case characters. */
	private static void validateRoleId(String roleId) {
		if (roleId == null || !ROLE_ID_PATTERN.matcher(roleId).matches()) {
			throw new IllegalArgumentException("Role ID must be lowercase kebab case");
		}
	}

	/** Validates a non-blank display name and its maximum length. */
	private static void validateDisplayName(String displayName, String subject, int maxLength) {
		if (displayName == null || displayName.isBlank() || displayName.length() > maxLength) {
			throw new IllegalArgumentException(
					subject + " display name must be 1-" + maxLength + " non-blank characters");
		}
	}

	/** Validates and canonicalizes a supported identity-provider name. */
	private static String normalizePlatform(String platform) {
		if (platform == null) {
			throw new IllegalArgumentException("Platform must be minecraft or discord");
		}
		String normalized = platform.toLowerCase(Locale.ROOT);
		if (!normalized.equals("minecraft") && !normalized.equals("discord")) {
			throw new IllegalArgumentException("Platform must be minecraft or discord");
		}
		return normalized;
	}

	/** Validates and canonicalizes an external identity identifier. */
	private static String normalizeExternalId(String platform, String externalId) {
		if (externalId == null) {
			throw new IllegalArgumentException("External identity must not be null");
		}
		if (platform.equals("minecraft")) {
			UUID uuid;
			try {
				uuid = UUID.fromString(externalId);
			} catch (IllegalArgumentException e) {
				throw new IllegalArgumentException("Minecraft identity must be a UUID", e);
			}
			if (!uuid.toString().equalsIgnoreCase(externalId)) {
				throw new IllegalArgumentException("Minecraft UUID must be canonical");
			}
			return uuid.toString();
		}
		if (!externalId.matches("[0-9]{1,24}")) {
			throw new IllegalArgumentException("Discord identity must be a numeric account ID");
		}
		return externalId;
	}

	/** Validates an account nickname. */
	private static void validateNickname(String nickname) {
		if (nickname == null || !NICKNAME_PATTERN.matcher(nickname).matches()) {
			throw new IllegalArgumentException(
					"Nickname must be 1-32 characters using letters, numbers, underscores, and spaces, with no leading or trailing spaces");
		}
	}

	private void accountChanged(UUID userId) {
		accountChangeListener.accept(userId);
	}

	private static void validateDiscordSnowflake(String id, String subject) {
		if (id == null || !id.matches("[0-9]{1,24}")) {
			throw new IllegalArgumentException(subject + " must be a numeric Discord snowflake");
		}
	}

	/** Identifies SQLite constraint failures, including chained SQL exceptions. */
	private static boolean isConstraintViolation(SQLException error) {
		for (SQLException current = error; current != null; current = current.getNextException()) {
			if (current.getErrorCode() == 19) {
				return true;
			}
		}
		return false;
	}
}
