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
	public List<DiscordAccount> list() throws SQLException {
		return accounts.list().stream().map(AccountServiceDiscordAdapter::adapt).toList();
	}

	@Override
	public BaselineUser resolveChatUser(BaselineUser suppliedUser) throws SQLException {
		return accounts.resolveChatUser(suppliedUser);
	}

	@Override
	public UUID linkDiscordToMinecraft(String discordId, UUID minecraftId) throws SQLException {
		return accounts.linkDiscordToMinecraft(discordId, minecraftId);
	}

	@Override
	public void linkDiscordChannel(
			String baselineChannel, String discordChannelId, String webhookId, String webhookToken)
			throws SQLException {
		accounts.linkDiscordChannel(baselineChannel, discordChannelId, webhookId, webhookToken);
	}

	@Override
	public void linkDiscordRole(String serverId, String roleId, String discordRoleId) throws SQLException {
		accounts.linkDiscordRole(serverId, roleId, discordRoleId);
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
