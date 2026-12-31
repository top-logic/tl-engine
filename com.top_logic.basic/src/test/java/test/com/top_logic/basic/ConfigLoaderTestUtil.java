/*
 * SPDX-FileCopyrightText: 2012 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import test.com.top_logic.basic.module.ServiceStarter;
import test.com.top_logic.basic.util.WebdirFinder;

import com.top_logic.basic.Environment;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.Logger;
import com.top_logic.basic.MultiFileManager;
import com.top_logic.basic.MultiProperties;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.XMLProperties.XMLPropertiesConfig;
import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.core.workspace.Workspace;
import com.top_logic.basic.io.RegExpFilenameFilter;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.tooling.ModuleLayoutConstants;
import com.top_logic.basic.util.Computation;
import com.top_logic.basic.util.ComputationEx2;


/**
 * A utility for tests that need to access the application configuration
 * in cases where configuration hasn't been loaded, yet.
 * This utility class can load the configuration, and unload it again afterwards.
 * 
 * The configuration loaded is the test configuration of the application,
 * as this utility is meant to be used by tests only.
 * 
 * @author     <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public class ConfigLoaderTestUtil {
	
	/** @see #useTestConfiguration(boolean) */
	private boolean withTestConfig = true;

	private static final RegExpFilenameFilter TEST_CONFIG_FILENAME_FILTER =
		new RegExpFilenameFilter(".*\\.test\\.xml");

	/**
	 * Name of the optional file in the test configuration folder of a module that lists
	 * configurations required by the tests of this module only, one resource name per line.
	 *
	 * <p>
	 * In contrast to the entries of {@link ModuleLayoutConstants#META_CONF_RESOURCE}, the listed
	 * configurations do not affect the tests of other modules that use the test classes of the module.
	 * </p>
	 */
	public static final String TEST_CONF_NAME = "testConf.txt";

	/**
	 * Name of the environment or system variable with the H2 database to run the tests on instead of
	 * one in memory, e.g. <code>./tmp/h2</code>.
	 *
	 * <p>
	 * If it is set, the test run creates the database with the user and the password a local start of
	 * the application opens its development database with.
	 * </p>
	 */
	public static final String H2_SCHEMA_TEST_VARIABLE = "h2_schema_test";

	private static File applicationRoot;
	
	/**
	 * Singleton {@link ConfigLoaderTestUtil} instance.
	 */
	public static final ConfigLoaderTestUtil INSTANCE = new ConfigLoaderTestUtil();
	
	private XMLPropertiesConfig previousConfig = null;
	
	private ServiceStarter _threadContextStarter = new ServiceStarter(ThreadContextManager.Module.INSTANCE);
	
	private boolean _active = false;
	
	private boolean failed = false;

	private ConfigLoaderTestUtil() {
		/* Private singleton constructor */
	}
	
	/**
	 * The root directory of the current web application.
	 * 
	 * <p>
	 * If the current web application consists of multiple stacked modules, the
	 * directory of the top-level module is returned.
	 * </p>
	 */
	public static synchronized File getApplicationRoot() {
		if (applicationRoot == null) {
			applicationRoot = WebdirFinder.INSTANCE.findWebDir();
		}
		return applicationRoot;
	}
	
	/**
	 * The test configuration fragment that is loaded additionally to the configurations named in
	 * {@link ModuleLayoutConstants#META_CONF_RESOURCE}.
	 */
	public static Maybe<String> getTestConfiguration() {
		Maybe<File> testFolder = getTestWebapp();
		if (!testFolder.hasValue()) {
			return Maybe.none();
		}
		File testConfigDir = new File(testFolder.get(), ModuleLayoutConstants.CONF_PATH);
		if (!testConfigDir.exists()) {
			return Maybe.none();
		}
		File[] configFiles = testConfigDir.listFiles(TEST_CONFIG_FILENAME_FILTER);
		if (configFiles.length == 0) {
			return Maybe.none();
		}
		if (configFiles.length > 1) {
			throw new RuntimeException("Multiple test configurations found: " + Arrays.toString(configFiles));
		}
		return Maybe.toMaybe(configFiles[0].getName());
	}
	
	/**
	 * The configurations listed in {@link #TEST_CONF_NAME} of the current module.
	 */
	private static List<String> getOwnTestConfigurations() {
		Maybe<File> testFolder = getTestWebapp();
		if (!testFolder.hasValue()) {
			return Collections.emptyList();
		}
		File testConf = new File(new File(testFolder.get(), ModuleLayoutConstants.CONF_PATH), TEST_CONF_NAME);
		if (!testConf.exists()) {
			return Collections.emptyList();
		}
		try {
			return Files.readAllLines(testConf.toPath()).stream()
				.map(String::strip)
				.filter(line -> !line.isEmpty() && !line.startsWith("#"))
				.toList();
		} catch (IOException ex) {
			throw new RuntimeException("Cannot read '" + testConf + "'.", ex);
		}
	}

	/**
	 * Returns the folder of the test web application.
	 */
	public static Maybe<File> getTestWebapp() {
		File webappDirDir = new File(getApplicationRoot(), ModuleLayoutTestConstants.PATH_TO_TEST_WEB_APPLICATION);
		if (!webappDirDir.exists()) {
			return Maybe.none();
		}
		return Maybe.toMaybe(webappDirDir);
	}

	/**
	 * Loads the configuration, runs the given {@link Computation}, and unloads the configuration
	 * again. If the computation fails, the configuration is unloaded and a RuntimeException is
	 * thrown.
	 */
	public <T, E1 extends Throwable, E2 extends Throwable> T runWithLoadedConfig(ComputationEx2<T, E1, E2> computation)
			throws E1, E2 {
		if (_active) {
			return computation.run();
		} else {
			loadConfig();
			try {
				return computation.run();
			} finally {
				unloadConfig();
			}
		}
	}

	private String message(Throwable error) {
		String message = error.getMessage();

		// E.g. NullPointerException has no message!
		return message != null ? message : error.getClass().getName();
	}
	
	/**
	 * Usage discouraged. If possible, please use {@link #runWithLoadedConfig(ComputationEx2)}
	 * instead.
	 * 
	 * Loads the configuration. Make sure, you call {@link #unloadConfig()}, if you call this
	 * method. (For example in a 'finally' block.)
	 */
	public synchronized void loadConfig() {
		if (failed) {
			String errorMessage = "Loading configuration has failed before."
				+ " It's unclear in what state the configuration currently is."
				+ " Therefore, loading it is no longer possible.";
			throw new IllegalStateException(errorMessage);
		}
		if (_active) {
			throw new IllegalStateException("The configuration is already loaded.");
		}
		try {
			_active = true;
			loadConfigUnprotected();
		} catch (Throwable error) {
			failed = true;
			String loggerMessage = "Loading configuration failed! Therefore: Unloading configuration. Error message: "
				+ message(error);
			Logger.error(loggerMessage, error, ConfigLoaderTestUtil.class);
			
			unloadConfig();
			
			String exceptionMessage = "Loading configuration failed! Therefore: Unloaded configuration. Error message: "
				+ message(error);
			throw new RuntimeException(exceptionMessage, error);
		}
	}
	
	/**
	 * Usage discouraged. If possible, please use {@link #runWithLoadedConfig(ComputationEx2)}
	 * instead.
	 * 
	 * Unloads the configuration after it has been loaded with {@link #loadConfig()}.
	 */
	public synchronized void unloadConfig() {
		try {
			if (!_active) {
				throw new IllegalStateException("Configuration should be unloaded, but isn't loaded!");
			}
			_active = false;
			unloadConfigUnprotected();
		} catch (Throwable error) {
			failed = true;
			String errorMessage = "Unloading configuration failed. Error message: " + message(error);
			throw new RuntimeException(errorMessage, error);
		}
	}
	
	private void loadConfigUnprotected() {
		setupFileManager();
		setupConfiguration();
	}
	
	private void setupConfiguration() {
		try {
			if (XMLProperties.exists()) {
				previousConfig = XMLProperties.Module.INSTANCE.config();
			}

			XMLPropertiesConfig.setGlobalOverlay(additionalTestConfigNames());
			MultiProperties.restartWithConfig(null);

			_threadContextStarter.startService();
		}
		catch (Exception exception) {
			throw new RuntimeException(exception);
		}
	}

	/**
	 * The names of the test-only configuration fragments to overlay onto the application
	 * configuration: the configurations of {@link #TEST_CONF_NAME}, the testing connection pool, the
	 * database-specific settings for the drivers on the class path, and the application's test
	 * configuration.
	 *
	 * <p>
	 * These are installed as a process-global overlay via
	 * {@link XMLPropertiesConfig#setGlobalOverlay(List)} rather than by rewriting
	 * {@link ModuleLayoutConstants#META_CONF_NAME} on disk. Rewriting the file is racy on a
	 * workspace shared between concurrent CI runs; the overlay achieves the same effect in memory.
	 * Unlike overlaying only the {@link XMLPropertiesConfig} produced here, the global overlay is
	 * applied on every configuration reload in the process, so it survives a configuration restart
	 * driven by the application start-up (which builds a fresh {@link XMLPropertiesConfig} without
	 * additional content), just as the on-disk fragments did.
	 * </p>
	 */
	private List<String> additionalTestConfigNames() {
		List<String> names = new ArrayList<>();
		if (withTestConfig) {
			names.addAll(getOwnTestConfigurations());
		}
		addConfigFile(names, "testingConnectionPool.xml");

		addDBConfigFile(names, "com.mysql.cj.jdbc.MysqlConnectionPoolDataSource", "test-with-mysql.xml");
		addDBConfigFile(names, "org.h2.jdbcx.JdbcDataSource", "test-with-h2.xml");
		if (Environment.getSystemPropertyOrEnvironmentVariable(H2_SCHEMA_TEST_VARIABLE, null) != null) {
			addDBConfigFile(names, "org.h2.jdbcx.JdbcDataSource", "test-with-h2-file.xml");
		}
		addDBConfigFile(names, "oracle.jdbc.pool.OracleConnectionPoolDataSource", "test-with-oracle19.xml");
		addDBConfigFile(names, "com.ibm.db2.jcc.DB2SimpleDataSource", "test-with-db2.xml");
		addDBConfigFile(names, "com.microsoft.sqlserver.jdbc.SQLServerDataSource", "test-with-mssql.xml");
		addDBConfigFile(names, "org.postgresql.ds.PGSimpleDataSource", "test-with-postgresql.xml");

		if (withTestConfig) {
			Maybe<String> testConfig = getTestConfiguration();
			if (testConfig.hasValue()) {
				names.add(testConfig.get());
			}
		}

		return names;
	}

	private void addDBConfigFile(List<String> additionalFiles, String dataSourceClassName, String filename) {
		try {
			if (Class.forName(dataSourceClassName) != null) {
				addConfigFile(additionalFiles, filename);
			}
		} catch (ClassNotFoundException exception) {
			// Class not found. Skip.
		}
	}

	private void addConfigFile(List<String> additionalFiles, String name) {
		additionalFiles.add(name);
	}

	private void setupFileManager() {
		List<Path> webappPaths = ScratchDirectory.withOverlay(Workspace.applicationModules());
		FileManager fileManager = MultiFileManager.createMultiFileManager(webappPaths);
		FileManager.setInstance(fileManager);
	}

	/**
	 * Whether the given web application is the
	 * {@link ModuleLayoutConstants#DEPLOY_LOCAL_FOLDER_NAME local} web application of the module.
	 */
	public static boolean isLocalWebApp(Path webappPath) {
		Path root = webappPath.getParent();
		if (root == null) {
			// Happens in a ZIP file system, where the webapp path is already the root of the
			// filesystem.
			return false;
		}
		return root.getFileName().toString().equals(ModuleLayoutConstants.DEPLOY_LOCAL_FOLDER_NAME)
			&& root.getParent().getFileName().toString().equals(ModuleLayoutConstants.DEPLOY_FOLDER_NAME);
	}

	/**
	 * Whether the given web application is the
	 * {@link ModuleLayoutConstants#DEPLOY_PRIVATE_FOLDER_NAME private} web application of the
	 * module.
	 */
	public static boolean isPrivateWebApp(Path webappPath) {
		Path root = webappPath.getParent();
		if (root == null) {
			// Happens in a ZIP file system, where the webapp path is already the root of the
			// filesystem.
			return false;
		}
		return root.getFileName().toString().equals(ModuleLayoutConstants.DEPLOY_PRIVATE_FOLDER_NAME)
			&& root.getParent().getFileName().toString().equals(ModuleLayoutConstants.DEPLOY_FOLDER_NAME);
	}

	private void unloadConfigUnprotected() {
		teardownXMLProps();
		teardownFileManager();
	}
	
	private void teardownXMLProps() {
		try {
			_threadContextStarter.stopService();
			// Remove the overlay before restoring the previous configuration, so the restored state
			// no longer carries the test fragments.
			XMLPropertiesConfig.setGlobalOverlay(null);
			if (previousConfig != null) {
				XMLProperties.restartXMLProperties(previousConfig);
			} else {
				ModuleUtil.INSTANCE.shutDown(XMLProperties.Module.INSTANCE);
			}
		}
		catch (IllegalStateException exception) {
			throw new RuntimeException(exception);
		}
		catch (ModuleException exception) {
			throw new RuntimeException(exception);
		}
	}

	private void teardownFileManager() {
		FileManager.setInstance(null);
	}

	/**
	 * Sets whether the test configuration of the project should also be loaded.
	 * 
	 * @return The configuration value active before this call.
	 */
	public boolean useTestConfiguration(boolean b) {
		boolean before = withTestConfig;
		this.withTestConfig = b;
		return before;
	}

}
