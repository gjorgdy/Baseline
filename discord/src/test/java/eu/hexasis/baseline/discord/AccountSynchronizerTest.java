package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AccountSynchronizerTest {
	@Test
	@Tag("TestID=VCS-UT-SYN-001")
	void synchronizesMappedRoleNamesAndColorsAfterTheyChange() throws Exception {
		String guildId = "123456789012345678";
		String roleId = "234567890123456789";
		AtomicReference<List<Object>> synchronizedRole = new AtomicReference<>();
		Role role = proxy(Role.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getId" -> roleId;
			case "getName" -> "Updated Moderator";
			case "getColor" -> new Color(0x12, 0x34, 0x56);
			default -> null;
		});
		Guild guild = proxy(Guild.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getRoleById" -> role;
			default -> null;
		});
		AccountStore accounts = proxy(AccountStore.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "discordRoleMappings" -> Map.of("survival/moderator", roleId);
			case "synchronizeRoleDefinition" -> {
				synchronizedRole.set(List.of(arguments));
				yield true;
			}
			default -> null;
		});
		Configuration configuration = new Configuration(false, null, guildId, Set.of(), null, null);
		Warnings warnings = new Warnings(configuration);
		try (EventTaskExecutor tasks = new EventTaskExecutor(warnings)) {
			AccountSynchronizer synchronizer = new AccountSynchronizer(
					new Context(configuration, accounts, "baseline/general", guild, warnings, tasks));

			synchronizer.synchronizeMappedRoleDefinitions();

			assertEquals(List.of("survival", "moderator", "Updated Moderator", "#123456"),
					synchronizedRole.get());
		}
	}

	@Test
	@Tag("TestID=VCS-UT-SYN-002")
	void removesAllMappedDiscordRolesFromAccountAfterUnlink() throws Exception {
		String discordId = "123456789012345678";
		Role firstMappedRole = role("234567890123456789", "Moderator");
		Role secondMappedRole = role("345678901234567890", "Supporter");
		Role unrelatedRole = role("456789012345678901", "Unmanaged");
		Member member = proxy(Member.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getId" -> discordId;
			case "getRoles" -> List.of(firstMappedRole, secondMappedRole, unrelatedRole);
			default -> null;
		});
		Member botMember = proxy(Member.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "canInteract" -> true;
			default -> null;
		});
		CountDownLatch rolesRemoved = new CountDownLatch(1);
		AtomicReference<Set<String>> removedRoleIds = new AtomicReference<>();
		Guild guild = proxy(Guild.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getSelfMember" -> botMember;
			case "retrieveMemberById" -> completedAction(method.getReturnType(), member);
			case "modifyMemberRoles" -> {
				@SuppressWarnings("unchecked")
				List<Role> roles = (List<Role>) arguments[2];
				removedRoleIds.set(roles.stream().map(Role::getId).collect(java.util.stream.Collectors.toSet()));
				yield completedAction(method.getReturnType(), null, rolesRemoved);
			}
			default -> null;
		});
		AccountStore accounts = proxy(AccountStore.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "discordRoleMappings" -> Map.of(
					"survival/moderator", "234567890123456789",
					"global/supporter", "345678901234567890");
			default -> null;
		});
		Configuration configuration = new Configuration(false, null, "567890123456789012", Set.of(), null, null);
		Warnings warnings = new Warnings(configuration);
		try (EventTaskExecutor tasks = new EventTaskExecutor(warnings)) {
			AccountSynchronizer synchronizer = new AccountSynchronizer(
					new Context(configuration, accounts, "baseline/general", guild, warnings, tasks));

			synchronizer.removeMappedRolesFromUnlinkedAccount(discordId);

			assertTrue(rolesRemoved.await(2, TimeUnit.SECONDS));
			assertEquals(Set.of("234567890123456789", "345678901234567890"), removedRoleIds.get());
		}
	}

	private static Role role(String id, String name) {
		return proxy(Role.class, (ignored, method, arguments) -> switch (method.getName()) {
			case "getId" -> id;
			case "getName" -> name;
			default -> null;
		});
	}

	private static Object completedAction(Class<?> actionType, Object result) {
		return completedAction(actionType, result, null);
	}

	private static Object completedAction(Class<?> actionType, Object result, CountDownLatch completion) {
		return proxy(actionType, (ignored, method, arguments) -> {
			if (method.getName().equals("queue") && arguments != null && arguments.length > 0) {
				@SuppressWarnings("unchecked")
				Consumer<Object> success = (Consumer<Object>) arguments[0];
				success.accept(result);
				if (completion != null) {
					completion.countDown();
				}
			}
			return null;
		});
	}

	private static <T> T proxy(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler));
	}
}