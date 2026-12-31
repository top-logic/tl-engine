/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.kafka.server.starter;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import junit.framework.Test;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.metadata.properties.MetaPropertiesEnsemble;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.BasicTestSetup;
import test.com.top_logic.kafka.server.module.TestKafkaModule;

import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.kafka.server.starter.KafkaStarter;

/**
 * Test case for {@link KafkaStarter}.
 */
@SuppressWarnings("javadoc")
public class TestKafkaStarter extends BasicTestCase {

	private static final String TOPIC = "test-topic";

	private Path _workDir;

	private int _brokerPort;

	private int _controllerPort;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_workDir = Files.createTempDirectory("TestKafkaStarter");
		_brokerPort = TestKafkaModule.findFreePort();
		do {
			// The system may return the same free port again.
			_controllerPort = TestKafkaModule.findFreePort();
		} while (_controllerPort == _brokerPort);
	}

	@Override
	protected void tearDown() throws Exception {
		FileUtilities.deleteR(_workDir.toFile());
		super.tearDown();
	}

	/**
	 * The first start formats the data directories, the second one keeps the data.
	 */
	public void testRestartKeepsData() throws Exception {
		doTestRestartKeepsData("controller.quorum.voters", "0@localhost:" + _controllerPort);
	}

	/**
	 * The controller of a configuration without a static list of controllers.
	 */
	public void testRestartKeepsDataWithDynamicQuorum() throws Exception {
		doTestRestartKeepsData("controller.quorum.bootstrap.servers", "localhost:" + _controllerPort);
	}

	private void doTestRestartKeepsData(String quorumProperty, String quorumValue) throws Exception {
		Properties properties = serverProperties(quorumProperty, quorumValue);

		String clusterId = runServer(properties, admin -> {
			assertEquals(Set.of(), admin.listTopics().names().get(1, TimeUnit.MINUTES));
			admin.createTopics(List.of(new NewTopic(TOPIC, 1, (short) 1))).all().get(1, TimeUnit.MINUTES);
		});

		String restartedClusterId = runServer(properties,
			admin -> assertEquals(Set.of(TOPIC), admin.listTopics().names().get(1, TimeUnit.MINUTES)));

		assertEquals(clusterId, restartedClusterId);
	}

	/**
	 * A directory added to the configuration is formatted for the existing cluster.
	 */
	public void testAddDirectory() throws Exception {
		String quorum = "0@localhost:" + _controllerPort;
		Properties properties = serverProperties("controller.quorum.voters", quorum);
		String clusterId = runServer(properties, admin -> {
			// Only format.
		});

		properties.setProperty("log.dirs", dataDir() + "," + _workDir.resolve("added"));
		String restartedClusterId = runServer(properties, admin -> {
			// Only format.
		});

		assertEquals(clusterId, restartedClusterId);
		assertTrue(Files.exists(_workDir.resolve("added").resolve(MetaPropertiesEnsemble.META_PROPERTIES_NAME)));
	}

	/**
	 * Data of a server using ZooKeeper is not touched.
	 */
	public void testRejectLegacyData() throws Exception {
		Files.createDirectories(dataDir());
		Path metaProperties = dataDir().resolve(MetaPropertiesEnsemble.META_PROPERTIES_NAME);
		String legacyContent = "version=0\nbroker.id=0\ncluster.id=IBkTGKZFQVicWT1WCSYx0Q\n";
		Files.writeString(metaProperties, legacyContent);

		KafkaStarter starter = newStarter(serverProperties("controller.quorum.voters", "0@localhost:" + _controllerPort));
		try {
			starter.startup();
			fail("Data of a server using ZooKeeper must be rejected.");
		} catch (IllegalStateException ex) {
			assertContains(dataDir().toString(), ex.getMessage());
		} finally {
			starter.shutdown();
		}
		assertEquals(legacyContent, Files.readString(metaProperties));
	}

	/**
	 * Starts a server, runs the given check and stops the server.
	 * 
	 * @return The ID of the cluster.
	 */
	private String runServer(Properties properties, Check check) throws Exception {
		KafkaStarter starter = newStarter(properties);
		starter.startup();
		try (Admin admin =
			Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, "localhost:" + _brokerPort))) {
			check.run(admin);
			return admin.describeCluster().clusterId().get(1, TimeUnit.MINUTES);
		} finally {
			starter.shutdown();
		}
	}

	private KafkaStarter newStarter(Properties properties) throws IOException {
		File configFile = _workDir.resolve("server.properties").toFile();
		try (OutputStream out = Files.newOutputStream(configFile.toPath())) {
			properties.store(out, null);
		}
		KafkaStarter.Config config = TypedConfiguration.newConfigItem(KafkaStarter.Config.class);
		config.update(config.descriptor().getProperty("config-file"),
			FileManager.markDirect(configFile.getAbsolutePath()));
		return new KafkaStarter(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	private Properties serverProperties(String quorumProperty, String quorumValue) {
		Properties result = new Properties();
		result.setProperty("process.roles", "broker,controller");
		result.setProperty("node.id", "0");
		result.setProperty(quorumProperty, quorumValue);
		result.setProperty("listeners",
			"PLAINTEXT://localhost:" + _brokerPort + ",CONTROLLER://localhost:" + _controllerPort);
		result.setProperty("controller.listener.names", "CONTROLLER");
		result.setProperty("listener.security.protocol.map", "CONTROLLER:PLAINTEXT,PLAINTEXT:PLAINTEXT");
		result.setProperty("offsets.topic.replication.factor", "1");
		result.setProperty("log.dirs", dataDir().toString());
		return result;
	}

	private Path dataDir() {
		return _workDir.resolve("data");
	}

	/**
	 * Access to a running server.
	 */
	private interface Check {
		void run(Admin admin) throws Exception;
	}

	/**
	 * The suite of tests to perform.
	 */
	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(TestKafkaStarter.class);
	}

}
