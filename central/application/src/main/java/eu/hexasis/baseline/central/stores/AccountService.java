package eu.hexasis.baseline.central.stores;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.objects.AdminActionAuditEntry;
import eu.hexasis.baseline.central.objects.Channel;
import eu.hexasis.baseline.central.objects.ChatRelayVolume;
import eu.hexasis.baseline.central.objects.IpGeolocation;
import eu.hexasis.baseline.central.objects.PlayerSession;
import eu.hexasis.baseline.central.objects.PlayerSessionLocation;
import eu.hexasis.baseline.central.objects.RoleDefinition;
import eu.hexasis.baseline.central.objects.RoleDetails;
import eu.hexasis.baseline.discord.AccountStore.ChannelMapping;
import eu.hexasis.baseline.discord.AccountStore.LinkResult;
import eu.hexasis.baseline.discord.BaselineChannelReference;
import eu.hexasis.baseline.protocol.BaselineIpAddress;
import eu.hexasis.baseline.protocol.BaselineMentionQuery;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestions;
import eu.hexasis.baseline.protocol.BaselineMentionTags;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginRequest;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginResult;
import eu.hexasis.baseline.protocol.BaselinePlayerProfile;
import eu.hexasis.baseline.protocol.BaselineRole;
import eu.hexasis.baseline.protocol.BaselineUser;
import eu.hexasis.baseline.stats.BaselineStatistics;

import java.sql.SQLException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
	public static final long RETENTION_PERIOD_MILLIS = Duration.ofDays(180).toMillis();
	public static final String IMAGE_SHARE_SERVER_ID_SUFFIX = "-image-share";
	private static final Pattern NICKNAME_PATTERN =
			Pattern.compile("[A-Za-z0-9_](?:[A-Za-z0-9_ ]{0,30}[A-Za-z0-9_])?");
	private static final Pattern KEBAB_CASE_ID_PATTERN = Pattern.compile("[a-z0-9]+(?:-[a-z0-9]+)*");
	private static final int MAX_UNOFFICIAL_EXTERNAL_ID_LENGTH = 256;
	private static final Pattern COLOR_PATTERN = Pattern.compile("#[0-9a-fA-F]{6}");
	private static final Pattern DISCORD_ID_PATTERN = Pattern.compile("[0-9]{1,24}");

	private final AccountRepository store;
	private final ServerRegistryService servers;
	private final ChannelRegistryService channels;
	private final String globalChannelReference;
	private final List<Consumer<UUID>> accountChangeListeners = new ArrayList<>();
	private final List<Consumer<String>> roleAssignmentChangeListeners = new ArrayList<>();
	private final List<Consumer<String>> discordAccountUnlinkListeners = new ArrayList<>();
	private final List<Runnable> serverChangeListeners = new ArrayList<>();

	/** Creates account services using the default network and general-channel identifiers. */
	public AccountService(Path databasePath) throws SQLException {
		this(databasePath, "baseline", "general");
	}

	/** Creates account services using the default persistence provider and configured channel identifiers. */
	public AccountService(Path databasePath, String networkScope, String generalChannelId) throws SQLException {
		this(AccountRepositoryFactory.openDefault(databasePath), networkScope, generalChannelId);
	}

	/** Creates account services using the default network and general-channel identifiers. */
	public AccountService(AccountRepository repository) throws SQLException {
		this(repository, "baseline", "general");
	}

	/** Creates account services and initializes the configured global channel through the repository. */
	public AccountService(AccountRepository repository, String networkScope, String generalChannelId)
			throws SQLException {
		if (repository == null) {
			throw new IllegalArgumentException("Account repository must not be null");
		}
		validateServerId(networkScope);
		new BaselineChannelReference(null, generalChannelId);
		store = repository;
		channels = new ChannelRegistryService(store);
		servers = new ServerRegistryService(store, generalChannelId);
		globalChannelReference = networkScope + "/" + generalChannelId;
		try {
			channels.ensure(null, generalChannelId, null);
		} catch (SQLException | RuntimeException failure) {
			try {
				store.close();
			} catch (SQLException closeFailure) {
				failure.addSuppressed(closeFailure);
			}
			throw failure;
		}
	}

	/**
	 * Creates a new account with an optional nickname.
	 *
	 * @param nickname optional nickname satisfying the account nickname rules and not too similar to another nickname
	 * @return the new account UUID
	 * @throws IllegalArgumentException if the nickname is invalid or too similar to an existing nickname
	 * @throws SQLException if the account cannot be stored
	 */
	public synchronized UUID create(String nickname) throws SQLException {
		if (nickname != null) {
			validateNickname(nickname);
			ensureNicknameIsNotTooSimilar(nickname, null);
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
	 * @param platform a built-in platform name, case-insensitive, or a lowercase kebab-case platform identifier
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

	/** Ensures a Discord identity has a Baseline account, creating one when it is not linked yet.
	 *
	 * @param discordId Discord user ID
	 * @return the Baseline account UUID linked to the Discord identity
	 * @throws IllegalArgumentException if the Discord ID is invalid
	 * @throws SQLException if the account cannot be created or read
	 */
	public synchronized UUID ensureDiscordAccount(String discordId) throws SQLException {
		String normalizedDiscordId = normalizeExternalId("discord", discordId);
		Account existingAccount = store.find("discord", normalizedDiscordId);
		if (existingAccount != null) {
			return existingAccount.id();
		}
		UUID accountId = store.ensureDiscordAccount(normalizedDiscordId);
		accountChanged(accountId);
		return accountId;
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

	/** Finds bounded mention suggestions for Discord-linked accounts, including accounts that are offline. */
	public synchronized BaselineMentionSuggestions mentionSuggestions(BaselineMentionQuery query) throws SQLException {
		if (query == null) {
			throw new IllegalArgumentException("Mention query must not be null");
		}
		List<BaselineMentionSuggestion> suggestions = new ArrayList<>();
		for (BaselineUser mentionUser : mentionableUsers()) {
			if (!BaselineMentionTags.matchesPrefix(mentionUser, query.prefix())) {
				continue;
			}
			suggestions.add(new BaselineMentionSuggestion(
					mentionUser.id(), mentionUser.displayName(), mentionUser.roleColor()));
			if (suggestions.size() == BaselineProtocol.MAX_MENTION_SUGGESTION_COUNT) {
				break;
			}
		}
		return new BaselineMentionSuggestions(query.requestId(), suggestions);
	}

	/** Resolves role colors for complete linked-user mentions in chat text. */
	public synchronized Map<String, String> mentionColors(String text) throws SQLException {
		if (text == null) {
			throw new IllegalArgumentException("Chat text must not be null");
		}
		if (text.indexOf('@') < 0) {
			return Map.of();
		}
		Map<String, String> colors = new LinkedHashMap<>();
		for (BaselineUser mention : BaselineMentionTags.findMentions(text, mentionableUsers())) {
			colors.put(mention.displayName(), mention.roleColor());
		}
		return Map.copyOf(colors);
	}

	private List<BaselineUser> mentionableUsers() throws SQLException {
		List<BaselineUser> users = new ArrayList<>();
		for (Account account : store.list()) {
			String discordId = account.links().stream()
					.filter(identity -> identity.platform().equals("discord"))
					.map(identity -> identity.externalId())
					.filter(DISCORD_ID_PATTERN.asPredicate())
					.findFirst().orElse(null);
			if (discordId == null) {
				continue;
			}
			String displayName = account.nickname() == null || account.nickname().isBlank()
					? discordId : account.nickname();
			if (displayName.length() > BaselineProtocol.MAX_MENTION_DISPLAY_NAME_LENGTH
					|| displayName.chars().anyMatch(Character::isISOControl)) {
				continue;
			}
			String roleColor = highestRoleColor(account);
			users.add(new BaselineUser(account.id(), displayName, Map.of("discord", discordId),
					roleColor == null ? "#FFFFFF" : roleColor));
		}
		return List.copyOf(users);
	}

	/** Registers a callback for account identity or nickname changes.
	 *
	 * @param listener callback to append to the account-change notifications
	 */
	public synchronized void addAccountChangeListener(Consumer<UUID> listener) {
		accountChangeListeners.add(Objects.requireNonNull(listener));
	}

	/** Removes a callback previously registered for account identity or nickname changes.
	 *
	 * @param listener callback to remove
	 */
	public synchronized void removeAccountChangeListener(Consumer<UUID> listener) {
		accountChangeListeners.remove(listener);
	}

	/**
	 * Registers a callback invoked after a successful role-assignment change.
	 * The callback receives the role's server scope, or null for a global role.
	 *
	 * @param listener callback to notify after a role assignment changes
	 */
	public synchronized void addRoleAssignmentChangeListener(Consumer<String> listener) {
		roleAssignmentChangeListeners.add(Objects.requireNonNull(listener));
	}

	/** Removes a callback previously registered for role-assignment changes. */
	public synchronized void removeRoleAssignmentChangeListener(Consumer<String> listener) {
		roleAssignmentChangeListeners.remove(listener);
	}

	/**
	 * Deletes an account and its linked identities and role assignments.
	 *
	 * @param userId account UUID
	 * @throws IllegalArgumentException if the account does not exist or the ID is null
	 * @throws SQLException if the account cannot be deleted
	 */
	public synchronized void deleteAccount(UUID userId) throws SQLException {
		requireUser(userId);
		if (!store.delete(userId)) {
			throw new IllegalArgumentException("Account does not exist: " + userId);
		}
		accountChanged(userId);
		roleAssignmentChanged(null);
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
		roleAssignmentChanged(null);
		return survivor;
	}

	/**
	 * Links a supported game or Discord identity to an account, replacing any different identity already linked to that
	 * account on the same platform.
	 *
	 * @param userId account UUID
	 * @param platform a built-in platform name, case-insensitive, or a lowercase kebab-case platform identifier
	 * @param externalId platform-specific UUID or numeric account ID
	 * @throws IllegalArgumentException if the account or identity is invalid, or the identity is already linked to any
	 *         account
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
			if (isGamePlatform(normalizedPlatform)) {
				roleAssignmentChanged(null);
			}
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
	 * @param platform a built-in platform name, case-insensitive, or a lowercase kebab-case platform identifier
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
		if (isGamePlatform(normalizedPlatform)) {
			roleAssignmentChanged(null);
		} else if (normalizedPlatform.equals("discord")) {
			List.copyOf(discordAccountUnlinkListeners)
					.forEach(listener -> listener.accept(normalizedExternalId));
		}
	}

	/** Deletes the account linked to a Discord identity, including its other links and roles. */
	public synchronized boolean deleteDiscordAccount(String discordId) throws SQLException {
		String normalizedDiscordId = normalizeExternalId("discord", discordId);
		Account account = store.find("discord", normalizedDiscordId);
		if (account == null || !store.delete(account.id())) {
			return false;
		}
		accountChanged(account.id());
		roleAssignmentChanged(null);
		return true;
	}

	/** Links a Discord identity and Minecraft UUID to one account, creating it if needed. */
	public synchronized UUID linkDiscordToMinecraft(String discordId, UUID minecraftId) throws SQLException {
		return linkDiscordToMinecraftWithResult(discordId, minecraftId).accountId();
	}

	/** Links a Discord identity and Minecraft UUID, reporting an existing Minecraft link that was replaced. */
	public synchronized LinkResult linkDiscordToMinecraftWithResult(String discordId, UUID minecraftId)
			throws SQLException {
		return linkDiscordToPlatformWithResult(discordId, "minecraft", minecraftId);
	}

	/** Links a Discord identity and Hytale UUID to one account, creating it if needed. */
	public synchronized LinkResult linkDiscordToHytaleWithResult(String discordId, UUID hytaleId)
			throws SQLException {
		return linkDiscordToPlatformWithResult(discordId, "hytale", hytaleId);
	}

	private LinkResult linkDiscordToPlatformWithResult(String discordId, String platform, UUID playerId)
			throws SQLException {
		String normalizedDiscordId = normalizeExternalId("discord", discordId);
		String normalizedPlatform = normalizePlatform(platform);
		if (!isGamePlatform(normalizedPlatform)) {
			throw new IllegalArgumentException("A game identity platform is required");
		}
		requireUserId(playerId);
		String normalizedPlayerId = normalizeExternalId(normalizedPlatform, playerId.toString());
		LinkResult result = store.linkDiscordToPlatform(normalizedDiscordId, normalizedPlatform, normalizedPlayerId);
		if (result.replacedAccountId() != null) {
			accountChanged(result.replacedAccountId());
		}
		accountChanged(result.accountId());
		roleAssignmentChanged(null);
		return result;
	}

	/** Registers a callback invoked with a Discord ID after that identity is unlinked from an account.
	 *
	 * @param listener callback to append to the Discord-unlink notifications
	 */
	public synchronized void addDiscordAccountUnlinkListener(Consumer<String> listener) {
		discordAccountUnlinkListeners.add(Objects.requireNonNull(listener));
	}

	/** Removes a callback previously registered for Discord identity unlink events. */
	public synchronized void removeDiscordAccountUnlinkListener(Consumer<String> listener) {
		discordAccountUnlinkListeners.remove(listener);
	}

	/** Registers a callback invoked after a server is registered, renamed, or removed. */
	public synchronized void addServerChangeListener(Runnable listener) {
		serverChangeListeners.add(Objects.requireNonNull(listener));
	}

	/** Removes a callback previously registered for server changes. */
	public synchronized void removeServerChangeListener(Runnable listener) {
		serverChangeListeners.remove(listener);
	}

	/**
	 * Sets an account nickname.
	 *
	 * @param userId account UUID
	 * @param nickname nickname satisfying the account nickname rules and not too similar to another nickname
	 * @throws IllegalArgumentException if the account does not exist or the nickname is invalid or too similar
	 * @throws SQLException if the nickname cannot be stored
	 */
	public synchronized void setNickname(UUID userId, String nickname) throws SQLException {
		requireUser(userId);
		validateNickname(nickname);
		ensureNicknameIsNotTooSimilar(nickname, userId);
		if (!store.setNickname(userId, nickname)) {
			throw new IllegalArgumentException("Account does not exist: " + userId);
		}
		accountChanged(userId);
		roleAssignmentChanged(null);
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
		roleAssignmentChanged(null);
	}

	/** Stores the current Discord display name as the nickname for a linked account if it is not too similar. */
	public synchronized boolean updateDiscordNickname(String discordId, String nickname) throws SQLException {
		if (nickname == null || nickname.isBlank() || nickname.length() > 128) {
			throw new IllegalArgumentException("Discord display name must be 1-128 non-blank characters");
		}
		Account account = find("discord", discordId);
		if (account == null) {
			return false;
		}
		ensureNicknameIsNotTooSimilar(nickname, account.id());
		if (Objects.equals(account.nickname(), nickname)) {
			return true;
		}
		store.setNickname(account.id(), nickname);
		accountChanged(account.id());
		roleAssignmentChanged(null);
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
		String token = servers.registerServer(serverId, displayName, profilePictureUrl);
		serversChanged();
		return token;
	}

	/**
	 * Deletes a registered server and its server-scoped roles and assignments.
	 *
	 * @param serverId lowercase kebab-case server identifier
	 * @throws IllegalArgumentException if the server ID is invalid or the server is not registered
	 * @throws SQLException if the server cannot be deleted
	 */
	public synchronized void deleteServer(String serverId) throws SQLException {
		servers.deleteServer(serverId);
		roleAssignmentChanged(serverId);
		serversChanged();
		allAccountsChanged();
	}

	/** Returns the optional profile picture URL for a registered server. */
	public synchronized String serverProfilePictureUrl(String serverId) throws SQLException {
		return servers.serverProfilePictureUrl(serverId);
	}

	/** Returns the display name for a registered server. */
	public synchronized String serverDisplayName(String serverId) throws SQLException {
		return servers.serverDisplayName(serverId);
	}

	/** Returns all registered server IDs and display names. */
	public synchronized Map<String, String> serverDisplayNames() throws SQLException {
		return servers.serverDisplayNames();
	}

	/** Returns the distinct game platforms bound to registered servers. */
	public synchronized List<String> registeredServerPlatforms() throws SQLException {
		return servers.registeredServerPlatforms();
	}

	/** Returns the platform bound to a registered server token, or {@code null} before its first connection. */
	public synchronized String serverPlatform(String serverId) throws SQLException {
		validateServerId(serverId);
		return store.serverPlatform(serverId);
	}

	/** Returns all registered server-scoped and global channels. */
	public synchronized List<Channel> channels() throws SQLException {
		return channels.list();
	}

	/** Creates a channel, deriving its display name from the server and channel IDs when omitted. */
	public synchronized Channel createChannel(String serverId, String channelId, String displayName)
			throws SQLException {
		return channels.create(serverId, channelId, displayName);
	}

	/** Updates the display name for a registered channel. */
	public synchronized void updateChannelDisplayName(String serverId, String channelId, String displayName)
			throws SQLException {
		channels.updateDisplayName(serverId, channelId, displayName);
	}

	/** Deletes a registered channel and its Discord mapping, if any. */
	public synchronized boolean deleteChannel(String serverId, String channelId) throws SQLException {
		return channels.delete(serverId, channelId);
	}

	/** Updates the display name for an existing registered server. */
	public synchronized void updateServerDisplayName(String serverId, String displayName) throws SQLException {
		servers.updateServerDisplayName(serverId, displayName);
		serversChanged();
	}

	/** Updates the optional profile picture URL for an existing registered server. */
	public synchronized void updateServerProfilePictureUrl(String serverId, String profilePictureUrl)
			throws SQLException {
		servers.updateServerProfilePictureUrl(serverId, profilePictureUrl);
	}

	public synchronized Map<String, String> discordStatusChannels() throws SQLException {
		return servers.discordStatusChannels();
	}

	public synchronized void setDiscordStatusChannel(String serverId, String channelId) throws SQLException {
		servers.setDiscordStatusChannel(serverId, channelId);
	}

	public synchronized void removeDiscordStatusChannel(String serverId) throws SQLException {
		servers.removeDiscordStatusChannel(serverId);
	}

	/**
	 * Updates the display name and optional profile picture URL received from an authenticated, registered server.
	 * A missing profile picture URL leaves the registered URL unchanged.
	 */
	public synchronized void registerConnectedServer(
			String serverId, String displayName, String profilePictureUrl) throws SQLException {
		registerConnectedServer(serverId, displayName, profilePictureUrl, "minecraft");
	}

	/**
	 * Updates authenticated server metadata and binds its registered token to one game platform.
	 * A missing profile picture URL leaves the registered URL unchanged.
	 */
	public synchronized void registerConnectedServer(
			String serverId, String displayName, String profilePictureUrl, String platform) throws SQLException {
		servers.registerConnectedServer(serverId, displayName, profilePictureUrl, platform);
		serversChanged();
	}

	/** Creates or rotates the credential used by a registered Minecraft server. */
	public synchronized String createServerToken(String serverId) throws SQLException {
		return servers.createServerToken(serverId);
	}

	/** Resolves the registered server associated with a configured Minecraft-server credential. */
	public synchronized String authenticateServer(String token) throws SQLException {
		return servers.authenticateServer(token);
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

	/**
	 * Deletes a role and all assignments, hierarchy links, and Discord mappings that reference it.
	 *
	 * @param serverId lowercase kebab-case server identifier, or null for a global role
	 * @param roleId lowercase kebab-case role identifier
	 * @throws IllegalArgumentException if the role reference is invalid or the role is not registered
	 * @throws SQLException if the role cannot be deleted
	 */
	public synchronized void deleteRole(String serverId, String roleId) throws SQLException {
		validateRoleReference(serverId, roleId);
		requireDefinedRole(serverId, roleId);
		if (!store.deleteRole(serverId, roleId)) {
			throw new IllegalArgumentException("Role is not registered: " + roleScopeName(serverId, roleId));
		}
		allAccountsChanged();
		roleAssignmentChanged(serverId);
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
		allAccountsChanged();
		roleAssignmentChanged(null);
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
		allAccountsChanged();
		roleAssignmentChanged(null);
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
			roleAssignmentChanged(serverId);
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
		roleAssignmentChanged(serverId);
		return true;
	}

	/**
	 * Removes the role assignments that grant an account whitelist access to a registered server.
	 * Global whitelist assignments may also be removed because they grant access to this server.
	 *
	 * @param userId account UUID
	 * @param serverId registered server identifier
	 * @return {@code true} if any whitelist-granting assignments were removed
	 * @throws IllegalArgumentException if the account or server does not exist
	 * @throws SQLException if the assignments cannot be removed
	 */
	public synchronized boolean revokeWhitelistAccess(UUID userId, String serverId) throws SQLException {
		requireUser(userId);
		validateServerId(serverId);
		if (!store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		if (!store.revokeWhitelistAssignments(userId, serverId)) {
			return false;
		}
		accountChanged(userId);
		roleAssignmentChanged(serverId);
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
			allAccountsChanged();
			roleAssignmentChanged(childServerId);
		}
		return changed;
	}

	/** Removes a child's parent role relation. */
	public synchronized boolean removeRoleParent(String childServerId, String childRoleId) throws SQLException {
		validateRoleReference(childServerId, childRoleId);
		requireDefinedRole(childServerId, childRoleId);
		boolean removed = store.removeRoleParent(childServerId, childRoleId);
		if (removed) {
			allAccountsChanged();
			roleAssignmentChanged(childServerId);
		}
		return removed;
	}

	/** Maps a server-scoped or global Baseline channel to a Discord text channel. */
	public synchronized boolean linkDiscordChannel(String serverId, String channelId, String displayName,
			String discordChannelId, String webhookId, String webhookToken) throws SQLException {
		new BaselineChannelReference(serverId, channelId);
		validateDiscordSnowflake(discordChannelId, "Discord channel ID");
		validateDiscordSnowflake(webhookId, "Discord webhook ID");
		if (webhookToken == null || webhookToken.isBlank()) {
			throw new IllegalArgumentException("Discord webhook token must not be blank");
		}
		return channels.linkDiscordChannel(
				serverId, channelId, displayName, discordChannelId, webhookId, webhookToken);
	}

	/** Maps a channel reference, including the configured legacy global name, to Discord. */
	public synchronized boolean linkDiscordChannel(
			String baselineChannel, String discordChannelId, String webhookId, String webhookToken)
			throws SQLException {
		BaselineChannelReference reference = BaselineChannelReference.parse(baselineChannel, globalChannelReference);
		return linkDiscordChannel(reference.serverId(), reference.channelId(), null,
				discordChannelId, webhookId, webhookToken);
	}

	/** Maps a defined Baseline role to a Discord role snowflake. */
	public synchronized boolean linkDiscordRole(String serverId, String roleId, String discordRoleId)
			throws SQLException {
		validateRoleReference(serverId, roleId);
		validateDiscordSnowflake(discordRoleId, "Discord role ID");
		requireDefinedRole(serverId, roleId);
		boolean replaced = store.linkDiscordRole(serverId, roleId, discordRoleId);
		roleAssignmentChanged(serverId);
		return replaced;
	}

	/** Removes a Discord mapping for a defined Baseline role. */
	public synchronized boolean unlinkDiscordRole(String serverId, String roleId) throws SQLException {
		validateRoleReference(serverId, roleId);
		requireDefinedRole(serverId, roleId);
		boolean removed = store.unlinkDiscordRole(serverId, roleId);
		if (removed) {
			roleAssignmentChanged(serverId);
		}
		return removed;
	}

	/** Removes a Discord mapping for a server-scoped or global channel. */
	public synchronized boolean unlinkDiscordChannel(String serverId, String channelId) throws SQLException {
		new BaselineChannelReference(serverId, channelId);
		return channels.unlinkDiscordChannel(serverId, channelId);
	}

	/** Removes a Discord mapping for a channel reference, including the configured legacy global name. */
	public synchronized boolean unlinkDiscordChannel(String baselineChannel) throws SQLException {
		BaselineChannelReference reference = BaselineChannelReference.parse(baselineChannel, globalChannelReference);
		return unlinkDiscordChannel(reference.serverId(), reference.channelId());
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

	/**
	 * Returns the central server's persisted application settings.
	 *
	 * @return an immutable map of setting names to values
	 * @throws SQLException if settings cannot be read
	 */
	public synchronized Map<String, String> applicationSettings() throws SQLException {
		return store.applicationSettings();
	}

	/**
	 * Saves the central server's application settings atomically.
	 *
	 * @param settings setting names and non-null values to persist
	 * @throws IllegalArgumentException if the settings map or any entry is invalid
	 * @throws SQLException if settings cannot be stored
	 */
	public synchronized void saveApplicationSettings(Map<String, String> settings) throws SQLException {
		if (settings == null || settings.entrySet().stream().anyMatch(entry -> entry.getKey() == null
				|| !entry.getKey().matches("[a-z][a-z0-9_]{0,63}") || entry.getValue() == null)) {
			throw new IllegalArgumentException("Application settings must have valid keys and non-null values");
		}
		store.saveApplicationSettings(Map.copyOf(settings));
	}

	/**
	 * Persists the outcome of an administrative action using an already-redacted target summary.
	 *
	 * @param action validated administrative action identifier
	 * @param target redacted target summary that excludes request contents and credentials
	 * @param outcome either {@code success} or {@code failure}
	 * @param operatorIdentity authenticated operator identity, or null when the operator is unauthenticated
	 * @param sourceAddress request source address when available
	 * @throws IllegalArgumentException if required values are malformed
	 * @throws SQLException if the audit record cannot be stored
	 */
	public synchronized void recordAdminAction(
			String action, String target, String outcome, String operatorIdentity, String sourceAddress)
			throws SQLException {
		if (action == null || !action.matches("[A-Za-z0-9._-]{1,128}")) {
			throw new IllegalArgumentException("Administrative action identifier is invalid");
		}
		if (target == null || target.length() > 1024) {
			throw new IllegalArgumentException("Administrative action target is invalid");
		}
		if (!"success".equals(outcome) && !"failure".equals(outcome)) {
			throw new IllegalArgumentException("Administrative action outcome is invalid");
		}
		if (operatorIdentity != null && operatorIdentity.length() > 128) {
			throw new IllegalArgumentException("Operator identity is too long");
		}
		if (sourceAddress != null && sourceAddress.length() > 255) {
			throw new IllegalArgumentException("Source address is too long");
		}
		store.recordAdminAction(action, target, outcome, operatorIdentity, sourceAddress);
	}

	/**
	 * Returns the latest 200 administrative audit entries within the 180-day retention period.
	 *
	 * @return recent audit entries in reverse chronological order
	 * @throws SQLException if the audit records cannot be read
	 */
	public synchronized List<AdminActionAuditEntry> recentAdminActions() throws SQLException {
		return store.recentAdminActions();
	}

	/**
	 * Reconciles a game server's Minecraft UUID snapshot with Baseline-account session history.
	 *
	 * @param serverId registered game-server identifier
	 * @param playerIpAddresses online Minecraft UUIDs and their socket IP addresses, or null when unavailable
	 * @param observedAtMillis snapshot observation time in epoch milliseconds
	 * @return the distinct IP addresses belonging to linked Baseline users in the snapshot
	 * @throws IllegalArgumentException if the server, player list, or timestamp is invalid
	 * @throws SQLException if the player snapshot cannot be persisted
	 */
	public synchronized List<String> updatePlayerSessions(
			String serverId, Map<UUID, String> playerIpAddresses, long observedAtMillis) throws SQLException {
		return updatePlayerSessions("minecraft", serverId, playerIpAddresses, observedAtMillis);
	}

	public synchronized List<String> updatePlayerSessions(
			String platform, String serverId, Map<UUID, String> playerIpAddresses, long observedAtMillis)
			throws SQLException {
		String normalizedPlatform = normalizeGamePlatform(platform);
		validateServerId(serverId);
		if (playerIpAddresses == null || playerIpAddresses.keySet().stream().anyMatch(Objects::isNull)
				|| playerIpAddresses.values().stream().anyMatch(
						ipAddress -> ipAddress != null && !BaselineIpAddress.isValid(ipAddress))) {
			throw new IllegalArgumentException("Player IP addresses must be valid IPv4 or IPv6 literals");
		}
		if (observedAtMillis < 0) {
			throw new IllegalArgumentException("Player session timestamp must not be negative");
		}
		return store.updatePlayerSessions(normalizedPlatform, serverId, playerIpAddresses, observedAtMillis);
	}

	/**
	 * Ends every active session associated with a disconnected game server.
	 *
	 * @param serverId registered game-server identifier
	 * @param endedAtMillis disconnect observation time in epoch milliseconds
	 * @throws IllegalArgumentException if the server or timestamp is invalid
	 * @throws SQLException if active sessions cannot be closed
	 */
	public synchronized void closePlayerSessions(String serverId, long endedAtMillis) throws SQLException {
		validateServerId(serverId);
		if (endedAtMillis < 0) {
			throw new IllegalArgumentException("Player session timestamp must not be negative");
		}
		store.closePlayerSessions(serverId, endedAtMillis);
	}

	/**
	 * Ends all active sessions during central-service shutdown.
	 *
	 * @param endedAtMillis shutdown observation time in epoch milliseconds
	 * @throws IllegalArgumentException if the timestamp is invalid
	 * @throws SQLException if active sessions cannot be closed
	 */
	public synchronized void closeAllPlayerSessions(long endedAtMillis) throws SQLException {
		if (endedAtMillis < 0) {
			throw new IllegalArgumentException("Player session timestamp must not be negative");
		}
		store.closeAllPlayerSessions(endedAtMillis);
	}

	/**
	 * Returns a Baseline user's stored session history; caller access must remain restricted to trusted administration.
	 *
	 * @param userId Baseline account UUID for which history is requested
	 * @return session history ordered newest first
	 * @throws IllegalArgumentException if the UUID is null
	 * @throws SQLException if session history cannot be read
	 */
	public synchronized List<PlayerSession> playerSessionHistory(UUID userId) throws SQLException {
		requireUserId(userId);
		return store.playerSessionHistory(userId);
	}

	/**
	 * Returns sessions overlapping a time range for aggregate statistics; individual UUIDs must not be serialized.
	 *
	 * @param startMillis inclusive range start in epoch milliseconds
	 * @param endMillis exclusive range end in epoch milliseconds
	 * @param serverId optional server filter
	 * @return sessions overlapping the requested range
	 * @throws IllegalArgumentException if the time range or server ID is invalid
	 * @throws SQLException if sessions cannot be read
	 */
	public synchronized List<PlayerSession> playerSessionsBetween(long startMillis, long endMillis, String serverId)
			throws SQLException {
		return playerSessionsBetween(startMillis, endMillis, serverId, null);
	}

	/** Returns sessions overlapping a time range, optionally restricted to one server and Baseline user. */
	public synchronized List<PlayerSession> playerSessionsBetween(
			long startMillis, long endMillis, String serverId, UUID userId) throws SQLException {
		if (startMillis < 0 || endMillis <= startMillis) {
			throw new IllegalArgumentException("Player session time range is invalid");
		}
		if (serverId != null) {
			validateServerId(serverId);
		}
		return store.playerSessionsBetween(startMillis, endMillis, serverId, userId);
	}

	/**
	 * Checks whether a cached geolocation exists for a validated numeric IP address.
	 *
	 * @param ipAddress numeric IPv4 or IPv6 address
	 * @return true when the address has a cached location
	 * @throws IllegalArgumentException if the address is invalid
	 * @throws SQLException if the cache cannot be read
	 */
	public synchronized boolean hasIpGeolocation(String ipAddress) throws SQLException {
		if (!BaselineIpAddress.isValid(ipAddress)) {
			throw new IllegalArgumentException("Player IP address must be a valid IPv4 or IPv6 literal");
		}
		return store.hasIpGeolocation(ipAddress);
	}

	/**
	 * Returns retained player session IP addresses that have not yet been geolocated.
	 *
	 * @return unique addresses for background geolocation; must not be returned from an admin endpoint
	 * @throws SQLException if the pending addresses cannot be read
	 */
	public synchronized List<String> playerSessionIpAddressesWithoutGeolocation() throws SQLException {
		return store.playerSessionIpAddressesWithoutGeolocation();
	}

	/**
	 * Stores a privacy-rounded location for a retained player-session IP address.
	 *
	 * @param ipAddress numeric IPv4 or IPv6 address associated with a retained session
	 * @param location approximate geolocation returned by the lookup provider
	 * @param updatedAtMillis location lookup time in epoch milliseconds
	 * @throws IllegalArgumentException if the address, location, or timestamp is invalid
	 * @throws SQLException if the geolocation cannot be persisted
	 */
	public synchronized void saveIpGeolocation(String ipAddress, IpGeolocation location, long updatedAtMillis)
			throws SQLException {
		if (!BaselineIpAddress.isValid(ipAddress) || location == null || updatedAtMillis < 0) {
			throw new IllegalArgumentException("Player IP geolocation is invalid");
		}
		store.saveIpGeolocation(ipAddress, location, updatedAtMillis);
	}

	/**
	 * Returns session counts grouped by rounded location for the requested interval.
	 *
	 * @param startMillis inclusive range start in epoch milliseconds
	 * @param endMillis exclusive range end in epoch milliseconds
	 * @param serverId optional configured game-server identifier
	 * @return aggregate location counts without player identifiers or IP addresses
	 * @throws IllegalArgumentException if the time range or server ID is invalid
	 * @throws SQLException if the location aggregates cannot be read
	 */
	public synchronized List<PlayerSessionLocation> playerSessionLocationsBetween(
			long startMillis, long endMillis, String serverId) throws SQLException {
		if (startMillis < 0 || endMillis <= startMillis) {
			throw new IllegalArgumentException("Player session time range is invalid");
		}
		if (serverId != null) {
			validateServerId(serverId);
		}
		return store.playerSessionLocationsBetween(startMillis, endMillis, serverId);
	}

	/**
	 * Adds aggregate message and recipient-failure counts without storing chat or private-message content.
	 *
	 * @param serverId source identifier, including reserved Discord and synthetic image-share sources
	 * @param platform source platform label
	 * @param recordedAtMillis observation time in epoch milliseconds
	 * @param messages number of relayed chat messages to add
	 * @param fanoutFailures number of recipient enqueue/transport failures to add
	 * @throws IllegalArgumentException if identifiers, timestamp, or counts are invalid
	 * @throws SQLException if the aggregate count cannot be persisted
	 */
	public synchronized void recordChatRelayVolume(
			String serverId, String platform, long recordedAtMillis, long messages, long fanoutFailures)
			throws SQLException {
		validateRelaySourceServerId(serverId);
		if (platform == null || !platform.matches("[A-Za-z0-9._-]{1,32}")) {
			throw new IllegalArgumentException("Chat platform label is invalid");
		}
		if (recordedAtMillis < 0 || messages < 0 || fanoutFailures < 0) {
			throw new IllegalArgumentException("Chat relay metric values must not be negative");
		}
		if (messages > 0 || fanoutFailures > 0) {
			store.recordChatRelayVolume(serverId, platform, recordedAtMillis, messages, fanoutFailures);
		}
	}

	/**
	 * Returns chat and relay-failure aggregates for a time range, optionally limited to one server.
	 *
	 * @param startMillis inclusive range start in epoch milliseconds
	 * @param endMillis exclusive range end in epoch milliseconds
	 * @param serverId optional server filter
	 * @return aggregate counts grouped by source server and platform
	 * @throws IllegalArgumentException if the time range or server ID is invalid
	 * @throws SQLException if aggregates cannot be read
	 */
	public synchronized List<ChatRelayVolume> chatRelayVolume(long startMillis, long endMillis, String serverId)
			throws SQLException {
		if (startMillis < 0 || endMillis <= startMillis) {
			throw new IllegalArgumentException("Chat relay time range is invalid");
		}
		if (serverId != null) {
			if (serverId.endsWith(IMAGE_SHARE_SERVER_ID_SUFFIX)
					&& BaselineProtocol.isValidServerId(serverId) && store.serverExists(serverId)) {
				validateRelaySourceServerId(serverId);
			} else {
				validateServerId(serverId);
			}
		}
		return store.chatRelayVolume(startMillis, endMillis, serverId);
	}

	public synchronized boolean isRegisteredServer(String serverId) throws SQLException {
		return servers.isRegisteredServer(serverId);
	}

	/**
	 * Resolves a game identity to its account nickname, using the supplied fallback when absent.
	 *
	 * @param playerId Minecraft player UUID
	 * @param fallback name to return when there is no linked account nickname
	 * @return account nickname or {@code fallback}
	 * @throws IllegalArgumentException if the UUID or fallback is null
	 * @throws SQLException if the nickname cannot be read
	 */
	public synchronized String nicknameForMinecraft(UUID playerId, String fallback) throws SQLException {
		return nicknameForPlatform("minecraft", playerId, fallback);
	}

	public synchronized String nicknameForPlatform(String platform, UUID playerId, String fallback) throws SQLException {
		requireUserId(playerId);
		if (fallback == null) {
			throw new IllegalArgumentException("Fallback nickname must not be null");
		}
		String normalizedPlatform = normalizeGamePlatform(platform);
		return store.nicknameForPlatform(normalizedPlatform, playerId, fallback);
	}

	/**
	 * Resolves any linked platform identity to its Baseline account, retaining supplied data if unlinked.
	 */
	public synchronized BaselineUser resolveChatUser(BaselineUser suppliedUser) throws SQLException {
		for (Map.Entry<String, String> link : suppliedUser.links().entrySet()) {
			if (!isGamePlatform(link.getKey()) && !link.getKey().equals("discord")) {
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
		return store.platformNicknames("minecraft");
	}

	public synchronized Map<UUID, String> platformNicknames(String platform) throws SQLException {
		return store.platformNicknames(normalizeGamePlatform(platform));
	}

	/**
	 * Returns the highest-priority role color for each linked Minecraft identity.
	 *
	 * @return immutable map of Minecraft UUIDs to role colors, omitting white defaults
	 * @throws SQLException if role colors cannot be read
	 */
	public synchronized Map<UUID, String> minecraftRoleColors() throws SQLException {
		return store.platformRoleColors("minecraft");
	}

	public synchronized Map<UUID, String> platformRoleColors(String platform) throws SQLException {
		return store.platformRoleColors(normalizeGamePlatform(platform));
	}

	/** Returns linked Minecraft UUIDs with the global or requested server's whitelist role. */
	public synchronized List<UUID> whitelistedMinecraftPlayers(String serverId) throws SQLException {
		return whitelistedPlayers("minecraft", serverId, null, "whitelist");
	}

	/** Returns linked Minecraft UUIDs granted the selected role for the configured scope. */
	public synchronized List<UUID> whitelistedMinecraftPlayers(
			String serverId, String whitelistServerId, String whitelistRoleId) throws SQLException {
		return whitelistedPlayers("minecraft", serverId, whitelistServerId, whitelistRoleId);
	}

	public synchronized List<UUID> whitelistedPlayers(
			String platform, String serverId, String whitelistServerId, String whitelistRoleId) throws SQLException {
		String normalizedPlatform = normalizeGamePlatform(platform);
		boolean globalOnly = "*".equals(whitelistServerId);
		String roleScope = resolveWhitelistRoleScope(serverId, whitelistServerId, whitelistRoleId, globalOnly);
		return store.whitelistedPlayers(normalizedPlatform, roleScope, whitelistRoleId, globalOnly);
	}

	/** Returns the authorized Minecraft player profiles sent to a registered server. */
	public synchronized List<BaselinePlayerProfile> whitelistedMinecraftProfiles(String serverId)
			throws SQLException {
		return whitelistedMinecraftProfiles(serverId, null, "whitelist");
	}

	/** Returns authorized player profiles for the selected role and scope. */
	public synchronized List<BaselinePlayerProfile> whitelistedMinecraftProfiles(
			String serverId, String whitelistServerId, String whitelistRoleId) throws SQLException {
		return whitelistedPlayerProfiles("minecraft", serverId, whitelistServerId, whitelistRoleId);
	}

	public synchronized List<BaselinePlayerProfile> whitelistedPlayerProfiles(
			String platform, String serverId, String whitelistServerId, String whitelistRoleId) throws SQLException {
		String normalizedPlatform = normalizeGamePlatform(platform);
		List<UUID> playerIds = whitelistedPlayers(
				normalizedPlatform, serverId, whitelistServerId, whitelistRoleId);
		Map<UUID, String> nicknames = store.platformNicknames(normalizedPlatform);
		Map<UUID, String> roleColors = store.platformRoleColors(normalizedPlatform);
		return playerIds.stream()
				.map(playerId -> new BaselinePlayerProfile(
						playerId, nicknames.get(playerId), roleColors.getOrDefault(playerId, "#FFFFFF")))
				.toList();
	}

	/** Resolves a login attempt against current account profile and effective whitelist-role data. */
	public synchronized BaselinePlayerLoginResult checkPlayerLogin(
			BaselinePlayerLoginRequest request, String serverId) throws SQLException {
		return checkPlayerLogin(request, serverId, null, "whitelist");
	}

	/** Resolves a login using the authenticated server's configured whitelist role and scope. */
	public synchronized BaselinePlayerLoginResult checkPlayerLogin(
			BaselinePlayerLoginRequest request, String serverId,
			String whitelistServerId, String whitelistRoleId) throws SQLException {
		if (request == null) {
			throw new IllegalArgumentException("Player login request must not be null");
		}
		requireUserId(request.playerId());
		validateServerId(serverId);
		String platform = normalizeGamePlatform(request.platform());
		Account account = store.find(platform, request.playerId().toString());
		String roleColor = account == null ? null : highestRoleColor(account);
		List<BaselineRole> roles = account == null ? List.of() : account.roles().stream()
				.map(role -> new BaselineRole(role.serverId(), role.roleId()))
				.toList();
		boolean globalOnly = "*".equals(whitelistServerId);
		String roleScope = resolveWhitelistRoleScope(serverId, whitelistServerId, whitelistRoleId, globalOnly);
		return new BaselinePlayerLoginResult(
				request.requestId(), request.playerId(), request.username(), account == null ? null : account.nickname(),
				roleColor == null ? "#FFFFFF" : roleColor,
				store.isWhitelistedPlayer(request.playerId(), platform, roleScope, whitelistRoleId, globalOnly), roles,
				platform);
	}

	private String resolveWhitelistRoleScope(
			String serverId, String whitelistServerId, String whitelistRoleId, boolean globalOnly) throws SQLException {
		validateServerId(serverId);
		if (!store.serverExists(serverId)) {
			throw new IllegalArgumentException("Server is not registered: " + serverId);
		}
		validateRoleId(whitelistRoleId);
		if (globalOnly) {
			return null;
		}
		String roleScope = whitelistServerId == null ? serverId : whitelistServerId;
		validateServerId(roleScope);
		return roleScope;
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
		return roleColorForPlatform("minecraft", playerId);
	}

	public synchronized String roleColorForPlatform(String platform, UUID playerId) throws SQLException {
		requireUserId(playerId);
		Account account = store.find(normalizeGamePlatform(platform), playerId.toString());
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

	/** Validates a server identifier against the relay's lowercase kebab-case format. */
	static void validateServerId(String serverId) {
		if (serverId == null || !BaselineProtocol.isValidServerId(serverId)) {
			throw new IllegalArgumentException("Server ID must be lowercase kebab case");
		}
		if (serverId.endsWith(IMAGE_SHARE_SERVER_ID_SUFFIX)) {
			throw new IllegalArgumentException("Server IDs ending with " + IMAGE_SHARE_SERVER_ID_SUFFIX
					+ " are reserved for image-share relay metrics");
		}
	}

	private static void validateRelaySourceServerId(String serverId) {
		if (serverId == null || !BaselineProtocol.isValidServerId(serverId)) {
			throw new IllegalArgumentException("Relay source ID must be lowercase kebab case");
		}
		if (serverId.endsWith(IMAGE_SHARE_SERVER_ID_SUFFIX)) {
			String baseServerId = serverId.substring(0, serverId.length() - IMAGE_SHARE_SERVER_ID_SUFFIX.length());
			if (baseServerId.isEmpty() || baseServerId.endsWith(IMAGE_SHARE_SERVER_ID_SUFFIX)
					|| !BaselineProtocol.isValidServerId(baseServerId)) {
				throw new IllegalArgumentException("Image-share relay source does not identify a valid server");
			}
		}
	}

	/** Validates a role identifier using lowercase kebab-case characters. */
	private static void validateRoleId(String roleId) {
		if (roleId == null || !KEBAB_CASE_ID_PATTERN.matcher(roleId).matches()) {
			throw new IllegalArgumentException("Role ID must be lowercase kebab case");
		}
	}

	/** Validates a non-blank display name and its maximum length. */
	static void validateDisplayName(String displayName, String subject, int maxLength) {
		if (displayName == null || displayName.isBlank() || displayName.length() > maxLength) {
			throw new IllegalArgumentException(
					subject + " display name must be 1-" + maxLength + " non-blank characters");
		}
	}

	/** Validates and canonicalizes a supported identity-provider name. */
	private static String normalizePlatform(String platform) {
		if (platform == null) {
			throw new IllegalArgumentException("Platform must be a supported identity provider or lowercase kebab case");
		}
		String normalized = platform.toLowerCase(Locale.ROOT);
		if (normalized.equals("minecraft") || normalized.equals("hytale") || normalized.equals("discord")) {
			return normalized;
		}
		if (!BaselineProtocol.isValidServerId(platform)) {
			throw new IllegalArgumentException(
					"Unofficial platform ID must be lowercase kebab case and at most 128 characters");
		}
		return platform;
	}

	private static String normalizeGamePlatform(String platform) {
		String normalized = normalizePlatform(platform);
		if (!isGamePlatform(normalized)) {
			throw new IllegalArgumentException("A game identity platform is required");
		}
		return normalized;
	}

	private static boolean isGamePlatform(String platform) {
		return "minecraft".equals(platform) || "hytale".equals(platform);
	}

	/** Validates and canonicalizes an external identity identifier. */
	private static String normalizeExternalId(String platform, String externalId) {
		if (externalId == null) {
			throw new IllegalArgumentException("External identity must not be null");
		}
		if (isGamePlatform(platform)) {
			UUID uuid;
			try {
				uuid = UUID.fromString(externalId);
			} catch (IllegalArgumentException e) {
				throw new IllegalArgumentException(platform + " identity must be a UUID", e);
			}
			if (!uuid.toString().equalsIgnoreCase(externalId)) {
				throw new IllegalArgumentException(platform + " UUID must be canonical");
			}
			return uuid.toString();
		}
		if (platform.equals("discord") && !DISCORD_ID_PATTERN.matcher(externalId).matches()) {
			throw new IllegalArgumentException("Discord identity must be a numeric account ID");
		}
		if (platform.equals("discord")) {
			return externalId;
		}
		String normalizedExternalId = externalId.trim();
		if (normalizedExternalId.isEmpty() || normalizedExternalId.length() > MAX_UNOFFICIAL_EXTERNAL_ID_LENGTH) {
			throw new IllegalArgumentException("Unofficial platform identity must be 1-256 characters");
		}
		return normalizedExternalId;
	}

	/** Validates an account nickname. */
	private static void validateNickname(String nickname) {
		if (nickname == null || !NICKNAME_PATTERN.matcher(nickname).matches()) {
			throw new IllegalArgumentException(
					"Nickname must be 1-32 characters using letters, numbers, underscores, and spaces, with no leading or trailing spaces");
		}
	}

	/** Rejects a nickname that is at least 90% similar to another account's nickname. */
	private void ensureNicknameIsNotTooSimilar(String nickname, UUID excludedUserId) throws SQLException {
		for (Map.Entry<UUID, String> existingNickname : store.nicknames().entrySet()) {
			if (!Objects.equals(existingNickname.getKey(), excludedUserId)
					&& NicknameSimilarity.isAtLeastNinetyPercentSimilar(nickname, existingNickname.getValue())) {
				throw new IllegalArgumentException(
						"Nickname must not be at least 90% similar to an existing nickname");
			}
		}
	}

	private void accountChanged(UUID userId) {
		List.copyOf(accountChangeListeners).forEach(listener -> listener.accept(userId));
	}

	private void serversChanged() {
		List.copyOf(serverChangeListeners).forEach(Runnable::run);
	}

	private void roleAssignmentChanged(String serverId) {
		List.copyOf(roleAssignmentChangeListeners).forEach(listener -> listener.accept(serverId));
	}

	private void allAccountsChanged() throws SQLException {
		for (Account account : store.list()) {
			accountChanged(account.id());
		}
	}

	private static void validateDiscordSnowflake(String id, String subject) {
		if (id == null || !id.matches("[0-9]{1,24}")) {
			throw new IllegalArgumentException(subject + " must be a numeric Discord snowflake");
		}
	}

	/** Identifies SQLite constraint failures, including chained SQL exceptions. */
	static boolean isConstraintViolation(SQLException error) {
		for (SQLException current = error; current != null; current = current.getNextException()) {
			if (current.getErrorCode() == 19) {
				return true;
			}
		}
		return false;
	}
}
