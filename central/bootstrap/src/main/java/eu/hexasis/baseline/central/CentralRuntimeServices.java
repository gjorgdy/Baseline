package eu.hexasis.baseline.central;

import eu.hexasis.baseline.admin.AdminPanel;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.discord.Integration;

import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

record CentralRuntimeServices(
		Function<BaselineServer, CentralConsole> consoleFactory,
		Function<AccountService, PlayerGeolocationService> geolocationServiceFactory,
		BiFunction<BaselineServer, Consumer<List<String>>, RelaySocketServer> relayFactory,
		BiFunction<BaselineServer, RelaySocketServer, Integration> discordIntegrationFactory,
		AdminPanelFactory adminPanelFactory) {
	CentralRuntimeServices {
		Objects.requireNonNull(consoleFactory);
		Objects.requireNonNull(geolocationServiceFactory);
		Objects.requireNonNull(relayFactory);
		Objects.requireNonNull(discordIntegrationFactory);
		Objects.requireNonNull(adminPanelFactory);
	}
}