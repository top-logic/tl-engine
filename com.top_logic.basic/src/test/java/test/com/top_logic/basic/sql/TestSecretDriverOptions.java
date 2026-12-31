/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic.sql;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import javax.sql.DataSource;

import org.h2.jdbcx.JdbcDataSource;

import junit.framework.Test;

import test.com.top_logic.basic.config.AbstractTypedConfigurationTestCase;
import test.com.top_logic.basic.credential.FixedSecretSource;
import test.com.top_logic.basic.credential.SecretAssertions;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.ConfigurationEncryption;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.credential.FileSecretSource;
import com.top_logic.basic.credential.NamedSecretSource;
import com.top_logic.basic.credential.OptionalSecretConfig;
import com.top_logic.basic.credential.SecretPhase;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.sql.AbstractConfiguredConnectionPoolBase.DataSourceConfig;
import com.top_logic.basic.sql.AbstractConfiguredConnectionPoolBase.DataSourceConfig.EncryptedDriverOption;
import com.top_logic.basic.sql.DefaultDataSourceFactory;
import com.top_logic.basic.sql.LoggingDataSourceFactory;
import com.top_logic.basic.sql.LoggingDataSourceProxy;
import com.top_logic.basic.sql.SecretOptionsDataSource;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.vars.VariableExpander;

/**
 * Tests the database password given as {@link EncryptedDriverOption} with a secret source: the
 * attribute forms, the reference to an environment variable read at each new connection, and the
 * written form of the configuration.
 */
@SuppressWarnings("javadoc")
public class TestSecretDriverOptions extends AbstractTypedConfigurationTestCase {

	private static final String ROOT_TAG = "config";

	/** The system property holding the password in the tests referencing a variable. */
	private static final String VARIABLE = "test_secret_driver_options_password";

	private static final String ALIAS = "%TEST_SECRET_DRIVER_OPTIONS_PASSWD%";

	/** A secret that is never set. */
	private static final String UNDEFINED = "test_secret_driver_options_undefined";

	/** An optional driver option holding the secret {@link #UNDEFINED}. */
	private static final String UNDEFINED_OPTION = "trustStorePassword";

	private static final String USER = "sa";

	private static final String PASSWORD_OPTION = "password";

	private static final String PASSWORD = "first-password";

	private static final String ROTATED_PASSWORD = "second-password";

	private static int _databaseCounter;

	public interface Config extends ConfigurationItem {

		String DATA_SOURCE = "data-source";

		@Name(DATA_SOURCE)
		@ItemDefault
		@ImplementationClassDefault(DefaultDataSourceFactory.class)
		DataSourceConfig getDataSource();

	}

	private String _url;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_url = "jdbc:h2:mem:TestSecretDriverOptions" + (++_databaseCounter) + ";DB_CLOSE_DELAY=-1";
	}

	@Override
	protected void tearDown() throws Exception {
		System.clearProperty(VARIABLE);
		super.tearDown();
	}

	/** A password from an environment variable is read each time a connection is opened. */
	public void testEnvironmentPasswordRotation() throws Exception {
		System.setProperty(VARIABLE, PASSWORD);
		DataSource dataSource = dataSource(read(config("", environmentPassword())));
		assertTrue(dataSource instanceof SecretOptionsDataSource);

		assertRotation(dataSource);
	}

	/** Through a {@link LoggingDataSourceFactory}, a rotated password is used as well. */
	public void testEnvironmentPasswordRotationLogging() throws Exception {
		System.setProperty(VARIABLE, PASSWORD);
		DataSource dataSource = dataSource(read(config(
			" class='" + LoggingDataSourceFactory.class.getName() + "'", environmentPassword())));
		assertTrue(dataSource instanceof LoggingDataSourceProxy);

		assertRotation(dataSource);
	}

	/** A password encrypted in the authenticated format in the variable is decrypted. */
	public void testEnvironmentPasswordEncrypted() throws Exception {
		System.setProperty(VARIABLE, ConfigurationEncryption.encrypt(PASSWORD));
		assertEquals(PASSWORD, driverOptions(config("", environmentPassword())).getProperty(PASSWORD_OPTION));
		assertConnects(read(config("", environmentPassword())));
	}

	/**
	 * A password in the variable in the authenticated format that cannot be decrypted fails the
	 * connection with a message naming the variable, not the value.
	 */
	public void testEnvironmentPasswordEncryptedInvalid() throws Exception {
		String invalid = ConfigurationEncryption.AUTHENTICATED_PREFIX + "not-a-cipher-text";
		System.setProperty(VARIABLE, invalid);
		try {
			driverOptions(config("", environmentPassword()));
			fail("Undecryptable password accepted.");
		} catch (I18NRuntimeException ex) {
			assertEquals(com.top_logic.basic.credential.I18NConstants.ERROR_SECRET_VARIABLE_NOT_DECRYPTABLE__NAME
				.fill(VARIABLE), ex.getErrorKey());
			for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
				String message = cause.getMessage();
				assertTrue("Value in message: " + message, message == null || !message.contains(invalid));
			}
		}
	}

	/**
	 * A variable that is no longer defined leaves the password out: the database refuses the
	 * login, and the message does not contain the password.
	 */
	public void testEnvironmentPasswordUndefined() throws Exception {
		System.setProperty(VARIABLE, PASSWORD);
		DataSource dataSource = dataSource(read(config("", environmentPassword())));
		try (Connection connection = dataSource.getConnection()) {
			assertConnected(connection);

			System.clearProperty(VARIABLE);
			try (Connection other = dataSource.getConnection()) {
				fail("Connection opened without password.");
			} catch (SQLException ex) {
				assertFalse(ex.getMessage(), ex.getMessage().contains(PASSWORD));
			}
			shutdown(connection);
		}
	}

	/** A named secret that is not set leaves its option out of the driver options. */
	public void testAbsentOptionLeftOut() throws Exception {
		System.setProperty(VARIABLE, PASSWORD);
		Properties options = driverOptions(config("", environmentPassword() + namedOption(UNDEFINED_OPTION, UNDEFINED)));
		assertEquals(PASSWORD, options.getProperty(PASSWORD_OPTION));
		assertFalse("Absent secret passed: " + options, options.containsKey(UNDEFINED_OPTION));
	}

	/** The absence of a secret that is not marked as optional is a warning. */
	public void testAbsentOptionWarns() throws Exception {
		assertAbsenceLogged(Level.WARN, namedOption(UNDEFINED_OPTION, UNDEFINED));
	}

	/** The absence of an optional secret leaves its option out without a warning. */
	public void testAbsentOptionalOptionLeftOutWithoutWarning() throws Exception {
		assertAbsenceLogged(Level.INFO, optional(namedOption(UNDEFINED_OPTION, UNDEFINED)));
	}

	/**
	 * Checks that the given option holding the secret {@link #UNDEFINED} is left out, and that this
	 * is logged exactly once, with the given level.
	 */
	private void assertAbsenceLogged(Level expected, String option) throws Exception {
		CollectingLogListener log =
			new CollectingLogListener(Set.of(Level.INFO, Level.WARN, Level.ERROR, Level.FATAL), true);
		Properties options;
		try {
			options = driverOptions(config("", option));
		} finally {
			log.deactivate();
		}
		assertFalse("Absent secret passed: " + options, options.containsKey(UNDEFINED_OPTION));

		List<LogEntry> entries = log.getLogEntries().stream()
			.filter(entry -> entry.getMessage().contains(UNDEFINED)).toList();
		assertEquals(entries.toString(), 1, entries.size());
		assertEquals(expected, entries.get(0).getPriority());
		assertTrue(entries.get(0).getMessage(), entries.get(0).getMessage().contains(UNDEFINED_OPTION));
	}

	/** The secret of an optional option is passed, if it is set. */
	public void testPresentOptionalOptionPassed() throws Exception {
		System.setProperty(VARIABLE, PASSWORD);
		Properties options = driverOptions(config("", optional(environmentPassword())));
		assertEquals(PASSWORD, options.getProperty(PASSWORD_OPTION));
	}

	/** The data source asks for its secrets as needed for {@link SecretPhase#STARTUP}. */
	public void testSecretRequestedForStartup() throws Exception {
		List<SecretPhase> phases = new ArrayList<>();
		SecretSource source = phase -> {
			phases.add(phase);
			return PASSWORD;
		};
		JdbcDataSource driver = new JdbcDataSource();
		driver.setURL(_url);
		driver.setUser(USER);
		DataSource dataSource =
			new SecretOptionsDataSource(new Properties(), Map.of(PASSWORD_OPTION, source), options -> {
				driver.setPassword(options.getProperty(PASSWORD_OPTION));
				return driver;
			});
		assertEquals(List.of(SecretPhase.STARTUP), phases);

		try (Connection connection = dataSource.getConnection()) {
			assertConnected(connection);
			assertEquals(List.of(SecretPhase.STARTUP, SecretPhase.STARTUP), phases);
			shutdown(connection);
		}
	}

	/** A named secret that is set is passed as option value. */
	public void testPresentOptionPassed() throws Exception {
		System.setProperty(VARIABLE, PASSWORD);
		Properties options = driverOptions(config("", environmentPassword()));
		assertEquals(PASSWORD, options.getProperty(PASSWORD_OPTION));
	}

	/** A secret that is present but cannot be read, e.g. an empty file, is an error. */
	public void testBrokenOptionFails() throws Exception {
		assertBrokenOptionFails(false);
	}

	/** An optional secret that is present but cannot be read is an error as well. */
	public void testBrokenOptionalOptionFails() throws Exception {
		assertBrokenOptionFails(true);
	}

	private void assertBrokenOptionFails(boolean optional) throws Exception {
		Path file = Files.createTempFile("TestSecretDriverOptions", ".secret");
		try {
			Files.write(file, " \n".getBytes(StandardCharsets.UTF_8));
			String option = "<encrypted-option name='" + PASSWORD_OPTION + "'><value class='"
				+ FileSecretSource.class.getName() + "' path='" + file + "'/></encrypted-option>";
			try {
				driverOptions(config("", optional ? optional(option) : option));
				fail("Unreadable secret accepted.");
			} catch (I18NRuntimeException ex) {
				// Expected.
			}
		} finally {
			Files.delete(file);
		}
	}

	/** A password from a secret source given as element is used. */
	public void testFixedPassword() throws Exception {
		assertConnects(read(config("", fixedOption(PASSWORD))));
	}

	/** A password given as attribute value is rejected without reporting it. */
	public void testAttributeRejected() {
		assertRejected(attributeOption(PASSWORD), PASSWORD);
	}

	/** An encrypted password given as attribute value is rejected without reporting it. */
	public void testEncryptedAttributeRejected() {
		String encrypted = ConfigurationEncryption.encrypt(PASSWORD);
		assertRejected(attributeOption(encrypted), encrypted);
	}

	/** A password given as alias in the attribute value is rejected without reporting it. */
	public void testAliasAttributeRejected() {
		VariableExpander expander = new VariableExpander();
		AliasManager.putVariable(expander, ALIAS, PASSWORD);
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestSecretDriverOptions.class);
		SecretAssertions.assertSecretRejected(() -> {
			ConfigurationReader reader = new ConfigurationReader(context, getDescriptors());
			reader.setVariableExpander(expander);
			reader.setSource(CharacterContents.newContent(config("", attributeOption(ALIAS))));
			reader.read();
			context.checkErrors();
		}, PASSWORD);
	}

	private void assertRejected(String option, String secret) {
		SecretAssertions.assertSecretRejected(() -> read(config("", option)), secret);
	}

	/** An encrypted option without value is passed as empty value. */
	public void testEmptyPassword() throws Exception {
		Config config = read(config("", "<encrypted-option name='" + PASSWORD_OPTION + "'/>"));
		DataSource dataSource = dataSource(config);
		assertFalse("No secret to read.", dataSource instanceof SecretOptionsDataSource);
		try (Connection connection = dataSource.getConnection()) {
			assertConnected(connection);
			shutdown(connection);
		}
	}

	/** A reference to a named secret is written as element without class holding only the name. */
	public void testWriteEnvironmentPassword() throws Exception {
		System.setProperty(VARIABLE, PASSWORD);
		Config config = read(config("", environmentPassword()));

		String xml = toXML(config);
		assertFalse("Password written: " + xml, xml.contains(PASSWORD));
		assertTrue("Not written in short form: " + xml, xml.contains("<value name=\"" + VARIABLE + "\""));

		Config copy = (Config) fromXML(xml);
		assertTrue(password(copy) instanceof NamedSecretSource.Config);
		assertEquals(xml, toXML(copy));
		assertConnects(copy);
	}

	private void assertRotation(DataSource dataSource) throws SQLException {
		try (Connection connection = dataSource.getConnection()) {
			assertConnected(connection);
			try (Statement statement = connection.createStatement()) {
				statement.execute("ALTER USER " + USER + " SET PASSWORD '" + ROTATED_PASSWORD + "'");
			}

			try (Connection stale = dataSource.getConnection()) {
				fail("Connection opened with the replaced password.");
			} catch (SQLException ex) {
				// Expected: the variable still holds the replaced password.
			}

			System.setProperty(VARIABLE, ROTATED_PASSWORD);
			try (Connection rotated = dataSource.getConnection()) {
				assertConnected(rotated);
			}
			assertConnected(connection);
			shutdown(connection);
		}
	}

	private void assertConnects(Config config) throws Exception {
		DataSource dataSource = dataSource(config);
		try (Connection connection = dataSource.getConnection()) {
			assertConnected(connection);

			// The database was created with the given password, a different one is refused.
			DataSource sameDatabase = dataSource(read(config("", fixedOption("other"))));
			try (Connection other = sameDatabase.getConnection()) {
				fail("Connection opened with a wrong password.");
			} catch (SQLException ex) {
				// Expected.
			}
			shutdown(connection);
		}
	}

	private static void assertConnected(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			assertTrue(statement.execute("SELECT 1"));
		}
	}

	/**
	 * Drops the in-memory database, that is kept open between connections (DB_CLOSE_DELAY=-1) so
	 * that each connection checks the password the database was created with.
	 */
	private static void shutdown(Connection connection) throws SQLException {
		try (Statement statement = connection.createStatement()) {
			statement.execute("SHUTDOWN");
		}
	}

	private static PolymorphicConfiguration<? extends SecretSource> password(Config config) {
		return ((EncryptedDriverOption) config.getDataSource().getDriverOptions().get(PASSWORD_OPTION)).getValue();
	}

	private DataSource dataSource(Config config) throws ConfigurationException {
		return SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(config.getDataSource())
			.createDataSource(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY);
	}

	private String config(String dataSourceAttributes, String passwordOption) {
		return "<" + ROOT_TAG + "><" + Config.DATA_SOURCE + dataSourceAttributes + ">"
			+ "<driver-class>org.h2.jdbcx.JdbcDataSource</driver-class>"
			+ "<options>"
			+ "<option name='url' value='" + _url + "'/>"
			+ "<option name='user' value='" + USER + "'/>"
			+ passwordOption
			+ "</options>"
			+ "</" + Config.DATA_SOURCE + "></" + ROOT_TAG + ">";
	}

	private static String environmentPassword() {
		return "<encrypted-option name='" + PASSWORD_OPTION + "'><value name='" + VARIABLE + "'/></encrypted-option>";
	}

	private static String namedOption(String option, String secret) {
		return "<encrypted-option name='" + option + "'><value name='" + secret + "'/></encrypted-option>";
	}

	/** Marks the given <code>encrypted-option</code> as {@link OptionalSecretConfig#isOptional() optional}. */
	private static String optional(String option) {
		String tag = "<encrypted-option ";
		assertTrue(option, option.startsWith(tag));
		return tag + OptionalSecretConfig.OPTIONAL + "='true' " + option.substring(tag.length());
	}

	/**
	 * The driver options the data source of the given configuration is created with.
	 */
	private Properties driverOptions(String xml) throws Exception {
		Config config = read(xml);
		Properties[] result = { null };
		DefaultDataSourceFactory.createDataSource(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			config.getDataSource(), options -> {
				result[0] = options;
				return new JdbcDataSource();
			});
		return result[0];
	}

	private static String fixedOption(String password) {
		return "<encrypted-option name='" + PASSWORD_OPTION + "'>"
			+ FixedSecretSource.element(EncryptedDriverOption.VALUE, password) + "</encrypted-option>";
	}

	private static String attributeOption(String value) {
		return "<encrypted-option name='" + PASSWORD_OPTION + "' " + EncryptedDriverOption.VALUE + "='" + value
			+ "'/>";
	}

	@Override
	protected Map<String, ConfigurationDescriptor> getDescriptors() {
		return Collections.singletonMap(ROOT_TAG, TypedConfiguration.getConfigurationDescriptor(Config.class));
	}

	public static Test suite() {
		return suite(TestSecretDriverOptions.class, SecretStoreService.Module.INSTANCE);
	}

}
