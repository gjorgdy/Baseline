package eu.hexasis.baseline.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class BaselineRoleReferenceTest {
	@Test
	@Tag("TestID:VCS-UT-DRL-002")
	void parsesScopedAndGlobalRoleReferencesUsingSlashFormat() {
		assertEquals(new BaselineRoleReference("survival", "moderator"),
				BaselineRoleReference.parse("survival/moderator"));
		BaselineRoleReference globalRole = BaselineRoleReference.parse("*/member");
		assertNull(globalRole.serverId());
		assertEquals("member", globalRole.roleId());
		assertEquals("*/member", BaselineRoleReference.format(globalRole.serverId(), globalRole.roleId()));

		assertThrows(IllegalArgumentException.class, () -> BaselineRoleReference.parse("survival:moderator"));
	}

	@Test
	@Tag("TestID=VCS-UT-DRL-003")
	void treatsTheCentralServerIdAsTheCanonicalGlobalScope() {
		BaselineRoleReference role = BaselineRoleReference.parse("central-hub/member", "central-hub");
		assertNull(role.serverId());
		assertEquals("central-hub/member", BaselineRoleReference.format(
				role.serverId() == null ? "central-hub" : role.serverId(), role.roleId()));

		BaselineChannelReference channel = BaselineChannelReference.parse(
				"central-hub/general", "baseline/general", "central-hub");
		assertNull(channel.serverId());
		assertEquals("central-hub/general", channel.format("central-hub"));
	}
}