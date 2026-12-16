package eu.hexasis.baseline.central.stores;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ServiceLoader;

/** Service-provider contract for opening the configured persistence implementation. */
public interface AccountRepositoryFactory {
	/**
	 * Opens a repository for the supplied data location.
	 *
	 * @param dataLocation path or other location understood by this repository provider
	 * @return an open account repository
	 * @throws SQLException if the repository cannot be opened or initialized
	 */
	AccountRepository open(Path dataLocation) throws SQLException;

	/**
	 * Loads and opens the single repository provider available on the runtime classpath.
	 *
	 * @param dataLocation path or other location passed to the selected provider
	 * @return an open account repository
	 * @throws IllegalArgumentException if {@code dataLocation} is {@code null}
	 * @throws SQLException if no provider or multiple providers are available, or if opening fails
	 */
	static AccountRepository openDefault(Path dataLocation) throws SQLException {
		if (dataLocation == null) {
			throw new IllegalArgumentException("Database path must not be null");
		}
		var providers = ServiceLoader.load(AccountRepositoryFactory.class).iterator();
		if (!providers.hasNext()) {
			throw new SQLException("No account repository provider is available");
		}
		AccountRepositoryFactory provider = providers.next();
		if (providers.hasNext()) {
			throw new SQLException("More than one account repository provider is available");
		}
		return provider.open(dataLocation);
	}
}