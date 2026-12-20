package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.stores.AccountRepository;
import eu.hexasis.baseline.central.stores.AccountRepositoryFactory;
import eu.hexasis.baseline.central.stores.SqliteAccountRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

final class AccountRepositoryFactoryTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-DI-001")
	void selectsTheRegisteredSqliteRuntimeProvider() throws Exception {
		try (AccountRepository repository = AccountRepositoryFactory.openDefault(
				temporaryDirectory.resolve("repository-provider.sqlite"))) {
			assertInstanceOf(SqliteAccountRepository.class, repository);
		}
	}
}