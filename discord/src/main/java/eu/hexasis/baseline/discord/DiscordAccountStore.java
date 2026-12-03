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

	List<DiscordAccount> list() throws SQLException;

	BaselineUser resolveChatUser(BaselineUser suppliedUser) throws SQLException;

	UUID linkDiscordToMinecraft(String discordId, UUID minecraftId) throws SQLException;

	void linkDiscordChannel(String baselineChannel, String discordChannelId) throws SQLException;

	void linkDiscordRole(String serverId, String roleId, String discordRoleId) throws SQLException;

	Map<String, String> discordChannelMappings() throws SQLException;

	Map<String, String> discordRoleMappings() throws SQLException;

	boolean isRegisteredServer(String serverId) throws SQLException;

	void setAccountChangeListener(Consumer<UUID> listener);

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
