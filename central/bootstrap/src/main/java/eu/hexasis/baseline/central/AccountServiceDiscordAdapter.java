package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.Account;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.AccountStore;
import eu.hexasis.baseline.discord.BaselineChannelReference;
import eu.hexasis.baseline.discord.BaselineRoleReference;
import eu.hexasis.baseline.protocol.BaselineUser;
import eu.hexasis.baseline.stats.BaselineStatistics;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

final class AccountServiceDiscordAdapter implements AccountStore {
	private final AccountService accounts;
	private final String centralServerId;

	AccountServiceDiscordAdapter(AccountService accounts) {
		this(accounts, CentralSettings.DEFAULT_SERVER_ID);
	}

	AccountServiceDiscordAdapter(AccountService accounts, String centralServerId) {
		this.accounts = accounts;
		this.centralServerId = centralServerId;
	}

	@Override
	public LinkedAccount find(UUID accountId) throws SQLException {
		return adapt(accounts.find(accountId));
	}

	@Override
	public LinkedAccount find(String platform, String externalId) throws SQLException {
		return adapt(accounts.find(platform, externalId));
	}

	@Override
	public List<LinkedAccount> list() throws SQLException {
		return accounts.list().stream().map(AccountServiceDiscordAdapter::adapt).toList();
	}

	@Override
	public UUID ensureDiscordAccount(String discordId) throws SQLException {
		return accounts.ensureDiscordAccount(discordId);
	}

	@Override
	public BaselineUser resolveChatUser(BaselineUser suppliedUser) throws SQLException {
		return accounts.resolveChatUser(suppliedUser);
	}

	@Override
	public LinkResult linkDiscordToMinecraft(String discordId, UUID minecraftId) throws SQLException {
		return accounts.linkDiscordToMinecraftWithResult(discordId, minecraftId);
	}

	@Override
	public LinkResult linkDiscordToHytale(String discordId, UUID hytaleId) throws SQLException {
		return accounts.linkDiscordToHytaleWithResult(discordId, hytaleId);
	}

	@Override
	public void unlink(UUID accountId, String platform, String externalId) throws SQLException {
		accounts.unlink(accountId, platform, externalId);
	}

	@Override
	public boolean deleteDiscordAccount(String discordId) throws SQLException {
		return accounts.deleteDiscordAccount(discordId);
	}

	@Override
	public boolean linkDiscordChannel(String serverId, String channelId, String displayName,
			String discordChannelId, String webhookId, String webhookToken)
			throws SQLException {
		return accounts.linkDiscordChannel(storedScope(serverId), channelId, displayName,
				discordChannelId, webhookId, webhookToken);
	}

	@Override
	public boolean linkDiscordRole(String serverId, String roleId, String discordRoleId) throws SQLException {
		return accounts.linkDiscordRole(storedScope(serverId), roleId, discordRoleId);
	}

	@Override
	public boolean unlinkDiscordRole(String serverId, String roleId) throws SQLException {
		return accounts.unlinkDiscordRole(storedScope(serverId), roleId);
	}

	@Override
	public boolean unlinkDiscordChannel(String serverId, String channelId) throws SQLException {
		return accounts.unlinkDiscordChannel(storedScope(serverId), channelId);
	}

	@Override
	public boolean setRoleParent(String childServerId, String childRoleId,
			String parentServerId, String parentRoleId) throws SQLException {
		return accounts.setRoleParent(storedScope(childServerId), childRoleId,
				storedScope(parentServerId), parentRoleId);
	}

	@Override
	public boolean removeRoleParent(String childServerId, String childRoleId) throws SQLException {
		return accounts.removeRoleParent(storedScope(childServerId), childRoleId);
	}

	@Override
	public boolean ensureRole(String serverId, String roleId, String displayName, String color) throws SQLException {
		return accounts.ensureRole(storedScope(serverId), roleId, displayName, color);
	}

	@Override
	public boolean synchronizeRoleDefinition(String serverId, String roleId, String displayName, String color)
			throws SQLException {
		return accounts.synchronizeRoleDefinition(storedScope(serverId), roleId, displayName, color);
	}

	@Override
	public boolean grantRoleIfAbsent(UUID accountId, String serverId, String roleId) throws SQLException {
		return accounts.grantRoleIfAbsent(accountId, storedScope(serverId), roleId);
	}

	@Override
	public boolean revokeRoleIfPresent(UUID accountId, String serverId, String roleId) throws SQLException {
		return accounts.revokeRoleIfPresent(accountId, storedScope(serverId), roleId);
	}

	@Override
	public Map<String, ChannelMapping> discordChannelMappings() throws SQLException {
		return accounts.discordChannelMappings();
	}

	@Override
	public Map<String, String> discordRoleMappings() throws SQLException {
		return accounts.discordRoleMappings();
	}

	@Override
	public List<BaselineRoleReference> baselineRoleReferences() throws SQLException {
		return accounts.roleDefinitions().stream()
				.map(role -> new BaselineRoleReference(
						CentralServerScope.fromStoredScope(role.serverId(), centralServerId), role.roleId()))
				.toList();
	}

	@Override
	public List<BaselineChannelReference> baselineChannels() throws SQLException {
		return accounts.channels().stream()
				.map(channel -> new BaselineChannelReference(
						CentralServerScope.fromStoredScope(channel.serverId(), centralServerId), channel.channelId()))
				.toList();
	}

	@Override
	public String globalServerId() {
		return centralServerId;
	}

	@Override
	public BaselineStatistics statistics() throws SQLException {
		return accounts.statistics();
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
	public String serverProfilePictureUrl(String serverId) throws SQLException {
		return accounts.isRegisteredServer(serverId) ? accounts.serverProfilePictureUrl(serverId) : null;
	}

	@Override
	public Map<String, String> serverDisplayNames() throws SQLException {
		return accounts.serverDisplayNames();
	}

	@Override
	public List<String> registeredServerPlatforms() throws SQLException {
		return accounts.registeredServerPlatforms();
	}

	@Override
	public void addServerChangeListener(Runnable listener) {
		accounts.addServerChangeListener(listener);
	}

	@Override
	public void removeServerChangeListener(Runnable listener) {
		accounts.removeServerChangeListener(listener);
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
	public void addAccountChangeListener(Consumer<UUID> listener) {
		accounts.addAccountChangeListener(listener);
	}

	@Override
	public void removeAccountChangeListener(Consumer<UUID> listener) {
		accounts.removeAccountChangeListener(listener);
	}

	@Override
	public void addDiscordAccountUnlinkListener(Consumer<String> listener) {
		accounts.addDiscordAccountUnlinkListener(listener);
	}

	@Override
	public void removeDiscordAccountUnlinkListener(Consumer<String> listener) {
		accounts.removeDiscordAccountUnlinkListener(listener);
	}

	private static LinkedAccount adapt(Account account) {
		if (account == null) {
			return null;
		}
		return new LinkedAccount(
				account.id(),
				account.nickname(),
				account.links().stream()
						.map(link -> new AccountStore.Identity(link.platform(), link.externalId()))
						.toList(),
				account.roles().stream()
						.map(role -> new AccountStore.RoleAssignment(role.serverId(), role.roleId()))
						.toList());
	}

	private String storedScope(String scope) {
		return CentralServerScope.toStoredScope(scope, centralServerId);
	}
}
