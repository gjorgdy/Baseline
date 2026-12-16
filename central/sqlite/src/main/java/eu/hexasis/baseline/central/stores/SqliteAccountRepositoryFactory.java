package eu.hexasis.baseline.central.stores;

import java.nio.file.Path;
import java.sql.SQLException;

/** Opens SQLite-backed account repositories for the Central application. */
public final class SqliteAccountRepositoryFactory implements AccountRepositoryFactory {
	@Override
	public AccountRepository open(Path dataLocation) throws SQLException {
		return new SqliteAccountRepository(dataLocation);
	}
}