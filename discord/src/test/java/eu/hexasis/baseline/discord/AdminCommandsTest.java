package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class AdminCommandsTest {
	@Test
	@Tag("TestID=VCS-UT-DCC-001")
	void serverCommandNamesNormalizeDisplayNamesAndAvoidCollisions() {
		Map<String, String> commandNames = AdminCommands.serverCommandNames(Map.of(
				"network", "Baseline",
				"survival", "Survival Server",
				"survival-2", "Survival Server"));

		assertEquals(Map.of(
				"baseline-2", "network",
				"survival-server", "survival",
				"survival-server-2", "survival-2"), commandNames);
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-002")
	void serverChannelUsesItsConfiguredScopeAndGlobalGeneralName() {
		Map<String, String> serverScopes = Map.of("survival", "vanilla");

		assertEquals("vanilla/all", AdminCommands.localChannel("survival", serverScopes, "community/all"));
		assertEquals("creative/all", AdminCommands.localChannel("creative", serverScopes, "community/all"));
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-003")
	void serverChannelGroupOffersLinkUnlinkAndList() {
		List<String> subcommands = AdminCommands.serverCommand("survival").getSubcommandGroups().get(0)
				.getSubcommands().stream().map(SubcommandData::getName).toList();

		assertEquals(List.of("link", "unlink", "list"), subcommands);
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-004")
	void channelMappingsAreListedInBaselineChannelOrder() {
		Map<String, AccountStore.ChannelMapping> mappings = Map.of(
				"vanilla/general", new AccountStore.ChannelMapping("222", null, null),
				"baseline/general", new AccountStore.ChannelMapping("111", null, null));

		assertEquals(List.of("Discord channel mappings:\n`baseline/general` → <#111>\n`vanilla/general` → <#222>"),
				AdminCommands.channelMappingPages(mappings, channelId -> "<#" + channelId + ">"));
	}

	@Test
	@Tag("TestID=VCS-UT-DCC-005")
	void emptyChannelMappingsProduceHelpfulListMessage() {
		assertEquals(List.of("No Discord channel mappings are configured."),
				AdminCommands.channelMappingPages(Map.of(), channelId -> channelId));
	}
}