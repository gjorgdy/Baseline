package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineUser;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Central-service operations required by the Discord adapter.
 * The Discord project depends on this contract, not on central persistence classes.
 */
public interface DiscordAccountStore {
	DiscordAccount find(UUID accountId) throws SQLException;

	DiscordAccount find(String platform, String externalId) throws SQLException;

	List<DiscordAccount> list() throws SQLException;

	BaselineUser resolveChatUser(BaselineUser suppliedUser) throws SQLException;

	DiscordLinkResult linkDiscordToMinecraft(String discordId, UUID minecraftId) throws SQLException;

	boolean linkDiscordChannel(
			String baselineChannel, String discordChannelId, String webhookId, String webhookToken)
			throws SQLException;

	boolean linkDiscordRole(String serverId, String roleId, String discordRoleId) throws SQLException;

	boolean ensureRole(String serverId, String roleId, String displayName, String color) throws SQLException;

	boolean synchronizeRoleDefinition(String serverId, String roleId, String displayName, String color)
			throws SQLException;

	boolean grantRoleIfAbsent(UUID accountId, String serverId, String roleId) throws SQLException;

	Map<String, DiscordChannelMapping> discordChannelMappings() throws SQLException;

	Map<String, String> discordRoleMappings() throws SQLException;

	boolean isRegisteredServer(String serverId) throws SQLException;

	String serverDisplayName(String serverId) throws SQLException;

	Map<String, String> serverDisplayNames() throws SQLException;

	Map<String, String> discordStatusChannels() throws SQLException;

	void setDiscordStatusChannel(String serverId, String channelId) throws SQLException;

	void removeDiscordStatusChannel(String serverId) throws SQLException;

	boolean updateDiscordNickname(String discordId, String nickname) throws SQLException;

	void setAccountChangeListener(Consumer<UUID> listener);

	record DiscordLinkResult(UUID accountId, UUID replacedAccountId) {
	}

	record DiscordChannelMapping(String channelId, String webhookId, String webhookToken) {
		public DiscordChannelMapping {
			if (channelId == null) {
				throw new IllegalArgumentException("Discord channel mapping is missing its channel ID");
			}
		}

		public boolean hasWebhook() {
			return webhookId != null && webhookToken != null;
		}
	}

	record DiscordAccount(UUID id, String nickname, List<Identity> identities, List<RoleAssignment> roles) {
		public DiscordAccount {
			identities = List.copyOf(identities);
			roles = List.copyOf(roles);
		}
	}

	record Identity(String platform, String externalId) {
	}

	record RoleAssignment(String serverId, String roleId) {
	}
}
