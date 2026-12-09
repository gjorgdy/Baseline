package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.stats.BaselineStatistics;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AdminCommandsTest {
	@Test
	@Tag("TestID=VCS-UT-DCC-001")
	void registersFixedRootCommandsRegardlessOfServerCount() {
		List<SlashCommandData> commands = AdminCommands.commandDefinitions();

		assertEquals(List.of("baseline", "stats", "server"),
				commands.stream().map(SlashCommandData::getName).toList());
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-006")
	void sharedServerCommandsRequireAnAutocompleteServerSelection() {
		List<SubcommandData> baselineCommands = AdminCommands.baselineCommand().getSubcommandGroups().get(0)
				.getSubcommands();
		List<String> baselineLinkOptions = baselineCommands.get(0).getOptions().stream()
				.map(option -> option.getName()).toList();
		List<String> baselineUnlinkOptions = baselineCommands.get(1).getOptions().stream()
				.map(option -> option.getName()).toList();

		List<SubcommandData> serverCommands = AdminCommands.serverCommand().getSubcommandGroups().get(0)
				.getSubcommands();
		List<String> serverLinkOptions = serverCommands.get(0).getOptions().stream()
				.map(option -> option.getName()).toList();
		List<String> serverUnlinkOptions = serverCommands.get(1).getOptions().stream()
				.map(option -> option.getName()).toList();
		List<String> serverListOptions = serverCommands.get(2).getOptions().stream()
				.map(option -> option.getName()).toList();

		assertEquals(List.of("baseline-channel", "discord-channel"), baselineLinkOptions);
		assertEquals(List.of("baseline-channel"), baselineUnlinkOptions);
		assertEquals(List.of("server-id", "discord-channel"), serverLinkOptions);
		assertEquals(List.of("server-id"), serverUnlinkOptions);
		assertEquals(List.of("server-id"), serverListOptions);
		assertTrue(serverCommands.stream().flatMap(command -> command.getOptions().stream())
				.filter(option -> option.getName().equals("server-id")).allMatch(option -> option.isAutoComplete()));
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-012")
	void serverAutocompleteSearchesDisplayNamesAndSupportsLongIdsWithinDiscordLimits() {
		String longServerId = "a".repeat(120);
		Map<String, String> servers = IntStream.range(0, 130).boxed()
				.collect(Collectors.toMap(index -> "server-" + index, index -> "Production node " + index));
		servers.put(longServerId, "Long named production server");

		List<Command.Choice> matching = AdminCommands.availableServerChoices(servers, "LONG NAMED");
		List<Command.Choice> capped = AdminCommands.availableServerChoices(servers, "");

		assertEquals(1, matching.size());
		assertTrue(matching.get(0).getName().length() <= 100);
		assertEquals(longServerId,
				AdminCommands.serverIdForSelection(servers, matching.get(0).getAsString()));
		assertEquals(25, capped.size());
		assertThrows(IllegalArgumentException.class,
				() -> AdminCommands.serverIdForSelection(servers, "unknown-selection"));
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-011")
	void accountCommandsSupportUuidAndUsernameLinking() {
		List<SubcommandData> accountCommands = AdminCommands.baselineCommand().getSubcommandGroups().get(1)
				.getSubcommands();

		assertEquals(List.of("link", "link-username", "unlink"),
				accountCommands.stream().map(SubcommandData::getName).toList());
		assertEquals(List.of("discord-user", "minecraft-username"),
				accountCommands.get(1).getOptions().stream().map(option -> option.getName()).toList());
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-007")
	void baselineChannelAndRoleOptionsEnableAutocomplete() {
		List<SubcommandData> channelCommands = AdminCommands.baselineCommand().getSubcommandGroups().get(0)
				.getSubcommands();
		assertTrue(channelCommands.get(0).getOptions().get(0).isAutoComplete());
		assertTrue(channelCommands.get(1).getOptions().get(0).isAutoComplete());

		List<SubcommandData> roleCommands = AdminCommands.baselineCommand().getSubcommandGroups().get(2)
				.getSubcommands();
		assertTrue(roleCommands.get(0).getOptions().get(0).isAutoComplete());
		assertTrue(roleCommands.get(1).getOptions().get(0).isAutoComplete());
		assertTrue(roleCommands.get(2).getOptions().stream().allMatch(option -> option.isAutoComplete()));
		assertTrue(roleCommands.get(3).getOptions().get(0).isAutoComplete());
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-008")
	void autocompleteProvidesNetworkAndRegisteredServerChannels() {
		assertEquals(List.of("baseline/general", "modded-a/general", "modded-b/general", "survival/general"),
				AdminCommands.availableBaselineChannels(
						Map.of("survival", "Survival", "modded-a", "Modded A", "modded-b", "Modded B"),
						"baseline/general"));
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-009")
	void autocompleteMatchesRoleReferencesAndCapsDiscordChoices() {
		List<String> roles = AdminCommands.availableRoleReferences(List.of(
				new BaselineRoleReference(null, "member"),
				new BaselineRoleReference("survival", "helper")));

		assertEquals(List.of("survival/helper"), AdminCommands.matchingSuggestions(roles, "HELP"));
		assertEquals(25, AdminCommands.matchingSuggestions(
				java.util.stream.IntStream.range(0, 30).mapToObj(index -> "role-" + index).toList(), "role").size());
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-010")
	void statsCommandUsesACompactEmbedAndReservesItsCommandName() {
		MessageEmbed embed = AdminCommands.statisticsEmbed(new BaselineStatistics(8, 3, 5, 2));

		assertEquals("stats", AdminCommands.statisticsCommand().getName());
		assertEquals("Baseline integration statistics", embed.getTitle());
		assertEquals(List.of("Linked accounts", "Linked channels", "Linked roles", "Parent roles"),
				embed.getFields().stream().map(MessageEmbed.Field::getName).toList());
		assertEquals(List.of("8", "3", "5", "2"),
				embed.getFields().stream().map(MessageEmbed.Field::getValue).toList());
		assertTrue(AdminCommands.serverCommand().getName().equals("server"));
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-002")
	void serverChannelUsesItsIdAndGlobalGeneralName() {
		assertEquals("survival/all", AdminCommands.localChannel("survival", "community/all"));
		assertEquals("creative/all", AdminCommands.localChannel("creative", "community/all"));
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-003")
	void serverChannelGroupOffersLinkUnlinkAndList() {
		List<String> subcommands = AdminCommands.serverCommand().getSubcommandGroups().get(0)
				.getSubcommands().stream().map(SubcommandData::getName).toList();

		assertEquals(List.of("link", "unlink", "list"), subcommands);
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-004")
	void channelMappingsAreListedInBaselineChannelOrder() {
		Map<String, AccountStore.ChannelMapping> mappings = Map.of(
				"survival/general", new AccountStore.ChannelMapping("222", null, null),
				"baseline/general", new AccountStore.ChannelMapping("111", null, null));

		assertEquals(List.of("Discord channel mappings:\n`baseline/general` → <#111>\n`survival/general` → <#222>"),
				AdminCommands.channelMappingPages(mappings, channelId -> "<#" + channelId + ">"));
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-005")
	void emptyChannelMappingsProduceHelpfulListMessage() {
		assertEquals(List.of("No Discord channel mappings are configured."),
				AdminCommands.channelMappingPages(Map.of(), channelId -> channelId));
	}
}