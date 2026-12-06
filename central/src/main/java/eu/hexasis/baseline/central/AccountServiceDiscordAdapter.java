package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.DiscordAccountStore;
import eu.hexasis.baseline.protocol.BaselineUser;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

final class AccountServiceDiscordAdapter implements DiscordAccountStore {
	private final AccountService accounts;

	AccountServiceDiscordAdapter(AccountService accounts) {
		this.accounts = accounts;
	}

	@Override
	public DiscordAccount find(UUID accountId) throws SQLException {
		return adapt(accounts.find(accountId));
	}

	@Override
	public DiscordAccount find(String platform, String externalId) throws SQLException {
		return adapt(accounts.find(platform, externalId));
	}

	@Override
	public List<DiscordAccount> list() throws SQLException {
		return accounts.list().stream().map(AccountServiceDiscordAdapter::adapt).toList();
	}

	@Override
	public BaselineUser resolveChatUser(BaselineUser suppliedUser) throws SQLException {
		return accounts.resolveChatUser(suppliedUser);
	}

	@Override
	public DiscordLinkResult linkDiscordToMinecraft(String discordId, UUID minecraftId) throws SQLException {
		return accounts.linkDiscordToMinecraftWithResult(discordId, minecraftId);
	}

	@Override
	public boolean linkDiscordChannel(
			String baselineChannel, String discordChannelId, String webhookId, String webhookToken)
			throws SQLException {
		return accounts.linkDiscordChannel(baselineChannel, discordChannelId, webhookId, webhookToken);
	}

	@Override
	public boolean linkDiscordRole(String serverId, String roleId, String discordRoleId) throws SQLException {
		return accounts.linkDiscordRole(serverId, roleId, discordRoleId);
	}

	@Override
	public boolean ensureRole(String serverId, String roleId, String displayName, String color) throws SQLException {
		return accounts.ensureRole(serverId, roleId, displayName, color);
	}

	@Override
	public boolean synchronizeRoleDefinition(String serverId, String roleId, String displayName, String color)
			throws SQLException {
		return accounts.synchronizeRoleDefinition(serverId, roleId, displayName, color);
	}

	@Override
	public boolean grantRoleIfAbsent(UUID accountId, String serverId, String roleId) throws SQLException {
		return accounts.grantRoleIfAbsent(accountId, serverId, roleId);
	}

	@Override
	public Map<String, DiscordChannelMapping> discordChannelMappings() throws SQLException {
		return accounts.discordChannelMappings();
	}

	@Override
	public Map<String, String> discordRoleMappings() throws SQLException {
		return accounts.discordRoleMappings();
	}

	@Override
	public boolean isRegisteredServer(String serverId) throws SQLException {
		return accounts.isRegisteredServer(serverId);
	}

	@Override
	public String serverDisplayName(String serverId) throws SQLException {
		return accounts.serverDisplayName(serverId);
	}

	@Override
	public Map<String, String> serverDisplayNames() throws SQLException {
		return accounts.serverDisplayNames();
	}

	@Override
	public Map<String, String> discordStatusChannels() throws SQLException {
		return accounts.discordStatusChannels();
	}

	@Override
	public void setDiscordStatusChannel(String serverId, String channelId) throws SQLException {
		accounts.setDiscordStatusChannel(serverId, channelId);
	}

	@Override
	public void removeDiscordStatusChannel(String serverId) throws SQLException {
		accounts.removeDiscordStatusChannel(serverId);
	}

	@Override
	public boolean updateDiscordNickname(String discordId, String nickname) throws SQLException {
		return accounts.updateDiscordNickname(discordId, nickname);
	}

	@Override
	public void setAccountChangeListener(Consumer<UUID> listener) {
		accounts.setAccountChangeListener(listener);
	}

	private static DiscordAccount adapt(Account account) {
		if (account == null) {
			return null;
		}
		return new DiscordAccount(
				account.id(),
				account.nickname(),
				account.links().stream()
						.map(link -> new Identity(link.platform(), link.externalId()))
						.toList(),
				account.roles().stream()
						.map(role -> new RoleAssignment(role.serverId(), role.roleId()))
						.toList());
	}
}
